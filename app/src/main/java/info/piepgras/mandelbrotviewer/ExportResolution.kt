package info.piepgras.mandelbrotviewer

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The sizes an export - picture or video - can be made at.
 *
 * The standard frames are landscape and exact, because that is what "1080p" means to
 * every player, site and editor a file will be handed to; the viewport is measured
 * across the *shorter* edge of whatever frame it is drawn in (see `Viewport.span`),
 * so a portrait phone's view exported as 1920 x 1080 keeps the same centre and the
 * same extent across its short side and simply shows more of the plane to either
 * side. [SCREEN] is what is on screen, pixel for pixel, in the screen's own
 * orientation. [CUSTOM] is whatever the user typed, carried in [SizeChoice] and in
 * the job spec's `customWidth`/`customHeight`, because an enum constant cannot hold
 * a number and the wire format must stay readable by the versions that know nothing
 * of it.
 */
enum class ExportResolution(val width: Int, val height: Int) {
    HD(1280, 720),
    FULL_HD(1920, 1080),
    UHD(3840, 2160),
    UHD_8K(7680, 4320),
    UHD_16K(15360, 8640),
    SCREEN(0, 0),
    CUSTOM(0, 0);

    val isScreen: Boolean get() = this == SCREEN
    val isCustom: Boolean get() = this == CUSTOM
}

/**
 * A size as the user picked it: one of the presets, or [ExportResolution.CUSTOM]
 * with the numbers that go with it. The dimension-less presets carry zeros, so a
 * choice round-trips through a job queue or a plan without its numbers being lost.
 */
data class SizeChoice(
    val resolution: ExportResolution,
    val customWidth: Int = 0,
    val customHeight: Int = 0,
) {
    init {
        require(!resolution.isCustom || (customWidth > 0 && customHeight > 0)) {
            "a custom size needs dimensions, got $customWidth x $customHeight"
        }
    }

    companion object {
        val DEFAULT = SizeChoice(ExportResolution.FULL_HD)
    }
}

/**
 * Works out the pixel dimensions of an export. Split out from the exporters because it
 * is the only part of exporting with arithmetic in it, and the rest needs a Context.
 */
object ExportDimensions {

    /**
     * The largest export this app will attempt outright, whatever the device: the
     * bitmap alone is four bytes a pixel, and beyond this even a desktop starts to
     * flinch. Devices get a tighter budget than this (see the exporters), not a
     * looser one.
     */
    const val MAX_PIXELS = 150_000_000L

    /** Custom sizes are refused a side longer than this, whatever the device. */
    const val MAX_SIDE = 32_768

    const val MIN_SIDE = 16

    fun forSize(
        size: ExportResolution,
        surfaceWidth: Int,
        surfaceHeight: Int,
        customWidth: Int = 0,
        customHeight: Int = 0,
    ): Pair<Int, Int> = when {
        size.isScreen -> surfaceWidth.coerceAtLeast(1) to surfaceHeight.coerceAtLeast(1)
        size.isCustom ->
            customWidth.coerceIn(1, MAX_SIDE) to customHeight.coerceIn(1, MAX_SIDE)
        else -> size.width to size.height
    }

    /** A screen-size export is capped, keeping its shape; nothing else is shrunk. */
    fun forSizeCapped(
        size: ExportResolution,
        surfaceWidth: Int,
        surfaceHeight: Int,
        customWidth: Int = 0,
        customHeight: Int = 0,
        maxPixels: Long = MAX_PIXELS,
    ): Pair<Int, Int> {
        val (width, height) = forSize(size, surfaceWidth, surfaceHeight, customWidth, customHeight)
        if (!size.isScreen) return width to height
        val pixels = width.toLong() * height
        if (pixels <= maxPixels) return width to height
        val shrink = sqrt(maxPixels.toDouble() / pixels)
        return (width * shrink).roundToInt().coerceAtLeast(1) to
            (height * shrink).roundToInt().coerceAtLeast(1)
    }
}

/**
 * The video codecs on offer. Every one of them goes into the same MP4 container; what
 * differs is which devices can encode it, and how many bits it needs for the same
 * picture.
 *
 * Plain Kotlin on purpose: whether *this* device has an encoder for one of these is
 * [VideoCodecs]' business, and needs a device to answer.
 */
enum class VideoCodec(
    /** The name a person knows it by. Not translated: it is the same in every language. */
    val label: String,
    val mimeType: String,
    /**
     * The first Android that can *mux* it into an MP4. HEVC arrived in the muxer with
     * API 24 and is below this app's minimum; AV1 with API 34, which is also the first
     * release to ship a software AV1 encoder. A device below that has no way to write
     * the file whatever encoders it has, so the option is not offered at all.
     */
    val minSdk: Int,
    /**
     * Bits needed for the same quality, relative to H.264. Rule-of-thumb figures for
     * the two newer codecs' compression gain; they turn "smaller file" from a claim
     * about the codec into a property of the export.
     */
    val bitRateFactor: Double,
) {
    H264("H.264", "video/avc", minSdk = 21, bitRateFactor = 1.0),
    H265("H.265", "video/hevc", minSdk = 24, bitRateFactor = 0.65),
    AV1("AV1", "video/av01", minSdk = 34, bitRateFactor = 0.5);
}
