package info.piepgras.mandelbrotviewer

import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The sizes an export - picture or video - can be made at.
 *
 * Three standard frames and the screen itself. The standard ones are landscape and
 * exact, because that is what "1080p" means to every player, site and editor a file
 * will be handed to; the viewport is measured across the *shorter* edge of whatever
 * frame it is drawn in (see `Viewport.span`), so a portrait phone's view exported as
 * 1920 x 1080 keeps the same centre and the same extent across its short side and
 * simply shows more of the plane to either side. [SCREEN] is what is on screen, pixel
 * for pixel, in the screen's own orientation.
 */
enum class ExportResolution(val width: Int, val height: Int) {
    HD(1280, 720),
    FULL_HD(1920, 1080),
    UHD(3840, 2160),
    SCREEN(0, 0);

    val isScreen: Boolean get() = this == SCREEN
}

/**
 * Works out the pixel dimensions of an export. Split out from the exporters because it
 * is the only part of exporting with arithmetic in it, and the rest needs a Context.
 */
object ExportDimensions {

    /**
     * Beyond this the bitmap, the colour buffer and the escape values together run to a
     * few hundred megabytes and the export ends as an OutOfMemoryError rather than an
     * image. 4K is comfortably under it; the cap is for an unusual screen.
     */
    const val MAX_PIXELS = 12_000_000

    fun forSize(
        size: ExportResolution,
        surfaceWidth: Int,
        surfaceHeight: Int,
        maxPixels: Int = MAX_PIXELS,
    ): Pair<Int, Int> {
        var width = if (size.isScreen) surfaceWidth.coerceAtLeast(1) else size.width
        var height = if (size.isScreen) surfaceHeight.coerceAtLeast(1) else size.height
        val pixels = width.toLong() * height
        if (pixels > maxPixels) {
            val shrink = sqrt(maxPixels.toDouble() / pixels)
            width = (width * shrink).roundToInt()
            height = (height * shrink).roundToInt()
        }
        return width.coerceAtLeast(1) to height.coerceAtLeast(1)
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
