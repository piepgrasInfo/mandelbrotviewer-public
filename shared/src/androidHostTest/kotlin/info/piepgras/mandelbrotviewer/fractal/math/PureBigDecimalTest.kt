package info.piepgras.mandelbrotviewer.fractal.math

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Holds [PureBigDecimal] to java.math.BigDecimal, which it stands in for on the iPhone, where
 * there is no java.math to compare with. Every case compares value *and* scale (toString shows
 * both, toPlainString what the app stores), over random operands of the shapes the engine makes:
 * coordinates of a few to a few hundred digits, offsets that are exact doubles, contexts of 20 to
 * 400 digits.
 */
class PureBigDecimalTest {

    private val random = Random(20261202)

    private fun randomDigits(n: Int): String = buildString {
        append(('1'..'9').random(random))
        repeat(n - 1) { append(('0'..'9').random(random)) }
    }

    /** A random decimal string: sign, integer part, fraction, sometimes an exponent. */
    private fun randomDecimal(): String {
        val sign = if (random.nextBoolean()) "-" else ""
        return when (random.nextInt(8)) {
            0 -> sign + "0." + "0".repeat(random.nextInt(0, 40)) + randomDigits(random.nextInt(1, 300))
            1 -> sign + randomDigits(random.nextInt(1, 20)) + "." + randomDigits(random.nextInt(1, 200))
            2 -> sign + randomDigits(random.nextInt(1, 30))
            3 -> sign + "0." + randomDigits(random.nextInt(1, 30)) + "0".repeat(random.nextInt(0, 5))
            4 -> sign + randomDigits(random.nextInt(1, 12)) + "E" + random.nextInt(-40, 40)
            5 -> sign + "0." + "0".repeat(random.nextInt(0, 3))
            6 -> sign + (if (random.nextBoolean()) "1" else "9".repeat(random.nextInt(1, 30))) + "." + "9".repeat(random.nextInt(0, 30))
            else -> sign + "0." + "0".repeat(random.nextInt(250, 320)) + randomDigits(random.nextInt(1, 60))
        }
    }

    private fun randomDouble(): Double = when (random.nextInt(6)) {
        0 -> random.nextDouble(-2.0, 2.0)
        1 -> random.nextDouble(-1.0, 1.0) * Math.pow(10.0, random.nextInt(-300, 10).toDouble())
        2 -> Double.fromBits(random.nextLong()).takeIf { it.isFinite() } ?: 1.5
        3 -> random.nextInt(-1000, 1000) / 8.0
        4 -> 0.0
        else -> -0.0
    }

    private fun assertSame(expected: BigDecimal, actual: PureBigDecimal, what: String) {
        assertEquals("$what: toString", expected.toString(), actual.toString())
        assertEquals("$what: toPlainString", expected.toPlainString(), actual.toPlainString())
        assertEquals("$what: precision", expected.precision(), actual.precision())
        assertEquals("$what: signum", expected.signum(), actual.signum())
    }

    @Test
    fun `parsing, printing and the exact value of a double agree with java math`() {
        repeat(20_000) {
            val s = randomDecimal()
            assertSame(BigDecimal(s), PureBigDecimal(s), "parse $s")
            val d = randomDouble()
            assertSame(BigDecimal(d), PureBigDecimal(d), "double $d")
            val n = random.nextInt()
            assertSame(BigDecimal(n), PureBigDecimal(n), "int $n")
        }
    }

