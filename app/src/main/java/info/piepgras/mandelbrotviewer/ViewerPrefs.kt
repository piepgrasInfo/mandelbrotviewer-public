package info.piepgras.mandelbrotviewer

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.Viewport
import java.math.BigDecimal

/**
 * Where the user was and how they had it set up, so the app reopens on the view they
 * left rather than back at the top. Small and flat, one concern per accessor, over
 * plain SharedPreferences.
 */
object ViewerPrefs {

    const val DEFAULT_COLOR_CYCLE = 40f
    const val MIN_COLOR_CYCLE = 4f
    const val MAX_COLOR_CYCLE = 2000f

    private const val TAG = "ViewerPrefs"
    private const val PREFS_NAME = "viewer_prefs"
    private const val KEY_CENTER_RE = "center_re"
    private const val KEY_CENTER_IM = "center_im"
    private const val KEY_SPAN = "span"
    private const val KEY_PALETTE = "palette"
    private const val KEY_COLOR_CYCLE = "color_cycle"
    private const val KEY_COLOR_OFFSET = "color_offset"
    private const val KEY_DETAIL = "detail"
    private const val KEY_JULIA_CENTER_RE = "julia_center_re"
    private const val KEY_JULIA_CENTER_IM = "julia_center_im"
    private const val KEY_JULIA_SPAN = "julia_span"
    private const val KEY_JULIA_C_RE = "julia_c_re"
    private const val KEY_JULIA_C_IM = "julia_c_im"
    private const val KEY_IN_JULIA = "in_julia"
    private const val KEY_RATE_DIRECT = "rate_direct"
    private const val KEY_RATE_PERTURBED = "rate_perturbed"
    private const val KEY_RATE_ORBIT = "rate_orbit"
    private const val KEY_QUEUE_HELD = "queue_held"
    private const val KEY_STATUS_PANEL = "status_panel"
    private const val KEY_BENCHMARKED = "benchmarked"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun lastViewport(context: Context): Viewport {
        val p = prefs(context)
        return try {
            parseViewport(
                p.getString(KEY_CENTER_RE, null),
                p.getString(KEY_CENTER_IM, null),
                p.getString(KEY_SPAN, null),
            )
        } catch (e: Exception) {
            // Preferences written by an older version can have the wrong type for a key,
            // and reading one throws. Losing the last position is a shrug; crashing
            // before the first frame is not, so anything unreadable falls back home.
            Log.w(TAG, "could not read the last viewport, starting at home", e)
            Viewport.HOME
        }
    }

    /**
     * Rebuilds a viewport from its stored strings, falling back to the home view for
     * anything missing or malformed.
     *
     * The span is a string like the coordinates, not a float: a float cannot represent
     * 1e-101, and storing it as one would silently flatten every deep bookmark to zero.
     */
    internal fun parseViewport(
        re: String?,
        im: String?,
        span: String?,
        fallback: Viewport = Viewport.HOME,
    ): Viewport {
        if (re == null || im == null || span == null) return fallback
        val spanValue = span.toDoubleOrNull() ?: return fallback
        if (spanValue <= 0.0 || !spanValue.isFinite()) return fallback
        return try {
            Viewport(BigDecimal(re), BigDecimal(im), spanValue)
        } catch (e: NumberFormatException) {
            fallback
        }
    }

    fun setLastViewport(context: Context, viewport: Viewport) = prefs(context).edit {
        putString(KEY_CENTER_RE, viewport.centerRe.toPlainString())
        putString(KEY_CENTER_IM, viewport.centerIm.toPlainString())
        putString(KEY_SPAN, viewport.span.toString())
    }

    /**
     * The Julia set's own last viewport, kept apart from the Mandelbrot one so that
     * stepping into a Julia set and back out again returns to where you were in both.
     */
    fun lastJuliaViewport(context: Context): Viewport {
        val p = prefs(context)
        return try {
            parseViewport(
                p.getString(KEY_JULIA_CENTER_RE, null),
                p.getString(KEY_JULIA_CENTER_IM, null),
                p.getString(KEY_JULIA_SPAN, null),
                fallback = Viewport.JULIA_HOME,
            )
        } catch (e: Exception) {
            Log.w(TAG, "could not read the last Julia viewport, starting at its home view", e)
            Viewport.JULIA_HOME
        }
    }

    fun setLastJuliaViewport(context: Context, viewport: Viewport) = prefs(context).edit {
        putString(KEY_JULIA_CENTER_RE, viewport.centerRe.toPlainString())
        putString(KEY_JULIA_CENTER_IM, viewport.centerIm.toPlainString())
        putString(KEY_JULIA_SPAN, viewport.span.toString())
    }

    /** The Julia parameter last chosen, or null if the user has never picked one. */
    fun juliaParameter(context: Context): FractalKind.Julia? {
        val p = prefs(context)
        return try {
            val re = p.getString(KEY_JULIA_C_RE, null) ?: return null
            val im = p.getString(KEY_JULIA_C_IM, null) ?: return null
            FractalKind.Julia.of(re, im)
        } catch (e: Exception) {
            Log.w(TAG, "could not read the Julia parameter", e)
            null
        }
    }

