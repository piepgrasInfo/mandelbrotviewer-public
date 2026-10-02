package info.piepgras.mandelbrotviewer

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The bundled documents, parsed on the runtime that actually ships.
 *
 * The JVM tests already parse the same assets, but the two regex engines are not the
 * same program: a pattern can compile on the desktop JVM and throw at class init on
 * Android's ICU engine — which is exactly how the theory articles once went blank
 * on every device while every unit test stayed green, with nothing but "This
 * document has not been added to the app yet" to show for it. This test exists so
 * that failure happens here, in a test result, with a stack trace.
 */
@RunWith(AndroidJUnit4::class)
class DocumentParseInstrumentedTest {

    @Test
    fun bothArticlesParseOnTheDeviceRuntime() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        for (asset in listOf(MATH_BRIEF_ASSET, MATH_DETAIL_ASSET)) {
            val text = context.assets.open(asset).bufferedReader().use { it.readText() }
            val blocks = parseLegalMarkdown(text)
            assertTrue("$asset produced ${blocks.size} blocks", blocks.isNotEmpty())
        }
    }

    @Test
    fun theCitationAnchorsSurviveTheDeviceRegexEngine() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val text = context.assets.open(MATH_DETAIL_ASSET).bufferedReader().use { it.readText() }
        val anchors = parseLegalMarkdown(text)
            .filterIsInstance<LegalBlock.Paragraph>()
            .mapNotNull { it.anchor }
        // The bibliography carries one anchor per entry; none of them may have been
        // swallowed by an engine that reads the pattern differently.
        assertTrue("no citation anchors parsed on device", anchors.size >= 15)
    }
}
