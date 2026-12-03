package info.piepgras.mandelbrotviewer

import platform.Foundation.NSUserDefaults

/** [Preferences] over the app's standard NSUserDefaults. */
class IosPreferences(private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults) : Preferences {

    override fun getString(key: String): String? = defaults.stringForKey(key)

    override fun getBoolean(key: String, default: Boolean): Boolean =
        if (defaults.objectForKey(key) == null) default else defaults.boolForKey(key)

    override fun getFloat(key: String, default: Float): Float =
        if (defaults.objectForKey(key) == null) default else defaults.floatForKey(key)

    override fun edit(block: Preferences.Editor.() -> Unit) {
        object : Preferences.Editor {
            override fun putString(key: String, value: String) = defaults.setObject(value, key)
            override fun putBoolean(key: String, value: Boolean) = defaults.setBool(value, key)
            override fun putFloat(key: String, value: Float) = defaults.setFloat(value, key)
        }.block()
    }
}
