package info.piepgras.mandelbrotviewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The in-app Licence document is generated, not written: scripts/render_legal_docs.py
 * builds it from the repository's LICENSE and THIRD-PARTY-NOTICES.md. It is the copy of
 * the MIT notice that every installed app carries - the licence's one condition - so it
 * must not drift from the file it comes from. And it must open nothing: the privacy
 * policy lists every link in the app, and this document is deliberately not among them.
 */
class LicenceDocumentTest {

    private fun dir(property: String) = File(
        System.getProperty(property)
            ?: error("$property is not set - see tasks.withType<Test> in shared/build.gradle.kts"),
    )

    private val repoRoot = dir("app.repoRoot")
    private val shipped = File(dir("app.androidFiles"), LICENSE_ASSET)

    @Test
    fun `the shipped licence is the repository's licence, word for word`() {
        val licence = File(repoRoot, "LICENSE").readText().trim()
        val title = licence.lineSequence().first()
        val body = licence.substringAfter("\n").trim()
        assertTrue(
            "assets/$LICENSE_ASSET does not start with LICENSE - re-run scripts/render_legal_docs.py",
            shipped.readText().startsWith("# $title\n\n$body\n"),
        )
    }

    @Test
    fun `it carries every third-party notice, and opens nothing`() {
        val blocks = parseLegalMarkdown(shipped.readText())
        assertEquals(LegalBlock.Heading1("MIT License"), blocks.first())

        val noticeHeadings = File(repoRoot, "THIRD-PARTY-NOTICES.md").readLines()
            .filter { it.startsWith("#") }
            .map { it.trimStart('#').trim() }
        val shippedHeadings = blocks.mapNotNull {
            (it as? LegalBlock.Heading2)?.text ?: (it as? LegalBlock.Heading3)?.text
        }
        assertEquals(
            "assets/$LICENSE_ASSET is behind THIRD-PARTY-NOTICES.md - re-run scripts/render_legal_docs.py",
            noticeHeadings,
            shippedHeadings,
        )

        assertFalse(
            "a link survived into the licence document, which would make it a fourth kind of link",
            blocks.joinToString("\n").contains("]("),
        )
    }
}