    @Test
    fun `add, subtract, multiply and round agree with java math, scale included`() {
        repeat(60_000) {
            val digits = random.nextInt(1, 400)
            val mc = MathContext(digits, RoundingMode.HALF_EVEN)
            val pmc = PureMathContext(digits, PureRoundingMode.HALF_EVEN)
            val aText = randomDecimal()
            val a = BigDecimal(aText)
            val pa = PureBigDecimal(aText)
            val useDouble = random.nextInt(3) == 0
            val bDouble = randomDouble()
            val bText = randomDecimal()
            val b = if (useDouble) BigDecimal(bDouble) else BigDecimal(bText)
            val pb = if (useDouble) PureBigDecimal(bDouble) else PureBigDecimal(bText)
            val what = "a=$aText b=${if (useDouble) bDouble.toString() else bText} digits=$digits"
            assertSame(a.add(b, mc), pa.add(pb, pmc), "add $what")
            assertSame(a.subtract(b, mc), pa.subtract(pb, pmc), "subtract $what")
            assertSame(a.multiply(b, mc), pa.multiply(pb, pmc), "multiply $what")
            assertSame(a.round(mc), pa.round(pmc), "round $what")
            assertEquals("compareTo $what", Integer.signum(a.compareTo(b)), Integer.signum(pa.compareTo(pb)))
            assertEquals("toDouble $what", a.toDouble(), pa.toDouble(), 0.0)
        }
    }

    @Test
    fun `setScale and stripTrailingZeros agree with java math`() {
        repeat(20_000) {
            val text = randomDecimal()
            val scale = random.nextInt(-20, 320)
            assertSame(
                BigDecimal(text).setScale(scale, RoundingMode.HALF_EVEN),
                PureBigDecimal(text).setScale(scale, PureRoundingMode.HALF_EVEN),
                "setScale HALF_EVEN $text $scale",
            )
            assertSame(
                BigDecimal(text).setScale(scale, RoundingMode.HALF_UP),
                PureBigDecimal(text).setScale(scale, PureRoundingMode.HALF_UP),
                "setScale HALF_UP $text $scale",
            )
            assertSame(BigDecimal(text).stripTrailingZeros(), PureBigDecimal(text).stripTrailingZeros(), "strip $text")
        }
    }

    @Test
    fun `ties round to even and carries add a digit, as in java`() {
        val cases = listOf("0.5", "1.5", "2.5", "-2.5", "9.95", "99.5", "999999999.5", "0.125", "-0.0005", "1E+1")
        for (text in cases) for (digits in 1..4) {
            val mc = MathContext(digits, RoundingMode.HALF_EVEN)
            assertSame(BigDecimal(text).round(mc), PureBigDecimal(text).round(PureMathContext(digits, PureRoundingMode.HALF_EVEN)), "$text @ $digits")
        }
    }

    @Test
    fun `the reference orbit iteration agrees digit for digit`() {
        // z -> z^2 + c at 120 digits, the shape ReferenceOrbit computes, from a deep coordinate.
        val digits = 120
        val mc = MathContext(digits, RoundingMode.HALF_EVEN)
        val pmc = PureMathContext(digits, PureRoundingMode.HALF_EVEN)
        val cRe = "-0.743643887037158704752191506114774"
        val cIm = "0.131825904205311970493132056385139"
        var zRe = BigDecimal(0); var zIm = BigDecimal(0)
        var pRe = PureBigDecimal(0); var pIm = PureBigDecimal(0)
        val two = BigDecimal(2); val pTwo = PureBigDecimal(2)
        repeat(2_000) { n ->
            val nextIm = zRe.multiply(zIm, mc).multiply(two, mc).add(BigDecimal(cIm), mc)
            val nextRe = zRe.multiply(zRe, mc).subtract(zIm.multiply(zIm, mc), mc).add(BigDecimal(cRe), mc)
            zRe = nextRe; zIm = nextIm
            val pNextIm = pRe.multiply(pIm, pmc).multiply(pTwo, pmc).add(PureBigDecimal(cIm), pmc)
            val pNextRe = pRe.multiply(pRe, pmc).subtract(pIm.multiply(pIm, pmc), pmc).add(PureBigDecimal(cRe), pmc)
            pRe = pNextRe; pIm = pNextIm
            assertEquals("re at $n", zRe.toString(), pRe.toString())
            assertEquals("im at $n", zIm.toString(), pIm.toString())
        }
    }
}
