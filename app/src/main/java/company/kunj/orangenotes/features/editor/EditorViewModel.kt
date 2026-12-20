package company.kunj.orangenotes.features.editor

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.CheckedItemsSort
import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.export.NoteExport
import company.kunj.orangenotes.features.security.NoteLock
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Hidden first character of every paragraph field: lets a soft keyboard "backspace at position 0" reach us as a text change. */
internal const val SENTINEL = "\n"

/** Toolbar-facing snapshot of the caret's formatting. */
internal data class FormatState(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strike: Boolean = false,
    val highlight: String? = null,
    val style: ParagraphStyle? = null,
    val list: ListKind = ListKind.NONE,
    val quote: Boolean = false,
    val indent: Int = 0,
    /** Id of the table holding the caret, or null. */
    val tableId: String? = null,
    val tableRow: Int = -1,
    val tableCol: Int = -1,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val linkBlockId: String? = null,
    val link: Span? = null,
    val noteQuery: String? = null,
    val tagQuery: String? = null,
    val hasSelection: Boolean = false,
)

internal data class FocusRequest(val key: String, val token: Long)

internal fun cellKey(tableId: String, row: Int, col: Int) = "$tableId:$row:$col"

/**
 * Owns the [DocumentEditor] for one open note and mirrors what the UI needs into Compose state.
 * Scoped to the editor's back-stack entry, so it survives the trip to the drawing screen; leaving for good runs [onCleared].
 */
internal class EditorViewModel(val noteId: String, private val autoFocus: Boolean) : ViewModel() {
    private val repo = AppGraph.repo
    val editor = DocumentEditor(NoteDocument()).also { it.markdownImporter = { md -> NoteExport.fromMarkdown(md) } }

    var note by mutableStateOf<NoteEntity?>(null); private set
    /** The note row disappeared (deleted permanently): close the screen. */
    var gone by mutableStateOf(false); private set
    var loaded by mutableStateOf(false); private set
    var settings by mutableStateOf(AppSettings()); private set
    var sessionUnlocked by mutableStateOf(false); private set

    var items by mutableStateOf<List<RenderItem>>(emptyList()); private set
    var format by mutableStateOf(FormatState()); private set
    var findState by mutableStateOf(FindState()); private set
    /** Mirrors [DocumentEditor.selectionEpoch]; fields re-read their selection from the editor when it changes. */
    var selectionToken by mutableLongStateOf(0L); private set
    var focusRequest by mutableStateOf<FocusRequest?>(null); private set
    var hasFieldFocus by mutableStateOf(false); private set

    private var focusedKey: String? = null
    private var focusTokens = 0L
    private var savedCount = 0L
    /** JSON of the document as last loaded from / saved to the repository; tells external rewrites apart on resume. */
    private var storedJson: String? = null
    private val saveMutex = Mutex()
    private var saveJob: Job? = null
    private val removedAttachments = HashSet<String>()
    private var didAutoFocus = false

    val locked: Boolean get() = note?.locked == true
    val showLockScreen: Boolean get() = locked && !sessionUnlocked
    val readOnly: Boolean get() = note?.deletedAt != null

    init {
        viewModelScope.launch {
            AppGraph.settings.flow.collect { s ->
                settings = s
                editor.autoSortChecked = s.checkedItemsSort == CheckedItemsSort.AUTOMATIC
                editor.mathEnabled = s.mathResults
                if (loaded) sync()
            }
        }
        viewModelScope.launch {
            var first = true
            combine(repo.observeNote(noteId), NoteLock.sessionUnlocked) { n, u -> n to u }.collect { (n, unlocked) ->
                if (n == null) { if (!first || repo.getNote(noteId) == null) gone = true; first = false; return@collect }
                first = false
                note = n
                sessionUnlocked = unlocked
                val canShow = !n.locked || unlocked
                if (canShow && !loaded) load()
                else if (!canShow && loaded) { flush(); loaded = false; focusRequest = null }
            }
        }
    }

    private suspend fun load() {
        val doc = repo.getDocument(noteId)
        editor.load(doc)
        savedCount = editor.changeCount
        storedJson = doc.encode()
        loaded = true
        sync()
        if (autoFocus && !didAutoFocus && !readOnly) {
            didAutoFocus = true
            val firstText = editor.blocks.firstOrNull { it is TextBlock } as? TextBlock
            val empty = editor.blocks.all { it is TextBlock && it.text.isEmpty() }
            if (empty && firstText != null) edit(focus = true) { focusBlock(firstText.id, 0) } else edit(focus = true) { focusEnd() }
        }
    }

    // ---------------------------------------------------------------------------------
    // Editing entry points
    // ---------------------------------------------------------------------------------

