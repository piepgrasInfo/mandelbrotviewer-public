package info.piepgras.mandelbrotviewer

/**
 * A small key-value store of settings: SharedPreferences on Android (AndroidPreferences, the
 * same file and keys the app always used, so nothing a user set is lost), NSUserDefaults on
 * iOS. Only the types the app stores; a read of a key written with another type may throw,
 * as SharedPreferences does, and every reader in [ViewerPrefs] is ready for that.
 */
interface Preferences {
    fun getString(key: String): String?
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getFloat(key: String, default: Float): Float

    /** Writes the changes [block] makes, in the background where the platform allows. */
    fun edit(block: Editor.() -> Unit)

    interface Editor {
        fun putString(key: String, value: String)
        fun putBoolean(key: String, value: Boolean)
        fun putFloat(key: String, value: Float)
    }
}
