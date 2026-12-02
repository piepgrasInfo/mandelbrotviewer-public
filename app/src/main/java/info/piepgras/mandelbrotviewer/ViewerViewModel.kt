package info.piepgras.mandelbrotviewer

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.FractalRenderer
import info.piepgras.mandelbrotviewer.fractal.IterationBudget
import info.piepgras.mandelbrotviewer.fractal.OrbitCache
import info.piepgras.mandelbrotviewer.fractal.Palette
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.RenderBenchmark
import info.piepgras.mandelbrotviewer.fractal.RenderCost
import info.piepgras.mandelbrotviewer.fractal.RenderRequest
import info.piepgras.mandelbrotviewer.fractal.Viewport
import info.piepgras.mandelbrotviewer.fractal.ZoomEasing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

/** The rendered picture, and which viewport it is a picture of. */
class Frame(
    val image: ImageBitmap,
    val viewport: Viewport,
    /** Bumped on every repaint of the same bitmap, so Compose knows to draw again. */
    val generation: Long,
)

data class ViewerUiState(
    /**
     * The two fractals keep their own viewport. Stepping into a Julia set and back
     * out again should return to the point in the Mandelbrot set it was picked from,
     * and coming back to the Julia set should return to where you had got to in it —
     * which needs two viewports, not one plus a memory of the other.
     */
    val mandelbrotViewport: Viewport = Viewport.HOME,
    val juliaViewport: Viewport = Viewport.JULIA_HOME,
    /** The Julia parameter in force, or null while the Mandelbrot set is on screen. */
    val julia: FractalKind.Julia? = null,
    val paletteId: String = Palettes.DEFAULT.id,
    val colorCycle: Float = ViewerPrefs.DEFAULT_COLOR_CYCLE,
    val colorOffset: Float = 0f,
    val detail: Float = 1f,
    val rendering: Boolean = false,
    /** Set while the high-precision reference orbit is being computed, which is the slow part. */
    val orbitProgress: Float? = null,
    val lastRenderMillis: Long? = null,
    val usedPerturbation: Boolean = false,
    val chromeVisible: Boolean = true,
    /** The corner status panel. Hidden with its own button, re-shown in About. */
    val statusPanelVisible: Boolean = true,
) {
    val kind: FractalKind get() = julia ?: FractalKind.Mandelbrot
    val viewport: Viewport get() = if (julia != null) juliaViewport else mandelbrotViewport
    val maxIter: Int get() = IterationBudget.forViewport(viewport, detail)
    val palette: Palette get() = Palettes.byId(paletteId)
    val atMaxZoom: Boolean get() = viewport.atMaxZoom

    /** The same state with the viewport of whichever fractal is on screen replaced. */
    fun withViewport(viewport: Viewport): ViewerUiState =
        if (julia != null) copy(juliaViewport = viewport) else copy(mandelbrotViewport = viewport)
}

/**
 * Owns the viewport, the render loop and the bitmap the canvas draws.
 *
 * The shape that matters here: rendering is driven by a flow of render *inputs*
 * (fractal, viewport, surface size, detail) with `collectLatest`, so a new input
 * cancels the frame in flight rather than queueing behind it. That is what makes a
 * fast pinch feel immediate at any depth — the work for views the user has already
 * left is abandoned, not finished.
 *
 * Colour is deliberately not a render input. Escape values are kept, so changing
 * palette or density repaints from them in milliseconds instead of recomputing a
 * frame that at depth takes half a minute.
 */
class ViewerViewModel(application: Application) : AndroidViewModel(application) {

    private val renderer = FractalRenderer()
    private val orbitCache = OrbitCache()
    val bookmarks = BookmarkStore(application)
    private val exportStore = ExportStore(application)
    private val imageExporter = ImageExporter(exportStore)
    private val queue = (application as MandelbrotviewerApp).exportQueue

    /**
     * Everything queued, running and finished. Not part of [state], and not owned
     * here: the queue outlives this view model on purpose, see [ExportQueue].
     */
    val jobs: StateFlow<List<ExportJob>> = queue.jobs
    val queuePaused: StateFlow<Boolean> = queue.queuePaused