    /** Runs an editor operation and mirrors the result. [focus] = make sure the caret's field ends up focused (keyboard up). */
    fun <T> edit(focus: Boolean = false, block: DocumentEditor.() -> T): T {
        val epoch = editor.selectionEpoch
        val r = editor.block()
        sync()
        val f = editor.focus
        if (f != null && (focus || (hasFieldFocus && editor.selectionEpoch != epoch))) {
            val key = keyOf(f)
            if (key != focusedKey || focus && !hasFieldFocus) focusRequest = FocusRequest(key, ++focusTokens)
        }
        return r
    }

    private fun keyOf(c: Caret) = if (c.inTable) cellKey(c.blockId, c.row, c.col) else c.blockId

    fun sync() {
        items = editor.renderItems()
        selectionToken = editor.selectionEpoch
        findState = editor.find
        refreshFormat()
        if (editor.changeCount != savedCount) scheduleSave()
    }

    fun refreshFormat() {
        val f = editor.focus
        val active = editor.activeStyles()
        val tb = f?.takeIf { !it.inTable }?.let { editor.textBlock(it.blockId) }
        val link = editor.linkAtCaret()
        val next = FormatState(
            bold = active.any { it.type == SpanType.BOLD },
            italic = active.any { it.type == SpanType.ITALIC },
            underline = active.any { it.type == SpanType.UNDERLINE },
            strike = active.any { it.type == SpanType.STRIKE },
            highlight = active.firstOrNull { it.type == SpanType.HIGHLIGHT }?.let { it.arg ?: "orange" },
            style = tb?.style,
            list = tb?.list ?: ListKind.NONE,
            quote = tb?.quote == true,
            indent = tb?.indent ?: 0,
            tableId = f?.takeIf { it.inTable }?.blockId,
            tableRow = f?.row ?: -1,
            tableCol = f?.col ?: -1,
            canUndo = editor.canUndo,
            canRedo = editor.canRedo,
            linkBlockId = if (link != null) f?.blockId else null,
            link = link,
            noteQuery = if (hasFieldFocus) editor.noteLinkQuery()?.second else null,
            tagQuery = if (hasFieldFocus && settings.autoConvertTags) editor.tagQuery()?.second else null,
            hasSelection = f != null && !f.collapsed,
        )
        if (next != format) format = next
    }

    /** Selection the field [key] should show, when the editor's caret is in it. */
    fun selectionFor(key: String, sentinel: Int): TextRange? {
        val f = editor.focus ?: return null
        if (keyOf(f) != key) return null
        return TextRange(f.start + sentinel, f.end + sentinel)
    }

    /**
     * A paragraph field reports a new value. Returns the value the field should keep, or null when the change was
     * handled structurally (Enter, backspace at start, paste, auto-list) and the field must re-read the model.
     */
    fun onParagraphValue(id: String, old: TextFieldValue, new0: TextFieldValue): TextFieldValue? {
        var new = new0
        if (!new.text.startsWith(SENTINEL)) {
            val deletedSentinel = old.selection.collapsed && old.selection.start <= 1 &&
                old.text.length == new.text.length + 1 && old.text.endsWith(new.text)
            if (deletedSentinel) { edit(focus = true) { backspaceAtStart(id) }; return null }
            // The hidden first character was overwritten (select-all + type / cut): put it back.
            new = TextFieldValue(SENTINEL + new.text, TextRange(new.selection.start + 1, new.selection.end + 1))
        }
        val model = new.text.substring(1)
        val s = (new.selection.start - 1).coerceAtLeast(0)
        val e = (new.selection.end - 1).coerceAtLeast(0)
        val cur = editor.textBlock(id)?.text ?: return null
        if (model == cur) {
            editor.setSelection(id, s, e)
            refreshFormat()
            return if (new.selection.min < 1) new.copy(selection = TextRange(new.selection.start.coerceAtLeast(1), new.selection.end.coerceAtLeast(1))) else new
        }
        val d = editor.diffAgainst(id, model, e) ?: return null
        val inserted = d.third
        val structural = inserted.indexOf('\n') >= 0 || (inserted.length >= 4 && DocumentEditor.looksLikeMarkdown(inserted))
        if (structural) {
            edit(focus = true) {
                setSelection(id, d.first, d.first + d.second)
                if (inserted == "\n") enter() else paste(inserted)
            }
            return null
        }
        val rewritten = editor.applyTextChange(id, model, s, e)
        sync()
        if (inserted.endsWith("]")) convertClosedWikiLink(id)
        return if (rewritten) null else new
    }

    /** The user just typed the closing "]]" of "[[Title]]": link it to that note (creating the note when missing). */
    private fun convertClosedWikiLink(blockId: String) {
        val f = editor.focus ?: return
        if (f.inTable || f.blockId != blockId || !f.collapsed) return
        val text = editor.textBlock(blockId)?.text ?: return
        val m = company.kunj.orangenotes.features.connections.WikiLinks.closedBefore(text, f.start) ?: return
        val folder = note?.folderId ?: return
        viewModelScope.launch {
            val target = company.kunj.orangenotes.features.connections.resolveOrCreateLinkedNote(m.title, folder, excludeId = noteId)
            // The paragraph may have changed meanwhile: only convert if "[[Title]]" is still where it was.
            val now = editor.textBlock(blockId)?.text ?: return@launch
            if (m.end <= now.length && now.substring(m.start, m.end) == text.substring(m.start, m.end)) edit { convertWikiLink(blockId, m.start, m.end, target) }
        }
    }

