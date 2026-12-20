package company.kunj.orangenotes.features.editor

import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NOTE_LINK_PREFIX
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TableCell
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.model.newId

/** Caret / selection. For a table, [row]/[col] address the cell and start/end are offsets inside that cell. */
data class Caret(val blockId: String, val start: Int, val end: Int = start, val row: Int = -1, val col: Int = -1) {
    val inTable get() = row >= 0
    val collapsed get() = start == end
    val min get() = minOf(start, end)
    val max get() = maxOf(start, end)
}

/** One visible row of the editor, with everything the UI needs that depends on neighbouring blocks. */
data class RenderItem(
    val block: Block,
    /** 1-based ordinal for numbered list items, else 0. */
    val ordinal: Int = 0,
    /** Inline math result to show after the text (spec §4.10), or null. */
    val mathResult: String? = null,
)

data class FindMatch(val blockId: String, val start: Int, val end: Int, val row: Int = -1, val col: Int = -1)

data class FindState(val query: String = "", val matchCase: Boolean = false, val matches: List<FindMatch> = emptyList(), val current: Int = -1) {
    val active get() = query.isNotEmpty()
    val currentMatch get() = matches.getOrNull(current)
}

/**
 * The whole editing model of a note, free of Android / Compose so it can be unit-tested on the JVM.
 * Holds the block list, the caret, pending caret styles, find state and the undo / redo stacks.
 * Every mutator leaves [blocks] as a fresh immutable list; untouched blocks keep their identity.
 */
