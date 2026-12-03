package info.piepgras.mandelbrotviewer

/*
 * What a test that works on real files needs from the platform and FileOps does not offer,
 * because the app itself never needs it.
 */

/**
 * A fresh, empty directory for one test, as an absolute path - what JUnit's TemporaryFolder
 * gave on the JVM. The test deletes it again (FileOps.delete, the files first).
 */
expect fun newTestDirectory(): String

/** Sets the modification time of the file at [path] to [millis] since 1970: java.io.File.setLastModified. */
expect fun setLastModified(path: String, millis: Long)
