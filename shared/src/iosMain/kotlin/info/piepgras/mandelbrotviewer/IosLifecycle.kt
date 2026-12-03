@file:OptIn(ExperimentalForeignApi::class)

package info.piepgras.mandelbrotviewer

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationState
import platform.UIKit.UIApplicationWillEnterForegroundNotification
import platform.UIKit.UIApplicationWillResignActiveNotification
import platform.UIKit.UIBackgroundTaskIdentifier
import platform.UIKit.UIBackgroundTaskInvalid
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * What the export does when the app leaves the screen, and when it comes back.
 *
 * - **Leaving** (didEnterBackground): every open video segment is sealed - an
 *   AVAssetWriter still writing when the app reaches the background fails, and takes
 *   its frames with it (see [IosVideoEncoder]). The seal runs under a UIKit background
 *   task begun at willResignActive, which is what the AVAssetWriter header recommends
 *   for finishing what was appended. Then, unless iOS 26's continued-processing task is
 *   attached ([IosBackgroundExports]), the queue parks the running job
 *   ([ExportQueue.holdForBackground]): the process is about to be suspended, and a
 *   parked job's clock does not count the time the user is away.
 * - **Coming back** (didBecomeActive): the parked job carries on where it was.
 *
 * **Everything here runs on the main thread**, the seals included. Not for UIKit's sake
 * alone: the renderer keeps every worker of Dispatchers.Default busy for a whole frame,
 * which at depth is minutes, and a seal queued behind it would start after the process
 * had been suspended. The seal itself is a few calls and a completion handler. And
 * because park and release decisions from other threads (the task's expiry, an encoder
 * that cannot go on) are posted here too, they are ordered with these notifications.
 */
object IosLifecycle {

    private val _foreground = MutableStateFlow(true)

    /** Whether the app is on screen, where a writer can open. */
    val foreground: StateFlow<Boolean> = _foreground.asStateFlow()

    /** Main-thread coroutines: seals, and the waits on them. */
    internal val mainScope = MainScope()

    private val lock = ReentrantLock()
    private val encoders = mutableSetOf<IosVideoEncoder>()
    private var installed = false
    private var queueProvider: (() -> ExportQueue)? = null

    /** The UIKit task begun at willResignActive, until a seal takes it over or the app comes back. */
    private var resignTime: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid

    internal fun register(encoder: IosVideoEncoder) = lock.withLock { encoders += encoder }

    internal fun unregister(encoder: IosVideoEncoder) = lock.withLock { encoders -= encoder }

    /** True while any video encoder is open - when VideoToolbox must not be probed (IosVideoCodecs). */
    internal val encoding: Boolean get() = lock.withLock { encoders.isNotEmpty() }

    /** Starts listening, once, on the main thread. The queue is asked for when first needed. */
    fun install(queue: () -> ExportQueue) {
        if (installed) return
        installed = true
        queueProvider = queue
        _foreground.value = UIApplication.sharedApplication.applicationState != UIApplicationState.UIApplicationStateBackground
        val center = NSNotificationCenter.defaultCenter
        val main = NSOperationQueue.mainQueue
        center.addObserverForName(UIApplicationWillResignActiveNotification, null, main) { _ -> beginResignTime() }
        center.addObserverForName(UIApplicationDidEnterBackgroundNotification, null, main) { _ -> enteredBackground() }
        center.addObserverForName(UIApplicationWillEnterForegroundNotification, null, main) { _ -> _foreground.value = true }
        center.addObserverForName(UIApplicationDidBecomeActiveNotification, null, main) { _ -> becameActive() }
    }

    /** Runs [block] on the main thread, now if this is it. */
    internal fun onMain(block: () -> Unit) {
        dispatch_async(dispatch_get_main_queue()) { block() }
    }

    /**
     * Parks the running job if the app is away - decided on the main thread, where the
     * answer cannot change under it. For the task's expiry and the like, from any thread.
     */
    internal fun parkIfAway(then: () -> Unit = {}) = onMain {
        if (!_foreground.value) queueProvider?.invoke()?.holdForBackground()
        then()
    }

    /**
     * Seals every open segment under UIKit background time of its own, then runs [then]
     * on the main thread (at the latest after [wait]). Main thread.
     */
    internal fun sealAll(
        name: String,
        wait: Duration = SEAL_WAIT,
        time: UIBackgroundTaskIdentifier = beginTime(name),
        then: () -> Unit = {},
    ) {
        val seals = lock.withLock { encoders.toList() }.map { it.sealSoon(mainScope) }
        mainScope.launch {
            withTimeoutOrNull(wait) { seals.joinAll() }
            endTime(time)
            then()
        }
    }

    private fun enteredBackground() {
        _foreground.value = false
        if (!IosBackgroundExports.attached) queueProvider?.invoke()?.holdForBackground()
        // The time asked for at willResignActive is this seal's; the next resign asks anew.
        val time = resignTime.takeIf { it != UIBackgroundTaskInvalid } ?: beginTime("seal-video")
        resignTime = UIBackgroundTaskInvalid
        sealAll("seal-video", time = time)
    }

    private fun becameActive() {
        _foreground.value = true
        endTime(resignTime)
        resignTime = UIBackgroundTaskInvalid
        queueProvider?.invoke()?.releaseFromBackground()
    }

    /**
     * Asked for at willResignActive rather than on the way into the background: the time
     * only starts to run once the app is there, and asking early means the whole of it is
     * available for the seal.
     */
    private fun beginResignTime() {
        if (resignTime == UIBackgroundTaskInvalid) resignTime = beginTime("seal-video")
    }

    private fun beginTime(name: String): UIBackgroundTaskIdentifier {
        var id: UIBackgroundTaskIdentifier = UIBackgroundTaskInvalid
        // The expiration handler ends the task and nothing else: ending it late is what
        // gets an app killed, and the export is not this task's to cancel.
        id = UIApplication.sharedApplication.beginBackgroundTaskWithName(name) { endTime(id) }
        return id
    }

    private fun endTime(id: UIBackgroundTaskIdentifier) {
        if (id != UIBackgroundTaskInvalid) UIApplication.sharedApplication.endBackgroundTask(id)
    }

    private val SEAL_WAIT = 20.seconds
}