    private val _state = MutableStateFlow(
        ViewerUiState(
            mandelbrotViewport = ViewerPrefs.lastViewport(application),
            juliaViewport = ViewerPrefs.lastJuliaViewport(application),
            julia = ViewerPrefs.juliaParameter(application)
                ?.takeIf { ViewerPrefs.inJulia(application) },
            paletteId = ViewerPrefs.paletteId(application),
            colorCycle = ViewerPrefs.colorCycle(application),
            colorOffset = ViewerPrefs.colorOffset(application),
            detail = ViewerPrefs.detail(application),
            statusPanelVisible = ViewerPrefs.statusPanelVisible(application),
        )
    )
    val state: StateFlow<ViewerUiState> = _state.asStateFlow()

    private val _frame = MutableStateFlow<Frame?>(null)
    val frame: StateFlow<Frame?> = _frame.asStateFlow()

    /**
     * The animation the user is putting together on the animation screen.
     *
     * Seeded from the export in progress, if there is one: this view model is
     * recreated with the activity, the export is not, and the screen must show the
     * plan that is actually being rendered rather than a fresh default.
     */
    private val _animation = MutableStateFlow(
        // Seeded from the video being rendered, if there is one: this view model is
        // recreated with the activity, the queue is not, and the screen should show
        // the plan that is actually running rather than a fresh default.
        (queue.active?.spec as? JobSpec.Video)?.toPlan() ?: AnimationPlan()
    )
    val animation: StateFlow<AnimationPlan> = _animation.asStateFlow()

    /**
     * What the app has exported, for the Exports screen.
     *
     * Read from disk rather than accumulated in memory: the files outlive the process,
     * and a list built only from what this run happened to export would be missing
     * everything from every previous run.
     */
    private val _exports = MutableStateFlow<List<ExportEntry>>(emptyList())
    val exports: StateFlow<List<ExportEntry>> = _exports.asStateFlow()

    /**
     * The benchmark's progress through its ladder while it runs, or null when it
     * is not. Watched by the animation screen, which offers the button, shows the
     * climb, and replaces "no estimate" with a number the moment the run lands.
     */
    private val _benchmarkProgress = MutableStateFlow<Float?>(null)
    val benchmarkProgress: StateFlow<Float?> = _benchmarkProgress.asStateFlow()

    /** Whether this device has been benchmarked, from the same preference the forecast gates on. */
    private val _benchmarked = MutableStateFlow(ViewerPrefs.benchmarked(application))
    val benchmarked: StateFlow<Boolean> = _benchmarked.asStateFlow()

    private val surfaceSize = MutableStateFlow(0 to 0)
    private val interacting = MutableStateFlow(false)

    /** Guards the shared bitmap against a repaint and a render pass writing at once. */
    private val frameLock = Any()
    private var values: FloatArray? = null
    private var pixels: IntArray? = null
    private var bitmap: Bitmap? = null
    private var image: ImageBitmap? = null
    private var generation = 0L
    private var exportJob: Job? = null
    private var repaintJob: Job? = null

    private data class RenderSpec(
        val kind: FractalKind,
        val viewport: Viewport,
        val width: Int,
        val height: Int,
        val detail: Float,
    )

    init {
        viewModelScope.launch {
            combine(_state, surfaceSize, interacting) { state, size, busy ->
                if (busy || size.first <= 0 || size.second <= 0) {
                    null
                } else {
                    RenderSpec(state.kind, state.viewport, size.first, size.second, state.detail)
                }
            }
                // Only the inputs that change the picture are in RenderSpec, so progress
                // updates on _state do not restart the render that is reporting them.
                .distinctUntilChanged()
                .collectLatest { spec -> if (spec != null) render(spec) }
        }
    }

    // ---- surface and gestures -------------------------------------------------

    fun onSurfaceSize(width: Int, height: Int) {
        surfaceSize.value = width to height
    }

    fun onInteractionStart() {
        interacting.value = true
    }

    fun onInteractionEnd() {
        interacting.value = false
    }

    /** A pinch/drag step: pan first, then scale about the point between the fingers. */
    fun transform(panX: Float, panY: Float, zoom: Float, pivotX: Float, pivotY: Float) {
        val (width, height) = surfaceSize.value
        if (width <= 0 || height <= 0) return
        _state.update { state ->
            val moved = state.viewport.panBy(panX.toDouble(), panY.toDouble(), width, height)
            state.withViewport(
                moved.zoomBy(zoom.toDouble(), pivotX.toDouble(), pivotY.toDouble(), width, height)
            )
        }
    }

