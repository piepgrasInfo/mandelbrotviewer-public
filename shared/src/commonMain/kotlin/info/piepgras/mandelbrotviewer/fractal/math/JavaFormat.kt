package info.piepgras.mandelbrotviewer.fractal.math

/**
 * java.util.Formatter with Locale.US, for the handful of conversions the app formats numbers with
 * (`%d`, `%02d`, `%.Nf`, `%.Ne`, `%.Ng`, `%s`, `%%`; flags `0` and `-`, a width), in plain
 * Kotlin for the platform that has no String.format. Android keeps calling String.format itself
 * (see formatUS); JavaFormatTest holds this to it on the JVM.
 *
 * Doubles are rounded the way Formatter rounds them: half-up, applied to the shortest decimal
 * that reads back as the same double, not to its exact binary value (so 0.15 becomes "0.2" as in
 * Java, where C's printf says "0.1"). %g keeps its trailing zeros, as Java's does and C's does not.
 */
fun formatJava(pattern: String, vararg args: Any?): String {
    val out = StringBuilder()
    var argIndex = 0
    var i = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c != '%') { out.append(c); i++; continue }
        i++
        require(i < pattern.length) { "dangling % in \"$pattern\"" }
        var leftAlign = false
        var zeroPad = false
        while (i < pattern.length && (pattern[i] == '-' || pattern[i] == '0')) {
            if (pattern[i] == '-') leftAlign = true else zeroPad = true
            i++
        }
        var width = 0
        while (i < pattern.length && pattern[i].isDigit()) { width = width * 10 + (pattern[i] - '0'); i++ }
        var precision = -1
        if (i < pattern.length && pattern[i] == '.') {
            i++
            precision = 0
            while (i < pattern.length && pattern[i].isDigit()) { precision = precision * 10 + (pattern[i] - '0'); i++ }
        }
        require(i < pattern.length) { "incomplete conversion in \"$pattern\"" }
        val conversion = pattern[i++]
        val body: String = when (conversion) {
            '%' -> "%"
            'd' -> (args[argIndex++] as Number).toLong().toString()
            's' -> args[argIndex++].toString()
            'f' -> fixed((args[argIndex++] as Number).toDouble(), if (precision < 0) 6 else precision)
            'e' -> scientific((args[argIndex++] as Number).toDouble(), if (precision < 0) 6 else precision)
            'g' -> general((args[argIndex++] as Number).toDouble(), when (precision) { -1 -> 6; 0 -> 1; else -> precision })
            else -> throw IllegalArgumentException("unsupported conversion %$conversion in \"$pattern\"")
        }
        out.append(pad(body, width, leftAlign, zeroPad && conversion != 's'))
    }
    return out.toString()
}

private fun pad(body: String, width: Int, leftAlign: Boolean, zeroPad: Boolean): String {
    if (body.length >= width) return body
    val fill = width - body.length
    return when {
        leftAlign -> body + " ".repeat(fill)
        zeroPad && body.startsWith("-") -> "-" + "0".repeat(fill) + body.substring(1)
        zeroPad -> "0".repeat(fill) + body
        else -> " ".repeat(fill) + body
    }
}

private val HALF_UP = PureRoundingMode.HALF_UP

/** The shortest decimal that reads back as [value] - the digits Formatter starts from. */
private fun shortest(value: Double): PureBigDecimal = PureBigDecimal(kotlin.math.abs(value).toString())

private fun negative(value: Double): Boolean = value < 0.0 || (value == 0.0 && 1.0 / value < 0.0)

private fun special(value: Double): String? = when {
    value.isNaN() -> "NaN"
    value == Double.POSITIVE_INFINITY -> "Infinity"
    value == Double.NEGATIVE_INFINITY -> "-Infinity"
    else -> null
}

private fun fixed(value: Double, decimals: Int): String {
    special(value)?.let { return it }
    val text = shortest(value).setScale(decimals, HALF_UP).toPlainString()
    return if (negative(value)) "-$text" else text
}

/** Mantissa with [decimals] digits after the point, exponent signed and at least two digits. */
private fun scientific(value: Double, decimals: Int): String {
    special(value)?.let { return it }
    val sign = if (negative(value)) "-" else ""
    if (value == 0.0) return sign + fixedDigits("0", decimals) + "e+00"
    val rounded = shortest(value).round(PureMathContext(decimals + 1, HALF_UP))
    val (digits, exponent) = digitsAndExponent(rounded)
    val mantissa = digits.padEnd(decimals + 1, '0')
    val text = if (decimals == 0) mantissa.substring(0, 1) else mantissa.substring(0, 1) + "." + mantissa.substring(1, decimals + 1)
    return sign + text + "e" + (if (exponent < 0) "-" else "+") + kotlin.math.abs(exponent).toString().padStart(2, '0')
}

private fun general(value: Double, precision: Int): String {
    special(value)?.let { return it }
    if (value == 0.0) return (if (negative(value)) "-" else "") + fixedDigits("0", precision - 1)
    val rounded = shortest(value).round(PureMathContext(precision, HALF_UP))
    val exponent = digitsAndExponent(rounded).second
    return if (exponent < -4 || exponent >= precision) scientific(value, precision - 1)
    else fixed(value, precision - 1 - exponent)
}

private fun fixedDigits(integer: String, decimals: Int): String =
    if (decimals == 0) integer else integer + "." + "0".repeat(decimals)

/** The significant digits of a non-zero value, trailing zeros removed, and its decimal exponent. */
private fun digitsAndExponent(value: PureBigDecimal): Pair<String, Int> {
    val stripped = value.stripTrailingZeros()
    val plain = stripped.toPlainString().removePrefix("-")
    val unscaledDigits = plain.replace(".", "").trimStart('0')
    // exponent of the leading digit: position of the first non-zero digit relative to the point
    val point = plain.indexOf('.').let { if (it < 0) plain.length else it }
    val firstNonZero = plain.indexOfFirst { it in '1'..'9' }
    val exponent = if (firstNonZero < point) point - firstNonZero - 1 else -(firstNonZero - point)
    return unscaledDigits.trimEnd('0').ifEmpty { "0" } to exponent
}
