package info.piepgras.mandelbrotviewer

/** The hold, in the app's preferences alongside everything else the viewer remembers. */
class PrefsHoldStore(private val prefs: Preferences) : HoldStore {
    override var held: Boolean
        get() = ViewerPrefs.queueHeld(prefs)
        set(value) = ViewerPrefs.setQueueHeld(prefs, value)
}
