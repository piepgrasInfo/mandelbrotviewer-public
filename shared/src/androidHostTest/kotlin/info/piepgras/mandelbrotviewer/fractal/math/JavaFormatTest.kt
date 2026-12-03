package info.piepgras.mandelbrotviewer.fractal.math

import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** Holds [formatJava] to String.format(Locale.US, ...) for every pattern the app formats with. */
class JavaFormatTest {

    private val random = Random(7)

    private val doublePatterns = listOf(
        "%.0f", "%.1f", "%.2f", "%.4f", "%.1fx", "%.2e", "%.4g", "%.6g", "10^%.1f", "%.1f %s", "%.0f %s",
    )

    private fun randomDouble(): Double = when (random.nextInt(7)) {
        0 -> random.nextDouble(0.0, 10.0)
        1 -> random.nextDouble(-1000.0, 1000.0)
        2 -> random.nextDouble(0.0, 1.0) * Math.pow(10.0, random.nextInt(-30, 30).toDouble())
        3 -> random.nextInt(0, 2000) / 20.0 // ties at one and two decimals
        4 -> random.nextInt(0, 100_000) / 1000.0
        5 -> 0.0
        else -> random.nextDouble(9.0, 10.0)
    }

    @Test
    fun `doubles format as in java`() {
        repeat(50_000) {
            val pattern = doublePatterns.random(random)
            val value = randomDouble()
            val expected = if (pattern.endsWith("%s")) String.format(Locale.US, pattern, value, "MB")
            else String.format(Locale.US, pattern, value)
            val actual = if (pattern.endsWith("%s")) formatJava(pattern, value, "MB") else formatJava(pattern, value)
            assertEquals("$pattern of $value", expected, actual)
        }
    }

    @Test
    fun `integers and widths format as in java`() {
        for (pattern in listOf("%d:%02d:%02d", "%d:%02d", "%.2fe%dx", "%.1fe%d")) repeat(2_000) {
            val args: Array<Any> = when (pattern) {
                "%d:%02d:%02d" -> arrayOf(random.nextInt(0, 200), random.nextInt(0, 60), random.nextInt(0, 60))
                "%d:%02d" -> arrayOf(random.nextInt(0, 200), random.nextInt(0, 60))
                else -> arrayOf(random.nextDouble(1.0, 10.0), random.nextInt(4, 300))
            }
            assertEquals(pattern, String.format(Locale.US, pattern, *args), formatJava(pattern, *args))
        }
    }
}
