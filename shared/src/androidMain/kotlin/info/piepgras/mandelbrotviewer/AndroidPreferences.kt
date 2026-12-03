package info.piepgras.mandelbrotviewer

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit

/** [Preferences] over a SharedPreferences file - for the viewer, the same "viewer_prefs" as ever. */
class AndroidPreferences(context: Context, name: String = ViewerPrefs.PREFS_NAME) : Preferences {

    private val prefs: SharedPreferences = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)
    override fun getFloat(key: String, default: Float): Float = prefs.getFloat(key, default)

    override fun edit(block: Preferences.Editor.() -> Unit) = prefs.edit {
        val editor = this
        object : Preferences.Editor {
            override fun putString(key: String, value: String) { editor.putString(key, value) }
            override fun putBoolean(key: String, value: Boolean) { editor.putBoolean(key, value) }
            override fun putFloat(key: String, value: Float) { editor.putFloat(key, value) }
        }.block()
    }
}
