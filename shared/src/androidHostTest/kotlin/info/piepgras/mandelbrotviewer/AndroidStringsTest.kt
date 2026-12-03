package info.piepgras.mandelbrotviewer

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/**
 * The app's strings live in Compose resources (commonMain/composeResources), read by the
 * shared UI on both platforms. A few also exist as Android resources (androidMain/res),
 * because Android shows them outside the Compose UI: the launcher label and the export
 * notification. Those copies must say exactly what the originals say, in every language,
 * or the notification and the screen describe the same export in different words.
 */
class AndroidStringsTest {

    private val src = File(System.getProperty("shared.src") ?: error("shared.src is not set - see shared/build.gradle.kts"))
    private val languages = listOf("values", "values-de", "values-ru")

    private fun read(file: File): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val out = linkedMapOf<String, String>()
        val strings = doc.getElementsByTagName("string")
        for (i in 0 until strings.length) {
            val e = strings.item(i) as Element
            out[e.getAttribute("name")] = e.textContent
        }
        val plurals = doc.getElementsByTagName("plurals")
        for (i in 0 until plurals.length) {
            val e = plurals.item(i) as Element
            val items = e.getElementsByTagName("item")
            for (j in 0 until items.length) {
                val item = items.item(j) as Element
                out[e.getAttribute("name") + "#" + item.getAttribute("quantity")] = item.textContent
            }
        }
        return out
    }

    /** What aapt makes of a string: escapes undone, whitespace collapsed; %% is % once formatted. */
    private fun asAndroidShowsIt(raw: String): String =
        raw.replace("\\'", "'").replace("\\\"", "\"").replace(Regex("\\s+"), " ").trim().replace("%%", "%")

    @Test
    fun `every Android string is the same as its Compose original, in every language`() {
        for (lang in languages) {
            val android = read(File(src, "androidMain/res/$lang/strings.xml"))
            val compose = read(File(src, "commonMain/composeResources/$lang/strings.xml"))
            assertTrue("$lang: no Android strings found", android.isNotEmpty())
            for ((name, raw) in android) {
                val original = compose[name]
                assertTrue("$lang/$name is an Android string with no Compose original", original != null)
                assertEquals("$lang/$name", original, asAndroidShowsIt(raw))
            }
        }
    }

    @Test
    fun `every string exists in all three languages`() {
        val keys = languages.associateWith { read(File(src, "commonMain/composeResources/$it/strings.xml")).keys.map { k -> k.substringBefore('#') }.toSet() }
        val english = keys.getValue("values")
        for (lang in languages.drop(1)) {
            assertEquals("$lang lacks strings English has", emptySet<String>(), english - keys.getValue(lang))
            assertEquals("$lang has strings English lacks", emptySet<String>(), keys.getValue(lang) - english)
        }
    }

    @Test
    fun `compose strings carry no Android escapes`() {
        // Compose resources are taken literally: an escape written for aapt shows on screen.
        for (lang in languages) {
            for ((name, text) in read(File(src, "commonMain/composeResources/$lang/strings.xml"))) {
                assertTrue("$lang/$name has \\' - write the apostrophe", !text.contains("\\'"))
                assertTrue("$lang/$name has %% - write a single %", !text.contains("%%"))
            }
        }
    }
}
