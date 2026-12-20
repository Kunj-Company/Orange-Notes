package company.kunj.orangenotes.features.editor

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TableCell
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeColors
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.attachments.AttachmentBlockView
import company.kunj.orangenotes.nav.Navigator
import kotlin.math.abs

/** Page margin of the note body. */
internal val PageMargin = 20.dp
private val IndentStep = 26.dp
private val MarkerWidth = 28.dp

/** Callbacks / environment shared by every row. A single stable instance per screen so rows can skip recomposition. */
internal class BlockEnv(
    val vm: EditorViewModel,
    val nav: Navigator,
    val onOpenLink: (String) -> Unit,
    val onChecklistMenu: (blockId: String) -> Unit,
    val onTableHandle: (tableId: String, row: Int, col: Int) -> Unit,
    val onDividerMenu: (blockId: String) -> Unit,
) {
    /** Extra space (px) to keep clear above / below the caret: the floating top bar and the toolbar. */
    var caretTopPx by mutableFloatStateOf(0f)
    var caretBottomPx by mutableFloatStateOf(0f)
}

// =========================================================================================
// Text decoration: model spans -> AnnotatedString, hiding the sentinel
// =========================================================================================

private data class Decor(
    val spans: List<Span>,
    val colors: OrangeColors,
    val tags: Boolean,
    val find: List<FindMatch>,
    val findCurrent: FindMatch?,
    val math: String?,
    val sentinel: Int,
)

internal fun decorate(text: String, d: List<Span>, colors: OrangeColors, tags: Boolean, find: List<FindMatch>, current: FindMatch?, math: String?): AnnotatedString {
    val n = text.length
    val b = AnnotatedString.Builder(text.length + (math?.length ?: 0) + 1)
    b.append(text)
    fun add(style: SpanStyle, s: Int, e: Int) { val a = s.coerceIn(0, n); val z = e.coerceIn(0, n); if (z > a) b.addStyle(style, a, z) }
    if (tags) for (r in DocumentEditor.tagRanges(text)) add(SpanStyle(color = colors.accent), r.first, r.last + 1)
    var decorated = false
    for (s in d) when (s.type) {
        SpanType.BOLD -> add(SpanStyle(fontWeight = FontWeight.Bold), s.start, s.end)
        SpanType.ITALIC -> add(SpanStyle(fontStyle = FontStyle.Italic), s.start, s.end)
        SpanType.HIGHLIGHT -> { val hue = colors.highlight(s.arg); add(SpanStyle(color = hue, background = hue.copy(alpha = 0.2f)), s.start, s.end) }
        SpanType.LINK -> { add(SpanStyle(color = colors.accent), s.start, s.end); decorated = true }
        SpanType.UNDERLINE, SpanType.STRIKE -> decorated = true
    }
    if (decorated) {
        // Underline and strikethrough must be combined per segment: a later SpanStyle replaces an earlier decoration.
        val cuts = sortedSetOf<Int>()
        for (s in d) if (s.type == SpanType.UNDERLINE || s.type == SpanType.STRIKE || s.type == SpanType.LINK) { cuts += s.start; cuts += s.end }
        val pts = cuts.toList()
        for (k in 0 until pts.size - 1) {
            val a = pts[k]; val z = pts[k + 1]
            var u = false; var st = false
            for (s in d) if (s.start <= a && s.end >= z) when (s.type) {
                SpanType.UNDERLINE, SpanType.LINK -> u = true
                SpanType.STRIKE -> st = true
                else -> {}
            }
            val deco = when { u && st -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough)); u -> TextDecoration.Underline; st -> TextDecoration.LineThrough; else -> null }
            if (deco != null) add(SpanStyle(textDecoration = deco), a, z)
        }
    }
    for (m in find) add(SpanStyle(background = if (m == current) colors.accent.copy(alpha = 0.75f) else Color(0x66FFD60A)), m.start, m.end)
    if (math != null) {
        val at = b.length
        b.append(" $math")
        b.addStyle(SpanStyle(color = colors.accent, fontWeight = FontWeight.Medium, fontStyle = FontStyle.Normal, textDecoration = TextDecoration.None, background = Color.Transparent), at, b.length)
    }
    return b.toAnnotatedString()
}

