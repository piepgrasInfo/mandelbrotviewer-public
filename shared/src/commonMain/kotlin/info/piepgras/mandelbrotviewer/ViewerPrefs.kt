package info.piepgras.mandelbrotviewer

import info.piepgras.mandelbrotviewer.fractal.FractalKind
import info.piepgras.mandelbrotviewer.fractal.Palettes
import info.piepgras.mandelbrotviewer.fractal.Viewport
import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal

/**
 * Where the user was and how they had it set up, so the app reopens on the view they
 * left rather than back at the top. Small and flat, one concern per accessor, over
 * [Preferences]: SharedPreferences on Android, NSUserDefaults on iOS.
 */
object ViewerPrefs {

    const val DEFAULT_COLOR_CYCLE = 40f
    const val MIN_COLOR_CYCLE = 4f
    const val MAX_COLOR_CYCLE = 2000f

    private const val TAG = "ViewerPrefs"
    /** The SharedPreferences file on Android - unchanged since 1.0, so settings survive updates. */
    const val PREFS_NAME = "viewer_prefs"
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

    fun lastViewport(prefs: Preferences): Viewport {
        val p = prefs
        return try {
            parseViewport(
                p.getString(KEY_CENTER_RE),
                p.getString(KEY_CENTER_IM),
                p.getString(KEY_SPAN),
            )
        } catch (e: Exception) {
            // Preferences written by an older version can have the wrong type for a key,
            // and reading one throws. Losing the last position is a shrug; crashing
            // before the first frame is not, so anything unreadable falls back home.
            logWarning(TAG, "could not read the last viewport, starting at home", e)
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

    fun setLastViewport(prefs: Preferences, viewport: Viewport) = prefs.edit {
        putString(KEY_CENTER_RE, viewport.centerRe.toPlainString())
        putString(KEY_CENTER_IM, viewport.centerIm.toPlainString())
        putString(KEY_SPAN, viewport.span.toString())
    }

    /**
     * The Julia set's own last viewport, kept apart from the Mandelbrot one so that
     * stepping into a Julia set and back out again returns to where you were in both.
     */
    fun lastJuliaViewport(prefs: Preferences): Viewport {
        val p = prefs
        return try {
            parseViewport(
                p.getString(KEY_JULIA_CENTER_RE),
                p.getString(KEY_JULIA_CENTER_IM),
                p.getString(KEY_JULIA_SPAN),
                fallback = Viewport.JULIA_HOME,
            )
        } catch (e: Exception) {
            logWarning(TAG, "could not read the last Julia viewport, starting at its home view", e)
            Viewport.JULIA_HOME
        }
    }

    fun setLastJuliaViewport(prefs: Preferences, viewport: Viewport) = prefs.edit {
        putString(KEY_JULIA_CENTER_RE, viewport.centerRe.toPlainString())
        putString(KEY_JULIA_CENTER_IM, viewport.centerIm.toPlainString())
        putString(KEY_JULIA_SPAN, viewport.span.toString())
    }

    /** The Julia parameter last chosen, or null if the user has never picked one. */
    fun juliaParameter(prefs: Preferences): FractalKind.Julia? {
        val p = prefs
        return try {
            val re = p.getString(KEY_JULIA_C_RE) ?: return null
            val im = p.getString(KEY_JULIA_C_IM) ?: return null
            FractalKind.Julia.of(re, im)
        } catch (e: Exception) {
            logWarning(TAG, "could not read the Julia parameter", e)
            null
        }
    }

    fun setJuliaParameter(prefs: Preferences, julia: FractalKind.Julia) = prefs.edit {
        putString(KEY_JULIA_C_RE, julia.cRe.toPlainString())
        putString(KEY_JULIA_C_IM, julia.cIm.toPlainString())
    }

    /** Which of the two fractals the app was last showing. */
    fun inJulia(prefs: Preferences): Boolean = try {
        prefs.getBoolean(KEY_IN_JULIA, false)
    } catch (e: ClassCastException) {
        logWarning(TAG, "could not read the fractal mode, starting on the Mandelbrot set", e)
        false
    }

    fun setInJulia(prefs: Preferences, value: Boolean) = prefs.edit { putBoolean(KEY_IN_JULIA, value) }

    fun paletteId(prefs: Preferences): String =
        prefs.getString(KEY_PALETTE) ?: Palettes.DEFAULT.id

    fun setPaletteId(prefs: Preferences, id: String) = prefs.edit { putString(KEY_PALETTE, id) }

    fun colorCycle(prefs: Preferences): Float = prefs.getFloat(KEY_COLOR_CYCLE, DEFAULT_COLOR_CYCLE)

    fun setColorCycle(prefs: Preferences, value: Float) = prefs.edit { putFloat(KEY_COLOR_CYCLE, value) }

    fun colorOffset(prefs: Preferences): Float = prefs.getFloat(KEY_COLOR_OFFSET, 0f)

    fun setColorOffset(prefs: Preferences, value: Float) = prefs.edit { putFloat(KEY_COLOR_OFFSET, value) }

    fun detail(prefs: Preferences): Float = prefs.getFloat(KEY_DETAIL, 1f)

    fun setDetail(prefs: Preferences, value: Float) = prefs.edit { putFloat(KEY_DETAIL, value) }

    /**
     * Whether the export queue was told to hold. Persisted because Android kills this
     * process routinely, and a hold that evaporated with it would let the whole queue
     * run the moment the app reopened.
     */
    fun queueHeld(prefs: Preferences): Boolean = try {
        prefs.getBoolean(KEY_QUEUE_HELD, false)
    } catch (e: ClassCastException) {
        logWarning(TAG, "could not read the queue hold", e)
        false
    }

    fun setQueueHeld(prefs: Preferences, held: Boolean) =
        prefs.edit { putBoolean(KEY_QUEUE_HELD, held) }

    /**
     * Whether the viewer shows the status panel in its corner. Hidden from the panel
     * itself, re-shown from the About screen's Display section — so it has to
     * survive process death, like everything else here.
     */
    fun statusPanelVisible(prefs: Preferences): Boolean = try {
        prefs.getBoolean(KEY_STATUS_PANEL, true)
    } catch (e: ClassCastException) {
        logWarning(TAG, "could not read the status panel setting, showing it", e)
        true
    }

    fun setStatusPanelVisible(prefs: Preferences, visible: Boolean) =
        prefs.edit { putBoolean(KEY_STATUS_PANEL, visible) }

    /**
     * How fast this device rendered last time, so the *first* estimate of the next
     * export is this phone's own rather than a constant from somebody else's.
     *
     * Strings rather than floats: these are of the order of a millionth of a
     * millisecond, and the project has been bitten before by a float asked to hold a
     * number that small.
     */
    fun renderRates(prefs: Preferences): RenderRates {
        val p = prefs
        return try {
            val rates = RenderRates(
                directMillisPerUnit = p.getString(KEY_RATE_DIRECT)?.toDoubleOrNull()
                    ?: RenderRates.DEFAULT_DIRECT,
                perturbedMillisPerUnit = p.getString(KEY_RATE_PERTURBED)?.toDoubleOrNull()
                    ?: RenderRates.DEFAULT_PERTURBED,
                orbitMillisPerUnit = p.getString(KEY_RATE_ORBIT)?.toDoubleOrNull()
                    ?: RenderRates.DEFAULT_ORBIT,
            )
            // A stored zero or a negative would silently promise every export in an
            // instant; the defaults are at least the right order of magnitude.
            if (rates.isUsable) rates else RenderRates.DEFAULT
        } catch (e: Exception) {
            logWarning(TAG, "could not read the render rates, using the defaults", e)
            RenderRates.DEFAULT
        }
    }

    fun setRenderRates(prefs: Preferences, rates: RenderRates) {
        if (!rates.isUsable) return
        prefs.edit {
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
    fun benchmarked(prefs: Preferences): Boolean = try {
        prefs.getBoolean(KEY_BENCHMARKED, false)
    } catch (e: ClassCastException) {
        logWarning(TAG, "could not read the benchmark flag, treating it as not run", e)
        false
    }

    fun setBenchmarked(prefs: Preferences) = prefs.edit { putBoolean(KEY_BENCHMARKED, true) }
}
