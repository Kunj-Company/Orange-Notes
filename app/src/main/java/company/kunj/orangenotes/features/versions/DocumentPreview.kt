package company.kunj.orangenotes.features.versions

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeColors
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.versions.TextDiff.BlockDiff
import company.kunj.orangenotes.features.versions.TextDiff.Op

/** How one rendered block relates to the other document when changes are shown. */
internal enum class Mark { NONE, ADDED, REMOVED }

/** One row of a read-only document: the block plus, in "Show Changes" mode, its diff. */
internal data class PreviewRow(val block: Block, val mark: Mark = Mark.NONE, val segments: List<TextDiff.Segment>? = null, val number: Int = 0)

internal object PreviewRows {
    fun plain(doc: NoteDocument): List<PreviewRow> = number(doc.blocks.map { PreviewRow(it) })

    fun diff(old: NoteDocument, new: NoteDocument): List<PreviewRow> = number(
        TextDiff.documents(old, new).map { d ->
            when (d) {
                is BlockDiff.Same -> PreviewRow(d.block)
                is BlockDiff.Added -> PreviewRow(d.block, Mark.ADDED)
                is BlockDiff.Removed -> PreviewRow(d.block, Mark.REMOVED)
                is BlockDiff.Changed -> PreviewRow(d.block, segments = d.segments)
            }
        }
    )

    /** Fills [PreviewRow.number] for numbered list items (restarts after any non-numbered block, per indent level). */
    private fun number(rows: List<PreviewRow>): List<PreviewRow> {
        val counters = IntArray(NoteDocument.MAX_INDENT + 1)
        return rows.map { r ->
            val b = r.block
            if (b is TextBlock && b.list == ListKind.NUMBER) {
                val lvl = b.indent.coerceIn(0, NoteDocument.MAX_INDENT)
                counters[lvl]++
                for (i in lvl + 1..NoteDocument.MAX_INDENT) counters[i] = 0
                r.copy(number = counters[lvl])
            } else {
                if (!(b is TextBlock && b.list != ListKind.NONE)) counters.fill(0)
                r
            }
        }
    }
}

internal fun insertedBg(c: OrangeColors) = c.green.copy(alpha = if (c.isDark) 0.30f else 0.22f)
internal fun removedBg(c: OrangeColors) = c.red.copy(alpha = if (c.isDark) 0.22f else 0.12f)

internal fun styledText(b: TextBlock, c: OrangeColors): AnnotatedString = buildAnnotatedString {
    append(b.text)
    for (s in b.spans) {
        val start = s.start.coerceIn(0, b.text.length); val end = s.end.coerceIn(start, b.text.length)
        if (start == end) continue
        val style = when (s.type) {
            SpanType.BOLD -> SpanStyle(fontWeight = FontWeight.Bold)
            SpanType.ITALIC -> SpanStyle(fontStyle = FontStyle.Italic)
            SpanType.UNDERLINE -> SpanStyle(textDecoration = TextDecoration.Underline)
            SpanType.STRIKE -> SpanStyle(textDecoration = TextDecoration.LineThrough)
            SpanType.HIGHLIGHT -> SpanStyle(background = c.highlight(s.arg).copy(alpha = 0.3f))
            SpanType.LINK -> SpanStyle(color = c.accent, textDecoration = TextDecoration.Underline)
        }
        addStyle(style, start, end)
    }
}

internal fun diffText(segments: List<TextDiff.Segment>, c: OrangeColors): AnnotatedString = buildAnnotatedString {
    for (s in segments) when (s.op) {
        Op.EQUAL -> append(s.text)
        Op.INSERT -> withStyle(SpanStyle(background = insertedBg(c))) { append(s.text) }
        Op.DELETE -> withStyle(SpanStyle(color = c.red, background = removedBg(c), textDecoration = TextDecoration.LineThrough)) { append(s.text) }
    }
}

/** Renders one block read-only, in the editor's typography. */
@Composable
internal fun PreviewBlock(row: PreviewRow, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val tint = when (row.mark) { Mark.ADDED -> insertedBg(c); Mark.REMOVED -> removedBg(c); Mark.NONE -> Color.Transparent }
    Box(modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(8.dp)).background(tint).padding(horizontal = 8.dp)) {
        when (val b = row.block) {
            is TextBlock -> PreviewParagraph(b, row)
            is TableBlock -> PreviewTable(b, row)
            is AttachmentBlock -> AttachmentChip(b.attachmentId, row.mark == Mark.REMOVED)
            is DividerBlock -> Box(Modifier.fillMaxWidth().padding(vertical = 12.dp).height(1.dp).background(c.separator))
        }
    }
}

