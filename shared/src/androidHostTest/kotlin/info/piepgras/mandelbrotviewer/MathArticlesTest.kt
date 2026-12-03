package info.piepgras.mandelbrotviewer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Holds the mathematics articles to the markdown subset [parseLegalMarkdown]
 * renders. Parsing the shipped assets rather than a sample means a construct
 * the parser cannot show - a code fence, a footnote marker it eats, a table
 * with unbalanced columns - fails here instead of shipping as a blank or
 * mangled screen.
 */
class MathArticlesTest {

    private fun asset(name: String): File {
        val dir = System.getProperty("app.assets")
            ?: error("app.assets is not set - see tasks.withType<Test> in shared/build.gradle.kts")
        return File(dir, name).also { assertTrue("no asset at $it", it.isFile) }
    }

    @Test
    fun `both articles parse into blocks`() {
        for (name in listOf(MATH_BRIEF_ASSET, MATH_DETAIL_ASSET)) {
            val blocks = parseLegalMarkdown(asset(name).readText())
            assertTrue("$name produced no blocks", blocks.isNotEmpty())
            assertTrue("$name starts with a top heading", blocks.first() is LegalBlock.Heading1)
            assertTrue("$name has section headings", blocks.any { it is LegalBlock.Heading2 })
        }
    }

    @Test
    fun `the detailed article carries its sections, figures and references`() {
        val blocks = parseLegalMarkdown(asset(MATH_DETAIL_ASSET).readText())
        assertTrue("no level-3 headings", blocks.any { it is LegalBlock.Heading3 })
        val headings = blocks.filterIsInstance<LegalBlock.Heading2>().map { it.text }
        for (section in listOf("Figures", "References")) {
            assertTrue("$section section missing", headings.any { it.startsWith(section) })
        }
        // The Notes section is gone by design: asides were folded into the text they
        // qualified or dropped, so a stray superscript-led paragraph means an edit
        // reintroduced the old apparatus the renderer cannot jump to.
        assertTrue("the Notes section is back", headings.none { it.startsWith("Notes") })
        val strayNotes = blocks.filterIsInstance<LegalBlock.Paragraph>()
            .filter { it.text.firstOrNull()?.let { c -> c in "¹²³⁴⁵⁶⁷⁸⁹" } == true }
        assertTrue("superscript note paragraphs left behind", strayNotes.isEmpty())
    }

    @Test
    fun `citations are Harvard and linked, and nothing numeric is left`() {
        val text = parseLegalMarkdown(asset(MATH_DETAIL_ASSET).readText())
            .filterIsInstance<LegalBlock.Paragraph>()
            .joinToString(" ") { it.text }
        // The old apparatus was [1]..[17] pointing at footnotes. Author-date now.
        val numeric = Regex("\\[\\d+]").findAll(text).map { it.value }.toList()
        assertTrue("numeric citation markers left behind: $numeric", numeric.isEmpty())
        for (expected in listOf(
            "(Brooks & Matelski, 1981)", "(Mandelbrot, 1980, 1982)", "(Douady & Hubbard, 1982",
            "(Shishikura, 1998)", "(Tan Lei, 1990)", "(Ewing & Schober, 1992)", "(Yoccoz, 1994)",
        )) {
            assertTrue("missing Harvard citation $expected", text.contains(expected))
        }
    }

    @Test
    fun `every citation link lands on a reference entry's anchor`() {
        val blocks = parseLegalMarkdown(asset(MATH_DETAIL_ASSET).readText())
        val text = blocks.filterIsInstance<LegalBlock.Paragraph>().joinToString(" ") { it.text }
        val anchors = blocks.filterIsInstance<LegalBlock.Paragraph>().mapNotNull { it.anchor }.toSet()
        val targets = Regex("\\]\\(#([a-z0-9-]+)\\)").findAll(text).map { it.groupValues[1] }.toList()
        assertTrue("the text carries no citation links", targets.isNotEmpty())
        val unresolved = targets.filter { it !in anchors }
        assertTrue("citation links with nowhere to land: $unresolved", unresolved.isEmpty())
        // And the other way: a reference nobody cites is a reference to wonder about.
        val cited = targets.toSet()
        val uncited = anchors - cited
        assertTrue("reference entries no citation points at: $uncited", uncited.isEmpty())
    }

