package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.formatUS
import org.jetbrains.compose.resources.StringResource
import info.piepgras.mandelbrotviewer.resources.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.LegalBlock
import info.piepgras.mandelbrotviewer.MathAnimations
import info.piepgras.mandelbrotviewer.fractal.MandelbrotEngine
import info.piepgras.mandelbrotviewer.fractal.Palettes
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.min

/**
 * The diagrams the mathematics articles animate rather than ship as pictures.
 *
 * An orbit is a *sequence*, and a still of one is a still of its trace with the
 * sequence left to the reader to imagine — which is exactly the part that is hard to
 * imagine. These step through the arithmetic the renderer actually does, one
 * iteration at a time, and end where the renderer ends: at the colour of a pixel.
 *
 * They compute with [MandelbrotEngine]'s own constants and [Palettes]' own colours,
 * so a diagram cannot drift away from what the app draws without the drift being
 * visible on the screen next to it.
 */
@Composable
fun MathAnimation(block: LegalBlock.Animation) {
    when (block.id) {
        MathAnimations.ORBIT -> AnimatedFigure(block.caption) { step -> OrbitFigure(step) }
        MathAnimations.ESCAPE_TO_COLOUR -> AnimatedFigure(block.caption) { step -> EscapeFigure(step) }
        MathAnimations.PERTURBATION -> AnimatedFigure(block.caption) { step -> PerturbationFigure(step) }
        // An id this build does not know draws nothing, like a missing figure: a
        // caption describing something absent is worse than a gap.
        else -> Unit
    }
}

/** How many steps every figure here runs for, and how long one lasts. */
private const val STEPS = 24
private const val STEP_MILLIS = 700L

/**
 * The frame every animated figure sits in: a play button, a step slider, a caption.
 *
 * The slider matters more than the play button. Watching an iteration run is how the
 * shape of it lands; being able to stop on step 9 and read the numbers is how the
 * arithmetic does, and a reader who wants the second thing should not have to catch
 * it going past.
 */