/** Renders the styled paragraph, drops the leading sentinel and appends the math result as non-editable trailing text. */
private data class BlockTransformation(val d: Decor) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = text.text
        val shift = if (d.sentinel > 0 && raw.startsWith(SENTINEL)) d.sentinel else 0
        val body = if (shift > 0) raw.substring(shift) else raw
        val out = decorate(body, d.spans, d.colors, d.tags, d.find, d.findCurrent, d.math)
        val bodyLen = body.length
        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = (offset - shift).coerceIn(0, bodyLen)
            override fun transformedToOriginal(offset: Int): Int = offset.coerceIn(0, bodyLen) + shift
        }
        return TransformedText(out, mapping)
    }
}

// =========================================================================================
// Paragraph row
// =========================================================================================

@Composable
internal fun ParagraphRow(item: RenderItem, env: BlockEnv, readOnly: Boolean, modifier: Modifier = Modifier) {
    val b = item.block as TextBlock
    val c = OrangeTheme.colors
    val vm = env.vm
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    var focused by remember(b.id) { mutableStateOf(false) }
    var rowHeight by remember { mutableFloatStateOf(1f) }

    val base = OrangeType.paragraph(b.style)
    val textColor = when {
        b.list == ListKind.CHECK && b.checked -> c.secondaryLabel
        b.quote -> c.secondaryLabel
        else -> c.label
    }
    val style = base.copy(color = textColor)
    val vPad = when (b.style) { ParagraphStyle.TITLE -> 4.dp; ParagraphStyle.HEADING -> 6.dp; ParagraphStyle.SUBHEADING -> 5.dp; else -> 2.dp }
    val startPad = PageMargin + IndentStep * b.indent
    val quoteColor = c.gray3

    var rowMod = modifier.fillMaxWidth().onSizeChanged { rowHeight = it.height.toFloat().coerceAtLeast(1f) }
    if (b.quote) rowMod = rowMod.drawBehind {
        val x = startPad.toPx() + 1.5.dp.toPx()
        drawLine(quoteColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    }
    if (b.list != ListKind.NONE && !readOnly) rowMod = rowMod.pointerInput(b.id) {
        // Swipe right / left on a list item indents / outdents it (spec §4.4).
        var acc = 0f; var fired = false
        val threshold = 56.dp.toPx()
        detectHorizontalDragGestures(onDragStart = { acc = 0f; fired = false }) { _, dx ->
            acc += dx
            if (!fired && abs(acc) > threshold) { fired = true; vm.edit { indentBlock(b.id, if (acc > 0) 1 else -1) } }
        }
    }

    Box(rowMod) {
        Row(Modifier.fillMaxWidth().padding(start = startPad + if (b.quote) 14.dp else 0.dp, end = PageMargin, top = vPad, bottom = vPad)) {
            if (b.list != ListKind.NONE) {
                val lineHeight = with(density) { base.lineHeight.toDp() }
                Box(Modifier.width(MarkerWidth).height(lineHeight), contentAlignment = Alignment.CenterStart) {
                    val dragMod = if (readOnly) Modifier else Modifier.listMarkerGestures(
                        key = b.id,
                        onTap = if (b.list == ListKind.CHECK) ({ haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.edit { toggleChecked(b.id) } }) else null,
                        onLongPress = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
                        onLongPressRelease = if (b.list == ListKind.CHECK) ({ env.onChecklistMenu(b.id) }) else null,
                        onDrag = { dy ->
                            // Drag a list item past its neighbour to reorder (spec §4.5).
                            val h = rowHeight
                            when {
                                dy > h * 0.6f -> if (vm.edit { moveBlockDown(b.id) }) h else 0f
                                dy < -h * 0.6f -> if (vm.edit { moveBlockUp(b.id) }) -h else 0f
                                else -> 0f
                            }
                        },
                    )
                    when (b.list) {
                        ListKind.CHECK -> CheckCircle(b.checked, dragMod)
                        ListKind.NUMBER -> Text("${item.ordinal}.", style = base.copy(color = textColor, fontWeight = FontWeight.Normal, fontSize = 17.sp), maxLines = 1, softWrap = false, modifier = dragMod)
                        ListKind.DASH -> Text("–", style = base.copy(color = textColor, fontWeight = FontWeight.Normal, fontSize = 17.sp), modifier = dragMod.padding(start = 3.dp))
                        else -> Text(when (b.indent % 3) { 0 -> "•"; 1 -> "◦"; else -> "▪" }, style = base.copy(color = textColor, fontWeight = FontWeight.Normal, fontSize = 17.sp), modifier = dragMod.padding(start = 3.dp))
                    }
                }
            }
            ParagraphField(b, item.mathResult, env, readOnly, style, Modifier.weight(1f)) { focused = it }
        }
        if (b.style.isHeading && (b.collapsed || focused) && b.text.isNotEmpty()) {
            // Collapsible section chevron in the leading margin (spec §4.7).
            val lineHeight = with(density) { base.lineHeight.toDp() }
            val angle by animateFloatAsState(if (b.collapsed) 0f else 90f, label = "chevron")
            Box(
                Modifier.padding(start = startPad - PageMargin, top = vPad).size(PageMargin, lineHeight)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { vm.edit { toggleCollapsed(b.id) } },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.ChevronRight, if (b.collapsed) "Expand section" else "Collapse section", tint = c.accent, modifier = Modifier.size(20.dp).rotate(angle)) }
        }
    }
}

