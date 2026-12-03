package info.piepgras.mandelbrotviewer

/** A closed range as an encoder declares it: android.util.Range's lower and upper, in common code. */
class ValueRange<T : Comparable<T>>(val lower: T, val upper: T)

/** The encoder to use for a frame, and whether the frame has to be turned on its side to fit it. */
class EncoderChoice(val name: String, val rotated: Boolean)

/** What a size means to one encoder, for the list on the export screen. */
class SizeSupport(
    val width: Int,
    val height: Int,
    /** Accepted as it is, accepted only turned on its side, or not at all. */
    val support: Support,
    /** Frame rates the encoder declares for it (for the orientation it accepts), or null. */
    val frameRates: ValueRange<Double>?,
) {
    enum class Support { DIRECT, ROTATED, NONE }
}

/** The sizes and bit rates an encoder declares, where the platform says (Android does, iOS does not). */
class EncoderLimits(
    val widths: ValueRange<Int>,
    val heights: ValueRange<Int>,
    val widthAlignment: Int,
    val heightAlignment: Int,
    val bitRates: ValueRange<Int>,
)

/** One encoder the device has, and what it says about itself. */
class EncoderInfo(
    val codec: VideoCodec,
    val name: String,
    /** Null where the platform does not say. */
    val hardware: Boolean?,
    val limits: EncoderLimits?,
    val sizes: List<SizeSupport>,
)