    @Test
    fun `every author cited in the text is in the reference list`() {
        val blocks = parseLegalMarkdown(asset(MATH_DETAIL_ASSET).readText())
        // The reference list is everything after its heading; the anchors ride along
        // with the paragraphs and are stripped from the text itself.
        val referencesStart = blocks.indexOfFirst {
            (it as? LegalBlock.Heading2)?.text == "References"
        }
        assertTrue("the References heading did not parse", referencesStart >= 0)
        val references = blocks.drop(referencesStart)
            .filterIsInstance<LegalBlock.Paragraph>()
            .joinToString("\n") { it.text }
        assertTrue("the reference list did not parse", references.length > 500)
        for (author in listOf(
            "Brooks", "Dewdney", "Douady", "Ewing", "Fatou", "Julia", "Mandelbrot",
            "Martin", "Peitgen", "Shishikura", "Tan Lei", "Yoccoz", "Zhuoran",
        )) {
            assertTrue("$author is cited but has no reference entry", references.contains(author))
        }
    }

    @Test
    fun `every portrait is credited in the figures table and ships`() {
        val blocks = parseLegalMarkdown(asset(MATH_DETAIL_ASSET).readText())
        val portraits = blocks.filterIsInstance<LegalBlock.Portrait>()
        assertTrue("the article carries no portraits", portraits.isNotEmpty())

        val assetsRoot = asset(MATH_BRIEF_ASSET).parentFile!!.parentFile!!
        for (portrait in portraits) {
            assertTrue(
                "portrait asset ${portrait.asset} is not bundled",
                File(assetsRoot, portrait.asset).isFile,
            )
            // A licence that requires attribution is not satisfied by a caption that
            // forgets to give it.
            assertTrue(
                "${portrait.asset} has no credit in its caption",
                portrait.caption.contains("Wikimedia Commons"),
            )
        }

        // And the table has to account for each of them by name.
        val table = blocks.filterIsInstance<LegalBlock.Table>()
            .firstOrNull { it.header.firstOrNull() == "Figure" }
        assertTrue("the figures table is missing", table != null)
        val sources = table!!.rows.joinToString(" ") { it.joinToString(" ") }
        assertTrue("the table credits no licence", sources.contains("CC BY-SA"))
        assertTrue("the table does not name the app's engine as its own source", sources.contains("the app"))
        assertTrue(
            "the table claims 'own work' rather than saying what drew the figures",
            !sources.contains("Own work"),
        )
    }

    @Test
    fun `the worked example table comes through whole`() {
        val blocks = parseLegalMarkdown(asset(MATH_DETAIL_ASSET).readText())
        val orbitTable = blocks.filterIsInstance<LegalBlock.Table>()
            .firstOrNull { it.header.first() == "n" }
            ?: error("the orbit table did not parse as a table")
        assertEquals(listOf("n", "zₙ", "magnitude"), orbitTable.header)
        assertEquals("the orbit table lost rows", 14, orbitTable.rows.size)
        assertEquals("the escape step is the last row", "3666341", orbitTable.rows.last().last())
    }

    @Test
    fun `the figures parse as images and every one ships`() {
        val blocks = parseLegalMarkdown(asset(MATH_DETAIL_ASSET).readText())
        val figures = blocks.filterIsInstance<LegalBlock.Image>()
        assertTrue("the article carries no figures", figures.size >= 6)
        assertTrue(
            "figure captions lost their numbering",
            figures.all { it.caption.startsWith("Figure ") },
        )
        // Figure paths in the Markdown are relative to the assets root, matching
        // how the app opens them: context.assets.open(asset).
        val assetsRoot = asset(MATH_BRIEF_ASSET).parentFile!!.parentFile!!
        for (figure in figures) {
            assertTrue(
                "figure asset ${figure.asset} is not bundled",
                File(assetsRoot, figure.asset).isFile,
            )
        }
    }

