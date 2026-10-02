package info.piepgras.mandelbrotviewer

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class FrameRotationTest {

    /** A player's clockwise quarter turn of a [width] x [height] stored frame. */
    private fun playerRotatesClockwise(stored: IntArray, width: Int, height: Int): IntArray {
        // Destination is height wide and width high: the stored top row becomes the
        // shown right column, so shown(x, y) = stored(y, height - 1 - x).
        val shown = IntArray(width * height)
        for (y in 0 until width) {
            for (x in 0 until height) {
                shown[y * height + x] = stored[(height - 1 - x) * width + y]
            }
        }
        return shown
    }

    @Test
    fun `what is stored comes back upright after the player's quarter turn`() {
        val width = 3
        val height = 5
        val source = IntArray(width * height) { it * 7 + 1 }
        val stored = IntArray(width * height)

        FrameRotation.rotateForUpright(source, width, height, stored)
        val shown = playerRotatesClockwise(stored, width = height, height = width)

        assertArrayEquals(source, shown)
    }

    @Test
    fun `the stored frame is the source turned a quarter anticlockwise`() {
        // 2 x 3 source, numbered by row:  1 2 / 3 4 / 5 6
        // Anticlockwise: the top row becomes the left column, bottom to top:
        //   2 4 6
        //   1 3 5
        val source = intArrayOf(1, 2, 3, 4, 5, 6)
        val stored = IntArray(6)
        FrameRotation.rotateForUpright(source, 2, 3, stored)
        assertArrayEquals(intArrayOf(2, 4, 6, 1, 3, 5), stored)
    }

    @Test
    fun `the hint is the quarter turn a player applies clockwise`() {
        assertEquals(90, FrameRotation.ORIENTATION_HINT_DEGREES)
    }
}
