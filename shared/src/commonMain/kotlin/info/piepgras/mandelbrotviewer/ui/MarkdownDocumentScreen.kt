@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.logWarning
import org.jetbrains.compose.resources.StringResource
import info.piepgras.mandelbrotviewer.resources.*
import info.piepgras.mandelbrotviewer.readDocument
import info.piepgras.mandelbrotviewer.readFigure
import androidx.compose.ui.backhandler.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import info.piepgras.mandelbrotviewer.LegalBlock
import info.piepgras.mandelbrotviewer.parseLegalMarkdown
import kotlinx.coroutines.launch

/**
 * Renders one of the bundled Markdown documents — the legal texts and the
 * mathematics articles alike.
 *
 * The Markdown under assets/legal/ is generated from the sources in legal/ by
 * scripts/render_legal_docs.py, so the app and the hosted pages cannot drift
 * apart; the mathematics articles under assets/math/ are hand-written and have
 * no hosted twin. If an asset has not been generated or added yet the screen
 * says so rather than crashing — the alternative would be an app that cannot
 * be run until every document is in place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MarkdownDocumentScreen(
    asset: String,
    titleRes: StringResource,
    onBack: () -> Unit,
) {
    // Read from Compose resources, which is a suspend call: the text arrives a frame after
    // the screen. Until then there is nothing to show - not the "missing" message, which
    // would flash for a document that is there.
    val loaded by produceState<List<LegalBlock>?>(initialValue = null, asset) {
        value = runCatching { parseLegalMarkdown(readDocument(asset)) }.getOrElse {
            // A document that renders blank is the worst failure this screen can
            // have, and a silent catch made it undiagnosable - this line exists
            // because it once took an emulator session to find out what threw.
            logWarning("DocumentScreen", "could not load $asset", it)
            emptyList()
        }
    }
    val blocks = loaded.orEmpty()

    // The figure the reader has tapped, shown full size. rememberSaveable so the
    // overlay survives a rotation the same way the screen beneath it now does.
    var zoomedAsset by rememberSaveable { mutableStateOf<String?>(null) }

    // A followed citation, and the place in the document to come back to. Back from
    // the bibliography is the one back gesture this screen owns; back from anywhere
    // else leaves the screen, as the app's back stack expects.
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var followedCitation by rememberSaveable { mutableStateOf<String?>(null) }
    var returnIndex by rememberSaveable { mutableStateOf(-1) }

    fun followCitation(anchor: String) {
        val target = blocks.indexOfFirst { (it as? LegalBlock.Paragraph)?.anchor == anchor }
        if (target < 0) return
        // The first jump remembers where it came from; a second citation followed
        // from the bibliography keeps the first way back, so one back returns to
        // the reading spot and not to an entry in the reference list.
        if (followedCitation == null) returnIndex = listState.firstVisibleItemIndex
        followedCitation = anchor
        scope.launch { listState.scrollToItem(target) }
    }

    BackHandler(enabled = followedCitation != null) {
        val backTo = returnIndex
        followedCitation = null
        returnIndex = -1
        scope.launch { listState.scrollToItem(backTo) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(titleRes)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.action_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        if (loaded == null) {
            // Still reading.
        } else if (blocks.isEmpty()) {
            Text(
                text = stringResource(Res.string.document_missing),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(padding).padding(20.dp),
            )
            return@Scaffold
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp),
        ) {
            items(blocks.size) { index ->
                LegalBlockView(
                    block = blocks[index],
                    onImageClick = { zoomedAsset = it },
                    onCitation = ::followCitation,
                )
            }
        }
    }

    zoomedAsset?.let { assetPath ->
        FigureOverlay(asset = assetPath, onDismiss = { zoomedAsset = null })
    }
}

/**
 * A tapped figure, as large as it can be. Back and tap both close it, because a
 * reader who has just read a caption has only one wish: back to the text.
 */
@Composable
private fun FigureOverlay(asset: String, onDismiss: () -> Unit) {
    // Null while the figure is read (a frame or two); a figure that cannot be read closes
    // the overlay, as it did when the read was synchronous.
    val figure = produceState<Result<ImageBitmap>?>(initialValue = null, asset) {
        value = runCatching { readFigure(asset) }
    }.value ?: return
    val bitmap = figure.getOrNull()
    if (bitmap == null) {
        onDismiss()
        return
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.92f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onDismiss),
            )
        }
    }
}

