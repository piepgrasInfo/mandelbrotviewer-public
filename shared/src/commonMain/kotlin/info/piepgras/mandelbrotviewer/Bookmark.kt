package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.DeepLocations
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlinx.serialization.Serializable
import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal

/**
 * A place in the set, and how it looked.
 *
 * The coordinates are stored as decimal *strings*: a deep bookmark carries a hundred
 * or more significant digits, and there is no numeric JSON type that would survive
 * the round trip.
 */
@Serializable
data class Bookmark(
    val id: String,
    val name: String,
    val centerRe: String,
    val centerIm: String,
    val span: Double,
    val paletteId: String = Palettes.DEFAULT.id,
    val colorCycle: Float = ViewerPrefs.DEFAULT_COLOR_CYCLE,
    val colorOffset: Float = 0f,
    val detail: Float = 1f,
    val createdAt: Long = 0L,
    /** Shipped with the app: shown first, and cannot be deleted. */
    val builtIn: Boolean = false,
    /** Resource name of the built-in label, resolved at display time so it translates. */
    val nameRes: String? = null,
    /**
     * The Julia parameter, when this is a place in a Julia set rather than in the
     * Mandelbrot set. Strings for the same reason the coordinates are: c can be picked
     * off a point a hundred digits deep. Absent on everything saved before Julia sets
     * existed, which is exactly what should read as "the Mandelbrot set".
     */
    val juliaRe: String? = null,
    val juliaIm: String? = null,
) {
    val viewport: Viewport
        get() = Viewport(BigDecimal(centerRe), BigDecimal(centerIm), span)

    val kind: FractalKind
        get() = if (juliaRe != null && juliaIm != null) {
            FractalKind.Julia(BigDecimal(juliaRe), BigDecimal(juliaIm))
        } else {
            FractalKind.Mandelbrot
        }

    companion object {
        fun of(
            id: String,
            name: String,
            kind: FractalKind,
            viewport: Viewport,
            paletteId: String,
            colorCycle: Float,
            colorOffset: Float,
            detail: Float,
            createdAt: Long,
        ) = Bookmark(
            id = id,
            name = name,
            centerRe = viewport.centerRe.toPlainString(),
            centerIm = viewport.centerIm.toPlainString(),
            span = viewport.span,
            paletteId = paletteId,
            colorCycle = colorCycle,
            colorOffset = colorOffset,
            detail = detail,
            createdAt = createdAt,
            juliaRe = (kind as? FractalKind.Julia)?.cRe?.toPlainString(),
            juliaIm = (kind as? FractalKind.Julia)?.cIm?.toPlainString(),
        )

        private fun builtIn(id: String, nameRes: String, viewport: Viewport, paletteId: String, cycle: Float) =
            Bookmark(
                id = id,
                name = id,
                nameRes = nameRes,
                centerRe = viewport.centerRe.toPlainString(),
                centerIm = viewport.centerIm.toPlainString(),
                span = viewport.span,
                paletteId = paletteId,
                colorCycle = cycle,
                builtIn = true,
            )

        /**
         * The landmarks worth finding first, so the app is interesting before anyone has
         * saved anything — including one deep enough to show what the app is actually
         * for, which is not somewhere a person would arrive at by pinching.
         */
        val BUILT_IN = listOf(
            builtIn("home", "bookmark_home", DeepLocations.HOME, Palettes.EMBER.id, 32f),
            builtIn("seahorse", "bookmark_seahorse", DeepLocations.SEAHORSE_VALLEY, Palettes.EMBER.id, 40f),
            builtIn("elephant", "bookmark_elephant", DeepLocations.ELEPHANT_VALLEY, Palettes.CLASSIC.id, 40f),
            builtIn("spiral3", "bookmark_triple_spiral", DeepLocations.TRIPLE_SPIRAL, Palettes.ICE.id, 40f),
            builtIn("deep", "bookmark_deep", DeepLocations.SPIRAL, Palettes.EMBER.id, 700f),
        )
    }
}