@Composable
private fun CheckCircle(checked: Boolean, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val fill by animateFloatAsState(if (checked) 1f else 0f, label = "check")
    Canvas(modifier.size(22.dp)) {
        val stroke = 1.5.dp.toPx()
        val r = size.minDimension / 2
        if (fill < 1f) drawCircle(c.gray3, r - stroke / 2, style = Stroke(stroke))
        if (fill > 0f) {
            drawCircle(c.accent.copy(alpha = fill), r)
            val w = size.width
            val p1 = Offset(w * 0.28f, w * 0.52f); val p2 = Offset(w * 0.44f, w * 0.68f); val p3 = Offset(w * 0.73f, w * 0.34f)
            drawLine(c.onAccent.copy(alpha = fill), p1, p2, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
            drawLine(c.onAccent.copy(alpha = fill), p2, p3, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}

/**
 * One gesture detector for a list marker: tap, long-press (pick up) then vertical drag to reorder,
 * or long-press and release without moving (context menu). [onDrag] gets the accumulated dy and returns how much it used.
 */
private fun Modifier.listMarkerGestures(
    key: Any,
    onTap: (() -> Unit)?,
    onLongPress: () -> Unit,
    onLongPressRelease: (() -> Unit)?,
    onDrag: (Float) -> Float,
): Modifier = pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown()
        var cancelled = false
        val up = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { waitForUpOrCancellation().also { if (it == null) cancelled = true } }
        if (up != null) { up.consume(); onTap?.invoke(); return@awaitEachGesture }
        if (cancelled) return@awaitEachGesture
        onLongPress()
        var acc = 0f
        var moved = false
        while (true) {
            val ev = awaitPointerEvent()
            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
            if (!ch.pressed) { ch.consume(); if (!moved) onLongPressRelease?.invoke(); break }
            val dy = ch.positionChange().y
            if (dy != 0f) {
                acc += dy
                if (abs(acc) > viewConfiguration.touchSlop) moved = true
                ch.consume()
                acc -= onDrag(acc)
            }
        }
    }
}

@Composable
private fun ParagraphField(b: TextBlock, math: String?, env: BlockEnv, readOnly: Boolean, style: TextStyle, modifier: Modifier, onFocus: (Boolean) -> Unit) {
    val vm = env.vm
    val c = OrangeTheme.colors
    val key = b.id
    val fr = remember(key) { FocusRequester() }
    val bivr = remember(key) { BringIntoViewRequester() }
    var tfv by remember(key) { mutableStateOf(TextFieldValue(SENTINEL + b.text, vm.selectionFor(key, 1) ?: TextRange(1))) }
    var seenToken by remember(key) { mutableLongStateOf(vm.selectionToken) }
    var focused by remember(key) { mutableStateOf(false) }
    var layout by remember(key) { mutableStateOf<TextLayoutResult?>(null) }

    // --- reconcile the field with the model (programmatic text / caret changes) ---
    val modelText = SENTINEL + b.text
    val token = vm.selectionToken
    var value = tfv
    if (value.text != modelText) {
        val sel = vm.selectionFor(key, 1)
            ?: TextRange(value.selection.start.coerceIn(1, modelText.length), value.selection.end.coerceIn(1, modelText.length))
        value = TextFieldValue(modelText, sel)
    } else if (token != seenToken) {
        val sel = vm.selectionFor(key, 1)
        if (sel != null && sel != value.selection) value = TextFieldValue(modelText, sel)
    }
    if (value !== tfv || token != seenToken) { val v = value; SideEffect { tfv = v; seenToken = token } }

    // --- focus hand-off after split / merge / undo ---
    val req = vm.focusRequest
    LaunchedEffect(req) {
        if (req != null && req.key == key) runCatching { fr.requestFocus() }
    }

    // --- decorations ---
    val find = vm.findState
    val matches = if (find.matches.isEmpty()) emptyList() else find.matches.filter { it.blockId == key && it.row < 0 }
    val transformation = remember(b.spans, c, vm.settings.autoConvertTags, matches, find.currentMatch.takeIf { it?.blockId == key }, math) {
        BlockTransformation(Decor(b.spans, c, vm.settings.autoConvertTags, matches, find.currentMatch?.takeIf { it.blockId == key && it.row < 0 }, math, 1))
    }

    // --- keep the caret clear of the floating bars ---
    val sel = value.selection
    val top = env.caretTopPx; val bottom = env.caretBottomPx
    LaunchedEffect(focused, sel, layout, bottom) {
        val l = layout ?: return@LaunchedEffect
        if (!focused) return@LaunchedEffect
        val off = (sel.end - 1).coerceIn(0, l.layoutInput.text.length)
        val r = runCatching { l.getCursorRect(off) }.getOrNull() ?: return@LaunchedEffect
        bivr.bringIntoView(Rect(r.left, r.top - top, r.right, r.bottom + bottom))
    }

    BasicTextField(
        value = value,
        onValueChange = { new -> vm.onParagraphValue(key, tfv, new)?.let { tfv = it } },
        modifier = modifier
            .bringIntoViewRequester(bivr)
            .focusRequester(fr)
            .onFocusChanged { st ->
                if (st.isFocused != focused) {
                    focused = st.isFocused
                    onFocus(st.isFocused)
                    if (st.isFocused) vm.onFieldFocus(key, key, (tfv.selection.start - 1).coerceAtLeast(0), (tfv.selection.end - 1).coerceAtLeast(0))
                    else vm.onFieldBlur(key)
                }
            }
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown || readOnly) return@onPreviewKeyEvent false
                val s = tfv.selection
                when {
                    ev.key == Key.Backspace && s.collapsed && s.start <= 1 -> { vm.edit(focus = true) { backspaceAtStart(key) }; true }
                    ev.key == Key.Delete && s.collapsed && s.start >= tfv.text.length -> { vm.edit(focus = true) { deleteAtEnd(key) }; true }
                    (ev.key == Key.Enter || ev.key == Key.NumPadEnter) && !ev.isShiftPressed -> {
                        vm.edit(focus = true) { setSelection(key, s.min - 1, s.max - 1); enter() }; true
                    }
                    ev.key == Key.Tab -> { vm.edit { if (ev.isShiftPressed) outdent() else indent() }; true }
                    ev.isCtrlPressed && ev.key == Key.B -> { vm.edit { toggleStyle(SpanType.BOLD) }; true }
                    ev.isCtrlPressed && ev.key == Key.I -> { vm.edit { toggleStyle(SpanType.ITALIC) }; true }
                    ev.isCtrlPressed && ev.key == Key.U -> { vm.edit { toggleStyle(SpanType.UNDERLINE) }; true }
                    ev.isCtrlPressed && ev.key == Key.Z -> { vm.edit { if (ev.isShiftPressed) redo() else undo() }; true }
                    ev.isCtrlPressed && ev.key == Key.Y -> { vm.edit { redo() }; true }
                    ev.key == Key.DirectionUp && s.collapsed && s.start <= 1 -> vm.focusNeighbour(key, -1)
                    ev.key == Key.DirectionDown && s.collapsed && s.start >= tfv.text.length -> vm.focusNeighbour(key, 1)
                    else -> false
                }
            }
            .pointerInput(key) {
                // A tap on a link while the paragraph is not being edited opens it; while editing, taps place the caret
                // and the link bar above the toolbar offers Open / Edit / Remove.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (focused) return@awaitEachGesture
                    val l = layout ?: return@awaitEachGesture
                    val pos = down.position
                    if (pos.y < 0f || pos.y > l.size.height || pos.x > l.getLineRight(l.getLineForVerticalPosition(pos.y)) + 8f) return@awaitEachGesture
                    val off = l.getOffsetForPosition(pos)
                    val link = vm.editor.linkAt(key, off) ?: return@awaitEachGesture
                    down.consume()
                    val up = waitForUpOrCancellation(PointerEventPass.Initial)
                    if (up != null) { up.consume(); link.arg?.let(env.onOpenLink) }
                }
            },
        readOnly = readOnly,
        textStyle = style,
        cursorBrush = SolidColor(c.accent),
        visualTransformation = transformation,
        keyboardOptions = KeyboardOptions(capitalization = if (b.style == ParagraphStyle.MONOSPACED) KeyboardCapitalization.None else KeyboardCapitalization.Sentences),
        onTextLayout = { layout = it },
    )
}

