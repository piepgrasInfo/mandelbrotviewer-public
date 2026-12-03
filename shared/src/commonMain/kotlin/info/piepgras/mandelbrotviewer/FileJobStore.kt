package info.piepgras.mandelbrotviewer

import kotlinx.serialization.json.Json

/**
 * The queue as a JSON file in the app's private storage.
 *
 * A file rather than a database, for the same reasons as [BookmarkStore]: there are a
 * handful of these, they are read all at once and never queried. Coordinates are
 * decimal strings inside [JobSpec] because no JSON number survives 120 digits.
 */
/** [dataDir] is the app's private data directory: filesDir on Android, as before. */
class FileJobStore(dataDir: String) : JobStore {

    private val file = childPath(dataDir, FILE_NAME)
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }

    override fun load(): List<ExportJob> = try {
        if (FileOps.exists(file)) json.decodeFromString<List<ExportJob>>(FileOps.readText(file)) else emptyList()
    } catch (e: Exception) {
        // A corrupt queue must not stop the app from starting. Losing what was waiting
        // is recoverable; a crash loop on a file nobody can see is not.
        logWarning(TAG, "could not read $FILE_NAME, starting with an empty queue", e)
        emptyList()
    }

    override fun save(jobs: List<ExportJob>) {
        try {
            FileOps.writeText(file, json.encodeToString(jobs))
        } catch (e: Exception) {
            logWarning(TAG, "could not write $FILE_NAME", e)
        }
    }

    private companion object {
        const val FILE_NAME = "jobs.json"
        const val TAG = "FileJobStore"
    }
}
