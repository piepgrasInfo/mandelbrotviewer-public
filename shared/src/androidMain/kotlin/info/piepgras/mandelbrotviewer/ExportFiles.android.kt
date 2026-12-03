package info.piepgras.mandelbrotviewer

import java.io.File

// The export listing works on paths (it is shared with the iPhone app); Android's own code
// thinks in Files, as it always did.

val ExportEntry.file: File get() = File(path)

fun ExportEntries.of(directory: File): List<ExportEntry> = of(directory.path)

fun ExportEntries.freeName(directory: File, name: String): File = File(freeName(directory.path, name))

fun ExportEntries.partialOf(target: File): File = File(partialOf(target.path))

fun ExportEntries.deletePartials(directory: File): Int = deletePartials(directory.path)
