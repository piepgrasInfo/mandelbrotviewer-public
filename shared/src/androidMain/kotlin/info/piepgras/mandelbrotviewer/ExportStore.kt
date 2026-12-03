package info.piepgras.mandelbrotviewer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Where exported files live and how they leave the app.
 *
 * One place for both pictures and videos, because the interesting part is the same
 * for either: the file is written to the app's own external files directory, handed
 * out as a content:// URI through the FileProvider, and never touches storage the app
 * would need a permission for.
 *
 * That directory is private and has no name a person could type, so on its own it is
 * a place exports disappear into. [ExportEntries] reads it back, the Exports screen
 * shows it, and everything in it can be copied out to anywhere the system file picker
 * can reach.
 */
class ExportStore(private val context: Context) {

    /**
     * A new, empty file for an export to be written into.
     *
     * Goes through [ExportEntries.freeName] rather than trusting the timestamp in the
     * name: two renders can be in flight at once now, and two started in the same
     * second would otherwise be handed the same path.
     */
    fun newFile(extension: String): File =
        ExportEntries.freeName(directory(), suggestedFileName(extension))

    /**
     * Everything exported so far, newest first.
     *
     * Nothing is deleted automatically. An earlier version kept only the four most
     * recent and swept the rest away, which quietly destroyed work the user had spent
     * minutes of rendering on and had no way of knowing was at risk. Exports are now
     * kept until the user removes them, and the screen shows what they add up to so
     * the decision is theirs.
     */
    fun list(): List<ExportEntry> = ExportEntries.of(directory())

    /** Where the exports are, for a screen that has to be able to say. */
    fun directoryPath(): String = directory().absolutePath

    fun delete(entry: ExportEntry): Boolean = entry.file.delete()

    fun deleteAll(): Int = list().count { it.file.delete() }

    /** Sweeps the half-written files of exports that never finished; see [ExportEntries.PARTIAL_SUFFIX]. */
    fun deleteStalePartials(): Int = ExportEntries.deletePartials(directory())

    /**
     * The app's own external files directory, or its internal one when there is no
     * external storage to speak of.
     *
     * `getExternalFilesDir` returns null whenever external storage is not mounted —
     * on a device with none, and on an emulator that has not finished mounting it —
     * and `File(null, "exports")` is the absolute path `/exports`, which no app can
     * write to. The result is an export that fails with a file-not-found error for a
     * reason that has nothing to do with the file. Both locations are private to the
     * app and both are declared in file_paths.xml, so sharing works from either.
     */
    private fun directory(): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, DIRECTORY).apply { mkdirs() }
    }

    /**
     * Writes a small text file into the exports directory and returns it.
     *
     * For handing a job description to another app. It goes where the exports go
     * because that is the one directory the FileProvider is declared over; it is not
     * an export, and [ExportEntries] does not list it.
     */
    fun writeText(name: String, text: String): File =
        File(directory(), name).apply { writeText(text) }

    fun suggestedFileName(extension: String): String =
        "mandelbrot-${SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())}.$extension"

    /** A content:// URI other apps may read, without this app holding storage permissions. */
    fun shareUri(file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun shareIntent(file: File, mimeType: String): Intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, shareUri(file))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Opens the file in whatever app plays or shows it, without leaving a copy anywhere. */
    fun viewIntent(file: File, mimeType: String): Intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(shareUri(file), mimeType)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** Copies an exported file to wherever the user pointed the system file picker. */
    suspend fun copyTo(source: File, destination: Uri) = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(destination)?.use { out ->
            source.inputStream().use { it.copyTo(out) }
        } ?: error("could not open $destination for writing")
    }

    /**
     * Copies several exports into a folder the user picked, keeping their names.
     *
     * The single-file picker asks for a name and a place per file, which is the right
     * trade for one file and a poor one for twenty. This takes a tree URI instead —
     * any folder on the device or in any storage provider the picker offers — and
     * writes the lot into it.
     *
     * Returns how many were written; a provider that refuses one file should not cost
     * the user the other nineteen, so a failure is counted and skipped rather than
     * thrown.
     */
    suspend fun saveInto(tree: Uri, entries: List<ExportEntry>): Int = withContext(Dispatchers.IO) {
        val parent = DocumentsContract.buildDocumentUriUsingTree(
            tree,
            DocumentsContract.getTreeDocumentId(tree),
        )
        var saved = 0
        for (entry in entries) {
            val written = runCatching {
                val target = DocumentsContract.createDocument(
                    context.contentResolver, parent, entry.mimeType, entry.name,
                ) ?: return@runCatching false
                context.contentResolver.openOutputStream(target)?.use { out ->
                    entry.file.inputStream().use { it.copyTo(out) }
                } ?: return@runCatching false
                true
            }.onFailure { Log.w(TAG, "could not write ${entry.name} into $tree", it) }
            if (written.getOrDefault(false)) saved++
        }
        saved
    }

    private companion object {
        const val DIRECTORY = "exports"
        const val TAG = "ExportStore"
    }
}
