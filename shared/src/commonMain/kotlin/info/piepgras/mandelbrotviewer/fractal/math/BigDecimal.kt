package info.piepgras.mandelbrotviewer.fractal.math

/*
 * The arbitrary-precision decimal the engine carries a deep coordinate in, declared by name only.
 *
 * On Android each name is java.math's own class (androidMain: actual typealias), so the Android
 * engine runs exactly the arithmetic it always ran and stores exactly the strings it always
 * stored. On the iPhone, where there is no java.math, each is the plain-Kotlin [PureBigDecimal]
 * family (iosMain), which PureBigDecimalTest holds to java.math on the JVM, value and scale.
 *
 * Only the members the app uses are declared. A new one has to exist in java.math with the same
 * signature and be added to PureBigDecimal, with a case in PureBigDecimalTest.
 */

expect enum class RoundingMode {
    HALF_UP,
    HALF_EVEN,
}

expect class MathContext(setPrecision: Int, setRoundingMode: RoundingMode)

expect class BigDecimal : Comparable<BigDecimal> {
    constructor(value: String)
    constructor(value: Double)
    constructor(value: Int)

    fun add(augend: BigDecimal, mc: MathContext): BigDecimal
    fun subtract(subtrahend: BigDecimal, mc: MathContext): BigDecimal
    fun multiply(multiplicand: BigDecimal, mc: MathContext): BigDecimal
    fun round(mc: MathContext): BigDecimal
    fun setScale(newScale: Int, roundingMode: RoundingMode): BigDecimal
    fun stripTrailingZeros(): BigDecimal
    fun negate(): BigDecimal
    fun precision(): Int
    fun signum(): Int
    fun toPlainString(): String
    fun toDouble(): Double
}

/** java.math.BigDecimal.ZERO: zero with scale 0. Java's statics cannot be declared expect. */
val BigDecimalZero: BigDecimal = BigDecimal(0)
