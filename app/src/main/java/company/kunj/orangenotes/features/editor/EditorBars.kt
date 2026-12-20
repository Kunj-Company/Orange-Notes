package company.kunj.orangenotes.features.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.outlined.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.BorderColor
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FormatBold
import androidx.compose.material.icons.outlined.FormatItalic
import androidx.compose.material.icons.outlined.FormatListNumbered
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material.icons.outlined.FormatStrikethrough
import androidx.compose.material.icons.outlined.FormatUnderlined
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.model.HighlightColors
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.ui.GlassCapsule
import company.kunj.orangenotes.core.ui.GlassCapsuleItem
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType

/** Dashed-list glyph (no Material icon matches SF Symbols' list.dash). */
internal val DashListIcon: ImageVector by lazy {
    ImageVector.Builder("DashList", 24.dp, 24.dp, 24f, 24f).apply {
        for (y in listOf(7f, 12f, 17f)) {
            path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, pathFillType = PathFillType.NonZero) {
                moveTo(4f, y); lineTo(6.5f, y)
                moveTo(10f, y); lineTo(20f, y)
            }
        }
    }.build()
}

// =========================================================================================
// Top bar
// =========================================================================================

@Composable
internal fun EditorTopBar(
    modifier: Modifier, editing: Boolean, showContentActions: Boolean, canUndo: Boolean, canRedo: Boolean,
    /** null = not a locked note; true = locked note currently open (shows the open padlock to re-lock). */
    lockOpen: Boolean?,
    onBack: () -> Unit, onUndo: () -> Unit, onRedo: () -> Unit, onShare: () -> Unit, onMore: () -> Unit, onLock: () -> Unit, onDone: () -> Unit,
    /** Replaces the Back button (tablet split view). */
    leading: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (leading != null) leading() else GlassIconButton(Icons.Rounded.ArrowBackIosNew, "Back", onBack)
        Spacer(Modifier.weight(1f))
        if (showContentActions) {
            if (editing && lockOpen == null) {
                GlassCapsule {
                    GlassCapsuleItem(Icons.AutoMirrored.Outlined.Undo, "Undo", onUndo, enabled = canUndo)
                    GlassCapsuleItem(Icons.AutoMirrored.Outlined.Redo, "Redo", onRedo, enabled = canRedo)
                }
                Spacer(Modifier.width(8.dp))
            }
            GlassCapsule {
                if (lockOpen != null) GlassCapsuleItem(if (lockOpen) Icons.Outlined.LockOpen else Icons.Outlined.Lock, "Lock now", onLock)
                GlassCapsuleItem(Icons.Outlined.IosShare, "Share", onShare)
                GlassCapsuleItem(Icons.Rounded.MoreHoriz, "Note actions", onMore)
            }
            if (editing) {
                Spacer(Modifier.width(8.dp))
                GlassIconButton(Icons.Rounded.Check, "Done", onDone, filled = true)
            }
        }
    }
}

// =========================================================================================
// Keyboard accessory toolbar (spec §4.12)
// =========================================================================================

internal class ToolbarActions(
    val onFormat: () -> Unit,
    val onChecklist: () -> Unit,
    val onTable: () -> Unit,
    val onAttach: () -> Unit,
    val onDraw: () -> Unit,
    val onStyle: (SpanType) -> Unit,
    val onHighlight: () -> Unit,
    val onList: (ListKind) -> Unit,
    val onIndent: (Int) -> Unit,
    val onQuote: () -> Unit,
    val onLink: () -> Unit,
    val onDivider: () -> Unit,
    val onUndo: () -> Unit,
    val onRedo: () -> Unit,
)

