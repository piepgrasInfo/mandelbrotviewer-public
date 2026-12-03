package info.piepgras.mandelbrotviewer.fractal.math

import kotlin.math.max

/**
 * The rounding modes [PureBigDecimal] knows: HALF_EVEN, which is all the engine ever uses, and
 * HALF_UP, which is what java.util.Formatter's `%.nf` applies and what [formatFixed] imitates.
 */
enum class PureRoundingMode { HALF_EVEN, HALF_UP }

/** java.math.MathContext, as far as the app uses it: a precision in decimal digits and a mode. */
class PureMathContext(setPrecision: Int, setRoundingMode: PureRoundingMode) {
    val precision: Int = setPrecision
    val roundingMode: PureRoundingMode = setRoundingMode

    init {
        require(setPrecision > 0) { "precision must be positive: $setPrecision" }
    }
}

/**
 * The part of java.math.BigDecimal the fractal engine uses, in plain Kotlin, for the platforms
 * that have no java.math (the iPhone build). On Android the engine keeps using java.math itself:
 * see BigDecimal.kt, where the names the engine uses are declared and each platform says what
 * they are.
 *
 * It is a reimplementation, not an approximation: a value is an unscaled integer and a scale,
 * exactly as in Java, and every operation gives the same value *and* the same scale as Java's -
 * `add`, `subtract` and `multiply` round the exact result to the context's precision the way
 * Java's `doRound` does, zero operands included, `BigDecimal(Double)` is the double's exact
 * binary value written in decimal, `toPlainString` and `toString` lay the digits out as Java
 * does. PureBigDecimalTest (JVM) holds it to java.math.BigDecimal over hundreds of thousands of
 * random operands, which is the reason it can be trusted on a platform where it cannot be tested
 * against the original.
 *
 * The unscaled integer is a magnitude in base 10^9 (little-endian [IntArray], no zero limbs at the
 * top, empty for zero) and a sign: decimal limbs make rounding to a number of decimal digits - the
 * one thing done after every operation - a matter of dropping limbs and dividing one by a power of
 * ten, rather than a division of the whole number.
 */
