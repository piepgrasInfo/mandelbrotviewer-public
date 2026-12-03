package info.piepgras.mandelbrotviewer

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryRefVar
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRefVar
import platform.CoreMedia.CMVideoCodecType
import platform.CoreMedia.kCMVideoCodecType_H264
import platform.CoreMedia.kCMVideoCodecType_HEVC
import platform.Foundation.CFBridgingRelease
import platform.VideoToolbox.VTCopySupportedPropertyDictionaryForEncoder

/**
 * Which [VideoCodec]s this device can encode, and at what frame sizes - asked of
 * VideoToolbox, size by size, as Android asks MediaCodecList.
 *
 * H.264 and HEVC: every iPhone and iPad iOS 17 runs on encodes both in hardware.
 * AV1 is not offered at all - no iPhone has an AV1 *encoder* (facts file, Appendix B).
 *
 * The answer is VideoToolbox's own: [VTCopySupportedPropertyDictionaryForEncoder]
 * finds an encoder for a codec at a frame size or reports that there is none. A
 * frame refused upright and taken on its side is reported [EncoderChoice.rotated],
 * as on Android: the frame is then stored rotated and the file says to turn it back.
 */
@OptIn(ExperimentalForeignApi::class)
object IosVideoCodecs {

    fun codecType(codec: VideoCodec): CMVideoCodecType? = when (codec) {
        VideoCodec.H264 -> kCMVideoCodecType_H264
        VideoCodec.H265 -> kCMVideoCodecType_HEVC
        VideoCodec.AV1 -> null
    }

    /**
     * The encoder for [codec] at this frame, or null if the device has none.
     *
     * Only VideoToolbox's "no encoder" (-12908) counts as none. Any other refusal is
     * "not now" - an encoder busy, a probe while one is in use - and the export goes
     * ahead upright: the writer itself then says yes or no, and its refusal fails the
     * job with a reason, as a missing encoder would.
     */
    fun choose(codec: VideoCodec, width: Int, height: Int): EncoderChoice? {
        if (codecType(codec) == null) return null
        when (val upright = probe(codec, width, height)) {
            is Probe.Found -> return EncoderChoice(upright.name, rotated = false)
            Probe.Unknown -> return EncoderChoice(codec.label, rotated = false)
            Probe.None -> Unit
        }
        return when (val turned = probe(codec, height, width)) {
            is Probe.Found -> EncoderChoice(turned.name, rotated = true)
            Probe.Unknown -> EncoderChoice(codec.label, rotated = false)
            Probe.None -> null
        }
    }

    fun isAvailable(codec: VideoCodec, width: Int, height: Int): Boolean = choose(codec, width, height) != null

    /** One entry per codec the device can encode at all, with what it says about each of [sizes]. */
    fun report(sizes: List<Pair<Int, Int>>): List<EncoderInfo> = VideoCodec.entries.mapNotNull { codec ->
        val answers = sizes.map { (width, height) ->
            val direct = encoderFor(codec, width, height)
            val rotated = if (direct == null) encoderFor(codec, height, width) else null
            Triple(width to height, direct ?: rotated, direct != null)
        }
        val name = answers.firstNotNullOfOrNull { it.second } ?: encoderFor(codec, PROBE_WIDTH, PROBE_HEIGHT)
            ?: return@mapNotNull null
        EncoderInfo(
            codec = codec,
            name = name,
            // VideoToolbox's flag for it is iOS 17.4 and later, and this app runs on 17.0.
            hardware = null,
            limits = null,
            sizes = answers.map { (size, encoder, upright) ->
                val support = when {
                    encoder == null -> SizeSupport.Support.NONE
                    upright -> SizeSupport.Support.DIRECT
                    else -> SizeSupport.Support.ROTATED
                }
                SizeSupport(size.first, size.second, support, frameRates = null)
            },
        )
    }

    /** VideoToolbox's name for the encoder that takes [codec] at [width] x [height], or null if none (or not known). */
    private fun encoderFor(codec: VideoCodec, width: Int, height: Int): String? =
        (probe(codec, width, height) as? Probe.Found)?.name

    private sealed interface Probe {
        class Found(val name: String) : Probe
        data object None : Probe
        data object Unknown : Probe
    }

    private val lock = ReentrantLock()
    private val answers = mutableMapOf<Triple<VideoCodec, Int, Int>, Probe>()

    /**
     * What VideoToolbox says about one size, remembered: the screens ask about the same
     * sizes on every recomposition. And not asked at all while a video is being encoded -
     * the probe sets up an encoder of its own, and two hardware sessions at once is what
     * FB23045975 is about; until the export ends, an unasked size is "not known".
     */
    private fun probe(codec: VideoCodec, width: Int, height: Int): Probe {
        val type = codecType(codec) ?: return Probe.None
        if (width <= 0 || height <= 0) return Probe.None
        val key = Triple(codec, width, height)
        lock.withLock { answers[key] }?.let { return it }
        if (IosLifecycle.encoding) return Probe.Unknown
        val answer = memScoped {
            val encoderId = alloc<CFStringRefVar>()
            val properties = alloc<CFDictionaryRefVar>()
            val status = VTCopySupportedPropertyDictionaryForEncoder(
                width, height, type, null, encoderId.ptr, properties.ptr,
            )
            properties.value?.let { CFRelease(it) }
            // The ID comes back owned (+1); bridging hands that ownership to Kotlin.
            val name = encoderId.value?.let { CFBridgingRelease(it) as? String }
            when (status) {
                0 -> Probe.Found(name ?: codec.label)
                COULD_NOT_FIND_VIDEO_ENCODER -> Probe.None
                else -> Probe.Unknown
            }
        }
        if (answer != Probe.Unknown) lock.withLock { answers[key] = answer }
        return answer
    }

    /** kVTCouldNotFindVideoEncoderErr: VideoToolbox's "there is no such encoder". */
    private const val COULD_NOT_FIND_VIDEO_ENCODER = -12908

    /** A frame every encoder takes, for naming an encoder that took none of the sizes asked about. */
    private const val PROBE_WIDTH = 640
    private const val PROBE_HEIGHT = 480
}