@Composable
internal fun EditorToolbar(f: FormatState, formatOpen: Boolean, a: ToolbarActions, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    fun on(active: Boolean): Color? = if (active) c.accent else null
    GlassSurface(modifier.height(48.dp), RoundedCornerShape(50)) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            // First five in the order Apple uses: Format · Checklist · Table · Attachments · Markup. (Writing Tools is Apple-only.)
            Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClick = a.onFormat), contentAlignment = Alignment.Center) {
                Text("Aa", fontSize = 18.sp, fontWeight = FontWeight.Medium, color = if (formatOpen) c.accent else c.label)
            }
            GlassCapsuleItem(Icons.Outlined.Checklist, "Checklist", a.onChecklist, tint = on(f.list == ListKind.CHECK))
            GlassCapsuleItem(Icons.Outlined.TableChart, if (f.tableId != null) "Table options" else "Add table", a.onTable, tint = on(f.tableId != null))
            GlassCapsuleItem(Icons.Outlined.AttachFile, "Attachments", a.onAttach)
            GlassCapsuleItem(Icons.Outlined.Draw, "Markup", a.onDraw)
            ToolbarDivider()
            GlassCapsuleItem(Icons.Outlined.FormatBold, "Bold", { a.onStyle(SpanType.BOLD) }, tint = on(f.bold))
            GlassCapsuleItem(Icons.Outlined.FormatItalic, "Italic", { a.onStyle(SpanType.ITALIC) }, tint = on(f.italic))
            GlassCapsuleItem(Icons.Outlined.FormatUnderlined, "Underline", { a.onStyle(SpanType.UNDERLINE) }, tint = on(f.underline))
            GlassCapsuleItem(Icons.Outlined.FormatStrikethrough, "Strikethrough", { a.onStyle(SpanType.STRIKE) }, tint = on(f.strike))
            GlassCapsuleItem(Icons.Outlined.BorderColor, "Highlight", a.onHighlight, tint = f.highlight?.let { c.highlight(it) }, enabled = f.tableId == null)
            ToolbarDivider()
            GlassCapsuleItem(Icons.AutoMirrored.Outlined.FormatListBulleted, "Bulleted list", { a.onList(ListKind.BULLET) }, tint = on(f.list == ListKind.BULLET))
            GlassCapsuleItem(DashListIcon, "Dashed list", { a.onList(ListKind.DASH) }, tint = on(f.list == ListKind.DASH))
            GlassCapsuleItem(Icons.Outlined.FormatListNumbered, "Numbered list", { a.onList(ListKind.NUMBER) }, tint = on(f.list == ListKind.NUMBER))
            GlassCapsuleItem(Icons.AutoMirrored.Outlined.FormatIndentDecrease, "Outdent", { a.onIndent(-1) }, enabled = f.indent > 0)
            GlassCapsuleItem(Icons.AutoMirrored.Outlined.FormatIndentIncrease, "Indent", { a.onIndent(1) }, enabled = f.tableId == null)
            GlassCapsuleItem(Icons.Outlined.FormatQuote, "Block quote", a.onQuote, tint = on(f.quote))
            ToolbarDivider()
            GlassCapsuleItem(Icons.Outlined.Link, "Add link", a.onLink, enabled = f.tableId == null)
            GlassCapsuleItem(Icons.Outlined.HorizontalRule, "Insert divider line", a.onDivider)
            GlassCapsuleItem(Icons.AutoMirrored.Outlined.Undo, "Undo", a.onUndo, enabled = f.canUndo)
            GlassCapsuleItem(Icons.AutoMirrored.Outlined.Redo, "Redo", a.onRedo, enabled = f.canRedo)
        }
    }
}

@Composable
private fun ToolbarDivider() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp).background(OrangeTheme.colors.separator))
}

// =========================================================================================
// Suggestions that replace the toolbar while typing "#" or ">>", and the link bar
// =========================================================================================