class PureBigDecimal private constructor(
    private val sign: Int,
    private val mag: IntArray,
    private val scale: Int,
) : Comparable<PureBigDecimal> {

    private constructor(parts: Parts) : this(parts.sign, parts.mag, parts.scale)

    /** Java's BigDecimal(String): optional sign, digits with an optional point, optional exponent. */
    constructor(value: String) : this(parse(value))

    /** Java's BigDecimal(double): the exact value of the double, nothing rounded. */
    constructor(value: Double) : this(fromDouble(value))

    constructor(value: Int) : this(fromLong(value.toLong()))

    fun signum(): Int = sign

    /** Digits in the unscaled value; 1 for zero, as in Java. */
    fun precision(): Int = if (sign == 0) 1 else Mag.digitLength(mag)

    fun negate(): PureBigDecimal = if (sign == 0) this else PureBigDecimal(-sign, mag, scale)

    fun add(augend: PureBigDecimal, mc: PureMathContext): PureBigDecimal {
        val lhsZero = sign == 0
        val augendZero = augend.sign == 0
        if (lhsZero || augendZero) {
            // Java: the other operand, rounded, and moved as close to the larger scale as the
            // precision allows.
            val preferredScale = max(scale, augend.scale)
            if (lhsZero && augendZero) return PureBigDecimal(0, Mag.ZERO, preferredScale)
            val result = doRound(if (lhsZero) augend else this, mc)
            return when {
                result.scale == preferredScale -> result
                result.scale > preferredScale -> result.stripZerosToMatchScale(preferredScale)
                else -> {
                    val precisionDiff = mc.precision - result.precision()
                    val scaleDiff = preferredScale - result.scale
                    if (precisionDiff >= scaleDiff) result.rescaleUp(preferredScale)
                    else result.rescaleUp(result.scale + precisionDiff)
                }
            }
        }
        val s = max(scale, augend.scale)
        val a = Mag.timesPow10(mag, s - scale)
        val b = Mag.timesPow10(augend.mag, s - augend.scale)
        val exact = if (sign == augend.sign) {
            PureBigDecimal(sign, Mag.add(a, b), s)
        } else {
            val cmp = Mag.compare(a, b)
            when {
                cmp == 0 -> PureBigDecimal(0, Mag.ZERO, s)
                cmp > 0 -> PureBigDecimal(sign, Mag.subtract(a, b), s)
                else -> PureBigDecimal(augend.sign, Mag.subtract(b, a), s)
            }
        }
        return doRound(exact, mc)
    }

    fun subtract(subtrahend: PureBigDecimal, mc: PureMathContext): PureBigDecimal = add(subtrahend.negate(), mc)

    fun multiply(multiplicand: PureBigDecimal, mc: PureMathContext): PureBigDecimal {
        val productScale = scale + multiplicand.scale
        if (sign == 0 || multiplicand.sign == 0) return doRound(PureBigDecimal(0, Mag.ZERO, productScale), mc)
        return doRound(PureBigDecimal(sign * multiplicand.sign, Mag.multiply(mag, multiplicand.mag), productScale), mc)
    }

    fun round(mc: PureMathContext): PureBigDecimal = doRound(this, mc)

    fun setScale(newScale: Int, roundingMode: PureRoundingMode): PureBigDecimal = when {
        newScale == scale -> this
        newScale > scale -> rescaleUp(newScale)
        sign == 0 -> PureBigDecimal(0, Mag.ZERO, newScale)
        else -> {
            val q = Mag.divideByPow10(mag, scale - newScale, roundingMode)
            if (q.isEmpty()) PureBigDecimal(0, Mag.ZERO, newScale) else PureBigDecimal(sign, q, newScale)
        }
    }

    /** Java 8 and later: zero becomes BigDecimal.ZERO, everything else loses its trailing zeros. */
    fun stripTrailingZeros(): PureBigDecimal {
        if (sign == 0) return PureBigDecimal(0, Mag.ZERO, 0)
        val zeros = Mag.trailingZeroDigits(mag)
        if (zeros == 0) return this
        return PureBigDecimal(sign, Mag.divideByPow10Exact(mag, zeros), scale - zeros)
    }

    fun toDouble(): Double {
        if (sign == 0) return 0.0
        val digits = Mag.toDecimalString(mag)
        val text = (if (sign < 0) "-" else "") + digits + "E" + (-scale).toString()
        return text.toDouble()
    }

    fun toPlainString(): String {
        if (scale == 0) return signed(Mag.toDecimalString(mag))
        if (scale < 0) {
            if (sign == 0) return "0"
            return signed(Mag.toDecimalString(mag) + "0".repeat(-scale))
        }
        return valueString(Mag.toDecimalString(mag), scale)
    }

    /** Java's toString: plain notation while the exponent is at least -6, scientific otherwise. */
    override fun toString(): String {
        val coefficient = Mag.toDecimalString(mag)
        if (scale == 0) return signed(coefficient)
        val adjusted = -scale.toLong() + (coefficient.length - 1)
        if (scale > 0 && adjusted >= -6) return valueString(coefficient, scale)
        val buf = StringBuilder()
        if (sign < 0) buf.append('-')
        buf.append(coefficient[0])
        if (coefficient.length > 1) buf.append('.').append(coefficient, 1, coefficient.length)
        if (adjusted != 0L) {
            buf.append('E')
            if (adjusted > 0) buf.append('+')
            buf.append(adjusted)
        }
        return buf.toString()
    }

    override fun compareTo(other: PureBigDecimal): Int {
        if (sign != other.sign) return if (sign > other.sign) 1 else -1
        if (sign == 0) return 0
        val s = max(scale, other.scale)
        val cmp = Mag.compare(Mag.timesPow10(mag, s - scale), Mag.timesPow10(other.mag, s - other.scale))
        return if (sign > 0) cmp else -cmp
    }

    /** Scale-sensitive, as Java's: 2.0 and 2.00 are not equal (compareTo says they are). */
    override fun equals(other: Any?): Boolean =
        other is PureBigDecimal && other.sign == sign && other.scale == scale && other.mag.contentEquals(mag)

    override fun hashCode(): Int = 31 * (31 * sign + mag.contentHashCode()) + scale

    private fun signed(digits: String): String = if (sign < 0) "-$digits" else digits

    private fun valueString(digits: String, scale: Int): String {
        val insertionPoint = digits.length - scale
        val prefix = if (sign < 0) "-" else ""
        return when {
            insertionPoint == 0 -> prefix + "0." + digits
            insertionPoint > 0 -> prefix + digits.substring(0, insertionPoint) + "." + digits.substring(insertionPoint)
            else -> prefix + "0." + "0".repeat(-insertionPoint) + digits
        }
    }

    /** Exact: more fraction digits, the unscaled value multiplied up to match. */
    private fun rescaleUp(newScale: Int): PureBigDecimal =
        if (sign == 0) PureBigDecimal(0, Mag.ZERO, newScale)
        else PureBigDecimal(sign, Mag.timesPow10(mag, newScale - scale), newScale)

    /** Java's stripZerosToMatchScale: drops trailing zeros, but not below [preferredScale]. */
    private fun stripZerosToMatchScale(preferredScale: Int): PureBigDecimal {
        val removable = minOf(Mag.trailingZeroDigits(mag), scale - preferredScale)
        if (removable <= 0) return this
        return PureBigDecimal(sign, Mag.divideByPow10Exact(mag, removable), scale - removable)
    }

    private class Parts(val sign: Int, val mag: IntArray, val scale: Int)

    private companion object {
        /** Java's doRound: drop digits until the precision fits, again if rounding carried. */
        fun doRound(value: PureBigDecimal, mc: PureMathContext): PureBigDecimal {
            if (value.sign == 0) return value
            var mag = value.mag
            var scale = value.scale
            var precision = Mag.digitLength(mag)
            var drop = precision - mc.precision
            if (drop <= 0) return value
            while (drop > 0) {
                scale -= drop
                mag = Mag.divideByPow10(mag, drop, mc.roundingMode)
                precision = Mag.digitLength(mag)
                drop = precision - mc.precision
            }
            return PureBigDecimal(value.sign, mag, scale)
        }

        fun fromLong(v: Long): Parts = when {
            v == 0L -> Parts(0, Mag.ZERO, 0)
            v == Long.MIN_VALUE -> Parts(-1, Mag.parse("9223372036854775808"), 0)
            v < 0 -> Parts(-1, Mag.fromLong(-v), 0)
            else -> Parts(1, Mag.fromLong(v), 0)
        }

        fun fromDouble(d: Double): Parts {
            if (d.isNaN() || d.isInfinite()) throw NumberFormatException("Infinite or NaN")
            val bits = d.toRawBits()
            val sign = if ((bits shr 63) == 0L) 1 else -1
            var exponent = ((bits shr 52) and 0x7ffL).toInt()
            var significand = if (exponent == 0) (bits and ((1L shl 52) - 1)) shl 1
            else (bits and ((1L shl 52) - 1)) or (1L shl 52)
            exponent -= 1075
            if (significand == 0L) return Parts(0, Mag.ZERO, 0)
            while ((significand and 1L) == 0L) {
                significand = significand shr 1
                exponent++
            }
            var mag = Mag.fromLong(significand)
            var scale = 0
            if (exponent < 0) {
                // m * 2^-k == m * 5^k / 10^k: exact in decimal with k fraction digits.
                mag = Mag.timesPow5(mag, -exponent)
                scale = -exponent
            } else if (exponent > 0) {
                mag = Mag.timesPow2(mag, exponent)
            }
            return Parts(sign, mag, scale)
        }

        fun parse(text: String): Parts {
            if (text.isEmpty()) throw NumberFormatException("empty")
            var i = 0
            var sign = 1
            when (text[0]) {
                '-' -> { sign = -1; i = 1 }
                '+' -> i = 1
            }
            val digits = StringBuilder()
            var fractionDigits = 0
            var seenPoint = false
            var exponent = 0L
            while (i < text.length) {
                val c = text[i]
                when {
                    c in '0'..'9' -> {
                        digits.append(c)
                        if (seenPoint) fractionDigits++
                    }
                    c == '.' && !seenPoint -> seenPoint = true
                    c == 'e' || c == 'E' -> {
                        val rest = text.substring(i + 1)
                        val start = if (rest.startsWith('+') || rest.startsWith('-')) 1 else 0
                        if (rest.length <= start || !rest.substring(start).all { it in '0'..'9' }) {
                            throw NumberFormatException("bad exponent: $text")
                        }
                        exponent = rest.substring(start).toLong() * (if (rest.startsWith('-')) -1 else 1)
                        i = text.length
                        continue
                    }
                    else -> throw NumberFormatException("not a number: $text")
                }
                i++
            }
            if (digits.isEmpty()) throw NumberFormatException("no digits: $text")
            val scaleLong = fractionDigits.toLong() - exponent
            if (scaleLong > Int.MAX_VALUE || scaleLong < Int.MIN_VALUE) throw NumberFormatException("scale out of range: $text")
            val mag = Mag.parse(digits.toString())
            return Parts(if (mag.isEmpty()) 0 else sign, mag, scaleLong.toInt())
        }
    }
}