    @Test
    fun `footnote markers survive inline stripping`() {
        val blocks = parseLegalMarkdown(
            """
            Body text with a marker [3] in it.

            [3] The note itself.
            """.trimIndent(),
        )
        assertEquals(2, blocks.size)
        val paragraph = blocks[0] as LegalBlock.Paragraph
        assertTrue("the marker was stripped from body text", paragraph.text.contains("[3]"))
        val note = blocks[1] as LegalBlock.Paragraph
        assertTrue("the note lost its marker", note.text.startsWith("[3] The note"))
    }

    @Test
    fun `image lines become image blocks`() {
        val blocks = parseLegalMarkdown(
            """
            Text before.

            ![A caption](math/img/overview.png)

            Text after.
            """.trimIndent(),
        )
        val image = blocks.filterIsInstance<LegalBlock.Image>().single()
        assertEquals("math/img/overview.png", image.asset)
        assertEquals("A caption", image.caption)
    }
    @Test
    fun `animated figures parse as animations, not as missing images`() {
        // `animation:` targets must never reach the image loader: it would look for a
        // bundled file called "animation:orbit", not find it, and silently drop the
        // figure - leaving a gap where the article promised a moving diagram.
        val blocks = parseLegalMarkdown("![A caption](animation:orbit)")
        val animation = blocks.filterIsInstance<LegalBlock.Animation>().single()
        assertEquals(MathAnimations.ORBIT, animation.id)
        assertEquals("A caption", animation.caption)
        assertTrue(blocks.filterIsInstance<LegalBlock.Image>().isEmpty())
    }

    @Test
    fun `every animation the articles ask for is one the app can draw`() {
        // An id the app does not know renders nothing at all, so a typo here would be
        // an invisible hole in the article rather than an error anybody notices.
        for (article in listOf(MATH_BRIEF_ASSET, MATH_DETAIL_ASSET)) {
            val animations = parseLegalMarkdown(asset(article).readText())
                .filterIsInstance<LegalBlock.Animation>()
            assertTrue("$article has no animated figures", animations.isNotEmpty())
            for (animation in animations) {
                assertTrue(
                    "$article asks for an animation the app cannot draw: ${animation.id}",
                    animation.id in MathAnimations.ALL,
                )
            }
        }
    }

    @Test
    fun `both articles explain what an orbit is and animate one`() {
        // The thing the articles exist to convey. A still cannot show a sequence, so
        // each article has to carry the moving one.
        for (article in listOf(MATH_BRIEF_ASSET, MATH_DETAIL_ASSET)) {
            val blocks = parseLegalMarkdown(asset(article).readText())
            val text = blocks.filterIsInstance<LegalBlock.Paragraph>().joinToString(" ") { it.text }
            assertTrue("$article never says what an orbit is", text.contains("orbit"))
            assertTrue(
                "$article does not animate an orbit",
                blocks.filterIsInstance<LegalBlock.Animation>().any { it.id == MathAnimations.ORBIT },
            )
        }
    }

    @Test
    fun `references keep their DOI links so they can be opened`() {
        val blocks = parseLegalMarkdown(asset(MATH_DETAIL_ASSET).readText())
        val text = blocks.filterIsInstance<LegalBlock.Paragraph>().joinToString(" ") { it.text }
        val links = Regex("\\[([^\\]]+)]\\((https://doi\\.org/[^)\\s]+)\\)").findAll(text).toList()
        assertTrue("the references carry no openable DOI", links.size >= 4)
        for (link in links) {
            // The label is the DOI and the target is that DOI at doi.org: a link whose
            // text and destination disagree is the one kind a reader cannot check.
            assertEquals("https://doi.org/${link.groupValues[1]}", link.groupValues[2])
        }
    }