    /** A table cell field reports a new value. Returns the value to keep or null to re-read the model. */
    fun onCellValue(tableId: String, row: Int, col: Int, new: TextFieldValue): TextFieldValue? {
        val t = editor.block(tableId) as? TableBlock ?: return null
        val cur = t.rows.getOrNull(row)?.getOrNull(col)?.text ?: return null
        val nl = new.text.indexOf('\n')
        if (nl >= 0 && new.text.length == cur.length + 1 && new.text.removeRange(nl, nl + 1) == cur) {
            edit(focus = true) { setSelection(tableId, nl, nl, row, col); enter() }
            return null
        }
        val rewritten = editor.applyCellChange(tableId, row, col, new.text, new.selection.start, new.selection.end)
        sync()
        return if (rewritten) null else new
    }

    fun onFieldFocus(key: String, blockId: String, start: Int, end: Int, row: Int = -1, col: Int = -1) {
        focusedKey = key
        hasFieldFocus = true
        if (focusRequest?.key == key) focusRequest = null
        val f = editor.focus
        if (f == null || keyOf(f) != key) editor.setSelection(blockId, start, end, row, col)
        refreshFormat()
    }

    fun onFieldBlur(key: String) {
        if (focusedKey == key) { focusedKey = null; hasFieldFocus = false; refreshFormat() }
    }

    fun clearFocusRequest() { focusRequest = null }

    /** Index in [items] of the row holding [blockId] (for scrolling), or -1. */
    fun itemIndexOf(blockId: String): Int = items.indexOfFirst { it.block.id == blockId }

    fun deleteAttachmentBlock(blockId: String, attachmentId: String) {
        removedAttachments += attachmentId
        edit { deleteBlock(blockId) }
    }

    fun focusNeighbour(blockId: String, delta: Int): Boolean {
        val i = itemIndexOf(blockId)
        var k = i + delta
        while (k in items.indices) {
            val b = items[k].block
            if (b is TextBlock) { edit(focus = true) { focusBlock(b.id, if (delta < 0) Int.MAX_VALUE else 0) }; return true }
            k += delta
        }
        return false
    }

    // ---------------------------------------------------------------------------------
    // Persistence
    // ---------------------------------------------------------------------------------

    private fun scheduleSave() {
        if (readOnly) return
        saveJob?.cancel()
        saveJob = viewModelScope.launch { delay(SAVE_DEBOUNCE_MS); saveNow() }
    }

    private suspend fun saveNow() = saveMutex.withLock {
        if (!loaded || readOnly) return@withLock
        val count = editor.changeCount
        if (count == savedCount) return@withLock
        val doc = editor.document
        withContext(NonCancellable) {
            repo.saveDocument(noteId, doc)
            savedCount = count
            storedJson = doc.encode()
        }
    }

    /** Writes pending changes now (pause, before navigating to the drawing canvas, before sharing). */
    suspend fun flush() {
        saveJob?.cancel()
        saveNow()
    }

    fun flushAsync() { viewModelScope.launch { flush() } }

    /**
     * Back in the foreground: adopt blocks other screens appended to the stored document meanwhile
     * (DrawingScreen appends its AttachmentBlock itself) instead of overwriting them with our in-memory copy.
     */
    fun onResume() {
        if (!loaded) return
        viewModelScope.launch {
            saveMutex.withLock { }
            if (!loaded || showLockScreen) return@launch
            val stored = repo.getDocument(noteId)
            val json = stored.encode()
            val clean = editor.changeCount == savedCount
            if (editor.mergeExternal(stored)) sync()
            // Rewritten elsewhere (e.g. a version restored in Version History) while we had nothing unsaved: show it.
            if (clean && json != storedJson && editor.document.encode() != json) {
                saveJob?.cancel()
                editor.load(stored)
                savedCount = editor.changeCount
                sync()
            }
            storedJson = json
        }
    }

    override fun onCleared() {
        saveJob?.cancel()
        val dirty = loaded && !readOnly && editor.changeCount != savedCount
        val doc = editor.document
        val removed = removedAttachments.toSet()
        val id = noteId
        AppGraph.appScope.launch {
            saveMutex.withLock {
                if (dirty) repo.saveDocument(id, doc)
            }
            if (removed.isNotEmpty() && loaded) {
                val still = doc.blocks.mapNotNull { (it as? company.kunj.orangenotes.core.model.AttachmentBlock)?.attachmentId }.toSet()
                for (a in removed) if (a !in still) runCatching { repo.deleteAttachment(a) }
            }
            runCatching { repo.discardIfEmpty(id) }
        }
    }

    companion object {
        const val SAVE_DEBOUNCE_MS = 400L
    }
}