/**
 * Unsigned integers as little-endian base-10^9 limbs, the representation [PureBigDecimal] keeps
 * its unscaled value in. Every result is normalised: no zero limb at the top, zero is empty.
 */
internal object Mag {
    const val BASE = 1_000_000_000
    private const val BASE_L = 1_000_000_000L
    val ZERO = IntArray(0)
    private val POW10 = IntArray(10).also { var p = 1; for (k in 0 until 10) { it[k] = p; if (k < 9) p *= 10 } }

    fun fromLong(v: Long): IntArray {
        require(v >= 0)
        if (v == 0L) return ZERO
        val out = ArrayList<Int>(3)
        var x = v
        while (x > 0) { out.add((x % BASE_L).toInt()); x /= BASE_L }
        return out.toIntArray()
    }

    fun parse(digits: String): IntArray {
        var start = 0
        while (start < digits.length - 1 && digits[start] == '0') start++
        if (digits.length - start == 1 && digits[start] == '0') return ZERO
        val n = digits.length - start
        val limbs = IntArray((n + 8) / 9)
        var end = digits.length
        var k = 0
        while (end > start) {
            val from = maxOf(start, end - 9)
            limbs[k++] = digits.substring(from, end).toInt()
            end = from
        }
        return normalize(limbs)
    }