    fun setJuliaParameter(context: Context, julia: FractalKind.Julia) = prefs(context).edit {
        putString(KEY_JULIA_C_RE, julia.cRe.toPlainString())
        putString(KEY_JULIA_C_IM, julia.cIm.toPlainString())
    }

    /** Which of the two fractals the app was last showing. */
    fun inJulia(context: Context): Boolean = try {
        prefs(context).getBoolean(KEY_IN_JULIA, false)
    } catch (e: ClassCastException) {
        Log.w(TAG, "could not read the fractal mode, starting on the Mandelbrot set", e)
        false
    }

    fun setInJulia(context: Context, value: Boolean) = prefs(context).edit { putBoolean(KEY_IN_JULIA, value) }

    fun paletteId(context: Context): String =
        prefs(context).getString(KEY_PALETTE, null) ?: Palettes.DEFAULT.id

    fun setPaletteId(context: Context, id: String) = prefs(context).edit { putString(KEY_PALETTE, id) }

    fun colorCycle(context: Context): Float = prefs(context).getFloat(KEY_COLOR_CYCLE, DEFAULT_COLOR_CYCLE)

    fun setColorCycle(context: Context, value: Float) = prefs(context).edit { putFloat(KEY_COLOR_CYCLE, value) }

    fun colorOffset(context: Context): Float = prefs(context).getFloat(KEY_COLOR_OFFSET, 0f)

    fun setColorOffset(context: Context, value: Float) = prefs(context).edit { putFloat(KEY_COLOR_OFFSET, value) }

    fun detail(context: Context): Float = prefs(context).getFloat(KEY_DETAIL, 1f)

    fun setDetail(context: Context, value: Float) = prefs(context).edit { putFloat(KEY_DETAIL, value) }

    /**
     * Whether the export queue was told to hold. Persisted because Android kills this
     * process routinely, and a hold that evaporated with it would let the whole queue
     * run the moment the app reopened.
     */
    fun queueHeld(context: Context): Boolean = try {
        prefs(context).getBoolean(KEY_QUEUE_HELD, false)
    } catch (e: ClassCastException) {
        Log.w(TAG, "could not read the queue hold", e)
        false
    }

    fun setQueueHeld(context: Context, held: Boolean) =
        prefs(context).edit { putBoolean(KEY_QUEUE_HELD, held) }

    /**
     * Whether the viewer shows the status panel in its corner. Hidden from the panel
     * itself, re-shown from the About screen's Display section — so it has to
     * survive process death, like everything else here.
     */
    fun statusPanelVisible(context: Context): Boolean = try {
        prefs(context).getBoolean(KEY_STATUS_PANEL, true)
    } catch (e: ClassCastException) {
        Log.w(TAG, "could not read the status panel setting, showing it", e)
        true
    }

    fun setStatusPanelVisible(context: Context, visible: Boolean) =
        prefs(context).edit { putBoolean(KEY_STATUS_PANEL, visible) }

    /**
     * How fast this device rendered last time, so the *first* estimate of the next
     * export is this phone's own rather than a constant from somebody else's.
     *
     * Strings rather than floats: these are of the order of a millionth of a
     * millisecond, and the project has been bitten before by a float asked to hold a
     * number that small.
     */
    fun renderRates(context: Context): RenderRates {
        val p = prefs(context)
        return try {
            val rates = RenderRates(
                directMillisPerUnit = p.getString(KEY_RATE_DIRECT, null)?.toDoubleOrNull()
                    ?: RenderRates.DEFAULT_DIRECT,
                perturbedMillisPerUnit = p.getString(KEY_RATE_PERTURBED, null)?.toDoubleOrNull()
                    ?: RenderRates.DEFAULT_PERTURBED,
                orbitMillisPerUnit = p.getString(KEY_RATE_ORBIT, null)?.toDoubleOrNull()
                    ?: RenderRates.DEFAULT_ORBIT,
            )
            // A stored zero or a negative would silently promise every export in an
            // instant; the defaults are at least the right order of magnitude.
            if (rates.isUsable) rates else RenderRates.DEFAULT
        } catch (e: Exception) {
            Log.w(TAG, "could not read the render rates, using the defaults", e)
            RenderRates.DEFAULT
        }
    }

    fun setRenderRates(context: Context, rates: RenderRates) {
        if (!rates.isUsable) return
        prefs(context).edit {
            putString(KEY_RATE_DIRECT, rates.directMillisPerUnit.toString())
            putString(KEY_RATE_PERTURBED, rates.perturbedMillisPerUnit.toString())
            putString(KEY_RATE_ORBIT, rates.orbitMillisPerUnit.toString())
        }
    }

    /**
     * Whether this device has been benchmarked — the only state under which the app
     * will show a projected time. Rates learned from ordinary renders refine the
     * numbers, but a promise made from a default is a guess wearing a stopwatch,
     * so the estimate is withheld until the user has asked for the measurement.
     */
    fun benchmarked(context: Context): Boolean = try {
        prefs(context).getBoolean(KEY_BENCHMARKED, false)
    } catch (e: ClassCastException) {
        Log.w(TAG, "could not read the benchmark flag, treating it as not run", e)
        false
    }

    fun setBenchmarked(context: Context) = prefs(context).edit { putBoolean(KEY_BENCHMARKED, true) }
}