    @Test
    fun `link markup survives parsing but other inline markers do not`() {
        val blocks = parseLegalMarkdown("A **bold** word, `code`, and [a link](https://doi.org/10.1/2).")
        val paragraph = blocks.filterIsInstance<LegalBlock.Paragraph>().single()
        assertTrue("links must reach the renderer", paragraph.text.contains("[a link](https://doi.org/10.1/2)"))
        assertTrue("bold markers should be stripped", !paragraph.text.contains("**"))
        assertTrue("code markers should be stripped", !paragraph.text.contains("`"))
    }
    @Test
    fun `an equation beginning with an absolute value is not a table`() {
        // The bug this pins: |z² + c| opens with the same character a table row does,
        // so the parser took the escape-rule derivation for a five-column table and
        // scrolled everything past the first cell off the right-hand edge.
        val blocks = parseLegalMarkdown(
            """
            The triangle inequality gives

            |z² + c| ≥ |z|² − |c|

            and from this one line the whole criterion follows.
            """.trimIndent(),
        )
        assertTrue("an equation must not become a table", blocks.filterIsInstance<LegalBlock.Table>().isEmpty())
        val equation = blocks.filterIsInstance<LegalBlock.Paragraph>()
            .firstOrNull { it.text.startsWith("|z²") }
        assertEquals("|z² + c| ≥ |z|² − |c|", equation?.text)
    }

    @Test
    fun `a paragraph that merely opens with an absolute value stays whole`() {
        val blocks = parseLegalMarkdown(
            """
            |z₁| = |c| > 2, and the bound above gives |z₂| ≥ |c|² − |c|
            — the orbit is already growing.
            """.trimIndent(),
        )
        val paragraph = blocks.filterIsInstance<LegalBlock.Paragraph>().single()
        assertTrue("the equation was cut up", paragraph.text.startsWith("|z₁| = |c| > 2"))
        assertTrue("the sentence lost its tail", paragraph.text.endsWith("already growing."))
    }

    @Test
    fun `a real table still parses, delimiter row and all`() {
        val blocks = parseLegalMarkdown(
            """
            | n | zₙ | magnitude |
            | --- | --- | --- |
            | 1 | −1.6200 + 0.0280i | 1.6202 |
            | 2 | 1.0036 − 0.0627i | 1.0056 |
            """.trimIndent(),
        )
        val table = blocks.filterIsInstance<LegalBlock.Table>().single()
        assertEquals(listOf("n", "zₙ", "magnitude"), table.header)
        assertEquals(2, table.rows.size)
        assertEquals(listOf("1", "−1.6200 + 0.0280i", "1.6202"), table.rows[0])
    }

    @Test
    fun `table cells lose inline markers but keep their links`() {
        // A cell is read like a paragraph. The third-party notices name libraries in
        // `code`, and the backticks used to reach the screen; the figures table's
        // licence links have to survive the same treatment.
        val table = parseLegalMarkdown(
            """
            | Component | Licence |
            | --- | --- |
            | `kotlinx.coroutines` and **Compose** | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) |
            """.trimIndent(),
        ).filterIsInstance<LegalBlock.Table>().single()
        assertEquals(
            listOf("kotlinx.coroutines and Compose", "[CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)"),
            table.rows.single(),
        )
    }

    @Test
    fun `no equation in the shipped articles has been eaten by the table parser`() {
        // Every line of these documents that opens with a pipe is either a genuine
        // table row or an absolute value; this is the guard that they keep being told
        // apart as the articles are edited.
        for (article in listOf(MATH_BRIEF_ASSET, MATH_DETAIL_ASSET)) {
            val blocks = parseLegalMarkdown(asset(article).readText())
            for (table in blocks.filterIsInstance<LegalBlock.Table>()) {
                assertTrue(
                    "$article: a table with one row of header and nothing under it is an equation misread",
                    table.rows.isNotEmpty(),
                )
                assertTrue(
                    "$article: '${table.header.joinToString(" | ")}' does not look like a table header",
                    table.header.none { it.contains("≥") || it.contains("≤") },
                )
            }
        }
    }
}