    fun toDecimalString(a: IntArray): String {
        if (a.isEmpty()) return "0"
        val sb = StringBuilder(a.size * 9)
        sb.append(a[a.size - 1])
        for (i in a.size - 2 downTo 0) {
            val s = a[i].toString()
            for (z in s.length until 9) sb.append('0')
            sb.append(s)
        }
        return sb.toString()
    }

    fun digitLength(a: IntArray): Int {
        if (a.isEmpty()) return 1
        val top = a[a.size - 1]
        var d = 1
        while (d < 10 && top >= POW10[d]) d++
        return (a.size - 1) * 9 + d
    }

    fun compare(a: IntArray, b: IntArray): Int {
        if (a.size != b.size) return if (a.size > b.size) 1 else -1
        for (i in a.size - 1 downTo 0) {
            if (a[i] != b[i]) return if (a[i] > b[i]) 1 else -1
        }
        return 0
    }

    fun add(a: IntArray, b: IntArray): IntArray {
        val n = maxOf(a.size, b.size)
        val out = IntArray(n + 1)
        var carry = 0
        for (i in 0 until n) {
            var s = carry + (if (i < a.size) a[i] else 0) + (if (i < b.size) b[i] else 0)
            if (s >= BASE) { s -= BASE; carry = 1 } else carry = 0
            out[i] = s
        }
        out[n] = carry
        return normalize(out)
    }

    /** a - b for a >= b. */
    fun subtract(a: IntArray, b: IntArray): IntArray {
        val out = IntArray(a.size)
        var borrow = 0
        for (i in a.indices) {
            var s = a[i] - borrow - (if (i < b.size) b[i] else 0)
            if (s < 0) { s += BASE; borrow = 1 } else borrow = 0
            out[i] = s
        }
        check(borrow == 0) { "subtract: a < b" }
        return normalize(out)
    }

    fun multiply(a: IntArray, b: IntArray): IntArray {
        if (a.isEmpty() || b.isEmpty()) return ZERO
        val out = IntArray(a.size + b.size)
        for (i in a.indices) {
            val ai = a[i].toLong()
            if (ai == 0L) continue
            var carry = 0L
            for (j in b.indices) {
                val t = out[i + j] + ai * b[j] + carry
                carry = t / BASE_L
                out[i + j] = (t - carry * BASE_L).toInt()
            }
            var k = i + b.size
            while (carry != 0L) {
                val t = out[k] + carry
                carry = t / BASE_L
                out[k] = (t - carry * BASE_L).toInt()
                k++
            }
        }
        return normalize(out)
    }