    fun zoomAt(factor: Double, pivotX: Float, pivotY: Float) {
        val (width, height) = surfaceSize.value
        if (width <= 0 || height <= 0) return
        _state.update { state ->
            state.withViewport(
                state.viewport.zoomBy(factor, pivotX.toDouble(), pivotY.toDouble(), width, height)
            )
        }
    }

    fun goTo(viewport: Viewport) {
        _state.update { it.withViewport(viewport) }
    }

    fun apply(bookmark: Bookmark) {
        _state.update {
            val kind = bookmark.kind
            val moved = when (kind) {
                is FractalKind.Julia -> it.copy(julia = kind, juliaViewport = bookmark.viewport)
                is FractalKind.Mandelbrot -> it.copy(julia = null, mandelbrotViewport = bookmark.viewport)
            }
            moved.copy(
                paletteId = bookmark.paletteId,
                colorCycle = bookmark.colorCycle,
                colorOffset = bookmark.colorOffset,
                detail = bookmark.detail,
            )
        }
        persistSettings()
        // A bookmark carries colours as well as a place. Moving to a new viewport
        // re-renders and picks them up on the way, but opening one that is already on
        // screen changes nothing the render loop watches, so without this the colours
        // would be updated in state and never reach the pixels.
        repaint()
    }

    // ---- the two fractals -----------------------------------------------------

    /**
     * Opens the Julia set of [julia], from its own home view.
     *
     * Choosing a different parameter is choosing a different fractal, so the Julia
     * viewport goes back to the whole set rather than keeping a deep zoom that meant
     * something in the previous one.
     */
    fun showJulia(julia: FractalKind.Julia) {
        _state.update { state ->
            val sameSet = state.julia == julia
            state.copy(
                julia = julia,
                juliaViewport = if (sameSet) state.juliaViewport else Viewport.JULIA_HOME,
            )
        }
        persistFractal()
    }

    /** The Julia set of the point in the middle of the Mandelbrot view. */
    fun juliaFromCentre(): FractalKind.Julia {
        val centre = _state.value.mandelbrotViewport
        return FractalKind.Julia(centre.centerRe, centre.centerIm)
    }

    fun showMandelbrot() {
        _state.update { it.copy(julia = null) }
        persistFractal()
    }

    // ---- appearance -----------------------------------------------------------

    fun setPalette(id: String) {
        _state.update { it.copy(paletteId = id) }
        persistSettings()
        repaint()
    }

    /**
     * Called for every frame of a slider drag, so it repaints but does not persist -
     * writing four preferences sixty times a second to record a value the user is still
     * choosing is work for nothing. [commitAppearance] saves once the drag ends.
     */
    fun setColorCycle(value: Float) {
        _state.update { it.copy(colorCycle = value.coerceIn(ViewerPrefs.MIN_COLOR_CYCLE, ViewerPrefs.MAX_COLOR_CYCLE)) }
        repaint()
    }

    fun setColorOffset(value: Float) {
        _state.update { it.copy(colorOffset = value) }
        repaint()
    }

    fun commitAppearance() = persistSettings()

    fun setDetail(value: Float) {
        _state.update { it.copy(detail = value) }
        persistSettings()
    }

    fun setChromeVisible(visible: Boolean) {
        _state.update { it.copy(chromeVisible = visible) }
    }

    /**
     * Hides or shows the corner status panel. The panel's own close button and the
     * About screen's switch meet here; persisted, because the panel's button would
     * otherwise be a dead end after a restart.
     */
    fun setStatusPanelVisible(visible: Boolean) {
        _state.update { it.copy(statusPanelVisible = visible) }
        ViewerPrefs.setStatusPanelVisible(getApplication(), visible)
    }

    // ---- bookmarks ------------------------------------------------------------

