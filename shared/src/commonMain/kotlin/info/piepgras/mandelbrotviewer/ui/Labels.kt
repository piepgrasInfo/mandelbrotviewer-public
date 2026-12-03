package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.resources.*
import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.stringResource
import info.piepgras.mandelbrotviewer.Bookmark
import info.piepgras.mandelbrotviewer.fractal.Palettes

/**
 * Resource lookups for things the fractal package names by id.
 *
 * The engine deliberately knows nothing about Android, so palettes and built-in
 * locations carry string ids and the translation happens here. Written as `when`
 * blocks rather than `getIdentifier` so a missing string is a compile error and R8
 * can still see which resources are used.
 */
@Composable
fun paletteName(id: String): String = when (id) {
    Palettes.EMBER.id -> stringResource(Res.string.palette_ember)
    Palettes.CLASSIC.id -> stringResource(Res.string.palette_classic)
    Palettes.ICE.id -> stringResource(Res.string.palette_ice)
    Palettes.RAINBOW.id -> stringResource(Res.string.palette_rainbow)
    Palettes.MONOCHROME.id -> stringResource(Res.string.palette_mono)
    Palettes.TWILIGHT.id -> stringResource(Res.string.palette_twilight)
    else -> id
}

@Composable
fun juliaPresetName(nameRes: String): String = when (nameRes) {
    "julia_dendrite" -> stringResource(Res.string.julia_dendrite)
    "julia_douady_rabbit" -> stringResource(Res.string.julia_douady_rabbit)
    "julia_siegel_disc" -> stringResource(Res.string.julia_siegel_disc)
    "julia_spiral" -> stringResource(Res.string.julia_spiral)
    "julia_dragon" -> stringResource(Res.string.julia_dragon)
    "julia_galaxy" -> stringResource(Res.string.julia_galaxy)
    "julia_basilica" -> stringResource(Res.string.julia_basilica)
    "julia_circle" -> stringResource(Res.string.julia_circle)
    "julia_san_marco" -> stringResource(Res.string.julia_san_marco)
    else -> nameRes
}

@Composable
fun bookmarkLabel(bookmark: Bookmark): String = when (bookmark.nameRes) {
    "bookmark_home" -> stringResource(Res.string.bookmark_home)
    "bookmark_seahorse" -> stringResource(Res.string.bookmark_seahorse)
    "bookmark_elephant" -> stringResource(Res.string.bookmark_elephant)
    "bookmark_triple_spiral" -> stringResource(Res.string.bookmark_triple_spiral)
    "bookmark_deep" -> stringResource(Res.string.bookmark_deep)
    else -> bookmark.name
}
