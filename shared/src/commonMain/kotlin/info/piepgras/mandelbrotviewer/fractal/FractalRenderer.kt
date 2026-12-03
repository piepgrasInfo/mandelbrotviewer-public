package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.availableProcessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.TimeSource
import info.piepgras.mandelbrotviewer.fractal.math.MathContext
import info.piepgras.mandelbrotviewer.fractal.math.RoundingMode
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/** What to draw: which fractal, over which region, at a size, to a detail limit. */
data class RenderRequest(
    val viewport: Viewport,
    val width: Int,
    val height: Int,
    val maxIter: Int,
    val kind: FractalKind = FractalKind.Mandelbrot,
    /**
     * The point the reference orbit is computed about, when it should not be the
     * centre of [viewport].
     *
     * Perturbation does not require the reference to be in the middle of the frame —
     * only that every pixel is a representable double offset from it — so an
     * animation renders every one of its frames against the orbit of its destination
     * and computes that orbit once, instead of once per frame. Null means the
     * viewport's own centre, which is what interactive rendering wants.
     */
    val reference: Viewport? = null,
)

/**
 * One refinement pass. [values] is the caller's own buffer, filled in place: every
 * pixel holds a colour-independent smooth escape value, or NaN inside the set.
 */
class RenderPass(
    val values: FloatArray,
    /** Pixel block size this pass resolved, 1 for the final one. */
    val step: Int,
    val complete: Boolean,
)

class RenderOutcome(
    val values: FloatArray,
    val usedPerturbation: Boolean,
    val referenceIterations: Int,
    val elapsedMillis: Long,
)

/**
 * Turns a [RenderRequest] into escape values, progressively and in parallel.
 *
 * Two things make this feel responsive rather than merely fast. It renders coarse
 * first — an eighth-scale pass costs a sixty-fourth of the frame and lands in a
 * fraction of a second — and refines in place, so the picture sharpens instead of
 * appearing all at once after a wait. And every loop is cancellable, so a new
 * gesture abandons the old frame immediately instead of finishing work nobody will
 * look at.
 */
