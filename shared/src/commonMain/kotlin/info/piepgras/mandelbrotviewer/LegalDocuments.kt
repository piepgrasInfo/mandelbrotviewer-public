package info.piepgras.mandelbrotviewer

/**
 * Asset paths under shared/src/androidMain/composeResources/files/legal/, which is generated (not hand-edited) from the
 * Markdown sources in the top-level legal/ directory by scripts/render_legal_docs.py - see that
 * script for why the Markdown subset [parseLegalMarkdown] understands is kept in sync.
 * The documents are reachable from the About screen; the online versions at piepgras.info
 * remain the canonical hosted text with full formatting.
 */
const val PRIVACY_POLICY_ASSET = "legal/privacy-policy.md"
const val TERMS_OF_SERVICE_ASSET = "legal/terms-of-service.md"
/**
 * The MIT License followed by the third-party notices, generated from the repository's
 * LICENSE and THIRD-PARTY-NOTICES.md rather than kept in legal/: those two files are what
 * the published source carries, and this is them, so a build of the app passes the
 * licence on with every copy as the licence itself requires.
 */
const val LICENSE_ASSET = "legal/license.md"
const val PERMISSIONS_ASSET = "legal/permissions.md"

/** Where the source is published; opened from About, never fetched by the app itself. */
const val SOURCE_CODE_URL = "https://github.com/piepgrasInfo/mandelbrotviewer-public"

sealed interface LegalBlock {
    data class Heading1(val text: String) : LegalBlock
    data class Heading2(val text: String) : LegalBlock
    data class Heading3(val text: String) : LegalBlock

    /**
     * A body paragraph. [anchor] is the `#target` an in-text citation can jump to,
     * written in the Markdown as a leading `{#target}` that is stripped from the
     * text; the bibliography entries carry one each, and the citation links point
     * here rather than at the References heading, so a reader lands on the entry
     * they asked for and not ten entries above it.
     */
    data class Paragraph(val text: String, val anchor: String? = null) : LegalBlock
    data class BulletList(val items: List<String>) : LegalBlock
    data class Table(val header: List<String>, val rows: List<List<String>>) : LegalBlock

    /**
     * A bundled image with its caption, from `![caption](asset-path)` — used by the
     * mathematics articles, whose figures live under assets/math/img/. The asset path
     * is relative to the assets root, exactly as it is written in the Markdown.
     */
    data class Image(val asset: String, val caption: String) : LegalBlock

    /**
     * A diagram the app draws and animates rather than a picture it ships, written
     * as `![caption](animation:id)`.
     *
     * The mathematics articles use these where a still cannot do the work: an orbit
     * *is* a sequence, and a figure of one is a figure of its trace with the
     * sequence left to the reader's imagination. [id] names the composable that
     * draws it; an unknown id renders nothing, for the same reason a missing figure
     * does — a caption describing something that is not there is worse than a gap.
     */
    data class Animation(val id: String, val caption: String) : LegalBlock

    /**
     * A photograph of a person, written as `![caption](portrait:asset-path)`.
     *
     * Its own kind rather than an [Image] because it is laid out differently: a
     * portrait shown at the full width of the column would tower over the paragraph
     * that introduces the person, so these are small and sit beside their caption.
     * The caption carries the attribution the licence requires, which is why it is
     * never optional here.
     */
    data class Portrait(val asset: String, val caption: String) : LegalBlock
}

/** The `portrait:` target of a figure line; see [LegalBlock.Portrait]. */
const val PORTRAIT_PREFIX = "portrait:"

/**
 * A leading `{#target}`, the anchor a citation link jumps to; see [LegalBlock.Paragraph.anchor].
 *
 * The closing brace is escaped for a reason that only a device can teach: the
 * JVM's regex engine accepts a bare `}` after a group, so this compiled and every
 * unit test passed — but Android's ICU engine reads `{...}` as a quantifier and
 * throws `PatternSyntaxException` at class init, which took the whole document
 * pipeline down as "This document has not been added to the app yet".
 */
private val ANCHOR = Regex("^\\{#([a-z0-9-]+)\\}\\s*")

/** What [LegalBlock.Animation] ids the app knows how to draw. */
object MathAnimations {
    const val ORBIT = "orbit"
    const val ESCAPE_TO_COLOUR = "escape-to-colour"
    const val PERTURBATION = "perturbation"

    val ALL = listOf(ORBIT, ESCAPE_TO_COLOUR, PERTURBATION)

    /** The `animation:` target of a figure line, or null if it is an ordinary image. */
    fun idOf(target: String): String? = target.removePrefix(PREFIX).takeIf { target.startsWith(PREFIX) }

    const val PREFIX = "animation:"
}

/**
 * Strips inline Markdown formatting (`code`, **bold**, *italics*) from text.
 *
 * Links are deliberately left in place: the references in the mathematics article
 * carry DOIs, and the renderer turns `[label](url)` into something the reader can
 * tap. Everything downstream of this therefore has to expect link markup in the
 * text it is handed — see [LegalInline].
 */
private fun stripInline(text: String): String =
    text
        .replace(Regex("`([^`]+)`"), "$1")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "$1")
        .replace(Regex("(?<!\\*)\\*([^*\\n]+)\\*(?!\\*)"), "$1")

