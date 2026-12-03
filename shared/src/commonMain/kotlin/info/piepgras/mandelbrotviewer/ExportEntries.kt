package info.piepgras.mandelbrotviewer

/** The two kinds of file the app exports, and how each is named and announced. */
object ExportFormats {
    const val VIDEO_EXTENSION = "mp4"
    const val VIDEO_MIME_TYPE = "video/mp4"
    const val IMAGE_EXTENSION = "png"
    const val IMAGE_MIME_TYPE = "image/png"
}

/** One file the app has exported: a rendered picture, or a rendered zoom. [path] is absolute. */
class ExportEntry(val path: String, val isVideo: Boolean) {
    val name: String get() = fileName(path)
    val sizeBytes: Long get() = FileOps.size(path)
    val modifiedAt: Long get() = FileOps.lastModified(path)
    val mimeType: String get() = if (isVideo) ExportFormats.VIDEO_MIME_TYPE else ExportFormats.IMAGE_MIME_TYPE
}

/**
 * Reading the exports directory as a list.
 *
 * Separate from the platform's export store, and taking a plain directory path, so
 * that the part with rules in it — which files count as exports, what order they come
 * in, how a size is written for a person — is shared by both apps and checked on the
 * JVM against a real directory instead of needing a device.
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

    fun partialOf(target: String): String = target + PARTIAL_SUFFIX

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
    fun freeName(directory: String, name: String): String {
        val taken = { f: String -> FileOps.exists(f) || FileOps.exists(partialOf(f)) }
        val first = childPath(directory, name)
        if (!taken(first)) return first
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var n = 2
        while (true) {
            val next = childPath(directory, "$stem-$n$extension")
            if (!taken(next)) return next
            n++
        }
    }

    /** Deletes what unfinished exports left behind; returns how many. Only while no export is running. */
    fun deletePartials(directory: String): Int {
        val names = FileOps.list(directory) ?: return 0
        return names.map { childPath(directory, it) }
            .count { FileOps.isFile(it) && it.endsWith(PARTIAL_SUFFIX) && FileOps.delete(it) }
    }

    /**
     * The exports in [directory], newest first.
     *
     * Anything whose extension the app does not itself produce is ignored rather than
     * listed as an unopenable row: the directory is the app's own, but a file manager
     * or a restored backup can still leave something in it.
     */
    fun of(directory: String): List<ExportEntry> {
        val names = FileOps.list(directory) ?: return emptyList()
        return names
            .map { childPath(directory, it) }
            .filter { FileOps.isFile(it) }
            .mapNotNull { path ->
                when (fileExtension(path).lowercase()) {
                    ExportFormats.VIDEO_EXTENSION -> ExportEntry(path, isVideo = true)
                    ExportFormats.IMAGE_EXTENSION -> ExportEntry(path, isVideo = false)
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
        return formatUS(pattern, value, units[unit])
    }
}