@Composable
private fun LegalBlockView(
    block: LegalBlock,
    onImageClick: (String) -> Unit,
    onCitation: (String) -> Unit,
) {
    when (block) {
        is LegalBlock.Heading1 -> Text(
            text = block.text,
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        is LegalBlock.Heading2 -> Text(
            text = block.text,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
        )

        is LegalBlock.Heading3 -> Text(
            text = block.text,
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
        )

        is LegalBlock.Paragraph -> Text(
            text = inlineText(block.text, onCitation),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(vertical = 4.dp),
        )

        is LegalBlock.BulletList -> Column(modifier = Modifier.padding(vertical = 4.dp)) {
            for (item in block.items) {
                Row {
                    Text("•  ", style = MaterialTheme.typography.bodyMedium)
                    Text(inlineText(item, onCitation), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        is LegalBlock.Table -> DocumentTable(block)

        is LegalBlock.Image -> DocumentImage(block, onImageClick)

        is LegalBlock.Animation -> MathAnimation(block)

        is LegalBlock.Portrait -> DocumentPortrait(block, onImageClick)
    }
}

/**
 * A table, fitted to the column rather than scrolled sideways.
 *
 * It used to lay every cell out at a fixed 160.dp and put the whole thing in a
 * horizontal scroller, which was fine for the numeric tables it was written for and
 * wrong for the figures table, whose last column carries the attribution a
 * photograph's licence requires — and which was therefore off the right-hand edge,
 * where nobody would look for it.
 *
 * Columns are weighted by the longest thing in them, clamped so that one long cell
 * cannot squeeze the others to nothing, and text wraps. Every table in these
 * documents has three columns or fewer, which is what makes fitting them possible.
 */
private val LINK_TEXT = Regex("\\[([^\\]]+)]\\([^)]*\\)")

@Composable
private fun DocumentTable(block: LegalBlock.Table) {
    val columns = maxOf(block.header.size, block.rows.maxOfOrNull { it.size } ?: 0)
    if (columns == 0) return
    val weights = remember(block) {
        val longest = IntArray(columns)
        for (row in listOf(block.header) + block.rows) {
            row.forEachIndexed { i, cell ->
                // Measured as it will be *read*: a link contributes its label, not the
                // URL behind it, and the attribution cells are mostly URL.
                if (i < columns) longest[i] = maxOf(longest[i], LINK_TEXT.replace(cell, "$1").length)
            }
        }
        // Square-rooted so that one column needing three times the words does not take
        // three times the width and wrap the others down the middle of a word.
        val roots = longest.map { kotlin.math.sqrt(it.toFloat().coerceAtLeast(1f)) }
        val total = roots.sum().coerceAtLeast(0.001f)
        roots.map { (it / total * columns).coerceIn(0.6f, 1.8f) }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            block.header.forEachIndexed { i, cell ->
                Text(
                    text = cell,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(weights[i]).padding(end = 8.dp, bottom = 4.dp),
                )
            }
        }
        HorizontalDivider()
        for (row in block.rows) {
            Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                row.forEachIndexed { i, cell ->
                    Text(
                        text = inlineText(cell),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(weights.getOrElse(i) { 1f }).padding(end = 8.dp),
                    )
                }
            }
        }
    }
}

/**
 * A photograph of one of the people in the history, beside the line that credits it.
 *
 * Small and left-aligned rather than full width: the portraits are documentary, not
 * illustrative, and a face blown up to the column width would outshout the paragraph
 * that introduces the person. The caption is set beside it and carries the
 * attribution the photograph's licence requires — see the Figures table in the
 * article, which lists every one with its source and licence.
 */
@Composable
private fun DocumentPortrait(block: LegalBlock.Portrait, onOpen: (String) -> Unit) {
    val bitmap = produceState<ImageBitmap?>(initialValue = null, block.asset) {
        value = runCatching { readFigure(block.asset) }.getOrNull()
    }.value
    if (bitmap == null) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = block.caption.ifBlank { null },
            // Fit, not Crop. One of these photographs has two people in it, and a
            // centre crop cut one of them in half; and cropping somebody else's
            // photograph is a modification, which is not what "scaled to ship" means.
            // A fixed box with the whole picture inside it keeps the captions aligned
            // whatever shape the original is.
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(8.dp))
                // A face is exactly what a reader might want a closer look at, and
                // the photograph behind it is higher-resolution than the column shows.
                .clickable { onOpen(block.asset) },
        )
        Text(
            text = block.caption,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 12.dp),
        )
    }
}

/**
 * A bundled figure. The bitmap is decoded once per asset; at screen width the
 * figures (900 px across, generated by scripts/MathFigures.java) show at roughly
 * their native resolution on a phone.
 */
@Composable
private fun DocumentImage(block: LegalBlock.Image, onOpen: (String) -> Unit) {
    val bitmap = produceState<ImageBitmap?>(initialValue = null, block.asset) {
        value = runCatching { readFigure(block.asset) }.getOrNull()
    }.value
    // A missing or undecodable figure is skipped rather than announced: the caption
    // would describe something the reader cannot see, which is worse than a gap.
    if (bitmap == null) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
    ) {
        Image(
            bitmap = bitmap,
            contentDescription = block.caption.ifBlank { null },
            contentScale = ContentScale.FillWidth,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                // Tap to read the detail: the article's figures are legible inline and
                // worth the whole screen when a plot's axis labels are the point.
                .clickable { onOpen(block.asset) },
        )
        if (block.caption.isNotBlank()) {
            Text(
                text = block.caption,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}
