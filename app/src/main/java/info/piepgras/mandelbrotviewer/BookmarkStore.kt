package info.piepgras.mandelbrotviewer

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Saved locations, as a JSON file in the app's private storage.
 *
 * A file rather than a database: there are a handful of these, they are read all at
 * once and never queried, and a whole Room setup with migrations would be more
 * machinery than the data justifies.
 *
 * Updates land in the [StateFlow] immediately and reach disk on [ioScope], so the UI
 * never waits for a write and tests can supply a scope they control.
 */
class BookmarkStore(
    context: Context,
    private val ioScope: CoroutineScope = CoroutineScope(Dispatchers.IO),
) {
    private val file = File(context.filesDir, FILE_NAME)
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    private val _saved = MutableStateFlow(read())
    val saved: StateFlow<List<Bookmark>> = _saved.asStateFlow()

    /** Built-ins first, then the user's own, newest first. */
    val all: List<Bookmark> get() = Bookmark.BUILT_IN + _saved.value

    fun find(id: String): Bookmark? = all.firstOrNull { it.id == id }

    fun add(bookmark: Bookmark) {
        _saved.value = listOf(bookmark) + _saved.value
        persist()
    }

    fun remove(id: String) {
        _saved.value = _saved.value.filterNot { it.id == id }
        persist()
    }

    fun rename(id: String, name: String) {
        _saved.value = _saved.value.map { if (it.id == id) it.copy(name = name) else it }
        persist()
    }

    private fun read(): List<Bookmark> = try {
        if (file.exists()) json.decodeFromString<List<Bookmark>>(file.readText()) else emptyList()
    } catch (e: Exception) {
        // A corrupt file must not stop the app from starting; the worst case is that
        // saved locations are lost, which is recoverable, unlike a crash loop.
        Log.w(TAG, "could not read $FILE_NAME, starting with none", e)
        emptyList()
    }

    private fun persist() {
        val snapshot = _saved.value
        ioScope.launch {
            try {
                file.writeText(json.encodeToString(snapshot))
            } catch (e: Exception) {
                Log.w(TAG, "could not write $FILE_NAME", e)
            }
        }
    }

    private companion object {
        const val FILE_NAME = "bookmarks.json"
        const val TAG = "BookmarkStore"
    }
}
