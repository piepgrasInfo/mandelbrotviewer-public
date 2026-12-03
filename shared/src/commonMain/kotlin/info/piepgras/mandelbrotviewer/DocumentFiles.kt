package info.piepgras.mandelbrotviewer

import androidx.compose.ui.graphics.ImageBitmap
import info.piepgras.mandelbrotviewer.resources.Res
import org.jetbrains.compose.resources.ExperimentalResourceApi
import org.jetbrains.compose.resources.decodeToImageBitmap

/*
 * The bundled documents and figures, read from Compose resources: the mathematics articles
 * and their figures from commonMain/composeResources/files/math, the legal documents from
 * each platform's own files/legal (Android ships the Google Play set, the iPhone the App Store
 * set). An asset is named by its path under files/, exactly as the Markdown writes it.
 */

/** The text of a bundled document. Throws if there is none. */
suspend fun readDocument(asset: String): String = Res.readBytes("files/$asset").decodeToString()

/** A bundled figure, decoded. Throws if there is none or it is not an image. */
@OptIn(ExperimentalResourceApi::class)
suspend fun readFigure(asset: String): ImageBitmap = Res.readBytes("files/$asset").decodeToImageBitmap()
