package info.piepgras.mandelbrotviewer

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Process-wide setup. Deliberately thin: anything that can wait until a screen
 * needs it should wait, because work here is on the critical path of every cold
 * start.
 */
class MandelbrotviewerApp : Application() {

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * The export queue, shared by the screens that add to it and the service that keeps
     * the process alive for it. At process scope because it has to outlive both, and
     * built lazily because a cold start should not read a JSON file before the first
     * frame is drawn.
     */
    val exportQueue: ExportQueue by lazy {
        ExportQueue(
            store = FileJobStore(filesDir.path),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            runner = ExportStore(this).let { store ->
                ExportJobRunner(
                    preferences = AndroidPreferences(this),
                    maxImagePixels = { ExportBudget.maxPixels(this) },
                    images = androidImageExporter(store),
                    videos = androidVideoExporter(store),
                )
            },
            holdStore = PrefsHoldStore(AndroidPreferences(this)),
        )
    }

    override fun onCreate() {
        super.onCreate()
        // An export whose process was killed leaves its half-written file behind. No
        // export can be running this early, so anything partial is a leftover.
        ioScope.launch { ExportStore(this@MandelbrotviewerApp).deleteStalePartials() }
    }
}