/** Parses "#"/"##"/"###" headings, blank-line paragraphs, "- " bullets (with
 *  continuation lines), markdown tables, "![caption](asset)" images, and strips
 *  inline `code`/`**bold**`/`*italic*`/`[link](url)` markers. A superset of the
 *  subset that scripts/render_legal_docs.py renders to HTML (the script has no
 *  tables or images; the legal documents use neither). */
/**
 * Whether the line at [at] opens a real Markdown table.
 *
 * A leading `|` is not enough on its own, and treating it as enough is what turned
 * the two displayed inequalities of the escape-rule derivation — `|z² + c| ≥ |z|² − |c|`
 * and `|z₁| = |c| > 2` — into five-column tables, with everything after the first
 * cell scrolled off the right-hand edge. An absolute value opens with the same
 * character a table row does, and mathematics writing is full of them.
 *
 * What a table has and an equation has not is the delimiter row: GitHub-flavoured
 * Markdown requires `| --- | --- |` directly under the header, so that is what
 * decides here. Anything else beginning with a pipe is prose, and falls through to
 * the paragraph it is.
 */
private fun opensTable(lines: List<String>, at: Int): Boolean {
    val next = lines.getOrNull(at + 1)?.trim() ?: return false
    if (!next.startsWith("|")) return false
    val cells = next.trim('|').split("|")
    return cells.isNotEmpty() && cells.all { cell ->
        val trimmed = cell.trim()
        trimmed.isNotEmpty() && trimmed.all { it == '-' || it == ':' }
    }
}

fun parseLegalMarkdown(markdown: String): List<LegalBlock> {
    val blocks = mutableListOf<LegalBlock>()
    val lines = markdown.lines()
    val paragraph = mutableListOf<String>()
    val bullets = mutableListOf<String>()
    var i = 0

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            val joined = stripInline(paragraph.joinToString(" "))
            val anchor = ANCHOR.find(joined)?.groupValues?.get(1)
            blocks += LegalBlock.Paragraph(
                text = if (anchor != null) joined.replaceFirst(ANCHOR, "").trim() else joined,
                anchor = anchor,
            )
            paragraph.clear()
        }
    }

    fun flushBullets() {
        if (bullets.isNotEmpty()) {
            blocks += LegalBlock.BulletList(bullets.map { stripInline(it) })
            bullets.clear()
        }
    }

    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.startsWith("![") -> {
                flushParagraph(); flushBullets()
                // A figure on its own line: ![caption](asset path). The caption keeps
                // inline stripping, the path is kept verbatim.
                Regex("!\\[([^\\]]*)\\]\\(([^)]+)\\)").find(trimmed)?.let { match ->
                    val target = match.groupValues[2]
                    val caption = stripInline(match.groupValues[1])
                    val animation = MathAnimations.idOf(target)
                    blocks += when {
                        animation != null -> LegalBlock.Animation(animation, caption)
                        target.startsWith(PORTRAIT_PREFIX) ->
                            LegalBlock.Portrait(target.removePrefix(PORTRAIT_PREFIX), caption)

                        else -> LegalBlock.Image(target, caption)
                    }
                }
            }
            trimmed.startsWith("### ") -> {
                flushParagraph(); flushBullets()
                blocks += LegalBlock.Heading3(stripInline(trimmed.removePrefix("### ")))
            }
            trimmed.startsWith("## ") -> {
                flushParagraph(); flushBullets()
                blocks += LegalBlock.Heading2(stripInline(trimmed.removePrefix("## ")))
            }
            trimmed.startsWith("# ") -> {
                flushParagraph(); flushBullets()
                blocks += LegalBlock.Heading1(stripInline(trimmed.removePrefix("# ")))
            }
            trimmed.startsWith("|") && opensTable(lines, i) -> {
                flushParagraph(); flushBullets()
                val tableLines = mutableListOf<String>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    tableLines.add(lines[i].trim())
                    i++
                }
                // Cells get the same inline treatment as a paragraph: the third-party
                // notices' tables name libraries in `code`, and without this the
                // backticks reached the screen.
                val parsed = tableLines.map { row ->
                    row.trim().trim('|').split("|").map { stripInline(it.trim()) }
                }
                // Skip separator row (| --- | --- |)
                val header = parsed.firstOrNull().orEmpty()
                val body = parsed.drop(1).filter { row ->
                    row.isNotEmpty() && !row.all { it.all { c -> c in "-: " } }
                }
                if (header.isNotEmpty()) {
                    blocks += LegalBlock.Table(header, body)
                }
                continue
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                flushParagraph()
                val first = trimmed.substring(2)
                val item = mutableListOf(first)
                i++
                while (i < lines.size && (lines[i].startsWith("  ") || lines[i].startsWith("\t")) && lines[i].isNotBlank()) {
                    item.add(lines[i].trim())
                    i++
                }
                bullets += item.joinToString(" ")
                continue
            }
            trimmed.isEmpty() -> {
                flushParagraph(); flushBullets()
            }
            else -> paragraph += trimmed
        }
        i++
    }
    flushParagraph()
    flushBullets()
    return blocks
}