@Composable
internal fun SuggestionBar(modifier: Modifier, leading: ImageVector, labels: List<String>, emptyText: String, onPick: (Int) -> Unit) {
    val c = OrangeTheme.colors
    GlassSurface(modifier.height(48.dp), RoundedCornerShape(50)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(leading, null, tint = c.secondaryLabel, modifier = Modifier.size(20.dp))
            if (labels.isEmpty()) Text(emptyText, style = OrangeType.subheadline, color = c.secondaryLabel)
            labels.forEachIndexed { i, l ->
                Box(Modifier.height(34.dp).clip(RoundedCornerShape(50)).background(c.fill.copy(alpha = 0.8f)).clickable { onPick(i) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                    Text(l, style = OrangeType.subheadline, color = c.label, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun LinkBar(modifier: Modifier, label: String, onOpen: () -> Unit, onEdit: () -> Unit, onRemove: () -> Unit) {
    val c = OrangeTheme.colors
    GlassSurface(modifier.height(44.dp), RoundedCornerShape(50)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = OrangeType.subheadline, color = c.accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).clickable(onClick = onOpen))
            GlassCapsuleItem(Icons.AutoMirrored.Outlined.OpenInNew, "Open link", onOpen)
            GlassCapsuleItem(Icons.Outlined.Edit, "Edit link", onEdit)
            GlassCapsuleItem(Icons.Outlined.LinkOff, "Remove link", onRemove)
        }
    }
}

// =========================================================================================
// Format panel (spec §4.11)
// =========================================================================================

internal val FormatPanelHeight = 252.dp

@Composable
internal fun FormatPanel(f: FormatState, a: ToolbarActions, onParagraphStyle: (ParagraphStyle) -> Unit, onHighlightColor: (String?) -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    var colorsOpen by remember { mutableStateOf(false) }
    GlassSurface(modifier.fillMaxWidth().height(FormatPanelHeight), RoundedCornerShape(32.dp), tint = if (c.isDark) Color(0xF01C1C1E) else Color(0xF2F2F2F7)) {
        Column(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp)) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                Text("Format", style = OrangeType.headline, color = c.label, modifier = Modifier.align(Alignment.Center))
                RoundGlyphButton(Icons.Rounded.Close, "Close", Modifier.align(Alignment.CenterEnd), onClick = onClose)
            }
            // 1. paragraph style chips, each rendered in its own style
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val names = listOf(ParagraphStyle.TITLE to "Title", ParagraphStyle.HEADING to "Heading", ParagraphStyle.SUBHEADING to "Subheading", ParagraphStyle.BODY to "Body", ParagraphStyle.MONOSPACED to "Monostyled")
                for ((st, label) in names) {
                    val sel = f.style == st
                    val ts = OrangeType.paragraph(st)
                    Box(Modifier.height(46.dp).clip(RoundedCornerShape(14.dp)).background(if (sel) c.accent else c.card).clickable { onParagraphStyle(st) }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        Text(label, style = ts.copy(fontSize = minOf(ts.fontSize.value, 22f).sp, lineHeight = 26.sp), color = if (sel) c.onAccent else c.label, maxLines = 1)
                    }
                }
            }
            // 2. inline row: B I U S | highlight + swatch
            Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Segmented(Modifier.weight(4f)) {
                    Seg(Icons.Outlined.FormatBold, "Bold", f.bold) { a.onStyle(SpanType.BOLD) }
                    Seg(Icons.Outlined.FormatItalic, "Italic", f.italic) { a.onStyle(SpanType.ITALIC) }
                    Seg(Icons.Outlined.FormatUnderlined, "Underline", f.underline) { a.onStyle(SpanType.UNDERLINE) }
                    Seg(Icons.Outlined.FormatStrikethrough, "Strikethrough", f.strike) { a.onStyle(SpanType.STRIKE) }
                }
                Segmented(Modifier.weight(2f)) {
                    Seg(Icons.Outlined.BorderColor, "Highlight", f.highlight != null, enabled = f.tableId == null) { onHighlightColor(if (f.highlight != null) null else lastHighlight) }
                    Box(Modifier.weight(1f).height(46.dp).clickable { colorsOpen = !colorsOpen }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(c.highlight(f.highlight ?: lastHighlight)).border(1.5.dp, c.card, CircleShape))
                    }
                }
            }
            // 3. structure row (or the five-colour picker when the swatch is open)
            if (colorsOpen) {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp).height(46.dp).clip(RoundedCornerShape(14.dp)).background(c.card), verticalAlignment = Alignment.CenterVertically) {
                    for (name in HighlightColors.names) {
                        Box(Modifier.weight(1f).height(46.dp).clickable { lastHighlight = name; onHighlightColor(name); colorsOpen = false }, contentAlignment = Alignment.Center) {
                            val sel = f.highlight == name
                            Box(Modifier.size(if (sel) 30.dp else 26.dp).clip(CircleShape).background(c.highlight(name)).border(if (sel) 2.5.dp else 0.dp, if (sel) c.label else Color.Transparent, CircleShape))
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Segmented(Modifier.weight(3f)) {
                        Seg(Icons.AutoMirrored.Outlined.FormatListBulleted, "Bulleted list", f.list == ListKind.BULLET) { a.onList(ListKind.BULLET) }
                        Seg(DashListIcon, "Dashed list", f.list == ListKind.DASH) { a.onList(ListKind.DASH) }
                        Seg(Icons.Outlined.FormatListNumbered, "Numbered list", f.list == ListKind.NUMBER) { a.onList(ListKind.NUMBER) }
                    }
                    Segmented(Modifier.weight(2f)) {
                        Seg(Icons.AutoMirrored.Outlined.FormatIndentDecrease, "Outdent", false, enabled = f.indent > 0) { a.onIndent(-1) }
                        Seg(Icons.AutoMirrored.Outlined.FormatIndentIncrease, "Indent", false) { a.onIndent(1) }
                    }
                    Segmented(Modifier.weight(1f)) {
                        Seg(Icons.Outlined.FormatQuote, "Block quote", f.quote) { a.onQuote() }
                    }
                }
            }
        }
    }
}