    fun saveBookmark(name: String) {
        val state = _state.value
        bookmarks.add(
            Bookmark.of(
                id = UUID.randomUUID().toString(),
                name = name,
                kind = state.kind,
                viewport = state.viewport,
                paletteId = state.paletteId,
                colorCycle = state.colorCycle,
                colorOffset = state.colorOffset,
                detail = state.detail,
                createdAt = System.currentTimeMillis(),
            )
        )
    }

    // ---- animation ------------------------------------------------------------

    /**
     * Opens the animation on the plan as it stands.
     *
     * The first visit seeds both ends with the obvious answer — the fractal's whole
     * set into wherever the user has got to, the zoom anyone would ask for first —
     * so the screen opens as a working plan rather than a form. Every later visit
     * keeps what the user chose: the whole point of "set this view as the start,
     * go exploring, come back and set the end" is that the first choice is still
     * there when they return, and re-seeding would quietly wipe it. The one
     * exception is the fractal itself: a plan for the Mandelbrot set says nothing
     * about a Julia set, so switching fractals starts a fresh plan.
     */
    fun beginAnimation() {
        val state = _state.value
        _animation.update { plan ->
            if (plan.kind == state.kind && animationSeeded) {
                plan
            } else {
                animationSeeded = true
                plan.copy(
                    kind = state.kind,
                    start = AnimationPlan.defaultStart(state.kind, state.viewport),
                    end = state.viewport,
                )
            }
        }
    }

    /** Whether [beginAnimation] has ever seeded a plan for the fractal on screen. */
    private var animationSeeded = false

    fun setAnimationStart(viewport: Viewport) = _animation.update { it.copy(start = viewport) }

    fun setAnimationEnd(viewport: Viewport) = _animation.update { it.copy(end = viewport) }

    fun setAnimationDuration(seconds: Int) = _animation.update { it.copy(durationSeconds = seconds) }

    fun setAnimationFrameRate(fps: Int) = _animation.update { it.copy(fps = fps) }

    fun setAnimationSize(size: ExportResolution, customWidth: Int = 0, customHeight: Int = 0) =
        _animation.update { it.copy(size = size, customWidth = customWidth, customHeight = customHeight) }

    fun setAnimationCodec(codec: VideoCodec) = _animation.update { it.copy(codec = codec) }

    /** Whether this device can encode [codec] at the frame [size] makes on this screen. */
    fun codecAvailable(
        codec: VideoCodec,
        size: ExportResolution,
        customWidth: Int = 0,
        customHeight: Int = 0,
    ): Boolean {
        val (width, height) = videoDimensions(size, customWidth, customHeight)
        return VideoCodecs.isAvailable(codec, width, height)
    }

    /** Every encoder on this device and what it says about each size on offer, for the export screen. */
    fun encoderReport(): List<EncoderInfo> =
        // CUSTOM is not on offer here: it has no dimensions until the user types
        // them, and a codec's answer to "0 x 0" is a question nobody asked.
        VideoCodecs.report(
            ExportResolution.entries.filterNot { it.isCustom }.map { videoDimensions(it) }
        )

    fun setAnimationEasing(easing: ZoomEasing) = _animation.update { it.copy(easing = easing) }

    /** Swaps the two ends, which turns a zoom in into the same zoom out. */
    fun reverseAnimation() = _animation.update { it.copy(start = it.end, end = it.start) }

