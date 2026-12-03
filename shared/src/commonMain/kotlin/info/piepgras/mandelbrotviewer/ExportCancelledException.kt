package info.piepgras.mandelbrotviewer

/** Thrown out of an exporter that stopped because its job was cancelled. */
class ExportCancelledException : Exception("export was cancelled")
