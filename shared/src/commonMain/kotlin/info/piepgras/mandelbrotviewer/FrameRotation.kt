package info.piepgras.mandelbrotviewer

/**
 * Turning a frame on its side for an encoder that will not take it upright.
 *
 * Hardware encoders allow less height than width, so a portrait frame the size of the
 * screen is refused as it stands and accepted as its own landscape. The frame is
 * stored rotated a quarter turn anticlockwise and the file carries a 90-degree
 * rotation hint, which every player applies clockwise on playback and which brings
 * the picture back upright. This is exactly how a phone camera records portrait video.
 */
object FrameRotation {

    /** The rotation hint that goes with [rotateForUpright]: what the player applies, clockwise. */
    const val ORIENTATION_HINT_DEGREES = 90

    /**
     * Writes the [width] x [height] frame [source] into [target] as a [height] x [width]
     * frame rotated a quarter turn anticlockwise, so that a clockwise quarter turn on
     * playback restores it.
     */
    fun rotateForUpright(source: IntArray, width: Int, height: Int, target: IntArray) {
        require(target.size >= width * height) { "target holds ${target.size} pixels, frame needs ${width * height}" }
        // Stored pixel (x', y') in the height-wide frame is source (width - 1 - y', x').
        for (yy in 0 until width) {
            val sourceColumn = width - 1 - yy
            val row = yy * height
            for (xx in 0 until height) {
                target[row + xx] = source[xx * width + sourceColumn]
            }
        }
    }
}