@Composable
private fun PreviewParagraph(b: TextBlock, row: PreviewRow) {
    val c = OrangeTheme.colors
    val base = OrangeType.paragraph(b.style)
    val removed = row.mark == Mark.REMOVED
    val text = when {
        row.segments != null -> diffText(row.segments, c)
        else -> styledText(b, c)
    }
    val color = when {
        removed -> c.red
        b.list == ListKind.CHECK && b.checked -> c.secondaryLabel
        else -> c.label
    }
    val style = base.copy(color = color, textDecoration = if (removed) TextDecoration.LineThrough else null)
    Row(
        Modifier.fillMaxWidth().padding(start = (b.indent * 24).dp, top = 3.dp, bottom = 3.dp).height(IntrinsicSize.Min),
        verticalAlignment = Alignment.Top,
    ) {
        if (b.quote) {
            Box(Modifier.width(3.dp).fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(c.gray3))
            Spacer(Modifier.width(10.dp))
        }
        when (b.list) {
            ListKind.NONE -> {}
            ListKind.CHECK -> {
                Box(Modifier.height(with(androidx.compose.ui.platform.LocalDensity.current) { base.lineHeight.toDp() }), contentAlignment = Alignment.Center) {
                    if (b.checked) Box(Modifier.size(22.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, "Checked", tint = c.onAccent, modifier = Modifier.size(15.dp))
                    } else Box(Modifier.size(22.dp).clip(CircleShape).border(1.5.dp, c.gray3, CircleShape))
                }
                Spacer(Modifier.width(10.dp))
            }
            else -> {
                val marker = when (b.list) { ListKind.BULLET -> "•"; ListKind.DASH -> "–"; else -> "${row.number.coerceAtLeast(1)}." }
                Text(marker, style = base.copy(color = if (removed) c.red else c.label), modifier = Modifier.widthIn(min = 22.dp))
                Spacer(Modifier.width(6.dp))
            }
        }
        Text(text.ifEmptyKeepLine(), style = style, modifier = Modifier.weight(1f))
    }
}

private fun AnnotatedString.ifEmptyKeepLine(): AnnotatedString = if (isEmpty()) AnnotatedString(" ") else this

@Composable
private fun PreviewTable(b: TableBlock, row: PreviewRow) {
    val c = OrangeTheme.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(RoundedCornerShape(10.dp)).border(1.dp, c.separator, RoundedCornerShape(10.dp))) {
        if (row.segments != null) {
            // Edited table: show the cell text as one diffed block (cells joined with " | ").
            Text(diffText(row.segments, c), style = OrangeType.callout.copy(color = c.label), modifier = Modifier.padding(10.dp))
            return@Column
        }
        b.rows.forEachIndexed { ri, r ->
            if (ri > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.separator))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                r.forEachIndexed { ci, cell ->
                    if (ci > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(c.separator))
                    Text(
                        cell.text, style = OrangeType.callout.copy(
                            color = if (row.mark == Mark.REMOVED) c.red else c.label,
                            fontWeight = if (ri == 0) FontWeight.SemiBold else null,
                            textDecoration = if (row.mark == Mark.REMOVED) TextDecoration.LineThrough else null,
                        ),
                        modifier = Modifier.weight(1f).heightIn(min = 36.dp).padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachmentChip(attachmentId: String, removed: Boolean) {
    val c = OrangeTheme.colors
    val flow = remember(attachmentId) { AppGraph.repo.observeAttachment(attachmentId) }
    val a by flow.collectAsState(initial = null)
    val att = a
    val (icon, kind) = when (att?.kind) {
        AttachmentKind.IMAGE -> Icons.Outlined.Image to "Photo"
        AttachmentKind.VIDEO -> Icons.Outlined.Movie to "Video"
        AttachmentKind.AUDIO -> Icons.Outlined.Mic to "Audio"
        AttachmentKind.SCAN -> Icons.Outlined.DocumentScanner to "Scanned Document"
        AttachmentKind.DRAWING -> Icons.Outlined.Draw to "Drawing"
        AttachmentKind.FILE -> Icons.Outlined.Description to "File"
        null -> Icons.Outlined.AttachFile to "Attachment"
    }
    val label = when {
        att == null || att.deleted -> "$kind no longer available"
        att.displayName.isNotBlank() && att.kind == AttachmentKind.FILE -> att.displayName
        else -> kind
    }
    Row(
        Modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(50)).background(c.fill).padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, null, tint = if (removed) c.red else c.accent, modifier = Modifier.size(18.dp))
        Text(
            label, style = OrangeType.subheadline, color = if (removed) c.red else c.label, maxLines = 1,
            textDecoration = if (removed) TextDecoration.LineThrough else null,
        )
    }
}