// =========================================================================================
// Divider, attachment
// =========================================================================================

@Composable
internal fun DividerRow(b: DividerBlock, env: BlockEnv, readOnly: Boolean, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    Box(
        modifier.fillMaxWidth()
            .pointerInput(b.id, readOnly) { if (!readOnly) detectTapGestures(onLongPress = { env.onDividerMenu(b.id) }) }
            .padding(horizontal = PageMargin, vertical = 12.dp),
    ) { Box(Modifier.fillMaxWidth().height(1.dp).background(c.separator)) }
}

@Composable
internal fun AttachmentRow(b: AttachmentBlock, env: BlockEnv, modifier: Modifier = Modifier) {
    AttachmentBlockView(
        attachmentId = b.attachmentId, large = b.large, nav = env.nav,
        modifier = modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 6.dp),
        onToggleSize = { env.vm.edit { setAttachmentLarge(b.id, !b.large) } },
        onDelete = { env.vm.deleteAttachmentBlock(b.id, b.attachmentId) },
    )
}

// =========================================================================================
// Table
// =========================================================================================

private val HandleGutter = 18.dp
private val WideColumn = 132.dp

@Composable
internal fun TableRowView(t: TableBlock, env: BlockEnv, readOnly: Boolean, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val vm = env.vm
    val cols = t.rows.firstOrNull()?.size ?: 0
    if (cols == 0) return
    val wide = cols > 3
    val f = vm.format
    val fRow = if (f.tableId == t.id && vm.hasFieldFocus) f.tableRow else -1
    val fCol = if (f.tableId == t.id && vm.hasFieldFocus) f.tableCol else -1
    val scroll = rememberScrollState()
    val shape = RoundedCornerShape(6.dp)
    Box(modifier.fillMaxWidth().padding(start = PageMargin - HandleGutter, end = PageMargin, top = 2.dp, bottom = 6.dp).then(if (wide) Modifier.horizontalScroll(scroll) else Modifier)) {
        Column(
            Modifier.padding(start = HandleGutter, top = HandleGutter)
                .then(if (wide) Modifier.width(WideColumn * cols) else Modifier.fillMaxWidth())
                .border(1.dp, c.gray3, shape),
        ) {
            t.rows.forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
                    row.forEachIndexed { col, cell ->
                        Box(
                            Modifier.weight(1f).fillMaxHeight().heightIn(min = 40.dp)
                                .then(if (r == fRow || col == fCol) Modifier.background(c.accent.copy(alpha = if (r == fRow && col == fCol) 0f else 0.06f)) else Modifier)
                                .border(0.5.dp, c.gray3),
                        ) {
                            CellField(t.id, r, col, cell, env, readOnly)
                            if (!readOnly && r == fRow && col == 0) HandlePill(Modifier.align(Alignment.CenterStart).offset(x = -HandleGutter), vertical = true) { env.onTableHandle(t.id, r, -1) }
                            if (!readOnly && col == fCol && r == 0) HandlePill(Modifier.align(Alignment.TopCenter).offset(y = -HandleGutter), vertical = false) { env.onTableHandle(t.id, -1, col) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HandlePill(modifier: Modifier, vertical: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    val w: Dp = if (vertical) 16.dp else 30.dp
    val h: Dp = if (vertical) 30.dp else 16.dp
    Box(modifier.size(w, h).clip(RoundedCornerShape(50)).background(c.accent).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.MoreHoriz, if (vertical) "Row options" else "Column options", tint = c.onAccent, modifier = Modifier.size(14.dp).rotate(if (vertical) 90f else 0f))
    }
}

@Composable
private fun CellField(tableId: String, row: Int, col: Int, cell: TableCell, env: BlockEnv, readOnly: Boolean) {
    val vm = env.vm
    val c = OrangeTheme.colors
    val key = cellKey(tableId, row, col)
    val fr = remember(key) { FocusRequester() }
    val bivr = remember(key) { BringIntoViewRequester() }
    var tfv by remember(key) { mutableStateOf(TextFieldValue(cell.text, vm.selectionFor(key, 0) ?: TextRange(cell.text.length))) }
    var seenToken by remember(key) { mutableLongStateOf(vm.selectionToken) }
    var focused by remember(key) { mutableStateOf(false) }

    val token = vm.selectionToken
    var value = tfv
    if (value.text != cell.text) {
        val sel = vm.selectionFor(key, 0) ?: TextRange(value.selection.start.coerceIn(0, cell.text.length), value.selection.end.coerceIn(0, cell.text.length))
        value = TextFieldValue(cell.text, sel)
    } else if (token != seenToken) {
        val sel = vm.selectionFor(key, 0)
        if (sel != null && sel != value.selection) value = TextFieldValue(cell.text, sel)
    }
    if (value !== tfv || token != seenToken) { val v = value; SideEffect { tfv = v; seenToken = token } }

    val req = vm.focusRequest
    LaunchedEffect(req) { if (req != null && req.key == key) runCatching { fr.requestFocus() } }

    val find = vm.findState
    val matches = if (find.matches.isEmpty()) emptyList() else find.matches.filter { it.blockId == tableId && it.row == row && it.col == col }
    val current = find.currentMatch?.takeIf { it.blockId == tableId && it.row == row && it.col == col }
    val transformation = remember(cell.spans, c, matches, current) { BlockTransformation(Decor(cell.spans, c, false, matches, current, null, 0)) }

    val bottom = env.caretBottomPx
    LaunchedEffect(focused, value.selection, bottom) {
        if (focused) bivr.bringIntoView()
    }

    BasicTextField(
        value = value,
        onValueChange = { new -> vm.onCellValue(tableId, row, col, new)?.let { tfv = it } },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp)
            .bringIntoViewRequester(bivr)
            .focusRequester(fr)
            .onFocusChanged { st ->
                if (st.isFocused != focused) {
                    focused = st.isFocused
                    if (st.isFocused) vm.onFieldFocus(key, tableId, tfv.selection.start, tfv.selection.end, row, col) else vm.onFieldBlur(key)
                }
            }
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown || readOnly) return@onPreviewKeyEvent false
                when {
                    ev.key == Key.Enter || ev.key == Key.NumPadEnter -> { vm.edit(focus = true) { enter() }; true }
                    ev.key == Key.Tab -> { vm.edit(focus = true) { if (ev.isShiftPressed) previousCell() else nextCell() }; true }
                    ev.isCtrlPressed && ev.key == Key.B -> { vm.edit { toggleStyle(SpanType.BOLD) }; true }
                    ev.isCtrlPressed && ev.key == Key.I -> { vm.edit { toggleStyle(SpanType.ITALIC) }; true }
                    ev.isCtrlPressed && ev.key == Key.U -> { vm.edit { toggleStyle(SpanType.UNDERLINE) }; true }
                    ev.isCtrlPressed && ev.key == Key.Z -> { vm.edit { if (ev.isShiftPressed) redo() else undo() }; true }
                    else -> false
                }
            },
        readOnly = readOnly,
        textStyle = OrangeType.body.copy(color = c.label, textAlign = TextAlign.Start),
        cursorBrush = SolidColor(c.accent),
        visualTransformation = transformation,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}

/** Lines & Grids paper (spec §4.17), drawn behind the text and scrolled with it by [scrollPx]. */
internal fun Modifier.paperPattern(style: String, color: Color, scrollPx: () -> Float): Modifier {
    val grid = style.startsWith("GRID")
    val spacing: Dp = when (style) {
        "LINES_SMALL" -> 22.dp; "LINES_MEDIUM" -> 28.dp; "LINES_LARGE" -> 36.dp
        "GRID_SMALL" -> 16.dp; "GRID_MEDIUM" -> 24.dp; "GRID_LARGE" -> 32.dp
        else -> return this
    }
    return drawBehind {
        val step = spacing.toPx()
        val w = 1.dp.toPx()
        var y = -(scrollPx() % step)
        if (y < 0) y += step
        y -= step
        while (y < size.height) { if (y >= 0) drawLine(color, Offset(0f, y), Offset(size.width, y), w); y += step }
        if (grid) { var x = step; while (x < size.width) { drawLine(color, Offset(x, 0f), Offset(x, size.height), w); x += step } }
    }
}