class FractalRenderer(
    private val parallelism: Int = availableProcessors().coerceAtLeast(1),
    /** Block size of the first pass. Tests set it to 1 to render in a single pass. */
    private val initialStep: Int = INITIAL_STEP,
) {

    /**
     * Fills [target] with escape values, calling [onPass] after each refinement.
     * Returns null if the coroutine was cancelled, in which case [target] holds a
     * half-finished frame and the caller should keep whatever it had before.
     */
    suspend fun render(
        request: RenderRequest,
        target: FloatArray,
        orbitCache: OrbitCache,
        onOrbitProgress: (Float) -> Unit = {},
        onPass: (RenderPass) -> Unit = {},
    ): RenderOutcome? = withContext(Dispatchers.Default) {
        val width = request.width
        val height = request.height
        require(target.size >= width * height) { "target buffer is too small for ${width}x$height" }
        val startedAt = TimeSource.Monotonic.markNow()
        val scope: CoroutineScope = this

        val pixelSpan = request.viewport.pixelSpan(width, height)
        val perturbed = pixelSpan < MandelbrotEngine.DIRECT_PIXEL_SPAN_LIMIT
        val reference = request.reference ?: request.viewport
        val orbits = if (perturbed) {
            orbitCache.obtain(request.kind, reference, request.maxIter) { fraction ->
                onOrbitProgress(fraction)
                scope.isActive
            } ?: return@withContext null
        } else {
            null
        }

        val geometry = Geometry(request, orbits, pixelSpan, reference)
        var step = initialStep
        var previousStep = 0
        while (true) {
            renderPass(geometry, target, step, previousStep)
            if (!scope.isActive) return@withContext null
            onPass(RenderPass(target, step, complete = step == 1))
            if (step == 1) break
            previousStep = step
            step /= 2
        }

        RenderOutcome(
            values = target,
            usedPerturbation = perturbed,
            referenceIterations = orbits?.iterations ?: 0,
            elapsedMillis = startedAt.elapsedNow().inWholeMilliseconds,
        )
    }

    private suspend fun renderPass(
        geometry: Geometry,
        target: FloatArray,
        step: Int,
        previousStep: Int,
    ) = coroutineScope {
        val height = geometry.height
        val rowCount = (height + step - 1) / step
        val workers = min(parallelism, rowCount).coerceAtLeast(1)
        (0 until workers).map { worker ->
            launch {
                // Interleaved rather than contiguous: a band of rows through the middle
                // of the set costs many times what a band of empty space does, and
                // interleaving spreads that cost evenly over the cores.
                var row = worker
                while (row < rowCount) {
                    coroutineContext.ensureActive()
                    renderRow(geometry, target, row * step, step, previousStep)
                    row += workers
                }
            }
        }.joinAll()
    }

    private fun renderRow(
        geometry: Geometry,
        target: FloatArray,
        y: Int,
        step: Int,
        previousStep: Int,
    ) {
        val width = geometry.width
        val height = geometry.height
        val pixelSpan = geometry.pixelSpan
        val deltaIm = -(y - height / 2.0 + 0.5) * pixelSpan
        val referenceIm = deltaIm + geometry.referenceOffsetIm
        val rowAlreadyCoarse = previousStep > 0 && y % previousStep == 0
        val blockHeight = min(step, height - y)

        var x = 0
        while (x < width) {
            // Pixels on the previous pass's coarser grid were computed then, and the
            // block it painted already covers this smaller block.
            if (rowAlreadyCoarse && x % previousStep == 0) {
                x += step
                continue
            }
            val deltaRe = (x - width / 2.0 + 0.5) * pixelSpan
            val value = geometry.valueAt(deltaRe, deltaIm, deltaRe + geometry.referenceOffsetRe, referenceIm)
            val blockWidth = min(step, width - x)
            var row = 0
            while (row < blockHeight) {
                val base = (y + row) * width + x
                target.fill(value, base, base + blockWidth)
                row++
            }
            x += step
        }
    }

    /**
     * Everything about a frame that does not change from pixel to pixel, worked out
     * once: which kernel to call, the doubles the shallow kernel needs, and how far
     * the frame centre sits from the reference orbit's point.
     */
    private class Geometry(
        request: RenderRequest,
        private val orbits: OrbitSet?,
        val pixelSpan: Double,
        reference: Viewport,
    ) {
        val width = request.width
        val height = request.height
        val maxIter = request.maxIter

        private val julia = request.kind as? FractalKind.Julia
        private val juliaCRe = julia?.cRe?.toDouble() ?: 0.0
        private val juliaCIm = julia?.cIm?.toDouble() ?: 0.0
        private val centerRe = request.viewport.centerRe.toDouble()
        private val centerIm = request.viewport.centerIm.toDouble()

        /**
         * Where the centre of the frame sits relative to the reference point, in
         * complex units. Zero in the ordinary case where they are the same point; at
         * most the span of the frame when an animation shares one reference.
         */
        val referenceOffsetRe: Double
        val referenceOffsetIm: Double

        init {
            if (orbits == null || reference === request.viewport) {
                referenceOffsetRe = 0.0
                referenceOffsetIm = 0.0
            } else {
                val mc = MathContext(
                    max(request.viewport.decimalDigits, reference.decimalDigits),
                    RoundingMode.HALF_EVEN,
                )
                referenceOffsetRe = request.viewport.centerRe.subtract(reference.centerRe, mc).toDouble()
                referenceOffsetIm = request.viewport.centerIm.subtract(reference.centerIm, mc).toDouble()
            }
        }

        /**
         * [deltaRe]/[deltaIm] are offsets from the frame centre, for the shallow
         * kernel that works in absolute coordinates; [refRe]/[refIm] the same offsets
         * measured from the reference orbit, for the perturbed one.
         */
        fun valueAt(deltaRe: Double, deltaIm: Double, refRe: Double, refIm: Double): Float {
            if (orbits != null) {
                // A Julia pixel is an offset in the starting point with c fixed; a
                // Mandelbrot pixel is an offset in c with the starting point fixed.
                return if (julia != null) {
                    MandelbrotEngine.iteratePerturbed(
                        orbits.primary, orbits.rebase, refRe, refIm, 0.0, 0.0, maxIter,
                    )
                } else {
                    MandelbrotEngine.iteratePerturbed(
                        orbits.primary, orbits.rebase, 0.0, 0.0, refRe, refIm, maxIter,
                    )
                }
            }
            return if (julia != null) {
                MandelbrotEngine.iterateJuliaDirect(
                    centerRe + deltaRe, centerIm + deltaIm, juliaCRe, juliaCIm, maxIter,
                )
            } else {
                MandelbrotEngine.iterateDirect(centerRe + deltaRe, centerIm + deltaIm, maxIter)
            }
        }
    }

    companion object {
        /**
         * The first pass resolves eighth-scale blocks: a sixty-fourth of the pixels,
         * on screen almost immediately, and coarse enough to be obviously provisional
         * rather than looking like a finished but wrong image.
         */
        const val INITIAL_STEP = 8
    }
}