    /** a * m for 0 <= m < BASE. */
    fun multiplySmall(a: IntArray, m: Int): IntArray {
        if (a.isEmpty() || m == 0) return ZERO
        if (m == 1) return a
        val out = IntArray(a.size + 1)
        var carry = 0L
        for (i in a.indices) {
            val t = a[i].toLong() * m + carry
            carry = t / BASE_L
            out[i] = (t - carry * BASE_L).toInt()
        }
        out[a.size] = carry.toInt()
        return normalize(out)
    }

    fun timesPow10(a: IntArray, k: Int): IntArray {
        require(k >= 0)
        if (k == 0 || a.isEmpty()) return a
        val limbs = k / 9
        val shifted = if (limbs == 0) a else IntArray(a.size + limbs).also { a.copyInto(it, limbs) }
        return multiplySmall(shifted, POW10[k % 9])
    }

    fun timesPow5(a: IntArray, k: Int): IntArray {
        var out = a
        var left = k
        while (left >= 12) { out = multiplySmall(out, 244_140_625); left -= 12 } // 5^12 < BASE
        var p = 1
        repeat(left) { p *= 5 }
        return multiplySmall(out, p)
    }

    fun timesPow2(a: IntArray, k: Int): IntArray {
        var out = a
        var left = k
        while (left >= 29) { out = multiplySmall(out, 1 shl 29); left -= 29 }
        return multiplySmall(out, 1 shl left)
    }

    /** Number of decimal zeros at the low end; 0 for zero. */
    fun trailingZeroDigits(a: IntArray): Int {
        if (a.isEmpty()) return 0
        var i = 0
        while (a[i] == 0) i++
        var v = a[i]
        var z = i * 9
        while (v % 10 == 0) { v /= 10; z++ }
        return z
    }

    /** a / 10^k when it is known to divide exactly. */
    fun divideByPow10Exact(a: IntArray, k: Int): IntArray = divideByPow10(a, k, PureRoundingMode.HALF_EVEN)

    /**
     * a / 10^k, rounded to an integer by [mode]. The remainder is never formed: whether it is
     * below, at or above half of 10^k is read from the digits that are dropped.
     */
    fun divideByPow10(a: IntArray, k: Int, mode: PureRoundingMode): IntArray {
        if (k == 0 || a.isEmpty()) return a
        val length = digitLength(a)
        if (length < k) return ZERO // a < 10^(k-1) <= half of 10^k: rounds down to zero
        val whole = k / 9
        val part = k % 9
        // Quotient of the limbs above the dropped whole limbs, divided by 10^part.
        val upper = if (whole >= a.size) ZERO else a.copyOfRange(whole, a.size)
        var q: IntArray
        var rTop = 0L
        if (part == 0) {
            q = upper
        } else {
            val divisor = POW10[part].toLong()
            q = IntArray(upper.size)
            var rem = 0L
            for (i in upper.size - 1 downTo 0) {
                val cur = rem * BASE_L + upper[i]
                q[i] = (cur / divisor).toInt()
                rem = cur % divisor
            }
            rTop = rem
            q = normalize(q)
        }
        // Compare the remainder with half of 10^k.
        val cmpHalf: Int = if (part > 0) {
            val half = 5L * POW10[part - 1]
            when {
                rTop > half -> 1
                rTop < half -> -1
                else -> if (anyNonZero(a, 0, minOf(whole, a.size))) 1 else 0
            }
        } else {
            // part == 0, whole >= 1: the remainder is the low [whole] limbs.
            val topIdx = whole - 1
            val topLimb = if (topIdx < a.size) a[topIdx] else 0
            when {
                topLimb > 500_000_000 -> 1
                topLimb < 500_000_000 -> -1
                else -> if (anyNonZero(a, 0, minOf(topIdx, a.size))) 1 else 0
            }
        }
        val up = when (mode) {
            PureRoundingMode.HALF_UP -> cmpHalf >= 0
            PureRoundingMode.HALF_EVEN -> cmpHalf > 0 || (cmpHalf == 0 && q.isNotEmpty() && (q[0] and 1) == 1)
        }
        return if (up) add(q, intArrayOf(1)) else q
    }

    private fun anyNonZero(a: IntArray, from: Int, to: Int): Boolean {
        for (i in from until to) if (a[i] != 0) return true
        return false
    }

    private fun normalize(a: IntArray): IntArray {
        var n = a.size
        while (n > 0 && a[n - 1] == 0) n--
        return if (n == a.size) a else a.copyOf(n)
    }
}
