package info.piepgras.mandelbrotviewer.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink

/** `[label](url)`, the one piece of inline Markdown that survives to the screen. */
private val LINK = Regex("\\[([^\\]]+)]\\((https?://[^)\\s]+|#[^)\\s]+)\\)")

/**
 * Turns the text of a document block into something with working links in it.
 *
 * Two kinds of link, two destinations. An `http`/`https` target is handed to Android,
 * which gives it to whichever browser the user has — the DOIs of the references, and
 * the licences of the photographs in the figures table.
 * A `#target` stays inside the document: it is a citation, and tapping it jumps to
 * the bibliography entry it names through [onCitation]. Without the callback the
 * citation still renders, as its label, and goes nowhere — the tables, which have
 * no citations of their own, pass none.
 *
 * **Opening a page is not going online.** The app holds no `INTERNET` permission
 * and cannot fetch anything; opening a page and fetching one are different acts,
 * and the one it does is the same hand-off as a share sheet. The privacy policy
 * and the permissions document both say so, because a reader is entitled to know
 * that tapping a citation leaves the app.
 *
 * Only those two target kinds are linked. Anything else — a relative path, a
 * `file://`, something malformed — renders as its label and goes nowhere, so a
 * mistake in a document can never become an intent to somewhere unexpected.
 */
@Composable
fun inlineText(text: String, onCitation: ((String) -> Unit)? = null): AnnotatedString {
    val linkStyle = TextLinkStyles(
        style = SpanStyle(
            color = MaterialTheme.colorScheme.primary,
            textDecoration = TextDecoration.Underline,
        ),
    )
    return buildAnnotatedString {
        var at = 0
        for (match in LINK.findAll(text)) {
            val target = match.groupValues[2]
            append(text.substring(at, match.range.first))
            if (target.startsWith("#") && onCitation != null) {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = target.removePrefix("#"),
                        styles = linkStyle,
                    ) { onCitation(target.removePrefix("#")) },
                ) {
                    append(match.groupValues[1])
                }
            } else if (target.startsWith("#")) {
                // A citation with nobody listening: its label, but tappable nothing.
                append(match.groupValues[1])
            } else {
                withLink(LinkAnnotation.Url(target, styles = linkStyle)) {
                    append(match.groupValues[1])
                }
            }
            at = match.range.last + 1
        }
        append(text.substring(at))
    }
}
