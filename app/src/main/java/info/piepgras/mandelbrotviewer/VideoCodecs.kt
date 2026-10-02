package info.piepgras.mandelbrotviewer

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.util.Range

/** The encoder to use for a frame, and whether the frame has to be turned on its side to fit it. */
class EncoderChoice(val name: String, val rotated: Boolean)

/** What a size means to one encoder, for the list on the export screen. */
class SizeSupport(
    val width: Int,
    val height: Int,
    /** Accepted as it is, accepted only turned on its side, or not at all. */
    val support: Support,
    /** Frame rates the encoder declares for it (for the orientation it accepts), or null. */
    val frameRates: Range<Double>?,
) {
    enum class Support { DIRECT, ROTATED, NONE }
}

/** One encoder the device has, and what it says about itself. */
class EncoderInfo(
    val codec: VideoCodec,
    val name: String,
    val hardware: Boolean,
    val widths: Range<Int>,
    val heights: Range<Int>,
    val widthAlignment: Int,
    val heightAlignment: Int,
    val bitRates: Range<Int>,
    val sizes: List<SizeSupport>,
)

/**
 * Which of the [VideoCodec]s this device can actually encode, and with what.
 *
 * Asked per size, not per codec: an encoder that exists may still stop at 1080p, and
 * the software encoders on an emulator stop well short of 4K. The answer names an
 * encoder that will take the frame, which is also the one to create - the first
 * encoder registered for a MIME type, which is what `createEncoderByType` picks, is
 * not necessarily one that supports the size.
 *
 * Two things the platform's own `findEncoderForFormat` gets wrong for this app, and
 * why it is not used:
 *
 * - **Alignment.** `isSizeSupported` fails any dimension that is not a multiple of the
 *   encoder's declared alignment, and hardware encoders commonly declare 16. That
 *   rejects 1920 x 1080 - 1080 is not a multiple of 16 - on a phone that records
 *   1080p all day, because the encoder pads to the macroblock grid internally and
 *   writes a crop rectangle, which is how every 1080p video in the world is stored.
 *   So only the size *ranges* are consulted here, and the frame is kept even, which
 *   is all 4:2:0 chroma needs (see [VideoDimensions.BLOCK]).
 * - **Orientation.** An encoder's height limit is typically lower than its width limit
 *   (3840 x 2176 on a MediaTek), so a portrait frame the size of the screen is refused
 *   as it stands and accepted turned on its side. That is what every phone camera does
 *   for portrait video: the frames are landscape and the file says to rotate them on
 *   playback. [choose] reports such a frame as [EncoderChoice.rotated].
 */
object VideoCodecs {

    /** The encoder for [codec] at this frame size, or null if the device has none. */
    fun choose(codec: VideoCodec, width: Int, height: Int): EncoderChoice? {
        val encoders = encoders(codec)
        encoders.firstOrNull { it.accepts(width, height) }?.let { return EncoderChoice(it.name, rotated = false) }
        encoders.firstOrNull { it.accepts(height, width) }?.let { return EncoderChoice(it.name, rotated = true) }
        return null
    }

    fun isAvailable(codec: VideoCodec, width: Int, height: Int): Boolean =
        choose(codec, width, height) != null

    /** Every encoder for every codec, with what it says about each of [sizes]. */
    fun report(sizes: List<Pair<Int, Int>>): List<EncoderInfo> =
        VideoCodec.entries.flatMap { codec -> encoders(codec).map { it.describe(sizes) } }

    private fun encoders(codec: VideoCodec): List<Encoder> {
        if (Build.VERSION.SDK_INT < codec.minSdk) return emptyList()
        return MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { it.isEncoder && it.supportedTypes.any { type -> type.equals(codec.mimeType, ignoreCase = true) } }
            .mapNotNull { info ->
                val video = runCatching { info.getCapabilitiesForType(codec.mimeType).videoCapabilities }.getOrNull()
                    ?: return@mapNotNull null
                Encoder(codec, info, video)
            }
    }

    private class Encoder(
        val codec: VideoCodec,
        val info: MediaCodecInfo,
        val video: MediaCodecInfo.VideoCapabilities,
    ) {
        val name: String get() = info.name

        /** Within the declared ranges, alignment ignored; see the object comment. */
        fun accepts(width: Int, height: Int): Boolean {
            if (!video.supportedWidths.contains(width)) return false
            return heightsFor(width).contains(height)
        }

        /**
         * The heights the encoder allows at this width. Asked for the width rounded up
         * to the alignment, because the query itself throws on an unaligned one; the
         * answer is the same either way, since that is the width the encoder pads to.
         */
        private fun heightsFor(width: Int): Range<Int> =
            runCatching { video.getSupportedHeightsFor(alignUp(width, video.widthAlignment)) }
                .getOrDefault(video.supportedHeights)

        private fun frameRatesFor(width: Int, height: Int): Range<Double>? =
            runCatching {
                video.getSupportedFrameRatesFor(
                    alignUp(width, video.widthAlignment),
                    alignUp(height, video.heightAlignment),
                )
            }.getOrNull()

        fun describe(sizes: List<Pair<Int, Int>>): EncoderInfo = EncoderInfo(
            codec = codec,
            name = name,
            hardware = isHardware(),
            widths = video.supportedWidths,
            heights = video.supportedHeights,
            widthAlignment = video.widthAlignment,
            heightAlignment = video.heightAlignment,
            bitRates = video.bitrateRange,
            sizes = sizes.map { (width, height) ->
                when {
                    accepts(width, height) ->
                        SizeSupport(width, height, SizeSupport.Support.DIRECT, frameRatesFor(width, height))

                    accepts(height, width) ->
                        SizeSupport(width, height, SizeSupport.Support.ROTATED, frameRatesFor(height, width))

                    else -> SizeSupport(width, height, SizeSupport.Support.NONE, null)
                }
            },
        )

        private fun isHardware(): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.isHardwareAccelerated
            } else {
                !(name.startsWith("OMX.google.") || name.startsWith("c2.android."))
            }

        private fun alignUp(value: Int, alignment: Int): Int {
            val step = alignment.coerceAtLeast(1)
            return (value + step - 1) / step * step
        }
    }
}
