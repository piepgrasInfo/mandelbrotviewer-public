package info.piepgras.mandelbrotviewer

/**
 * The few file operations the shared code makes, on absolute paths: java.io.File on Android
 * (exactly what the code called before the port), NSFileManager on iOS. Where the app's
 * directories are is the platform's business (AppPlatform); what is in them is decided here.
 */
expect object FileOps {
    fun exists(path: String): Boolean
    fun isFile(path: String): Boolean

    /** The names in [directory], or null if it is not a readable directory. */
    fun list(directory: String): List<String>?
    fun size(path: String): Long

    /** Milliseconds since 1970, or 0 if unknown. */
    fun lastModified(path: String): Long
    fun delete(path: String): Boolean
    fun readText(path: String): String
    fun writeText(path: String, text: String)
    fun rename(from: String, to: String): Boolean
    fun mkdirs(path: String): Boolean
}

fun childPath(directory: String, name: String): String =
    if (directory.endsWith("/")) directory + name else "$directory/$name"

fun fileName(path: String): String = path.substringAfterLast('/')

fun fileExtension(path: String): String = fileName(path).substringAfterLast('.', "")