class DocumentEditor(
    initial: NoteDocument = NoteDocument.empty(),
    private val clock: () -> Long = { System.currentTimeMillis() },
) {
    // ---- configuration (mirrors AppSettings) ----
    /** settings.checkedItemsSort == AUTOMATIC */
    var autoSortChecked: Boolean = false
    var mathEnabled: Boolean = true
    /** Parses pasted Markdown (NoteExport.fromMarkdown in the app). */
    var markdownImporter: ((String) -> NoteDocument)? = null

    // ---- state ----
    var blocks: List<Block> = emptyList(); private set
    var focus: Caret? = null; private set
    /** Styles the next typed character will get when the user toggled a style with a collapsed caret. */
    var pendingStyles: Set<StyleKey>? = null; private set
    /** Bumped on every document mutation (drives autosave). */
    var changeCount: Long = 0; private set
    /** Bumped whenever the editor itself moves the caret (UI must then push the selection into the text field). */
    var selectionEpoch: Long = 0; private set
    var find: FindState = FindState(); private set

    private val everSeenIds = HashSet<String>()

    val document: NoteDocument get() = NoteDocument(blocks)

    init {
        blocks = ensureInvariants(initial.blocks)
        blocks.forEach { everSeenIds += it.id }
    }

    // =====================================================================================
    // Undo / redo
    // =====================================================================================

    private class Snapshot(val blocks: List<Block>, val focus: Caret?)
    private enum class OpKind { INSERT, DELETE, OTHER }
    private class LastOp(val kind: OpKind, val blockId: String, val row: Int, val col: Int, val caret: Int, val time: Long)

    private val undoStack = ArrayDeque<Snapshot>()
    private val redoStack = ArrayDeque<Snapshot>()
    private var lastOp: LastOp? = null

    val canUndo get() = undoStack.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    private fun checkpoint() {
        undoStack.addLast(Snapshot(blocks, focus))
        if (undoStack.size > MAX_UNDO) undoStack.removeFirst()
        redoStack.clear()
        lastOp = null
    }

    fun undo(): Boolean {
        val s = undoStack.removeLastOrNull() ?: return false
        redoStack.addLast(Snapshot(blocks, focus))
        restore(s); return true
    }

    fun redo(): Boolean {
        val s = redoStack.removeLastOrNull() ?: return false
        undoStack.addLast(Snapshot(blocks, focus))
        restore(s); return true
    }

    private fun restore(s: Snapshot) {
        lastOp = null; pendingStyles = null
        blocks = s.blocks; changeCount++; cache = null
        blocks.forEach { everSeenIds += it.id }
        focus = s.focus?.let { clampCaret(it) }
        selectionEpoch++
        refreshFind()
    }

    // =====================================================================================
    // Core helpers
    // =====================================================================================

    private fun ensureInvariants(list: List<Block>): List<Block> {
        if (list.isEmpty()) return listOf(TextBlock())
        // Always end with a paragraph so there is somewhere to type after a trailing table / attachment / divider.
        if (list.last() !is TextBlock) return list + TextBlock()
        return list
    }

    private fun commit(newBlocks: List<Block>, newFocus: Caret? = focus, programmatic: Boolean = true) {
        if (newBlocks !== blocks) {
            blocks = ensureInvariants(newBlocks)
            changeCount++; cache = null
            refreshFind()
        }
        focus = newFocus
        if (programmatic) { selectionEpoch++; lastOp = null }
    }

    fun indexOf(id: String): Int = blocks.indexOfFirst { it.id == id }
    fun block(id: String): Block? = blocks.firstOrNull { it.id == id }
    fun textBlock(id: String): TextBlock? = block(id) as? TextBlock

    private fun with(index: Int, b: Block): List<Block> = blocks.toMutableList().also { it[index] = b }

    private fun clampCaret(c: Caret): Caret? {
        when (val b = block(c.blockId)) {
            is TextBlock -> { val n = b.text.length; return Caret(b.id, c.start.coerceIn(0, n), c.end.coerceIn(0, n)) }
            is TableBlock -> {
                if (b.rows.isEmpty()) return null
                val r = c.row.coerceIn(0, b.rows.lastIndex); val col = c.col.coerceIn(0, b.rows[r].lastIndex)
                val n = b.rows[r][col].text.length
                return Caret(b.id, c.start.coerceIn(0, n), c.end.coerceIn(0, n), r, col)
            }
            else -> return null
        }
    }

    /** The paragraph holding the caret (not a table cell). */
    private fun cur(): Pair<Int, TextBlock>? {
        val f = focus ?: return null
        if (f.inTable) return null
        val i = indexOf(f.blockId)
        val b = blocks.getOrNull(i) as? TextBlock ?: return null
        return i to b
    }

    private fun curOrLast(): Pair<Int, TextBlock> {
        cur()?.let { return it }
        val i = blocks.indexOfLast { it is TextBlock }
        return i to blocks[i] as TextBlock
    }

    /** Called by the UI when the user moves the caret / selection or focuses a field. */
    fun setSelection(blockId: String, start: Int, end: Int = start, row: Int = -1, col: Int = -1) {
        val c = clampCaret(Caret(blockId, start, end, row, col)) ?: return
        if (c == focus) return
        focus = c
        pendingStyles = null
        lastOp = null
    }

    /** Programmatic focus (UI will request focus on the field and apply the selection). */
    fun focusBlock(blockId: String, offset: Int = Int.MAX_VALUE) {
        val b = block(blockId) ?: return
        val c = when (b) {
            is TextBlock -> Caret(b.id, offset.coerceIn(0, b.text.length))
            is TableBlock -> Caret(b.id, 0, 0, 0, 0)
            else -> return
        }
        pendingStyles = null
        commit(blocks, c)
    }

    /** Focus the last paragraph (tap on the empty paper below the content). */
    fun focusEnd() {
        val b = blocks.last() as TextBlock
        revealBlock(b.id)
        focusBlock(b.id)
    }

    // =====================================================================================
    // Typing
    // =====================================================================================

    private data class Diff(val at: Int, val removed: Int, val inserted: String)

    private fun diff(old: String, new: String, caretHint: Int): Diff {
        val maxCommon = minOf(old.length, new.length)
        val suffixCap = if (caretHint in 0..new.length) minOf(maxCommon, new.length - caretHint) else maxCommon
        var suffix = 0
        while (suffix < suffixCap && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
        var prefix = 0
        val prefixCap = maxCommon - suffix
        while (prefix < prefixCap && old[prefix] == new[prefix]) prefix++
        // The caret hint can leave an unmatched common tail (e.g. forward delete); extend the suffix again.
        while (suffix < maxCommon - prefix && old[old.length - 1 - suffix] == new[new.length - 1 - suffix]) suffix++
        return Diff(prefix, old.length - prefix - suffix, new.substring(prefix, new.length - suffix))
    }

    /** Where an edit of [newText] over the current text of [blockId] inserted text: (offset, removedLength, inserted). */
    fun diffAgainst(blockId: String, newText: String, caret: Int): Triple<Int, Int, String>? {
        val b = textBlock(blockId) ?: return null
        val d = diff(b.text, newText, caret)
        return Triple(d.at, d.removed, d.inserted)
    }

    private fun applyEdit(text: String, spans: List<Span>, d: Diff, cellOnly: Boolean): List<Span> {
        var sp = SpanOps.adjust(spans, d.at, d.removed, d.inserted.length)
        if (d.inserted.isNotEmpty()) {
            val active = pendingStyles ?: if (d.removed > 0) SpanOps.stylesOver(spans, d.at, d.at + 1) else SpanOps.stylesAtCaret(spans, d.at)
            val a = d.at; val b = d.at + d.inserted.length
            for (t in SpanType.entries) {
                if (t == SpanType.LINK) {
                    // typing strictly inside a link keeps it (adjust() already extended the span); at its edges it does not grow
                    val inside = spans.any { it.type == SpanType.LINK && it.start < d.at && d.at + d.removed < it.end }
                    if (!inside) sp = SpanOps.clear(sp, t, a, b)
                    continue
                }
                val key = active.firstOrNull { it.type == t }
                sp = SpanOps.clear(sp, t, a, b)
                if (key != null && !(cellOnly && t == SpanType.HIGHLIGHT)) sp = sp + Span(a, b, t, key.arg)
            }
            if (!cellOnly && d.inserted.length >= 8 && urlRegex.matches(d.inserted)) sp = sp + Span(a, b, SpanType.LINK, d.inserted)
        }
        val newLen = text.length - d.removed + d.inserted.length
        return SpanOps.normalize(sp, newLen)
    }

    private fun typingCheckpoint(d: Diff, blockId: String, row: Int, col: Int, before: String) {
        val kind = if (d.inserted.isNotEmpty() && d.removed == 0) OpKind.INSERT else if (d.inserted.isEmpty()) OpKind.DELETE else OpKind.OTHER
        val now = clock()
        val l = lastOp
        val contiguous = l != null && l.kind == kind && kind != OpKind.OTHER && l.blockId == blockId && l.row == row && l.col == col &&
            now - l.time < COALESCE_MS && (if (kind == OpKind.INSERT) l.caret == d.at else (l.caret == d.at + d.removed || l.caret == d.at))
        val newWord = kind == OpKind.INSERT && d.at > 0 && before[d.at - 1].isWhitespace() && !d.inserted[0].isWhitespace()
        val bigInsert = d.inserted.length > 1 && kind == OpKind.INSERT && d.inserted.any { it.isWhitespace() }
        if (!contiguous || newWord || bigInsert) checkpoint()
        lastOp = LastOp(kind, blockId, row, col, if (kind == OpKind.DELETE) d.at else d.at + d.inserted.length, now)
    }

    /**
     * The text field of paragraph [blockId] now holds [newText] with the given selection (single line, no '\n').
     * Re-maps spans, applies pending styles, runs the auto-list triggers.
     * @return true when the model text ended up different from [newText] (the UI must then reset the field).
     */
    fun applyTextChange(blockId: String, newText: String, selStart: Int, selEnd: Int = selStart): Boolean {
        val i = indexOf(blockId)
        val b = blocks.getOrNull(i) as? TextBlock ?: return true
        if (b.text == newText) { setSelection(blockId, selStart, selEnd); return false }
        val d = diff(b.text, newText, selEnd)
        typingCheckpoint(d, blockId, -1, -1, b.text)
        val keep = lastOp
        val spans = applyEdit(b.text, b.spans, d, cellOnly = false)
        var nb = b.copy(text = newText, spans = spans)
        pendingStyles = null
        val caret = Caret(blockId, selStart.coerceIn(0, newText.length), selEnd.coerceIn(0, newText.length))

        // Auto-list triggers (spec §4.2): "* ", "- ", "1. " typed at the start of a plain line.
        if (d.inserted == " " && nb.list == ListKind.NONE && nb.style != ParagraphStyle.MONOSPACED && caret.collapsed && caret.start == d.at + 1) {
            val head = newText.substring(0, d.at)
            val kind = when {
                head == "*" || head == "•" -> ListKind.BULLET
                head == "-" || head == "–" -> ListKind.DASH
                numberTrigger.matches(head) -> ListKind.NUMBER
                head == "[]" || head == "[ ]" -> ListKind.CHECK
                else -> null
            }
            if (kind != null) {
                commit(with(i, nb), caret, programmatic = false)
                checkpoint() // undo brings the literal characters back
                val cut = d.at + 1
                nb = nb.copy(text = newText.substring(cut), spans = SpanOps.normalize(SpanOps.adjust(nb.spans, 0, cut, 0), newText.length - cut), list = kind, checked = false)
                commit(with(i, nb), Caret(blockId, 0))
                return true
            }
        }
        commit(with(i, nb), caret, programmatic = false)
        lastOp = keep
        return false
    }

    /** A table cell's field now holds [newText]. Line breaks are flattened to spaces. */
    fun applyCellChange(tableId: String, row: Int, col: Int, newText0: String, selStart: Int, selEnd: Int = selStart): Boolean {
        val i = indexOf(tableId)
        val t = blocks.getOrNull(i) as? TableBlock ?: return true
        val cell = t.rows.getOrNull(row)?.getOrNull(col) ?: return true
        val newText = if (newText0.indexOf('\n') >= 0) newText0.replace('\n', ' ') else newText0
        if (cell.text == newText) { setSelection(tableId, selStart, selEnd, row, col); return newText !== newText0 }
        val d = diff(cell.text, newText, selEnd)
        typingCheckpoint(d, tableId, row, col, cell.text)
        val keep = lastOp
        val spans = applyEdit(cell.text, cell.spans, d, cellOnly = true)
        pendingStyles = null
        commit(with(i, t.withCell(row, col, TableCell(newText, spans))), Caret(tableId, selStart.coerceIn(0, newText.length), selEnd.coerceIn(0, newText.length), row, col), programmatic = false)
        lastOp = keep
        return newText !== newText0
    }

    private fun TableBlock.withCell(r: Int, c: Int, cell: TableCell): TableBlock =
        copy(rows = rows.mapIndexed { ri, cells -> if (ri != r) cells else cells.mapIndexed { ci, old -> if (ci == c) cell else old } })

    /** Programmatic replace inside the focused paragraph or cell (insert text at caret, replacing the selection). */
    fun insertText(text: String) {
        if (text.isEmpty()) return
        if (text.indexOf('\n') >= 0 && focus?.inTable != true) { pastePlain(text); return }
        val f = focus ?: run { val (_, b) = curOrLast(); Caret(b.id, b.text.length) }
        checkpoint()
        replaceRange(f, f.min, f.max, text.replace('\n', ' '), emptyList())
    }

    private fun replaceRange(f: Caret, a: Int, b: Int, ins: String, insSpans: List<Span>) {
        val i = indexOf(f.blockId)
        when (val blk = blocks.getOrNull(i)) {
            is TextBlock -> {
                val nt = blk.text.substring(0, a) + ins + blk.text.substring(b)
                val sp = SpanOps.normalize(SpanOps.adjust(blk.spans, a, b - a, ins.length) + SpanOps.shift(insSpans, a), nt.length)
                commit(with(i, blk.copy(text = nt, spans = sp)), Caret(blk.id, a + ins.length))
            }
            is TableBlock -> {
                val cell = blk.rows[f.row][f.col]
                val nt = cell.text.substring(0, a) + ins + cell.text.substring(b)
                val sp = SpanOps.normalize(SpanOps.adjust(cell.spans, a, b - a, ins.length) + SpanOps.shift(insSpans, a), nt.length)
                commit(with(i, blk.withCell(f.row, f.col, TableCell(nt, sp))), Caret(blk.id, a + ins.length, a + ins.length, f.row, f.col))
            }
            else -> {}
        }
    }

    // =====================================================================================
    // Enter / Backspace
    // =====================================================================================

    /** Return key at the caret. */
    fun enter() {
        val f = focus ?: return
        pendingStyles = null
        if (f.inTable) { nextCell(); return }
        val (i, b0) = cur() ?: return
        checkpoint()
        var b = b0
        if (!f.collapsed) {
            val a = f.min; val e = f.max
            b = b.copy(text = b.text.removeRange(a, e), spans = SpanOps.normalize(SpanOps.adjust(b.spans, a, e - a, 0), b.text.length - (e - a)))
        }
        val at = f.min.coerceIn(0, b.text.length)
        if (b.text.isEmpty()) {
            // Return on an empty list item outdents, then leaves the list; on an empty quote line leaves the quote.
            if (b.list != ListKind.NONE) {
                val nb = if (b.indent > 0) b.copy(indent = b.indent - 1) else b.copy(list = ListKind.NONE, checked = false)
                commit(with(i, nb), Caret(b.id, 0)); return
            }
            if (b.quote) { commit(with(i, b.copy(quote = false)), Caret(b.id, 0)); return }
        }
        val heading = b.style.isHeading
        val list = blocks.toMutableList()
        if (at == 0 && b.text.isNotEmpty()) {
            // Caret at the very start: push the paragraph down, keep its identity (and the caret) with the text.
            val above = TextBlock(style = b.style, list = b.list, indent = b.indent, quote = b.quote)
            list[i] = b
            list.add(i, above)
            everSeenIds += above.id
            commit(list, Caret(b.id, 0))
            return
        }
        val left = b.copy(text = b.text.substring(0, at), spans = SpanOps.slice(b.spans, 0, at), collapsed = false)
        val right = TextBlock(
            text = b.text.substring(at), spans = SpanOps.slice(b.spans, at, b.text.length),
            style = if (heading) ParagraphStyle.BODY else b.style,
            list = b.list, indent = b.indent, quote = b.quote,
        )
        everSeenIds += right.id
        list[i] = left
        list.add(i + 1, right)
        commit(list, Caret(right.id, 0))
    }

    /**
     * Backspace with the caret at offset 0 of paragraph [blockId]: drops list marker, then quote, then indent,
     * otherwise merges into the previous block (or deletes a divider / attachment in front of it).
     */
    fun backspaceAtStart(blockId: String = focus?.blockId ?: "") {
        val i = indexOf(blockId)
        val b = blocks.getOrNull(i) as? TextBlock ?: return
        pendingStyles = null
        if (b.list != ListKind.NONE) { checkpoint(); commit(with(i, b.copy(list = ListKind.NONE, checked = false)), Caret(b.id, 0)); return }
        if (b.quote) { checkpoint(); commit(with(i, b.copy(quote = false)), Caret(b.id, 0)); return }
        if (b.indent > 0) { checkpoint(); commit(with(i, b.copy(indent = b.indent - 1)), Caret(b.id, 0)); return }
        if (i == 0) return
        checkpoint()
        val prev = blocks[i - 1]
        if (prev.id in hiddenIds()) revealInternal(prev.id)
        val list = blocks.toMutableList()
        val cur = list[i] as TextBlock
        when (val p = list[i - 1]) {
            is TextBlock -> {
                if (p.text.isEmpty()) {
                    // Merging into an empty line: the empty line simply disappears.
                    if (cur.text.isEmpty()) {
                        list.removeAt(i)
                        commit(list, Caret(p.id, 0))
                    } else {
                        list.removeAt(i - 1)
                        commit(list, Caret(cur.id, 0))
                    }
                } else {
                    val merged = p.copy(
                        text = p.text + cur.text,
                        spans = SpanOps.normalize(p.spans + SpanOps.shift(cur.spans, p.text.length), p.text.length + cur.text.length),
                        collapsed = false,
                    )
                    list[i - 1] = merged
                    list.removeAt(i)
                    commit(list, Caret(p.id, p.text.length))
                }
            }
            is DividerBlock, is AttachmentBlock -> {
                list.removeAt(i - 1)
                commit(list, Caret(cur.id, 0))
            }
            is TableBlock -> {
                if (cur.text.isEmpty() && i < list.lastIndex) list.removeAt(i)
                val r = p.rows.lastIndex; val c = p.rows[r].lastIndex
                val n = p.rows[r][c].text.length
                commit(list, Caret(p.id, n, n, r, c))
            }
        }
    }

    /** Forward-delete at the end of a paragraph: pulls the next paragraph up. */
    fun deleteAtEnd(blockId: String = focus?.blockId ?: "") {
        val i = indexOf(blockId)
        val b = blocks.getOrNull(i) as? TextBlock ?: return
        val n = blocks.getOrNull(i + 1) as? TextBlock ?: return
        if (n.id in hiddenIds()) return
        checkpoint()
        val list = blocks.toMutableList()
        list[i] = b.copy(text = b.text + n.text, spans = SpanOps.normalize(b.spans + SpanOps.shift(n.spans, b.text.length), b.text.length + n.text.length))
        list.removeAt(i + 1)
        commit(list, Caret(b.id, b.text.length))
    }

    // =====================================================================================
    // Inline styles
    // =====================================================================================

    private class Target(val text: String, val spans: List<Span>, val cell: Boolean, val write: (List<Span>) -> List<Block>)

    private fun target(): Target? {
        val f = focus ?: return null
        val i = indexOf(f.blockId)
        return when (val b = blocks.getOrNull(i)) {
            is TextBlock -> Target(b.text, b.spans, false) { sp -> with(i, b.copy(spans = sp)) }
            is TableBlock -> {
                val cell = b.rows.getOrNull(f.row)?.getOrNull(f.col) ?: return null
                Target(cell.text, cell.spans, true) { sp -> with(i, b.withCell(f.row, f.col, cell.copy(spans = sp))) }
            }
            else -> null
        }
    }

    /** Styles in effect at the caret / over the whole selection (for toolbar button states). */
    fun activeStyles(): Set<StyleKey> {
        val f = focus ?: return emptySet()
        val t = target() ?: return emptySet()
        if (f.collapsed) return pendingStyles ?: SpanOps.stylesAtCaret(t.spans, f.start).filterTo(LinkedHashSet()) { it.type != SpanType.LINK }
        return SpanOps.stylesOver(t.spans, f.min, f.max)
    }

    fun isActive(type: SpanType): Boolean = activeStyles().any { it.type == type }

    /**
     * Toggles bold / italic / underline / strike / highlight([arg] = colour) over the selection,
     * or as a pending style for the caret. Highlight with a different colour re-colours instead of removing.
     */
    fun toggleStyle(type: SpanType, arg: String? = null) {
        if (type == SpanType.LINK) return
        val f = focus ?: return
        val t = target() ?: return
        if (t.cell && type == SpanType.HIGHLIGHT) return
        val key = StyleKey(type, arg)
        if (f.collapsed) {
            val curSet = LinkedHashSet(pendingStyles ?: SpanOps.stylesAtCaret(t.spans, f.start).filter { it.type != SpanType.LINK })
            val had = curSet.any { it == key }
            curSet.removeAll { it.type == type }
            if (!had) curSet += key
            pendingStyles = curSet
            return
        }
        checkpoint()
        val a = f.min; val b = f.max
        val sp = if (SpanOps.covers(t.spans, key, a, b)) SpanOps.normalize(SpanOps.clear(t.spans, type, a, b), t.text.length)
        else SpanOps.add(t.spans, Span(a, b, type, arg), t.text.length)
        commit(t.write(sp), focus, programmatic = false)
    }

    /** Removes any highlight from the selection (or from the pending caret styles). */
    fun clearHighlight() {
        val f = focus ?: return
        val t = target() ?: return
        if (f.collapsed) {
            pendingStyles = LinkedHashSet(pendingStyles ?: SpanOps.stylesAtCaret(t.spans, f.start).filter { it.type != SpanType.LINK }).apply { removeAll { it.type == SpanType.HIGHLIGHT } }
            return
        }
        if (t.spans.none { it.type == SpanType.HIGHLIGHT && it.start < f.max && it.end > f.min }) return
        checkpoint()
        commit(t.write(SpanOps.normalize(SpanOps.clear(t.spans, SpanType.HIGHLIGHT, f.min, f.max), t.text.length)), focus, programmatic = false)
    }

    // =====================================================================================
    // Paragraph attributes
    // =====================================================================================

    private fun updateCur(transform: (TextBlock) -> TextBlock) {
        val (i, b) = cur() ?: return
        val nb = transform(b)
        if (nb == b) return
        checkpoint()
        commit(with(i, nb), focus, programmatic = false)
    }

    fun setParagraphStyle(style: ParagraphStyle) = updateCur { it.copy(style = style, collapsed = if (style.isHeading) it.collapsed else false) }

    /** Makes the paragraph a list item of [kind]; choosing the kind it already has removes the list. */
    fun setList(kind: ListKind) = updateCur {
        val k = if (it.list == kind) ListKind.NONE else kind
        it.copy(list = k, checked = if (k == ListKind.CHECK) it.checked else false)
    }

    fun toggleQuote() = updateCur { it.copy(quote = !it.quote) }
    fun indent() = updateCur { it.copy(indent = (it.indent + 1).coerceAtMost(NoteDocument.MAX_INDENT)) }
    fun outdent() = updateCur { it.copy(indent = (it.indent - 1).coerceAtLeast(0)) }

    fun indentBlock(id: String, delta: Int) {
        val i = indexOf(id)
        val b = blocks.getOrNull(i) as? TextBlock ?: return
        val ni = (b.indent + delta).coerceIn(0, NoteDocument.MAX_INDENT)
        if (ni == b.indent) return
        checkpoint()
        commit(with(i, b.copy(indent = ni)), focus, programmatic = false)
    }

    // =====================================================================================
    // Checklists
    // =====================================================================================

    fun toggleChecked(id: String) {
        val i = indexOf(id)
        val b = blocks.getOrNull(i) as? TextBlock ?: return
        if (b.list != ListKind.CHECK) return
        checkpoint()
        var list = with(i, b.copy(checked = !b.checked))
        if (autoSortChecked) list = sortRun(list, i)
        commit(list, focus, programmatic = false)
    }

    private fun checkRun(list: List<Block>, index: Int): IntRange? {
        fun isCheck(k: Int) = (list.getOrNull(k) as? TextBlock)?.list == ListKind.CHECK
        if (!isCheck(index)) return null
        var lo = index; var hi = index
        while (isCheck(lo - 1)) lo--
        while (isCheck(hi + 1)) hi++
        return lo..hi
    }

    private fun sortLevel(items: List<TextBlock>): List<TextBlock> {
        if (items.size < 2) return items
        val base = items.minOf { it.indent }
        val groups = ArrayList<MutableList<TextBlock>>()
        for (item in items) {
            if (item.indent <= base || groups.isEmpty()) groups += arrayListOf(item) else groups.last() += item
        }
        val sorted = groups.map { g ->
            val headless = g[0].indent > base
            val checked = !headless && g[0].checked
            checked to (if (headless) sortLevel(g) else listOf(g[0]) + sortLevel(g.subList(1, g.size)))
        }
        return sorted.filter { !it.first }.flatMap { it.second } + sorted.filter { it.first }.flatMap { it.second }
    }

    private fun sortRun(list: List<Block>, index: Int): List<Block> {
        val run = checkRun(list, index) ?: return list
        val items = list.subList(run.first, run.last + 1).map { it as TextBlock }
        val sorted = sortLevel(items)
        if (sorted == items) return list
        return list.subList(0, run.first) + sorted + list.subList(run.last + 1, list.size)
    }

    private fun mapRun(id: String, transform: (List<TextBlock>) -> List<TextBlock>) {
        val i = indexOf(id)
        val run = checkRun(blocks, i) ?: return
        val items = blocks.subList(run.first, run.last + 1).map { it as TextBlock }
        val out = transform(items)
        if (out == items) return
        checkpoint()
        val nb = blocks.subList(0, run.first) + out + blocks.subList(run.last + 1, blocks.size)
        val f = focus?.takeIf { c -> nb.any { it.id == c.blockId } }
        commit(nb, f, programmatic = f != focus)
    }

    fun checkAll(id: String) = mapRun(id) { r -> r.map { if (it.checked) it else it.copy(checked = true) } }
    fun uncheckAll(id: String) = mapRun(id) { r -> r.map { if (it.checked) it.copy(checked = false) else it } }
    fun deleteChecked(id: String) = mapRun(id) { r -> r.filter { !it.checked } }
    fun moveCheckedToBottom(id: String) = mapRun(id) { sortLevel(it) }

    // =====================================================================================
    // Moving blocks (drag reorder)
    // =====================================================================================

    /** A list item moves together with its more-indented children. */
    private fun groupEnd(start: Int): Int {
        val b = blocks[start] as? TextBlock ?: return start
        if (b.list == ListKind.NONE) return start
        var e = start
        while (true) {
            val n = blocks.getOrNull(e + 1) as? TextBlock ?: break
            if (n.list == ListKind.NONE || n.indent <= b.indent) break
            e++
        }
        return e
    }

    private fun groupStartBefore(index: Int, indent: Int): Int {
        var s = index
        val b = blocks[s] as? TextBlock ?: return s
        if (b.list == ListKind.NONE) return s
        while (s > 0) {
            val cur = blocks[s] as? TextBlock ?: break
            if (cur.list == ListKind.NONE || cur.indent <= indent) break
            s--
        }
        return s
    }

    fun moveBlockUp(id: String): Boolean {
        val i = indexOf(id)
        if (i <= 0) return false
        val end = groupEnd(i)
        val indent = (blocks[i] as? TextBlock)?.indent ?: 0
        val target = groupStartBefore(i - 1, indent)
        checkpoint()
        val list = blocks.toMutableList()
        val group = ArrayList(list.subList(i, end + 1))
        repeat(end - i + 1) { list.removeAt(i) }
        list.addAll(target, group)
        commit(list, focus, programmatic = false)
        return true
    }

    fun moveBlockDown(id: String): Boolean {
        val i = indexOf(id)
        if (i < 0) return false
        val end = groupEnd(i)
        if (end >= blocks.lastIndex) return false
        val nextEnd = groupEnd(end + 1)
        checkpoint()
        val list = blocks.toMutableList()
        val group = ArrayList(list.subList(i, end + 1))
        repeat(end - i + 1) { list.removeAt(i) }
        list.addAll(i + (nextEnd - end), group)
        commit(list, focus, programmatic = false)
        return true
    }

    /** Moves block [id] so that it sits at [toIndex] of the list without it. */
    fun moveBlock(id: String, toIndex: Int): Boolean {
        val i = indexOf(id)
        if (i < 0) return false
        val list = blocks.toMutableList()
        val b = list.removeAt(i)
        val t = toIndex.coerceIn(0, list.size)
        if (t == i) return false
        checkpoint()
        list.add(t, b)
        commit(list, focus, programmatic = false)
        return true
    }

    // =====================================================================================
    // Collapsible sections
    // =====================================================================================

    fun toggleCollapsed(id: String) {
        val i = indexOf(id)
        val b = blocks.getOrNull(i) as? TextBlock ?: return
        if (!b.style.isHeading) return
        checkpoint()
        val list = with(i, b.copy(collapsed = !b.collapsed))
        blocks = list; changeCount++; cache = null
        // If the caret was inside the section that just disappeared, park it on the heading.
        val f = focus
        if (f != null && f.blockId in hiddenIds()) { focus = Caret(b.id, b.text.length); selectionEpoch++ }
        refreshFind()
        lastOp = null
    }

    /** Ids of blocks hidden inside collapsed sections. */
    fun hiddenIds(): Set<String> = cached().hidden

    private fun revealInternal(id: String) {
        // Expand every collapsed heading that hides this block.
        var guard = 0
        while (id in hiddenIds() && guard++ < 8) {
            val idx = indexOf(id)
            var changed = false
            val list = blocks.toMutableList()
            val rankOfTarget = (blocks[idx] as? TextBlock)?.style?.rank ?: Int.MAX_VALUE
            var limit = rankOfTarget
            for (k in idx - 1 downTo 0) {
                val h = list[k] as? TextBlock ?: continue
                if (!h.style.isHeading) continue
                if (h.style.rank < limit) {
                    if (h.collapsed) { list[k] = h.copy(collapsed = false); changed = true }
                    limit = h.style.rank
                    if (limit <= 1) break
                }
            }
            if (!changed) break
            blocks = list; changeCount++; cache = null
        }
    }

    /** Makes sure [id] is visible (expanding sections); used by find and link navigation. */
    fun revealBlock(id: String) {
        if (id !in hiddenIds()) return
        revealInternal(id)
        refreshFind()
    }

    // =====================================================================================
    // Render info: visibility, numbering, math
    // =====================================================================================

    private class Cache(val items: List<RenderItem>, val hidden: Set<String>, val math: Map<String, String>)
    private var cache: Cache? = null
    private var cacheMath = true

    private fun cached(): Cache {
        cache?.let { if (cacheMath == mathEnabled) return it }
        val math = if (mathEnabled) MathEval.results(blocks.mapNotNull { b -> (b as? TextBlock)?.takeIf { it.text.indexOf('=') >= 0 }?.let { it.id to it.text } }) else emptyMap()
        val hidden = HashSet<String>()
        val items = ArrayList<RenderItem>(blocks.size)
        val collapsedRanks = ArrayList<Int>(3)
        val counters = IntArray(NoteDocument.MAX_INDENT + 2)
        val kinds = arrayOfNulls<ListKind>(NoteDocument.MAX_INDENT + 2)
        fun resetFrom(level: Int) { for (k in level until counters.size) { counters[k] = 0; kinds[k] = null } }
        for (b in blocks) {
            var ordinal = 0
            if (b is TextBlock) {
                if (b.list == ListKind.NONE) resetFrom(0) else {
                    val lv = b.indent.coerceIn(0, NoteDocument.MAX_INDENT)
                    resetFrom(lv + 1)
                    if (kinds[lv] != b.list) { counters[lv] = 0; kinds[lv] = b.list }
                    if (b.list == ListKind.NUMBER) { counters[lv]++; ordinal = counters[lv] }
                }
                val isHidden: Boolean
                if (b.style.isHeading) {
                    val r = b.style.rank
                    while (collapsedRanks.isNotEmpty() && collapsedRanks.last() >= r) collapsedRanks.removeAt(collapsedRanks.lastIndex)
                    isHidden = collapsedRanks.isNotEmpty()
                    if (b.collapsed) collapsedRanks += r
                } else isHidden = collapsedRanks.isNotEmpty()
                if (isHidden) hidden += b.id else items += RenderItem(b, ordinal, math[b.id])
            } else {
                resetFrom(0)
                if (collapsedRanks.isNotEmpty()) hidden += b.id else items += RenderItem(b)
            }
        }
        // The trailing paragraph must stay reachable even under a collapsed section when it is the only way to type.
        return Cache(items, hidden, math).also { cache = it; cacheMath = mathEnabled }
    }

    /** Visible rows in order (collapsed sections removed), with list ordinals and math results. */
    fun renderItems(): List<RenderItem> = cached().items
    fun mathResults(): Map<String, String> = cached().math

    // =====================================================================================
    // Inserting blocks
    // =====================================================================================

    /**
     * Inserts non-text blocks at the caret: an empty paragraph is pushed below them, a paragraph with text is split.
     * Leaves the caret in a paragraph right after the inserted blocks.
     */
    private fun insertBlocksAtCaret(newBlocks: List<Block>, focusInserted: Caret? = null) {
        if (newBlocks.isEmpty()) return
        checkpoint()
        newBlocks.forEach { everSeenIds += it.id }
        val f = focus
        val list = blocks.toMutableList()
        val fi = f?.let { indexOf(it.blockId) } ?: -1
        val after: TextBlock
        if (f != null && fi >= 0 && list[fi] is TableBlock) {
            list.addAll(fi + 1, newBlocks)
            val k = fi + 1 + newBlocks.size
            after = list.getOrNull(k) as? TextBlock ?: TextBlock().also { list.add(k, it) }
        } else {
            val (i, b) = if (fi >= 0 && list[fi] is TextBlock) fi to (list[fi] as TextBlock) else curOrLast()
            val at = (if (f != null && f.blockId == b.id) f.min else b.text.length).coerceIn(0, b.text.length)
            val plain = b.list == ListKind.NONE && !b.quote
            if (b.text.isEmpty() && plain) {
                list.addAll(i, newBlocks)
                after = b
            } else if (at >= b.text.length) {
                list.addAll(i + 1, newBlocks)
                val k = i + 1 + newBlocks.size
                after = list.getOrNull(k) as? TextBlock ?: TextBlock().also { list.add(k, it) }
            } else if (at == 0) {
                list.addAll(i, newBlocks)
                after = b
            } else {
                val left = b.copy(text = b.text.substring(0, at), spans = SpanOps.slice(b.spans, 0, at))
                val right = TextBlock(text = b.text.substring(at), spans = SpanOps.slice(b.spans, at, b.text.length),
                    style = if (b.style.isHeading) ParagraphStyle.BODY else b.style, list = b.list, indent = b.indent, quote = b.quote, checked = false)
                list[i] = left
                list.addAll(i + 1, newBlocks)
                list.add(i + 1 + newBlocks.size, right)
                after = right
            }
        }
        everSeenIds += after.id
        commit(list, focusInserted ?: Caret(after.id, 0))
        val target = (focusInserted ?: Caret(after.id, 0)).blockId
        if (target in hiddenIds()) revealInternal(target)
    }

    fun insertTable(rows: Int = 2, cols: Int = 2): String {
        val t = TableBlock(rows = List(rows) { List(cols) { TableCell() } })
        insertBlocksAtCaret(listOf(t), Caret(t.id, 0, 0, 0, 0))
        return t.id
    }

    fun insertDivider() = insertBlocksAtCaret(listOf(DividerBlock()))

    fun insertAttachments(attachmentIds: List<String>, large: Boolean = true) =
        insertBlocksAtCaret(attachmentIds.map { AttachmentBlock(attachmentId = it, large = large) })

    /** Removes a divider / attachment / table (or any block). */
    fun deleteBlock(id: String) {
        val i = indexOf(id)
        if (i < 0) return
        checkpoint()
        val list = blocks.toMutableList()
        list.removeAt(i)
        val f = focus
        val nf = if (f?.blockId == id) {
            val t = (list.getOrNull(i) as? TextBlock)?.let { Caret(it.id, 0) } ?: (list.getOrNull(i - 1) as? TextBlock)?.let { Caret(it.id, it.text.length) }
            t
        } else f
        commit(list, nf, programmatic = nf != f)
    }

    fun setAttachmentLarge(id: String, large: Boolean) {
        val i = indexOf(id)
        val b = blocks.getOrNull(i) as? AttachmentBlock ?: return
        if (b.large == large) return
        checkpoint()
        commit(with(i, b.copy(large = large)), focus, programmatic = false)
    }

    /** Note Actions → Attachment View → Set All to Small / Large. */
    fun setAllAttachmentsLarge(large: Boolean) {
        if (blocks.none { it is AttachmentBlock && it.large != large }) return
        checkpoint()
        commit(blocks.map { if (it is AttachmentBlock && it.large != large) it.copy(large = large) else it }, focus, programmatic = false)
    }

    // =====================================================================================
    // Tables
    // =====================================================================================

    private fun table(id: String): Pair<Int, TableBlock>? {
        val i = indexOf(id)
        val t = blocks.getOrNull(i) as? TableBlock ?: return null
        return i to t
    }

    private fun cellCaret(t: TableBlock, r: Int, c: Int, atEnd: Boolean = true): Caret? {
        if (t.rows.isEmpty() || t.rows[0].isEmpty()) return null
        val rr = r.coerceIn(0, t.rows.lastIndex); val cc = c.coerceIn(0, t.rows[rr].lastIndex)
        val n = if (atEnd) t.rows[rr][cc].text.length else 0
        return Caret(t.id, n, n, rr, cc)
    }

    private fun focusIn(tableId: String) = focus?.takeIf { it.blockId == tableId && it.inTable }

    /** Inserts an empty row at [at] (default: after the focused row, else at the end). */
    fun addRow(tableId: String, at: Int? = null) {
        val (i, t) = table(tableId) ?: return
        val cols = t.rows.firstOrNull()?.size ?: return
        val idx = (at ?: focusIn(tableId)?.let { it.row + 1 } ?: t.rows.size).coerceIn(0, t.rows.size)
        checkpoint()
        val nt = t.copy(rows = t.rows.toMutableList().also { it.add(idx, List(cols) { TableCell() }) })
        commit(with(i, nt), cellCaret(nt, idx, focusIn(tableId)?.col ?: 0))
    }

    fun addColumn(tableId: String, at: Int? = null) {
        val (i, t) = table(tableId) ?: return
        val cols = t.rows.firstOrNull()?.size ?: return
        val idx = (at ?: focusIn(tableId)?.let { it.col + 1 } ?: cols).coerceIn(0, cols)
        checkpoint()
        val nt = t.copy(rows = t.rows.map { r -> r.toMutableList().also { it.add(idx, TableCell()) } })
        commit(with(i, nt), cellCaret(nt, focusIn(tableId)?.row ?: 0, idx))
    }

    /** Deleting the last remaining row removes the table. */
    fun deleteRow(tableId: String, row: Int) {
        val (i, t) = table(tableId) ?: return
        if (row !in t.rows.indices) return
        if (t.rows.size <= 1) { deleteBlock(tableId); return }
        checkpoint()
        val nt = t.copy(rows = t.rows.filterIndexed { r, _ -> r != row })
        commit(with(i, nt), cellCaret(nt, minOf(row, nt.rows.lastIndex), focusIn(tableId)?.col ?: 0))
    }

    fun deleteColumn(tableId: String, col: Int) {
        val (i, t) = table(tableId) ?: return
        val cols = t.rows.firstOrNull()?.size ?: return
        if (col !in 0 until cols) return
        if (cols <= 1) { deleteBlock(tableId); return }
        checkpoint()
        val nt = t.copy(rows = t.rows.map { r -> r.filterIndexed { c, _ -> c != col } })
        commit(with(i, nt), cellCaret(nt, focusIn(tableId)?.row ?: 0, minOf(col, cols - 2)))
    }

    fun moveRow(tableId: String, from: Int, to: Int) {
        val (i, t) = table(tableId) ?: return
        if (from !in t.rows.indices || to !in t.rows.indices || from == to) return
        checkpoint()
        val nt = t.copy(rows = t.rows.toMutableList().also { it.add(to, it.removeAt(from)) })
        val f = focusIn(tableId)
        commit(with(i, nt), if (f != null && f.row == from) f.copy(row = to) else cellCaret(nt, to, f?.col ?: 0))
    }

    fun moveColumn(tableId: String, from: Int, to: Int) {
        val (i, t) = table(tableId) ?: return
        val cols = t.rows.firstOrNull()?.size ?: return
        if (from !in 0 until cols || to !in 0 until cols || from == to) return
        checkpoint()
        val nt = t.copy(rows = t.rows.map { r -> r.toMutableList().also { it.add(to, it.removeAt(from)) } })
        val f = focusIn(tableId)
        commit(with(i, nt), if (f != null && f.col == from) f.copy(col = to) else cellCaret(nt, f?.row ?: 0, to))
    }

    /** Replaces a cell's content wholesale (programmatic). */
    fun setCell(tableId: String, row: Int, col: Int, text: String, spans: List<Span> = emptyList()) {
        val (i, t) = table(tableId) ?: return
        if (t.rows.getOrNull(row)?.getOrNull(col) == null) return
        checkpoint()
        val clean = text.replace('\n', ' ')
        commit(with(i, t.withCell(row, col, TableCell(clean, SpanOps.normalize(spans, clean.length)))), focus, programmatic = focus?.let { it.blockId == tableId && it.row == row && it.col == col } == true)
    }

    /** Return / Next inside a table: next cell; from the last cell appends a row. */
    fun nextCell() {
        val f = focus ?: return
        val (i, t) = table(f.blockId) ?: return
        val cols = t.rows[f.row].size
        if (f.col + 1 < cols) { commit(blocks, cellCaret(t, f.row, f.col + 1)); return }
        if (f.row + 1 < t.rows.size) { commit(blocks, cellCaret(t, f.row + 1, 0)); return }
        checkpoint()
        val nt = t.copy(rows = t.rows + listOf(List(cols) { TableCell() }))
        commit(with(i, nt), cellCaret(nt, nt.rows.lastIndex, 0))
    }

    fun previousCell() {
        val f = focus ?: return
        val (_, t) = table(f.blockId) ?: return
        if (f.col > 0) commit(blocks, cellCaret(t, f.row, f.col - 1))
        else if (f.row > 0) commit(blocks, cellCaret(t, f.row - 1, t.rows[f.row - 1].lastIndex))
    }

    fun tableToPlainText(tableId: String): String = table(tableId)?.second?.rows?.joinToString("\n") { r -> r.joinToString("\t") { it.text } } ?: ""

    /** Convert to Text: one paragraph per row, cells separated by tabs, inline styles kept. */
    fun convertTableToText(tableId: String) {
        val (i, t) = table(tableId) ?: return
        checkpoint()
        val paras = t.rows.map { r ->
            val sb = StringBuilder(); val sp = ArrayList<Span>()
            r.forEachIndexed { c, cell ->
                if (c > 0) sb.append('\t')
                sp += SpanOps.shift(cell.spans, sb.length)
                sb.append(cell.text)
            }
            TextBlock(text = sb.toString(), spans = SpanOps.normalize(sp, sb.length)).also { everSeenIds += it.id }
        }
        val list = blocks.toMutableList()
        list.removeAt(i)
        list.addAll(i, paras)
        val first = paras.firstOrNull()
        commit(list, first?.let { Caret(it.id, it.text.length) } ?: focus?.takeIf { it.blockId != tableId })
    }

    // =====================================================================================
    // Links
    // =====================================================================================

    /** The link under / touching the caret in the focused paragraph, if any. */
    fun linkAtCaret(): Span? {
        val f = focus ?: return null
        if (f.inTable) return null
        val b = textBlock(f.blockId) ?: return null
        return SpanOps.spanAt(b.spans, SpanType.LINK, f.min, inclusiveEnd = f.collapsed && f.min > 0)
            ?.takeIf { f.max <= it.end }
    }

    fun linkAt(blockId: String, offset: Int): Span? = textBlock(blockId)?.let { SpanOps.spanAt(it.spans, SpanType.LINK, offset) }

    /**
     * Add Link: with a selection the selection becomes the link (its text replaced by [name] when given);
     * with a caret, [name] (or the URL) is inserted as a link.
     */
    fun addLink(url: String, name: String? = null) {
        val target = normalizeUrl(url)
        if (target.isEmpty()) return
        val (i, b) = curOrLast()
        val f = focus?.takeIf { it.blockId == b.id && !it.inTable } ?: Caret(b.id, b.text.length)
        checkpoint()
        val a = f.min; val e = f.max
        val label = name?.trim()?.takeIf { it.isNotEmpty() }?.replace('\n', ' ') ?: if (a == e) target else b.text.substring(a, e)
        val nt = b.text.substring(0, a) + label + b.text.substring(e)
        var sp = SpanOps.adjust(b.spans, a, e - a, label.length)
        sp = SpanOps.add(sp, Span(a, a + label.length, SpanType.LINK, target), nt.length)
        commit(with(i, b.copy(text = nt, spans = sp)), Caret(b.id, a + label.length))
    }

    fun addNoteLink(noteId: String, title: String) = addLink(NOTE_LINK_PREFIX + noteId, title.ifBlank { "Note" })

    /** Rewrites the link [span] of [blockId] with a new URL and (optionally) a new visible name. */
    fun editLink(blockId: String, span: Span, url: String, name: String? = null) {
        val i = indexOf(blockId)
        val b = blocks.getOrNull(i) as? TextBlock ?: return
        val cur = b.spans.firstOrNull { it.type == SpanType.LINK && it.start == span.start && it.end == span.end } ?: return
        val target = normalizeUrl(url)
        if (target.isEmpty()) { removeLink(blockId, cur.start); return }
        checkpoint()
        val old = b.text.substring(cur.start, cur.end)
        val label = name?.trim()?.takeIf { it.isNotEmpty() }?.replace('\n', ' ') ?: old
        val nt = b.text.substring(0, cur.start) + label + b.text.substring(cur.end)
        var sp = if (label == old) b.spans else SpanOps.adjust(SpanOps.clear(b.spans, SpanType.LINK, cur.start, cur.end), cur.start, old.length, label.length)
        sp = SpanOps.add(sp, Span(cur.start, cur.start + label.length, SpanType.LINK, target), nt.length)
        commit(with(i, b.copy(text = nt, spans = sp)), Caret(b.id, cur.start + label.length))
    }

    /** Removes the link at [offset]; the text stays. */
    fun removeLink(blockId: String, offset: Int) {
        val i = indexOf(blockId)
        val b = blocks.getOrNull(i) as? TextBlock ?: return
        val s = SpanOps.spanAt(b.spans, SpanType.LINK, offset, inclusiveEnd = true) ?: return
        checkpoint()
        commit(with(i, b.copy(spans = SpanOps.normalize(SpanOps.clear(b.spans, SpanType.LINK, s.start, s.end), b.text.length))), focus, programmatic = false)
    }

    /**
     * When the caret follows ">>query" in the focused paragraph: (offset of ">>", query). Drives the note-link picker.
     */
    fun noteLinkQuery(): Pair<Int, String>? = listOfNotNull(triggerQuery(">>", allowSpaces = true), wikiLinkQuery()).maxByOrNull { it.first }

    /** "[[query" before the caret (wiki-link syntax, see features/connections WikiLinks). */
    private fun wikiLinkQuery(): Pair<Int, String>? {
        val f = focus ?: return null
        if (!f.collapsed || f.inTable) return null
        val b = textBlock(f.blockId) ?: return null
        return company.kunj.orangenotes.features.connections.WikiLinks.openQuery(b.text, f.start, b.spans)
    }

    /** Turns the literal "[[Title]]" at [start, end) of a paragraph into a link to [noteId] labelled "Title". */
    fun convertWikiLink(blockId: String, start: Int, end: Int, noteId: String): Boolean {
        val i = indexOf(blockId)
        val b = blocks.getOrNull(i) as? TextBlock ?: return false
        if (start < 0 || end > b.text.length || start >= end) return false
        val label = company.kunj.orangenotes.features.connections.WikiLinks.innerTitle(b.text.substring(start, end)) ?: return false
        checkpoint()
        val nt = b.text.substring(0, start) + label + b.text.substring(end)
        var sp = SpanOps.adjust(b.spans, start, end - start, label.length)
        sp = SpanOps.add(sp, Span(start, start + label.length, SpanType.LINK, NOTE_LINK_PREFIX + noteId), nt.length)
        fun map(x: Int) = when { x >= end -> x - (end - start) + label.length; x > start -> start + label.length; else -> x }
        val f = focus
        val nf = if (f != null && !f.inTable && f.blockId == blockId) f.copy(start = map(f.start), end = map(f.end)) else f
        commit(with(i, b.copy(text = nt, spans = sp)), nf)
        return true
    }

    /** When the caret follows "#partial": (offset of '#', partial). Drives tag suggestions. */
    fun tagQuery(): Pair<Int, String>? = triggerQuery("#", allowSpaces = false)?.takeIf { (at, _) ->
        val t = textBlock(focus!!.blockId)!!.text
        at == 0 || !(t[at - 1].isLetterOrDigit() || t[at - 1] == '_' || t[at - 1] == '#')
    }

    private fun triggerQuery(trigger: String, allowSpaces: Boolean): Pair<Int, String>? {
        val f = focus ?: return null
        if (!f.collapsed || f.inTable) return null
        val b = textBlock(f.blockId) ?: return null
        val head = b.text.substring(0, f.start.coerceIn(0, b.text.length))
        val at = head.lastIndexOf(trigger)
        if (at < 0) return null
        val q = head.substring(at + trigger.length)
        if (q.length > 40) return null
        if (!allowSpaces && q.any { !(it.isLetterOrDigit() || it == '_' || it == '-') }) return null
        if (allowSpaces && (q.startsWith(" ") || q.contains(">>"))) return null
        if (SpanOps.spanAt(b.spans, SpanType.LINK, at) != null) return null
        return at to q
    }

    /** Replaces ">>query" before the caret with a link to the picked note. */
    fun completeNoteLink(noteId: String, title: String) {
        val (at, _) = noteLinkQuery() ?: run { addNoteLink(noteId, title); return }
        val f = focus!!
        val (i, b) = cur() ?: return
        checkpoint()
        val label = title.ifBlank { "Note" }.replace('\n', ' ')
        // "[[query" may already be followed by its closing "]]": swallow it too.
        val stop = if (b.text.startsWith("[[", at) && b.text.startsWith("]]", f.start)) f.start + 2 else f.start
        val nt = b.text.substring(0, at) + label + b.text.substring(stop)
        var sp = SpanOps.adjust(b.spans, at, stop - at, label.length)
        sp = SpanOps.add(sp, Span(at, at + label.length, SpanType.LINK, NOTE_LINK_PREFIX + noteId), nt.length)
        commit(with(i, b.copy(text = nt, spans = sp)), Caret(b.id, at + label.length))
    }

    /** Replaces "#partial" before the caret with "#tag ". */
    fun completeTag(tag: String) {
        val (at, _) = tagQuery() ?: return
        val f = focus!!
        checkpoint()
        replaceRange(f, at, f.start, "#$tag ", emptyList())
    }

    // =====================================================================================
    // Find & replace
    // =====================================================================================

    fun setFind(query: String, matchCase: Boolean = find.matchCase) {
        val keep = find.currentMatch
        find = FindState(query, matchCase)
        refreshFind(keep)
    }

    fun clearFind() { find = FindState() }

    private fun refreshFind(prefer: FindMatch? = find.currentMatch) {
        val q = find.query
        if (q.isEmpty()) { if (find.matches.isNotEmpty()) find = find.copy(matches = emptyList(), current = -1); return }
        val out = ArrayList<FindMatch>()
        fun scan(text: String, id: String, r: Int, c: Int) {
            var from = 0
            while (true) {
                val k = text.indexOf(q, from, ignoreCase = !find.matchCase)
                if (k < 0) break
                out += FindMatch(id, k, k + q.length, r, c)
                from = k + q.length
            }
        }
        for (b in blocks) when (b) {
            is TextBlock -> scan(b.text, b.id, -1, -1)
            is TableBlock -> b.rows.forEachIndexed { r, row -> row.forEachIndexed { c, cell -> scan(cell.text, b.id, r, c) } }
            else -> {}
        }
        var cur = if (out.isEmpty()) -1 else 0
        if (prefer != null && out.isNotEmpty()) {
            val same = out.indexOf(prefer)
            cur = if (same >= 0) same else {
                // first match at or after the previous position
                val order = blocks.withIndex().associate { it.value.id to it.index }
                val pi = order[prefer.blockId] ?: 0
                val k = out.indexOfFirst { m ->
                    val mi = order[m.blockId] ?: 0
                    mi > pi || (mi == pi && (m.row > prefer.row || (m.row == prefer.row && (m.col > prefer.col || (m.col == prefer.col && m.start >= prefer.start)))))
                }
                if (k >= 0) k else 0
            }
        }
        find = find.copy(matches = out, current = cur)
    }

    fun findNext(): FindMatch? = stepFind(1)
    fun findPrevious(): FindMatch? = stepFind(-1)

    private fun stepFind(d: Int): FindMatch? {
        val n = find.matches.size
        if (n == 0) return null
        find = find.copy(current = ((find.current + d) % n + n) % n)
        return find.currentMatch?.also { revealBlock(it.blockId) }
    }

    private fun replaceMatch(list: MutableList<Block>, m: FindMatch, replacement: String) {
        val i = list.indexOfFirst { it.id == m.blockId }
        when (val b = list.getOrNull(i)) {
            is TextBlock -> {
                val nt = b.text.substring(0, m.start) + replacement + b.text.substring(m.end)
                // the replacement inherits the style of the first replaced character
                val inherit = SpanOps.stylesOver(b.spans, m.start, m.start + 1)
                var sp = SpanOps.adjust(b.spans, m.start, m.end - m.start, replacement.length)
                if (replacement.isNotEmpty()) for (k in inherit) sp = SpanOps.add(sp, Span(m.start, m.start + replacement.length, k.type, k.arg), nt.length)
                list[i] = b.copy(text = nt, spans = SpanOps.normalize(sp, nt.length))
            }
            is TableBlock -> {
                val cell = b.rows[m.row][m.col]
                val rep = replacement.replace('\n', ' ')
                val nt = cell.text.substring(0, m.start) + rep + cell.text.substring(m.end)
                list[i] = b.withCell(m.row, m.col, TableCell(nt, SpanOps.normalize(SpanOps.adjust(cell.spans, m.start, m.end - m.start, rep.length), nt.length)))
            }
            else -> {}
        }
    }

    /** Replaces the current match and advances to the next one. */
    fun replaceCurrent(replacement: String): Boolean {
        val m = find.currentMatch ?: return false
        checkpoint()
        val list = blocks.toMutableList()
        val rep = replacement.replace('\n', ' ')
        replaceMatch(list, m, rep)
        val f = focus
        blocks = list; changeCount++; cache = null
        focus = f?.let { clampCaret(it) }
        selectionEpoch++
        refreshFind(m.copy(start = m.start + rep.length, end = m.start + rep.length))
        return true
    }

    /** Replaces every match; returns how many. */
    fun replaceAll(replacement: String): Int {
        val ms = find.matches
        if (ms.isEmpty()) return 0
        checkpoint()
        val list = blocks.toMutableList()
        val rep = replacement.replace('\n', ' ')
        for (m in ms.asReversed()) replaceMatch(list, m, rep) // back to front keeps earlier offsets valid
        val f = focus
        blocks = list; changeCount++; cache = null
        focus = f?.let { clampCaret(it) }
        selectionEpoch++
        refreshFind(null)
        return ms.size
    }

    // =====================================================================================
    // Paste
    // =====================================================================================

    /**
     * Paste / scanned text at the caret. Text that looks like Markdown goes through [markdownImporter];
     * otherwise every line becomes its own paragraph.
     */
    fun paste(text0: String) {
        val text = text0.replace("\r\n", "\n").replace('\r', '\n')
        if (text.isEmpty()) return
        if (focus?.inTable == true) { insertText(text.trim('\n').replace('\n', ' ')); return }
        if (looksLikeMarkdown(text)) {
            val doc = runCatching { markdownImporter?.invoke(text) }.getOrNull()
            if (doc != null && doc.blocks.isNotEmpty()) { pasteBlocks(doc.blocks); return }
        }
        pastePlain(text)
    }

    private fun pastePlain(text: String) {
        val lines = text.split('\n')
        if (lines.size == 1) {
            val f = focus ?: run { val (_, b) = curOrLast(); Caret(b.id, b.text.length) }
            checkpoint()
            val sp = if (lines[0].length >= 8 && urlRegex.matches(lines[0])) listOf(Span(0, lines[0].length, SpanType.LINK, lines[0])) else emptyList()
            replaceRange(f, f.min, f.max, lines[0], sp)
            return
        }
        val (i, b) = curOrLast()
        val f = focus?.takeIf { it.blockId == b.id } ?: Caret(b.id, b.text.length)
        checkpoint()
        val a = f.min; val e = f.max
        val tail = b.text.substring(e); val tailSpans = SpanOps.slice(b.spans, e, b.text.length)
        val list = blocks.toMutableList()
        val firstText = b.text.substring(0, a) + lines[0]
        list[i] = b.copy(text = firstText, spans = SpanOps.normalize(SpanOps.slice(b.spans, 0, a), firstText.length), collapsed = false)
        val style = if (b.style.isHeading) ParagraphStyle.BODY else b.style
        var lastId = b.id; var lastLen = firstText.length
        for (k in 1 until lines.size) {
            val isLast = k == lines.lastIndex
            val t = if (isLast) lines[k] + tail else lines[k]
            val nb = TextBlock(text = t, spans = if (isLast) SpanOps.shift(tailSpans, lines[k].length) else emptyList(), style = style, list = b.list, indent = b.indent, quote = b.quote)
            everSeenIds += nb.id
            list.add(i + k, nb)
            lastId = nb.id; lastLen = lines[k].length
        }
        commit(list, Caret(lastId, lastLen))
    }

    /** Inserts rich blocks (e.g. parsed Markdown) at the caret. */
    fun pasteBlocks(incoming: List<Block>) {
        if (incoming.isEmpty()) return
        // fresh ids: the same Markdown may be pasted twice
        val fresh = incoming.map { b ->
            when (b) {
                is TextBlock -> b.copy(id = newId(), text = b.text.replace('\n', ' '))
                is TableBlock -> b.copy(id = newId())
                is AttachmentBlock -> b.copy(id = newId())
                is DividerBlock -> b.copy(id = newId())
            }
        }
        val single = fresh.singleOrNull() as? TextBlock
        if (single != null && single.style == ParagraphStyle.BODY && single.list == ListKind.NONE && !single.quote) {
            val f = focus ?: run { val (_, b) = curOrLast(); Caret(b.id, b.text.length) }
            checkpoint()
            replaceRange(f, f.min, f.max, single.text, single.spans)
            return
        }
        val (i, b) = curOrLast()
        val f = focus?.takeIf { it.blockId == b.id } ?: Caret(b.id, b.text.length)
        checkpoint()
        fresh.forEach { everSeenIds += it.id }
        val list = blocks.toMutableList()
        val a = f.min; val e = f.max
        val left = b.copy(text = b.text.substring(0, a), spans = SpanOps.slice(b.spans, 0, a))
        val rightText = b.text.substring(e)
        var insertAt = i
        list.removeAt(i)
        if (left.text.isNotEmpty()) { list.add(insertAt, left); insertAt++ }
        list.addAll(insertAt, fresh)
        insertAt += fresh.size
        val lastText = fresh.last() as? TextBlock
        val caret: Caret
        if (rightText.isNotEmpty() || lastText == null) {
            val right = if (left.text.isEmpty()) b.copy(text = rightText, spans = SpanOps.slice(b.spans, e, b.text.length))
            else TextBlock(text = rightText, spans = SpanOps.slice(b.spans, e, b.text.length), style = if (b.style.isHeading) ParagraphStyle.BODY else b.style, list = b.list, indent = b.indent, quote = b.quote)
            everSeenIds += right.id
            list.add(insertAt, right)
            caret = Caret(right.id, 0)
        } else caret = Caret(lastText.id, lastText.text.length)
        commit(list, caret)
    }

    // =====================================================================================
    // External changes (e.g. a drawing appended by DrawingScreen while the editor was in the background)
    // =====================================================================================

    /**
     * Merges the stored document into the editor: blocks this editor has never seen are adopted (after their stored
     * predecessor when it still exists, else at the end). Blocks the user deleted here are not resurrected.
     * @return true when something was adopted. Clears undo history in that case so undo cannot drop foreign blocks.
     */
    fun mergeExternal(stored: NoteDocument): Boolean {
        val unknown = stored.blocks.filter { it.id !in everSeenIds }
        if (unknown.isEmpty()) return false
        val list = blocks.toMutableList()
        var prevId: String? = null
        for (sb in stored.blocks) {
            if (sb.id in everSeenIds) { if (list.any { it.id == sb.id }) prevId = sb.id; continue }
            val pi = prevId?.let { p -> list.indexOfFirst { it.id == p } } ?: -1
            list.add(if (pi >= 0) pi + 1 else list.size, sb)
            everSeenIds += sb.id
            prevId = sb.id
        }
        undoStack.clear(); redoStack.clear(); lastOp = null
        commit(list, focus, programmatic = false)
        return true
    }

    /** Replaces everything (initial load). Clears history. */
    fun load(doc: NoteDocument) {
        undoStack.clear(); redoStack.clear(); lastOp = null; pendingStyles = null
        blocks = ensureInvariants(doc.blocks); cache = null
        blocks.forEach { everSeenIds += it.id }
        focus = null
        selectionEpoch++
        refreshFind()
    }

    companion object {
        private const val MAX_UNDO = 200
        private const val COALESCE_MS = 3000L
        private val numberTrigger = Regex("^1[.)]$")
        internal val urlRegex = Regex("^(https?://|www\\.)\\S+$", RegexOption.IGNORE_CASE)
        private val tagRegex = Regex("(?<![\\p{L}\\p{N}_#])#([\\p{L}\\p{N}_-]{1,64})")
        private val mdBlock = Regex("(?m)^(#{1,6} \\S|[-*+] \\S|\\d+[.)] \\S|> ?\\S|[-*] \\[[ xX]\\] |\\|.+\\||```|---+\\s*$)")
        private val mdInline = Regex("(\\*\\*[^*\\n]+\\*\\*|__[^_\\n]+__|\\[[^\\]\\n]+\\]\\([^)\\s]+\\)|~~[^~\\n]+~~|`[^`\\n]+`)")

        /** Ranges of #hashtags in [text] (the '#' included), same rule as DocumentText.tagsIn. */
        fun tagRanges(text: String): List<IntRange> {
            if (text.indexOf('#') < 0) return emptyList()
            return tagRegex.findAll(text).map { it.range }.toList()
        }

        fun looksLikeMarkdown(text: String): Boolean =
            (text.indexOf('\n') >= 0 && mdBlock.containsMatchIn(text)) || mdInline.containsMatchIn(text) ||
                (text.indexOf('\n') < 0 && Regex("^#{1,6} \\S").containsMatchIn(text))

        fun normalizeUrl(raw: String): String {
            val u = raw.trim()
            if (u.isEmpty()) return ""
            if (u.contains("://") || u.startsWith("mailto:") || u.startsWith("tel:")) return u
            if (u.contains('@') && !u.contains('/') && !u.contains(' ')) return "mailto:$u"
            return "https://$u"
        }

        fun noteIdOf(url: String?): String? = url?.takeIf { it.startsWith(NOTE_LINK_PREFIX) }?.removePrefix(NOTE_LINK_PREFIX)?.substringBefore('/')?.takeIf { it.isNotEmpty() }
    }
}

val ParagraphStyle.isHeading: Boolean get() = this == ParagraphStyle.TITLE || this == ParagraphStyle.HEADING || this == ParagraphStyle.SUBHEADING

/** 1 = Title (highest) … 3 = Subheading; body styles rank below every heading. */
val ParagraphStyle.rank: Int get() = when (this) {
    ParagraphStyle.TITLE -> 1; ParagraphStyle.HEADING -> 2; ParagraphStyle.SUBHEADING -> 3; else -> Int.MAX_VALUE
}