/** Last highlight colour picked in this process (the pen button re-applies it). */
internal var lastHighlight: String by mutableStateOf("orange")

@Composable
private fun Segmented(modifier: Modifier, content: @Composable RowScope.() -> Unit) {
    Row(modifier.height(46.dp).clip(RoundedCornerShape(14.dp)).background(OrangeTheme.colors.card), verticalAlignment = Alignment.CenterVertically, content = content)
}

@Composable
private fun RowScope.Seg(icon: ImageVector, description: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Box(Modifier.weight(1f).height(46.dp).background(if (selected) c.accent else Color.Transparent).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, description, tint = (if (selected) c.onAccent else c.label).copy(alpha = if (enabled) 1f else 0.3f), modifier = Modifier.size(22.dp))
    }
}

// =========================================================================================
// Find in Note (spec §4.15)
// =========================================================================================

@Composable
internal fun FindBar(
    modifier: Modifier, state: FindState, readOnly: Boolean,
    onQuery: (String) -> Unit, onNext: () -> Unit, onPrev: () -> Unit, onReplace: (String) -> Unit, onReplaceAll: (String) -> Unit, onDone: () -> Unit,
) {
    val c = OrangeTheme.colors
    var query by remember { mutableStateOf(state.query) }
    var replaceOpen by remember { mutableStateOf(false) }
    var replacement by remember { mutableStateOf("") }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (replaceOpen) {
            GlassSurface(Modifier.fillMaxWidth().height(46.dp), RoundedCornerShape(50)) {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    SheetTextField(replacement, { replacement = it }, "Replace with", Modifier.weight(1f), textStyle = OrangeType.callout, onImeAction = { onReplace(replacement) })
                    TextPill("Replace", enabled = state.matches.isNotEmpty()) { onReplace(replacement) }
                    Spacer(Modifier.width(4.dp))
                    TextPill("All", enabled = state.matches.isNotEmpty()) { onReplaceAll(replacement) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            GlassSurface(Modifier.weight(1f).height(48.dp), RoundedCornerShape(50)) {
                Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(CircleShape).clickable(enabled = !readOnly) { replaceOpen = !replaceOpen }, contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Search, "Find options: replace", tint = if (replaceOpen) c.accent else c.secondaryLabel, modifier = Modifier.size(20.dp))
                    }
                    SheetTextField(query, { query = it; onQuery(it) }, "Find in Note", Modifier.weight(1f), fr, imeAction = ImeAction.Search, textStyle = OrangeType.callout, onImeAction = onNext)
                    if (query.isNotEmpty()) Text(
                        if (state.matches.isEmpty()) "No matches" else "${state.current + 1} of ${state.matches.size}",
                        style = OrangeType.footnote, color = c.secondaryLabel, maxLines = 1, modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    GlassCapsuleItem(Icons.Rounded.KeyboardArrowUp, "Previous match", onPrev, enabled = state.matches.isNotEmpty())
                    GlassCapsuleItem(Icons.Rounded.KeyboardArrowDown, "Next match", onNext, enabled = state.matches.isNotEmpty())
                }
            }
            Spacer(Modifier.width(8.dp))
            GlassIconButton(Icons.Rounded.Check, "Done", onDone, filled = true, size = 48.dp)
        }
    }
}

@Composable
private fun TextPill(label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Box(Modifier.height(34.dp).clip(RoundedCornerShape(50)).background(c.fill.copy(alpha = 0.8f)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
        Text(label, style = OrangeType.subheadline, color = (if (enabled) c.accent else c.tertiaryLabel))
    }
}

internal fun noteLabels(notes: List<NoteSummary>) = notes.map { it.title.ifBlank { "New Note" }.take(40) }

@Suppress("unused") private val tagIcon = Icons.Outlined.Tag