    /**
     * Runs the benchmark the projections are priced in, once, on demand.
     *
     * The ladder takes a few seconds — four small patches, two of them at depth
     * where the orbit is minutes — so it is the user's call, not something the app
     * does behind their back on first launch. It is repeatable: a second run just
     * re-measures and overwrites the rates.
     */
    fun runBenchmark() {
        if (_benchmarkProgress.value != null) return
        _benchmarkProgress.value = 0f
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val detail = _state.value.detail
                // The ladder's own renderer, separate from the viewer's: no
                // progressive passes (a 96-pixel patch needs none), no shared
                // bitmap to contend with, and a private orbit cache so the
                // rungs' orbits cannot be evicted by a screen render mid-climb.
                val renderer = FractalRenderer(initialStep = 1)
                val orbitCache = OrbitCache()
                val rates = RenderBenchmark.measure(
                    detail = detail,
                    render = { kind, rung, maxIter ->
                        val width = rung.patchWidth
                        val height = rung.patchHeight
                        val values = FloatArray(width * height)
                        var orbitMillis = 0L
                        if (RenderCost.usesPerturbation(rung.viewport, width, height)) {
                            // Obtained up front so the render's own timing is
                            // pixels only: the cache answers the renderer's
                            // request from memory, and the orbit is priced
                            // separately, in its own currency.
                            val started = System.currentTimeMillis()
                            orbitCache.obtain(kind, rung.viewport, maxIter)
                                ?: throw ExportCancelledException()
                            orbitMillis = System.currentTimeMillis() - started
                        }
                        val outcome = renderer.render(
                            RenderRequest(rung.viewport, width, height, maxIter, kind),
                            values,
                            orbitCache,
                        ) ?: throw ExportCancelledException()
                        RenderBenchmark.Timings(
                            frameMillis = outcome.elapsedMillis + orbitMillis,
                            orbitMillis = orbitMillis,
                        )
                    },
                    onProgress = { progress -> _benchmarkProgress.value = progress },
                )
                ViewerPrefs.setRenderRates(getApplication(), rates)
                ViewerPrefs.setBenchmarked(getApplication())
                _benchmarked.value = true
            } finally {
                _benchmarkProgress.value = null
            }
        }
    }

    /**
     * What [plan] should take on this device, from the rates the last export measured.
     *
     * Shown before the job starts, so that "this will take about four hours" arrives
     * while the settings can still be changed rather than an hour into the render.
     */
    fun forecast(plan: AnimationPlan): ExportForecast {
        if (!ViewerPrefs.benchmarked(getApplication())) {
            // Not a guess of zero: the screen reads zero as "instant", which is the
            // one promise this app must never make about a deep zoom.
            return ExportForecast(predictedMillis = 0L, usesPerturbation = true)
        }
        val (width, height) = surfaceSize.value
        val work = ExportWorkPlan.of(plan, width, height, _state.value.detail)
        return ExportForecast(
            predictedMillis = work.predictedMillis(ViewerPrefs.renderRates(getApplication())),
            usesPerturbation = work.usesPerturbation,
        )
    }

    /** The colours and detail a job should be rendered with: the ones in force now. */
    private fun appearance(): AppearanceSpec {
        val state = _state.value
        return AppearanceSpec(
            paletteId = state.paletteId,
            colorCycle = state.colorCycle,
            colorOffset = state.colorOffset,
            detail = state.detail,
        )
    }

    /** Puts the animation on the queue. It starts when whatever is ahead of it finishes. */
    fun enqueueVideo(): ExportJob {
        val plan = _animation.value
        val (width, height) = surfaceSize.value
        val work = ExportWorkPlan.of(plan, width, height, _state.value.detail)
        val job = queue.enqueue(
            spec = JobSpec.of(plan, appearance(), width, height),
            // Zero until the benchmark has run, matching what the animation screen
            // itself shows: no number, rather than a number with nothing behind it.
            predictedMillis = if (ViewerPrefs.benchmarked(getApplication())) {
                work.predictedMillis(ViewerPrefs.renderRates(getApplication()))
            } else {
                0L
            },
        )
        // Keeps the process alive once the user leaves; stops itself when the queue is idle.
        VideoExportService.start(getApplication())
        return job
    }

    /** Puts a still on the queue, at the view and colours on screen now. */
    fun enqueueImage(size: ExportResolution, customWidth: Int = 0, customHeight: Int = 0): ExportJob {
        val state = _state.value
        val (width, height) = surfaceSize.value
        val (frameWidth, frameHeight) = imageExporter.dimensionsFor(size, width, height, customWidth, customHeight)
        val work = ExportWorkPlan.ofStill(state.kind, state.viewport, frameWidth, frameHeight, state.detail)
        val job = queue.enqueue(
            spec = JobSpec.of(state.kind, state.viewport, size, appearance(), width, height, customWidth, customHeight),
            // Zero until the benchmark has run: the queue shows no estimate rather
            // than a guess, which is the same rule the animation screen follows.
            predictedMillis = if (ViewerPrefs.benchmarked(getApplication())) {
                work.predictedMillis(ViewerPrefs.renderRates(getApplication()))
            } else {
                0L
            },
        )
        VideoExportService.start(getApplication())
        return job
    }

    // ---- handing a job somewhere else ------------------------------------------

    // ---- the queue ------------------------------------------------------------

    /** Holds this job at its next frame boundary; false if it was not the one running. */
    fun pauseJob(id: String): Boolean = queue.pause(id)

    /**
     * Makes this job the one being rendered, parking whatever was running.
     *
     * The same action whether it was waiting its turn or parked earlier, because from
     * the user's side it is the same wish: render this one now.
     */
    fun startJob(id: String): Boolean {
        val started = queue.start(id)
        if (started) VideoExportService.start(getApplication())
        return started
    }

    fun canPauseJob(id: String): Boolean = queue.canPause(id)

    fun canStartJob(id: String): Boolean = queue.canStart(id)

    fun cancelJob(id: String) = queue.cancel(id)

    fun removeJob(id: String) = queue.remove(id)

    /**
     * Moves a job to [targetId]'s place in the queue — drag-and-drop, running and
     * parked jobs included. The list order is the priority: dragging the running job
     * below a waiting one sets it aside and starts that one, once [settleQueue]
     * runs at the end of the drag.
     */
    fun reorderJob(id: String, targetId: String) = queue.reorder(id, targetId)

    /** Makes the queue follow its list order: the topmost waiting job is started. */
    fun settleQueue() = queue.settle()

    fun retryJob(id: String) {
        queue.retry(id)
        VideoExportService.start(getApplication())
    }

    fun clearFinishedJobs() = queue.clearFinished()

    fun setQueuePaused(paused: Boolean) {
        if (paused) queue.pauseQueue() else queue.resumeQueue()
        if (!paused) VideoExportService.start(getApplication())
    }

    fun videoDimensions(
        size: ExportResolution,
        customWidth: Int = 0,
        customHeight: Int = 0,
    ): Pair<Int, Int> {
        val (width, height) = surfaceSize.value
        return VideoDimensions.forSize(size, width.coerceAtLeast(1), height.coerceAtLeast(1), customWidth, customHeight)
    }

    // ---- export ---------------------------------------------------------------

    fun exportDimensions(
        size: ExportResolution,
        customWidth: Int = 0,
        customHeight: Int = 0,
    ): Pair<Int, Int> {
        val (width, height) = surfaceSize.value
        return imageExporter.dimensionsFor(size, width, height, customWidth, customHeight)
    }

    /**
     * The largest still this device can attempt, so the chooser can say so *before*
     * a job is queued that would fail once it ran. The same budget the queue enforces.
     */
    fun maxImagePixels(): Long = ExportBudget.maxPixels(getApplication())

    // ---- the exports themselves ------------------------------------------------

    fun refreshExports() {
        viewModelScope.launch(Dispatchers.IO) {
            val listed = exportStore.list()
            _exports.value = listed
        }
    }

    fun deleteExport(entry: ExportEntry) {
        viewModelScope.launch(Dispatchers.IO) {
            exportStore.delete(entry)
            _exports.value = exportStore.list()
        }
    }

    fun deleteAllExports() {
        viewModelScope.launch(Dispatchers.IO) {
            exportStore.deleteAll()
            _exports.value = exportStore.list()
        }
    }

    /** Copies every export into a folder the user picked; returns how many landed. */
    suspend fun saveExportsInto(tree: android.net.Uri, entries: List<ExportEntry>): Int =
        exportStore.saveInto(tree, entries)

    fun exportsDirectory(): String = exportStore.directoryPath()

    fun shareIntent(file: File, mimeType: String) = exportStore.shareIntent(file, mimeType)

    fun viewIntent(file: File, mimeType: String) = exportStore.viewIntent(file, mimeType)

    fun suggestedFileName(extension: String) = exportStore.suggestedFileName(extension)

    suspend fun copyExport(source: File, destination: android.net.Uri) = exportStore.copyTo(source, destination)

    // ---- rendering ------------------------------------------------------------

    private suspend fun render(spec: RenderSpec) {
        val width = spec.width
        val height = spec.height
        ensureBuffers(width, height)
        val target = values ?: return
        val maxIter = IterationBudget.forMagnification(spec.viewport.magnification, spec.detail)
        _state.update { it.copy(rendering = true, orbitProgress = null) }
        try {
            val outcome = renderer.render(
                request = RenderRequest(spec.viewport, width, height, maxIter, spec.kind),
                target = target,
                orbitCache = orbitCache,
                onOrbitProgress = { progress -> _state.update { it.copy(orbitProgress = progress) } },
                onPass = { pass -> publish(pass.values, spec.viewport, width, height) },
            )
            if (outcome != null) {
                _state.update {
                    it.copy(
                        rendering = false,
                        orbitProgress = null,
                        lastRenderMillis = outcome.elapsedMillis,
                        usedPerturbation = outcome.usedPerturbation,
                    )
                }
                persistViewport(spec.kind, spec.viewport)
            }
        } finally {
            // collectLatest waits for this body to finish before starting the next, so a
            // render that supersedes this one sets the flag back to true immediately and
            // nothing flickers; a cancellation with no successor correctly clears it.
            _state.update { it.copy(rendering = false, orbitProgress = null) }
        }
    }

    private fun ensureBuffers(width: Int, height: Int) {
        val existing = bitmap
        if (existing != null && existing.width == width && existing.height == height) return

        synchronized(frameLock) {
            values = FloatArray(width * height)
            pixels = IntArray(width * height)
            val created = createBitmap(width, height)
            bitmap = created
            image = created.asImageBitmap()
            // The published frame still wraps the old bitmap and the canvas may be part
            // way through drawing it, so it is dropped rather than recycled - recycling
            // it here is a crash on the next draw. It is also the wrong size now, and
            // the canvas scales a frame using the *current* surface dimensions, so
            // keeping it would misplace it. A coarse pass lands within a frame or two.
            _frame.value = null
        }
    }

    /** Colours one refinement pass into the bitmap and tells the canvas to redraw. */
    private fun publish(source: FloatArray, viewport: Viewport, width: Int, height: Int) {
        val state = _state.value
        synchronized(frameLock) {
            val target = pixels ?: return
            val canvas = bitmap ?: return
            val wrapper = image ?: return
            if (canvas.width != width || canvas.height != height) return
            state.palette.colorize(source, target, state.colorCycle, state.colorOffset)
            canvas.setPixels(target, 0, width, 0, 0, width, height)
            _frame.value = Frame(wrapper, viewport, generation++)
        }
    }

    /**
     * Recolours the frame already on screen, without recomputing the fractal.
     *
     * Superseding the previous repaint matters while a slider is being dragged: a full
     * colourise is a few million pixels, and without this they would pile up on the
     * dispatcher and contend for the bitmap, making the slider lag behind the finger.
     */
    private fun repaint() {
        repaintJob?.cancel()
        repaintJob = viewModelScope.launch(Dispatchers.Default) {
            val current = _frame.value ?: return@launch
            val source = values ?: return@launch
            val canvas = bitmap ?: return@launch
            publish(source, current.viewport, canvas.width, canvas.height)
        }
    }

    private fun persistViewport(kind: FractalKind, viewport: Viewport) {
        val context = getApplication<Application>()
        when (kind) {
            is FractalKind.Mandelbrot -> ViewerPrefs.setLastViewport(context, viewport)
            is FractalKind.Julia -> ViewerPrefs.setLastJuliaViewport(context, viewport)
        }
    }

    private fun persistFractal() {
        val state = _state.value
        val context = getApplication<Application>()
        ViewerPrefs.setInJulia(context, state.julia != null)
        state.julia?.let { ViewerPrefs.setJuliaParameter(context, it) }
    }

    private fun persistSettings() {
        val state = _state.value
        val context = getApplication<Application>()
        ViewerPrefs.setPaletteId(context, state.paletteId)
        ViewerPrefs.setColorCycle(context, state.colorCycle)
        ViewerPrefs.setColorOffset(context, state.colorOffset)
        ViewerPrefs.setDetail(context, state.detail)
        persistFractal()
    }

    override fun onCleared() {
        val state = _state.value
        val context = getApplication<Application>()
        ViewerPrefs.setLastViewport(context, state.mandelbrotViewport)
        ViewerPrefs.setLastJuliaViewport(context, state.juliaViewport)
        persistFractal()
        synchronized(frameLock) {
            bitmap?.recycle()
            bitmap = null
            image = null
        }
    }
}
