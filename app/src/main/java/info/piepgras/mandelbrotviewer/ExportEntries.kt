package info.piepgras.mandelbrotviewer

import java.io.File
import java.util.Locale

/** One file the app has exported: a rendered picture, or a rendered zoom. */
class ExportEntry(val file: File, val isVideo: Boolean) {
    val name: String get() = file.name
    val sizeBytes: Long get() = file.length()
    val modifiedAt: Long get() = file.lastModified()
    val mimeType: String get() = if (isVideo) VideoExporter.MIME_TYPE else ImageExporter.MIME_TYPE
}

/**
 * Reading the exports directory as a list.
 *
 * Separate from [ExportStore], and taking a plain [File] rather than a Context, so
 * that the part with rules in it — which files count as exports, what order they come
 * in, how a size is written for a person — is checked on the JVM against a real
 * directory instead of needing a device.
 */
object ExportEntries {

    /**
     * The suffix an export is written under until it is whole.
     *
     * A video is not a video until the muxer has written its index at the very end,
     * and a process can be killed at any point before that (handoff.md, 2026-09-23).
     * So an export is written as `name.mp4.part`, which [of] does not list, and
     * renamed only once it is complete. Anything still under this suffix while no
     * export is running is a leftover, and [deletePartials] sweeps it.
     */
    const val PARTIAL_SUFFIX = ".part"

    fun partialOf(target: File): File = File(target.path + PARTIAL_SUFFIX)

    /**
     * A path in [directory] that no export is using, based on [name].
     *
     * The suggested name is only accurate to the second, and two exports can now
     * start inside one: the queue keeps a parked render and a running one in flight
     * at the same time, so "the file name has a timestamp in it" stopped being
     * enough to keep them apart. A name is free only if neither the file nor its
     * `.part` exists — the `.part` is the one a render in progress is holding, and
     * it is invisible to every listing.
     */
    fun freeName(directory: File, name: String): File {
        val taken = { f: File -> f.exists() || partialOf(f).exists() }
        val first = File(directory, name)
        if (!taken(first)) return first
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var n = 2
        while (true) {
            val next = File(directory, "$stem-$n$extension")
            if (!taken(next)) return next
            n++
        }
    }

    /** Deletes what unfinished exports left behind; returns how many. Only while no export is running. */
    fun deletePartials(directory: File): Int {
        val files = directory.listFiles() ?: return 0
        return files.count { it.isFile && it.name.endsWith(PARTIAL_SUFFIX) && it.delete() }
    }

    /**
     * The exports in [directory], newest first.
     *
     * Anything whose extension the app does not itself produce is ignored rather than
     * listed as an unopenable row: the directory is the app's own, but a file manager
     * or a restored backup can still leave something in it.
     */
    fun of(directory: File): List<ExportEntry> {
        val files = directory.listFiles() ?: return emptyList()
        return files
            .filter { it.isFile }
            .mapNotNull { file ->
                when (file.extension.lowercase(Locale.US)) {
                    VideoExporter.EXTENSION -> ExportEntry(file, isVideo = true)
                    ImageExporter.EXTENSION -> ExportEntry(file, isVideo = false)
                    else -> null
                }
            }
            // Newest first, and by name after that so the order is stable rather than
            // whatever the filesystem happened to return for two files of the same second.
            .sortedWith(compareByDescending<ExportEntry> { it.modifiedAt }.thenByDescending { it.name })
    }

    fun totalBytes(entries: List<ExportEntry>): Long = entries.sumOf { it.sizeBytes }

    /**
     * A file size as a person reads it: "4.2 MB", not 4404019.
     *
     * Decimal units, because that is what storage is sold in and what the rest of
     * Android shows.
     */
    fun formatSize(bytes: Long): String {
        if (bytes < 1_000) return "$bytes B"
        val units = arrayOf("kB", "MB", "GB")
        var value = bytes.toDouble() / 1_000
        var unit = 0
        while (value >= 1_000 && unit < units.size - 1) {
            value /= 1_000
            unit++
        }
        // One decimal below ten, none above: "9.4 MB", "42 MB".
        val pattern = if (value < 10) "%.1f %s" else "%.0f %s"
        return String.format(Locale.US, pattern, value, units[unit])
    }
}