@Composable
private fun AnimatedFigure(caption: String, content: @Composable (Int) -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    var playing by remember { mutableStateOf(true) }

    LaunchedEffect(playing) {
        while (playing) {
            delay(STEP_MILLIS)
            step = if (step >= STEPS) 0 else step + 1
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        content(step)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { playing = !playing }) {
                Icon(
                    imageVector = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = stringResource(
                        if (playing) Res.string.math_animation_pause else Res.string.math_animation_play
                    ),
                )
            }
            IconButton(onClick = { step = 0; playing = false }) {
                Icon(
                    Icons.Filled.Refresh,
                    contentDescription = stringResource(Res.string.math_animation_restart),
                )
            }
            Slider(
                value = step.toFloat(),
                onValueChange = { playing = false; step = it.toInt() },
                valueRange = 0f..STEPS.toFloat(),
                steps = STEPS - 1,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
        }
        if (caption.isNotBlank()) {
            Text(
                text = caption,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

// ---- 1. what an orbit is --------------------------------------------------------

/** The parameters the orbit figure offers, chosen to show the three outcomes. */
private class OrbitCase(val label: StringResource, val cRe: Double, val cIm: Double)

private val ORBIT_CASES = listOf(
    OrbitCase(Res.string.math_orbit_case_inside, -0.5, 0.5),
    OrbitCase(Res.string.math_orbit_case_cycle, -1.0, 0.0),
    // Escapes at step 14 of 24: long enough to wander first, which is the point -
    // an orbit that leaves immediately shows nothing about what "bounded" means.
    OrbitCase(Res.string.math_orbit_case_escape, 0.25, 0.6),
)

/**
 * z → z² + c, one step at a time, drawn in the plane the numbers live in.
 *
 * The dashed circle is |z| = 2, the point of no return derived in section 3: an
 * orbit that crosses it is leaving for good. Which is the whole rule the picture is
 * made of — inside stays, outside goes, and how fast it goes is the colour.
 */
@Composable
private fun OrbitFigure(step: Int) {
    var case by remember { mutableIntStateOf(0) }
    val chosen = ORBIT_CASES[case]
    val orbit = remember(case) { orbitOf(chosen.cRe, chosen.cIm, STEPS) }
    val shown = min(step, orbit.size - 1)
    val z = orbit[shown]
    val magnitude = hypot(z.first, z.second)
    val escaped = magnitude > 2.0

    val axis = MaterialTheme.colorScheme.onSurfaceVariant
    val trace = MaterialTheme.colorScheme.primary
    val surface = MaterialTheme.colorScheme.surfaceVariant
    val marker = MaterialTheme.colorScheme.error

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
        ORBIT_CASES.forEachIndexed { index, item ->
            AssistChip(
                onClick = { case = index },
                label = { Text(stringResource(item.label), style = MaterialTheme.typography.labelSmall) },
                colors = if (index == case) {
                    AssistChipDefaults.assistChipColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                    )
                } else {
                    AssistChipDefaults.assistChipColors()
                },
            )
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            // Square, because the plane is: a wider box only adds margin, and the
            // orbits worth looking at are small enough to need every pixel.
            .aspectRatio(1f)
            .clip(RoundedCornerShape(8.dp))
            .background(surface),
    ) {
        val half = 2.3                      // the plane shown, in units either way
        val scale = (size.minDimension / 2.0 / half).toFloat()
        val origin = Offset(size.width / 2f, size.height / 2f)
        fun at(re: Double, im: Double) =
            Offset(origin.x + (re * scale).toFloat(), origin.y - (im * scale).toFloat())

        drawLine(axis.copy(alpha = 0.4f), Offset(0f, origin.y), Offset(size.width, origin.y), 1f)
        drawLine(axis.copy(alpha = 0.4f), Offset(origin.x, 0f), Offset(origin.x, size.height), 1f)
        drawCircle(
            color = axis,
            radius = 2f * scale,
            center = origin,
            style = Stroke(
                width = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
            ),
        )

        // c, the parameter: the pixel this orbit belongs to.
        drawCircle(marker, radius = 6f, center = at(chosen.cRe, chosen.cIm))

        // The orbit so far, joined in order so the sequence reads as a path.
        for (i in 1..shown) {
            val (aRe, aIm) = orbit[i - 1]
            val (bRe, bIm) = orbit[i]
            if (!aRe.isFinite() || !bRe.isFinite()) continue
            drawLine(trace.copy(alpha = 0.5f), at(aRe, aIm), at(bRe, bIm), 2f)
        }
        for (i in 0..shown) {
            val (re, im) = orbit[i]
            if (!re.isFinite()) continue
            drawCircle(
                color = if (i == shown) trace else trace.copy(alpha = 0.45f),
                radius = if (i == shown) 7f else 4f,
                center = at(re, im),
            )
        }
    }

    Column(modifier = Modifier.padding(top = 6.dp)) {
        Mono(stringResource(Res.string.math_orbit_c, complex(chosen.cRe, chosen.cIm)))
        Mono(stringResource(Res.string.math_orbit_step, shown.toString().padStart(2), complex(z.first, z.second)))
        Mono(stringResource(Res.string.math_orbit_magnitude, format(magnitude)))
        Steady(
            selected = if (escaped) 1 else 0,
            options = listOf(
                { Note(stringResource(Res.string.math_orbit_bounded), MaterialTheme.colorScheme.primary) },
                { Note(stringResource(Res.string.math_orbit_escaped), MaterialTheme.colorScheme.error) },
            ),
        )
    }
}

/** The orbit of c under z → z² + c, from z₀ = 0, stopped once it is plainly gone. */
private fun orbitOf(cRe: Double, cIm: Double, steps: Int): List<Pair<Double, Double>> {
    val points = mutableListOf(0.0 to 0.0)
    var re = 0.0
    var im = 0.0
    repeat(steps) {
        val nextRe = re * re - im * im + cRe
        val nextIm = 2.0 * re * im + cIm
        re = nextRe
        im = nextIm
        // Past this there is nothing left to see: the next step is off any scale the
        // figure could draw, and the point has been decided for several steps.
        if (!re.isFinite() || hypot(re, im) > 1.0e6) {
            points += re to im
            return points
        }
        points += re to im
    }
    return points
}

// ---- 2. from orbit to pixel colour ----------------------------------------------

/**
 * The same line of the plane the renderer would draw, and where its colours come from.
 *
 * The top strip is the row of pixels as the app paints it. Underneath is the number
 * behind each one: the smooth escape value, which is the iteration count refined to a
 * fraction. The marker walks the line so the two can be read against each other — the
 * colour banding is not decoration on top of the mathematics, it *is* the escape
 * value, divided by the colour density and looked up on the palette.
 */
@Composable
private fun EscapeFigure(step: Int) {
    val palette = remember { Palettes.DEFAULT }
    val samples = remember { escapeLine() }
    val at = ((step.toFloat() / STEPS) * (samples.size - 1)).toInt().coerceIn(0, samples.size - 1)
    val value = samples[at]
    val cycle = 32f
    val surface = MaterialTheme.colorScheme.surfaceVariant
    val axis = MaterialTheme.colorScheme.onSurfaceVariant
    val curve = MaterialTheme.colorScheme.primary
    val marker = MaterialTheme.colorScheme.error

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .clip(RoundedCornerShape(8.dp))
    ) {
        val w = size.width / samples.size
        samples.forEachIndexed { i, v ->
            val argb = if (v.isNaN()) palette.interiorColor else palette.colorAt(v / cycle)
            drawRect(Color(argb), topLeft = Offset(i * w, 0f), size = androidx.compose.ui.geometry.Size(w + 1f, size.height))
        }
        drawLine(marker, Offset(at * w + w / 2, 0f), Offset(at * w + w / 2, size.height), 3f)
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(surface)
    ) {
        // Scaled to the 90th percentile, not the maximum. The escape value runs away
        // without bound as the line meets the boundary of the set, so one pixel's
        // value can be ten times the rest and would flatten the whole curve into the
        // axis. The few that go above the box are drawn at its top edge.
        val finite = samples.filter { !it.isNaN() }.sorted()
        val top = finite.getOrNull((finite.size * 0.9f).toInt())?.takeIf { it > 0f }
            ?: finite.lastOrNull() ?: 1f
        val w = size.width / samples.size
        drawLine(axis.copy(alpha = 0.4f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1f)
        var previous: Offset? = null
        samples.forEachIndexed { i, v ->
            if (v.isNaN()) { previous = null; return@forEachIndexed }
            val height = ((v / top).coerceAtMost(1f)) * (size.height - 6f)
            val point = Offset(i * w + w / 2, size.height - height)
            previous?.let { drawLine(curve, it, point, 2f) }
            previous = point
        }
        drawLine(marker, Offset(at * w + w / 2, 0f), Offset(at * w + w / 2, size.height), 2f)
    }

    Column(modifier = Modifier.padding(top = 6.dp)) {
        Steady(
            selected = if (value.isNaN()) 1 else 0,
            options = listOf(
                {
                    Column {
                        Mono(stringResource(Res.string.math_escape_value, format(value.toDouble())))
                        Mono(
                            stringResource(
                                Res.string.math_escape_position,
                                format((value / cycle).toDouble()),
                                format(((value / cycle) % 1f).toDouble()),
                            )
                        )
                    }
                },
                { Note(stringResource(Res.string.math_escape_interior), MaterialTheme.colorScheme.onSurfaceVariant) },
            ),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Canvas(modifier = Modifier.size(28.dp).clip(RoundedCornerShape(4.dp))) {
                val argb = if (value.isNaN()) palette.interiorColor else palette.colorAt(value / cycle)
                drawRect(Color(argb))
            }
            Text(
                text = stringResource(Res.string.math_escape_colour),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

/**
 * A horizontal line of the plane crossing the boundary of the set.
 *
 * Computed with the renderer's own kernel, at its own escape radius, so the numbers
 * under the strip are the numbers the app would store for those pixels.
 */
private fun escapeLine(): FloatArray {
    val count = 220
    // Chosen to cross the boundary once: fast escapes on the left, the banding as the
    // line approaches the set, and a stretch of interior at the right-hand end, so all
    // three things the renderer does to a pixel are on the same figure.
    val from = -1.2
    val to = -0.6
    val im = 0.3
    return FloatArray(count) { i ->
        val re = from + (to - from) * i / (count - 1)
        MandelbrotEngine.iterateDirect(re, im, 400)
    }
}

// ---- 3. why deep zoom needs a reference orbit ------------------------------------

/**
 * One high-precision orbit, and a pixel carried as a small offset from it.
 *
 * The point the figure has to make is a *contrast in size*: Z is a number needing
 * hundreds of digits to be meaningful at depth, while d stays an ordinary double.
 * So the bars are the magnitudes, and the numbers beneath are what each one holds.
 * When |z| falls below |d| the reference has stopped being the better description of
 * where the point is, and the renderer rebases — which the figure marks, because it
 * is the one step that looks like cheating and is not.
 */
@Composable
private fun PerturbationFigure(step: Int) {
    val trail = remember { perturbationTrail(STEPS) }
    val shown = min(step, trail.size - 1)
    val state = trail[shown]
    val referenceColour = MaterialTheme.colorScheme.primary
    val offsetColour = MaterialTheme.colorScheme.tertiary

    Column(modifier = Modifier.fillMaxWidth()) {
        MagnitudeBar("|Z|", state.referenceMagnitude, referenceColour)
        MagnitudeBar("|d|", state.offsetMagnitude, offsetColour)
    }

    Column(modifier = Modifier.padding(top = 6.dp)) {
        Mono(stringResource(Res.string.math_perturbation_step, shown))
        Mono(stringResource(Res.string.math_perturbation_reference, exponent(state.referenceMagnitude)))
        Mono(stringResource(Res.string.math_perturbation_offset, exponent(state.offsetMagnitude)))
        Steady(
            selected = if (state.rebased) 1 else 0,
            options = listOf(
                { Note(stringResource(Res.string.math_perturbation_note), MaterialTheme.colorScheme.onSurfaceVariant) },
                { Note(stringResource(Res.string.math_perturbation_rebased), MaterialTheme.colorScheme.error) },
            ),
        )
    }
}

/**
 * One magnitude as a labelled bar, on a scale of decades.
 *
 * Logarithmic because the two numbers differ by fifteen orders of magnitude, and on
 * a linear scale the offset would be an invisible line against the edge of the box —
 * which is true, and useless.
 */
@Composable
private fun MagnitudeBar(label: String, magnitude: Double, colour: Color) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(28.dp),
        )
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(18.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(track),
        ) {
            val floor = -20.0                 // log10 of the smallest magnitude drawn
            val width = if (magnitude <= 0.0) {
                0f
            } else {
                val decades = (log10(magnitude) - floor) / (2.0 - floor)
                (decades.coerceIn(0.0, 1.0) * size.width).toFloat()
            }
            drawRect(colour, size = androidx.compose.ui.geometry.Size(width, size.height))
        }
    }
}

private class PerturbationState(
    val referenceMagnitude: Double,
    val offsetMagnitude: Double,
    val rebased: Boolean,
)

/**
 * The magnitudes the perturbed kernel works with, step by step.
 *
 * Not a simulation of a hundred-digit render — that would take a hundred-digit
 * reference — but the same recurrence `d → 2Zd + d² + dc` run at ordinary precision
 * from a deliberately tiny offset, which reproduces the thing worth seeing: the
 * offset climbing decade by decade until it catches the reference up, and the rebase
 * that follows.
 */
private fun perturbationTrail(steps: Int): List<PerturbationState> {
    // The centre of the Douady rabbit - a period-3 parameter, so the reference orbit
    // comes back within 1e-15 of zero every third step. That is not a contrivance:
    // it is exactly the situation rebasing exists for, and picking a parameter where
    // it never happens would be a figure promising something it does not show.
    val cRe = -0.122_561_166_876_654
    val cIm = 0.744_861_766_619_744
    var zRe = 0.0
    var zIm = 0.0
    var dRe = 1.0e-15
    var dIm = 0.0
    val dcRe = 1.0e-15
    val dcIm = 0.0
    val out = mutableListOf(PerturbationState(0.0, hypot(dRe, dIm), false))
    repeat(steps) {
        val nextDRe = 2.0 * (zRe * dRe - zIm * dIm) + (dRe * dRe - dIm * dIm) + dcRe
        val nextDIm = 2.0 * (zRe * dIm + zIm * dRe) + 2.0 * dRe * dIm + dcIm
        val nextZRe = zRe * zRe - zIm * zIm + cRe
        val nextZIm = 2.0 * zRe * zIm + cIm
        zRe = nextZRe
        zIm = nextZIm
        dRe = nextDRe
        dIm = nextDIm
        val reference = hypot(zRe, zIm)
        val offset = hypot(dRe, dIm)
        // The rebase condition from the kernel: once the true value is smaller than
        // the correction, zero is the better reference and the offset becomes the
        // value. Exact, not an approximation - which is why one orbit suffices.
        val rebased = hypot(zRe + dRe, zIm + dIm) < offset
        out += PerturbationState(reference, offset, rebased)
        if (!reference.isFinite() || !offset.isFinite()) return out
    }
    return out
}

// ---- shared bits ----------------------------------------------------------------

/**
 * Shows one of several pieces of content, in a box as tall as the tallest of them.
 *
 * A figure whose readout is one line on some frames and three on others makes the
 * text below it jump on every frame — which is exactly when the reader is trying to
 * read it, and it pushes the article's prose around underneath. So every
 * alternative is laid out and the ones not chosen are drawn at zero alpha: the
 * height is then the maximum at whatever width and font scale the device actually
 * has, rather than a dp constant guessed here and wrong on a large-font phone.
 *
 * The hidden ones are cleared from the semantics tree, or a screen reader would read
 * all of them.
 */
@Composable
private fun Steady(selected: Int, options: List<@Composable () -> Unit>) {
    Box {
        options.forEachIndexed { index, content ->
            Box(
                modifier = if (index == selected) {
                    Modifier
                } else {
                    Modifier.alpha(0f).clearAndSetSemantics {}
                },
            ) {
                content()
            }
        }
    }
}

/** A line of commentary under a figure, in the figure's own voice. */
@Composable
private fun Note(text: String, colour: Color) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = colour,
        modifier = Modifier.padding(top = 2.dp),
    )
}

@Composable
private fun Mono(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        fontFamily = FontFamily.Monospace,
    )
}

/**
 * Four decimals, or scientific notation once four decimals would say nothing —
 * padded to a constant width either way.
 *
 * The padding is not cosmetic. These lines are monospaced, so a value that grows a
 * character wraps the line, the block gets a line taller, and everything below it
 * moves. Every number here is [NUMBER_WIDTH] characters wide whatever it holds.
 */
private fun format(value: Double): String = when {
    !value.isFinite() -> "∞"
    value != 0.0 && abs(value) < 1.0e-4 -> formatUS("%.2e", value)
    abs(value) >= 1.0e6 -> formatUS("%.2e", value)
    else -> formatUS("%.4f", value)
}.padStart(NUMBER_WIDTH)

/** Wide enough for "-1234.5678" and for "-1.23e-04". */
private const val NUMBER_WIDTH = 10

/** `a + bi` or `a − bi`, never `a + -bi`, and always the same width. */
private fun complex(re: Double, im: Double): String {
    val sign = if (im < 0 || (im == 0.0 && 1.0 / im < 0)) "−" else "+"
    return "${format(re)} $sign ${format(abs(im))}i"
}

/**
 * A magnitude written the way it is worth reading here.
 *
 * Ordinary sizes as themselves; anything very small or very large as a power of ten,
 * because the whole point of the figure is that one of these two numbers spends most
 * of its life around 10^-15 while the other sits near 1.
 */
private fun exponent(magnitude: Double): String = when {
    magnitude <= 0.0 -> "0"
    !magnitude.isFinite() -> "∞"
    magnitude in 1.0e-3..1.0e3 -> formatUS("%.4g", magnitude)
    else -> formatUS("10^%.1f", log10(magnitude))
}.padStart(NUMBER_WIDTH)
