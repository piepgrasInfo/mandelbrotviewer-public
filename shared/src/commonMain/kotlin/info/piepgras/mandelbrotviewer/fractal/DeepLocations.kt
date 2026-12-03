package info.piepgras.mandelbrotviewer.fractal

import info.piepgras.mandelbrotviewer.fractal.math.BigDecimal

/**
 * Coordinates worth starting from, including one deep enough to need perturbation.
 *
 * The shallow ones are the named landmarks anyone exploring the set finds first. The
 * deep one cannot be written by hand: a hundred-digit coordinate has to stay on the
 * boundary at *every* scale on the way down, and padding a published sixteen-digit
 * landmark with zeros lands on an arbitrary spot that is almost certainly featureless.
 * It was produced by walking down from Seahorse Valley, re-centring at each step on
 * the most structured part of the frame — see DiagnosticTest in the test sources,
 * which regenerates it.
 */
object DeepLocations {

    val HOME = Viewport.HOME

    val SEAHORSE_VALLEY = Viewport.of("-0.75", "0.1", 0.09)

    val ELEPHANT_VALLEY = Viewport.of("0.28", "0.01", 0.06)

    val TRIPLE_SPIRAL = Viewport.of("-0.088", "0.654", 0.05)

    /** Magnification ~1e100: about eighty-five orders of magnitude past double precision. */
    val SPIRAL = Viewport(
        BigDecimal(
            "-0.73792953956029868519553266353887591428123639498190646540560638258347790896645306319650022438961260581576" +
                "02662238984499113867"
        ),
        BigDecimal(
            "0.13156589122624402929886412414103696182864488966432471021451207680728722218575369693989256688032272486047" +
                "70356799737896901358"
        ),
        3.4429464559661873e-101,
    )
}
