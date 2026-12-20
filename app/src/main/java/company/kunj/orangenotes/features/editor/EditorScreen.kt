package company.kunj.orangenotes.features.editor

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridOn
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.UploadFile
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import company.kunj.orangenotes.features.reminders.ReminderComposerHost
import company.kunj.orangenotes.features.reminders.rememberReminderComposer
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.TagInfo
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.LightOrangeColors
import company.kunj.orangenotes.core.ui.LocalOrangeColors
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.glassSource
import company.kunj.orangenotes.features.attachments.rememberAttachmentInserter
import company.kunj.orangenotes.features.export.NoteExport
import company.kunj.orangenotes.features.integration.LaunchAction
import company.kunj.orangenotes.features.integration.NoteLauncher
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Note editor (Apple Notes style): block-based rich text over [DocumentEditor]. */
@Composable
fun EditorScreen(
    noteId: String, autoFocus: Boolean, nav: Navigator,
    /** Tablet split view (features/tablet): replaces the Back button (e.g. the full-screen toggle). */
    paneLeading: (@Composable () -> Unit)? = null,
) {
    key(noteId) {
        val vm: EditorViewModel = viewModel(key = "editor:$noteId") { EditorViewModel(noteId, autoFocus) }
        EditorContent(vm, nav, paneLeading)
    }
}

private sealed interface Sheet {
    data object Move : Sheet
    data object Lines : Sheet
    class Link(val state: LinkSheetState) : Sheet
}

internal fun Context.findFragmentActivity(): FragmentActivity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is FragmentActivity) return c; c = c.baseContext }
    return null
}

/** iOS-style note timestamp, e.g. "20 December 2026 at 10:42". */
internal fun formatNoteTimestamp(millis: Long, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String =
    SimpleDateFormat(if (is24Hour) "d MMMM yyyy 'at' HH:mm" else "d MMMM yyyy 'at' h:mm a", locale).format(Date(millis))

@Composable
private fun EditorContent(vm: EditorViewModel, nav: Navigator, paneLeading: (@Composable () -> Unit)? = null) {
    val noteId = vm.noteId
    val repo = AppGraph.repo
    val context = LocalContext.current
    val activity = remember(context) { context.findFragmentActivity() }
    val scope = rememberCoroutineScope()
    val reminderComposer = rememberReminderComposer()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    val listState = rememberLazyListState()
    val outer = OrangeTheme.colors
    val forceLight = outer.isDark && vm.settings.lightNoteBackgroundInDark
    val paper = if (forceLight) company.kunj.orangenotes.core.ui.LocalLightThemeColors.current else outer

    var menu by remember { mutableStateOf<MenuSpec?>(null) }
    var sheet by remember { mutableStateOf<Sheet?>(null) }
    var recoverPrompt by remember { mutableStateOf(false) }
    var formatOpen by remember { mutableStateOf(false) }
    var findOpen by remember { mutableStateOf(false) }
    var showCreated by remember { mutableStateOf(false) }

    val ime = WindowInsets.ime
    val imeVisible by remember(ime, density) { derivedStateOf { ime.getBottom(density) > 0 } }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val note = vm.note
    val readOnly = vm.readOnly
    val lockScreen = vm.showLockScreen
    val f = vm.format
    val editing = imeVisible || formatOpen

    val allNotes by remember { repo.observeNotes(NoteFilter.All) }.collectAsState(emptyList<NoteSummary>())
    val allTags by remember { repo.observeTags() }.collectAsState(emptyList<TagInfo>())

    // ---- lifecycle: save on pause, merge what other screens stored on resume ----
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { vm.flushAsync() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    LaunchedEffect(vm.gone) { if (vm.gone) nav.back() }

    // Light paper on a dark UI needs dark status-bar icons while this screen shows.
    DisposableEffect(forceLight, activity) {
        val w = activity?.window
        if (!forceLight || w == null) return@DisposableEffect onDispose { }
        val ctl = WindowCompat.getInsetsController(w, w.decorView)
        val prev = ctl.isAppearanceLightStatusBars
        ctl.isAppearanceLightStatusBars = true
        onDispose { ctl.isAppearanceLightStatusBars = prev }
    }

    // The format panel stands in for the keyboard; when the keyboard comes back (user tapped the text) it goes away.
    LaunchedEffect(Unit) {
        snapshotFlow { imeVisible }.drop(1).collect { visible -> if (visible) formatOpen = false }
    }

    fun openLink(url: String) {
        val target = DocumentEditor.noteIdOf(url)
        if (target != null) { if (target != noteId) nav.openNote(target, false) }
        else runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    fun stopEditing() {
        formatOpen = false
        keyboard?.hide()
        focusManager.clearFocus()
    }

    /** Structural toolbar actions need a caret; with nothing focused they act at the end of the note. */
    fun <T> act(focus: Boolean = true, block: DocumentEditor.() -> T): T = vm.edit(focus = focus && !formatOpen) {
        if (this.focus == null) focusEnd()
        block()
    }

    val inserter = rememberAttachmentInserter(
        noteId,
        onInserted = { list -> if (list.isNotEmpty()) { vm.edit { insertAttachments(list.map { it.id }) }; vm.flushAsync() } },
        onTextScanned = { text -> if (text.isNotBlank()) vm.edit { paste(text) } },
    )

    // "New Photo" / "Scan Document" launcher shortcuts ask the editor to start a capture once the note is open.
    val pending by NoteLauncher.pendingAttachmentAction.collectAsState()
    LaunchedEffect(pending, vm.loaded) {
        val p = pending
        if (p != null && p.noteId == noteId && vm.loaded && !readOnly) {
            NoteLauncher.consumePendingAttachmentAction(noteId)
            when (p.action) {
                LaunchAction.ATTACH_PHOTO -> inserter.takePhotoOrVideo()
                LaunchAction.ATTACH_SCAN -> inserter.scanDocuments()
            }
        }
    }

    val env = remember(vm, nav) {
        BlockEnv(
            vm, nav,
            onOpenLink = { openLink(it) },
            onChecklistMenu = { id ->
                menu = MenuSpec(MenuAnchor.Center, title = "Checklist", items = listOf(
                    MenuItem("Check All") { vm.edit { checkAll(id) } },
                    MenuItem("Uncheck All") { vm.edit { uncheckAll(id) } },
                    MenuItem("Move Checked to Bottom") { vm.edit { moveCheckedToBottom(id) } },
                    MenuItem("Delete Checked", destructive = true, sectionStart = true) { vm.edit { deleteChecked(id) } },
                ))
            },
            onTableHandle = { tableId, row, col ->
                val t = vm.editor.block(tableId) as? TableBlock
                if (t != null) menu = if (row >= 0) MenuSpec(MenuAnchor.Center, title = "Row", items = listOf(
                    MenuItem("Add Row") { vm.edit(focus = true) { addRow(tableId, row + 1) } },
                    MenuItem("Move Up", enabled = row > 0) { vm.edit(focus = true) { moveRow(tableId, row, row - 1) } },
                    MenuItem("Move Down", enabled = row < t.rows.lastIndex) { vm.edit(focus = true) { moveRow(tableId, row, row + 1) } },
                    MenuItem("Delete Row", destructive = true, sectionStart = true) { vm.edit(focus = true) { deleteRow(tableId, row) } },
                )) else MenuSpec(MenuAnchor.Center, title = "Column", items = listOf(
                    MenuItem("Add Column") { vm.edit(focus = true) { addColumn(tableId, col + 1) } },
                    MenuItem("Move Left", enabled = col > 0) { vm.edit(focus = true) { moveColumn(tableId, col, col - 1) } },
                    MenuItem("Move Right", enabled = col < (t.rows.firstOrNull()?.lastIndex ?: 0)) { vm.edit(focus = true) { moveColumn(tableId, col, col + 1) } },
                    MenuItem("Delete Column", destructive = true, sectionStart = true) { vm.edit(focus = true) { deleteColumn(tableId, col) } },
                ))
            },
            onDividerMenu = { id -> menu = MenuSpec(MenuAnchor.Center, items = listOf(MenuItem("Delete Divider Line", Icons.Outlined.Delete, destructive = true) { vm.edit { deleteBlock(id) } })) },
        )
    }

    // ---- suggestions that take over the toolbar while typing ">>" or "#" ----
    val noteSuggestions = f.noteQuery?.let { q -> allNotes.filter { it.id != noteId && (q.isBlank() || it.title.contains(q.trim(), ignoreCase = true)) }.take(8) }
    val tagSuggestions = f.tagQuery?.let { q -> allTags.map { it.name }.filter { it.startsWith(q, ignoreCase = true) && !it.equals(q, ignoreCase = true) }.take(8) }?.takeIf { it.isNotEmpty() }
    val showLinkBar = f.link != null && vm.hasFieldFocus && !findOpen && noteSuggestions == null

    val barHeight = 48.dp
    val bottomBarsHeight = barHeight + 8.dp + (if (showLinkBar) 50.dp else 0.dp) + (if (formatOpen) FormatPanelHeight + 8.dp else 0.dp)
    SideEffect {
        with(density) {
            env.caretTopPx = (statusTop + 64.dp).toPx()
            env.caretBottomPx = (barHeight + 20.dp + (if (showLinkBar) 50.dp else 0.dp) + (if (imeVisible) 0.dp else navBottom)).toPx()
        }
    }

    // ---- scroll the caret's row into the viewport before it asks for focus; follow find matches ----
    val req = vm.focusRequest
    LaunchedEffect(req) {
        if (req == null) return@LaunchedEffect
        val idx = vm.itemIndexOf(req.key.substringBefore(':'))
        if (idx < 0) { vm.clearFocusRequest(); return@LaunchedEffect }
        if (listState.layoutInfo.visibleItemsInfo.none { it.index == idx + 1 }) listState.scrollToItem(idx + 1)
        keyboard?.show()
    }
    val currentMatch = vm.findState.currentMatch
    LaunchedEffect(currentMatch) {
        val m = currentMatch ?: return@LaunchedEffect
        val idx = vm.itemIndexOf(m.blockId)
        if (idx >= 0 && listState.layoutInfo.visibleItemsInfo.none { it.index == idx + 1 && it.offset >= 0 }) listState.animateScrollToItem(idx + 1)
    }

    val scrolled = remember { mutableFloatStateOf(0f) }
    val scrollTracker = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { scrolled.floatValue -= consumed.y; return Offset.Zero }
        }
    }

    BackHandler(enabled = menu != null || sheet != null || recoverPrompt || formatOpen || findOpen) {
        when {
            menu != null -> menu = null
            sheet != null -> sheet = null
            recoverPrompt -> recoverPrompt = false
            findOpen -> { findOpen = false; vm.edit { clearFind() } }
            else -> formatOpen = false
        }
    }

    // ---- menus ----
    fun shareMenu() = MenuSpec(MenuAnchor.TopEnd, items = listOf(
        MenuItem("Send a Copy", Icons.Outlined.IosShare) { scope.launch { vm.flush(); NoteExport.shareNote(context, noteId) } },
        MenuItem("Copy as Markdown", Icons.Outlined.ContentCopy) {
            val md = NoteExport.toMarkdown(vm.editor.document)
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("Note", md))
        },
        MenuItem("Export as Markdown", Icons.Outlined.Description, sectionStart = true) { scope.launch { vm.flush(); NoteExport.exportMarkdownFile(context, noteId) } },
        MenuItem("Export as PDF", Icons.Outlined.PictureAsPdf) { scope.launch { vm.flush(); NoteExport.exportPdf(context, noteId) } },
        MenuItem("Print", Icons.Outlined.Print) { scope.launch { vm.flush(); NoteExport.print(context, noteId) } },
    ))

    fun attachMenu() = MenuSpec(MenuAnchor.BottomStart, items = listOf(
        MenuItem("Attach File", Icons.Outlined.UploadFile) { inserter.attachFile() },
        MenuItem("Record Audio", Icons.Outlined.Mic) { inserter.recordAudio() },
        MenuItem("Choose Photo or Video", Icons.Outlined.PhotoLibrary) { inserter.choosePhotoOrVideo() },
        MenuItem("Take Photo or Video", Icons.Outlined.PhotoCamera) { inserter.takePhotoOrVideo() },
        MenuItem("Scan Documents", Icons.Outlined.DocumentScanner) { inserter.scanDocuments() },
        MenuItem("Scan Text", Icons.Outlined.TextFields) { inserter.scanText() },
    ))

    fun tableMenu(tableId: String) = MenuSpec(MenuAnchor.BottomStart, items = listOf(
        MenuItem("Copy Table", Icons.Outlined.ContentCopy) {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager)?.setPrimaryClip(ClipData.newPlainText("Table", vm.editor.tableToPlainText(tableId)))
        },
        MenuItem("Share Table", Icons.Outlined.IosShare) {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, vm.editor.tableToPlainText(tableId))
            runCatching { context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        },
        MenuItem("Convert to Text", Icons.Outlined.TextFields) { vm.edit(focus = true) { convertTableToText(tableId) } },
        MenuItem("Delete Table", Icons.Outlined.Delete, destructive = true, sectionStart = true) { vm.edit(focus = true) { deleteBlock(tableId) } },
    ))

    fun highlightMenu() = MenuSpec(MenuAnchor.BottomStart, title = "Highlight", items = company.kunj.orangenotes.core.model.HighlightColors.names.map { name ->
        MenuItem(name.replaceFirstChar { it.uppercase() }, checked = vm.format.highlight == name) { lastHighlight = name; vm.edit { if (vm.format.highlight == name) clearHighlight() else toggleStyle(SpanType.HIGHLIGHT, name) } }
    } + MenuItem("Remove Highlight", sectionStart = true, enabled = vm.format.highlight != null) { vm.edit { clearHighlight() } })

    fun moreMenu(): MenuSpec {
        val n = note
        if (readOnly) return MenuSpec(MenuAnchor.TopEnd, items = listOf(
            MenuItem("Find in Note", Icons.Rounded.Search) { findOpen = true },
            MenuItem("Recover", Icons.Outlined.Restore) { scope.launch { repo.restoreNote(noteId) } },
            MenuItem("Delete Note", Icons.Outlined.Delete, destructive = true, sectionStart = true) { scope.launch { repo.deletePermanently(noteId) } },
        ))
        lateinit var root: MenuSpec
        val recent = allNotes.filter { it.id != noteId }.sortedByDescending { it.updatedAt }.take(6)
        root = MenuSpec(
            MenuAnchor.TopEnd,
            iconRow = listOf(
                MenuItem("Scan", Icons.Outlined.DocumentScanner) { inserter.scanDocuments() },
                MenuItem(if (n?.pinned == true) "Unpin" else "Pin", Icons.Outlined.PushPin) { scope.launch { repo.setPinned(noteId, n?.pinned != true) } },
                MenuItem(if (n?.locked == true) "Remove" else "Lock", if (n?.locked == true) Icons.Outlined.LockOpen else Icons.Outlined.Lock) {
                    val lockIt = n?.locked != true
                    val a = activity
                    if (a != null) NoteLock.authenticate(a, if (lockIt) "Lock note" else "Remove lock") { ok ->
                        if (ok) scope.launch { vm.flush(); repo.setLocked(noteId, lockIt) }
                    }
                },
            ),
            items = listOf(
                MenuItem("Find in Note", Icons.Rounded.Search) { stopEditing(); findOpen = true },
                MenuItem("Move Note", Icons.Outlined.Folder) { stopEditing(); sheet = Sheet.Move },
                MenuItem("Recent Notes", Icons.Outlined.Schedule, enabled = recent.isNotEmpty(), submenu = {
                    MenuSpec(MenuAnchor.TopEnd, title = "Recent Notes", parent = root, items = recent.map { r ->
                        MenuItem(r.title.ifBlank { "New Note" }, if (r.locked) Icons.Outlined.Lock else null) { scope.launch { vm.flush(); nav.openNote(r.id, false) } }
                    })
                }),
                MenuItem("Add Reminder…", Icons.Outlined.Alarm, enabled = n?.deletedAt == null) { stopEditing(); reminderComposer.open(noteId) },
                MenuItem("Version History", Icons.Outlined.History) { scope.launch { stopEditing(); vm.flush(); nav.openVersionHistory(noteId) } },
                MenuItem("Lines & Grids", Icons.Outlined.GridOn) { stopEditing(); sheet = Sheet.Lines },
                MenuItem("Attachment View", Icons.Outlined.Image, submenu = {
                    MenuSpec(MenuAnchor.TopEnd, title = "Attachment View", parent = root, items = listOf(
                        MenuItem("Set All to Small") { vm.edit { setAllAttachmentsLarge(false) } },
                        MenuItem("Set All to Large") { vm.edit { setAllAttachmentsLarge(true) } },
                    ))
                }),
                MenuItem("Math Results", Icons.Outlined.Calculate, submenu = {
                    MenuSpec(MenuAnchor.TopEnd, title = "Math Results", parent = root, items = listOf(
                        MenuItem("Insert Results", checked = vm.settings.mathResults) { scope.launch { AppGraph.settings.update { it.copy(mathResults = true) } } },
                        MenuItem("Off", checked = !vm.settings.mathResults) { scope.launch { AppGraph.settings.update { it.copy(mathResults = false) } } },
                    ))
                }),
                MenuItem("Duplicate", Icons.Outlined.ContentCopy, enabled = n?.locked != true) {
                    scope.launch { vm.flush(); repo.duplicateNote(noteId)?.let { nav.openNote(it.id, false) } }
                },
                MenuItem("Delete", Icons.Outlined.Delete, destructive = true, sectionStart = true) {
                    scope.launch { stopEditing(); vm.flush(); repo.deleteNote(noteId); nav.back() }
                },
            ),
        )
        return root
    }

    val actions = run {
        ToolbarActions(
            onFormat = { if (formatOpen) { formatOpen = false; keyboard?.show() } else { formatOpen = true; keyboard?.hide() } },
            onChecklist = { act { setList(ListKind.CHECK) } },
            onTable = { val t = vm.format.tableId; if (t != null) menu = tableMenu(t) else act { insertTable() } },
            onAttach = { menu = attachMenu() },
            onDraw = { scope.launch { vm.flush(); nav.openDrawing(noteId, "") } },
            onStyle = { type -> vm.edit { toggleStyle(type) } },
            onHighlight = { menu = highlightMenu() },
            onList = { kind -> act { setList(kind) } },
            onIndent = { d -> vm.edit { if (d > 0) indent() else outdent() } },
            onQuote = { act { toggleQuote() } },
            onLink = {
                val ed = vm.editor
                val fc = ed.focus
                val selected = fc?.takeIf { !it.inTable && !it.collapsed }?.let { ed.textBlock(it.blockId)?.text?.substring(it.min, it.max) } ?: ""
                sheet = Sheet.Link(LinkSheetState(initialName = selected))
            },
            onDivider = { act { insertDivider() } },
            onUndo = { vm.edit { undo() } },
            onRedo = { vm.edit { redo() } },
        )
    }

    // =====================================================================================
    Box(Modifier.fillMaxSize().background(paper.paper)) {
        // ---------- paper + content (the layer glass controls blur) ----------
        CompositionLocalProvider(LocalOrangeColors provides paper) {
            Box(Modifier.fillMaxSize().glassSource().background(paper.paper)) {
                if (lockScreen || note == null || !vm.loaded) {
                    if (lockScreen) LockedPlaceholder(Modifier.fillMaxSize()) { activity?.let { NoteLock.authenticate(it) { } } }
                } else {
                    val paperStyle = note.paperStyle
                    val is24 = remember(context) { DateFormat.is24HourFormat(context) }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize()
                            .paperPattern(paperStyle, paper.separator.copy(alpha = paper.separator.alpha * 0.55f)) { scrolled.floatValue }
                            .imePadding()
                            .padding(bottom = if (formatOpen) FormatPanelHeight + 8.dp else 0.dp)
                            .nestedScroll(scrollTracker)
                            .pointerInput(readOnly) {
                                if (!readOnly) return@pointerInput
                                // Recently Deleted notes are read-only: a tap offers to recover (spec §1.6).
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                    if (waitForUpOrCancellation(PointerEventPass.Initial) != null) recoverPrompt = true
                                }
                            },
                        contentPadding = PaddingValues(top = statusTop + 58.dp, bottom = navBottom + barHeight + 28.dp),
                    ) {
                        item(key = "\u0000timestamp", contentType = "ts") {
                            Text(
                                (if (showCreated) "Created " else "") + formatNoteTimestamp(if (showCreated) note.createdAt else note.updatedAt, is24),
                                style = OrangeType.footnote, color = paper.secondaryLabel, textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                                    .clickable(remember { MutableInteractionSource() }, indication = null) { showCreated = !showCreated }
                                    .padding(top = 2.dp, bottom = 10.dp),
                            )
                        }
                        item(key = "\u0000reminders", contentType = "reminders") {
                            company.kunj.orangenotes.features.reminders.NoteRemindersStrip(noteId, nav)
                        }
                        items(vm.items, key = { it.block.id }, contentType = { it.block::class }) { item ->
                            val mod = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null)
                            when (val b = item.block) {
                                is TextBlock -> ParagraphRow(item, env, readOnly, mod)
                                is TableBlock -> TableRowView(b, env, readOnly, mod)
                                is AttachmentBlock -> AttachmentRow(b, env, mod)
                                is DividerBlock -> DividerRow(b, env, readOnly, mod)
                            }
                        }
                        item(key = "\u0000connections", contentType = "connections") {
                            company.kunj.orangenotes.features.connections.NoteConnectionsFooter(noteId, nav)
                        }
                        item(key = "\u0000tail", contentType = "tail") {
                            // Tapping the empty paper below the text puts the caret at the end of the note.
                            Spacer(
                                Modifier.fillMaxWidth().fillParentMaxHeight(0.6f)
                                    .clickable(remember { MutableInteractionSource() }, indication = null, enabled = !readOnly) { vm.edit(focus = true) { focusEnd() } },
                            )
                        }
                    }
                }
                // scroll edge effect: content fades under the floating bars
                Box(Modifier.fillMaxWidth().height(statusTop + 44.dp).background(Brush.verticalGradient(listOf(paper.paper.copy(alpha = 0.94f), paper.paper.copy(alpha = 0f)))))
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().height(navBottom + 40.dp).background(Brush.verticalGradient(listOf(paper.paper.copy(alpha = 0f), paper.paper.copy(alpha = 0.9f)))))
            }
        }

        // ---------- top bar ----------
        if (lockScreen) {
            Row(Modifier.statusBarsPadding().fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                if (paneLeading != null) paneLeading() else GlassIconButton(Icons.Rounded.ArrowBackIosNew, "Back", { nav.back() })
                Spacer(Modifier.weight(1f))
                GlassIconButton(Icons.Outlined.Lock, "View note", { activity?.let { NoteLock.authenticate(it) { } } })
            }
        } else {
            EditorTopBar(
                Modifier.statusBarsPadding(), editing = editing && !findOpen, showContentActions = vm.loaded && note != null,
                canUndo = f.canUndo, canRedo = f.canRedo,
                lockOpen = if (vm.locked) true else null,
                onBack = { stopEditing(); nav.back() },
                onUndo = { vm.edit { undo() } }, onRedo = { vm.edit { redo() } },
                onShare = { menu = shareMenu() }, onMore = { menu = moreMenu() },
                onLock = { scope.launch { stopEditing(); vm.flush(); NoteLock.lockNow() } },
                onDone = { stopEditing() },
                leading = paneLeading,
            )
        }

        // ---------- bottom: suggestions / link bar / toolbar / find bar / format panel ----------
        if (!lockScreen && vm.loaded && note != null) {
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().imePadding().navigationBarsPadding().padding(start = 12.dp, end = 12.dp, bottom = 8.dp)) {
                when {
                    findOpen -> FindBar(
                        Modifier.fillMaxWidth(), vm.findState, readOnly,
                        onQuery = { q -> vm.edit { setFind(q) } },
                        onNext = { vm.edit { findNext() } }, onPrev = { vm.edit { findPrevious() } },
                        onReplace = { r -> vm.edit { replaceCurrent(r) } }, onReplaceAll = { r -> vm.edit { replaceAll(r) } },
                        onDone = { findOpen = false; vm.edit { clearFind() }; stopEditing() },
                    )
                    readOnly -> {}
                    else -> {
                        if (showLinkBar) {
                            val link = f.link!!
                            val blockId = f.linkBlockId!!
                            val target = DocumentEditor.noteIdOf(link.arg)
                            val label = if (target != null) allNotes.firstOrNull { it.id == target }?.title?.ifBlank { "New Note" }?.let { "Note: $it" } ?: "Linked note" else link.arg.orEmpty()
                            LinkBar(
                                Modifier.fillMaxWidth().padding(bottom = 6.dp), label,
                                onOpen = { link.arg?.let { url -> scope.launch { vm.flush(); openLink(url) } } },
                                onEdit = {
                                    val text = vm.editor.textBlock(blockId)?.text.orEmpty()
                                    sheet = Sheet.Link(LinkSheetState(blockId to link, if (target != null) "" else link.arg.orEmpty(), text.substring(link.start.coerceAtMost(text.length), link.end.coerceAtMost(text.length))))
                                },
                                onRemove = { vm.edit { removeLink(blockId, link.start) } },
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when {
                                noteSuggestions != null -> {
                                    // "Create “…”" when no note has exactly the typed title (">>query" / "[[query").
                                    val create = company.kunj.orangenotes.features.connections.WikiLinks.createCandidate(f.noteQuery.orEmpty(), allNotes.map { it.title })
                                    SuggestionBar(Modifier.weight(1f), Icons.Outlined.Edit, noteLabels(noteSuggestions) + listOfNotNull(create?.let { "Create “${it.take(40)}”" }), "Type a note title") { i ->
                                        val n = noteSuggestions.getOrNull(i)
                                        if (n != null) vm.edit(focus = true) { completeNoteLink(n.id, n.title.ifBlank { "New Note" }) }
                                        else if (create != null) scope.launch {
                                            val id = company.kunj.orangenotes.features.connections.resolveOrCreateLinkedNote(create, note.folderId, excludeId = noteId)
                                            vm.edit(focus = true) { completeNoteLink(id, create) }
                                        }
                                    }
                                }
                                tagSuggestions != null -> SuggestionBar(Modifier.weight(1f), Icons.Outlined.Tag, tagSuggestions.map { "#$it" }, "") { i -> vm.edit(focus = true) { completeTag(tagSuggestions[i]) } }
                                else -> EditorToolbar(f, formatOpen, actions, Modifier.weight(1f))
                            }
                            if (!editing) {
                                // New Note stays available at the bottom-right inside a note (spec §8.5).
                                Spacer(Modifier.width(10.dp))
                                GlassIconButton(Icons.Outlined.Edit, "New note", {
                                    scope.launch {
                                        vm.flush()
                                        val created = repo.createNote(note.folderId)
                                        nav.openNote(created.id, true)
                                    }
                                }, size = 48.dp)
                            }
                        }
                        if (formatOpen) {
                            FormatPanel(
                                f, actions,
                                onParagraphStyle = { st -> act(focus = false) { setParagraphStyle(st) } },
                                onHighlightColor = { name -> vm.edit { if (name == null) clearHighlight() else if (vm.format.highlight != name) toggleStyle(SpanType.HIGHLIGHT, name) } },
                                onClose = { formatOpen = false; if (vm.hasFieldFocus) keyboard?.show() },
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                    }
                }
            }
        }

        // ---------- overlays ----------
        ReminderComposerHost(reminderComposer)
        EditorMenuHost(
            menu, topInset = statusTop + 58.dp,
            bottomInset = bottomBarsHeight + 6.dp,
            onDismiss = { menu = null }, onNavigate = { menu = it },
        )
        when (val s = sheet) {
            null -> {}
            Sheet.Move -> MoveNoteSheet(note?.folderId, 0.dp, { sheet = null }) { folderId -> sheet = null; scope.launch { repo.moveNote(noteId, folderId) } }
            Sheet.Lines -> LinesGridsSheet(note?.paperStyle ?: "NONE", 0.dp, { sheet = null }) { st -> sheet = null; scope.launch { repo.setPaperStyle(noteId, st) } }
            is Sheet.Link -> {
                val editingLink = s.state.editing
                LinkSheet(
                    s.state, noteId, 0.dp, onDismiss = { sheet = null },
                    onSubmit = { url, name ->
                        sheet = null
                        if (editingLink != null) vm.edit(focus = true) { editLink(editingLink.first, editingLink.second, url, name) }
                        else act { addLink(url, name) }
                    },
                    onPickNote = { n, name ->
                        sheet = null
                        val title = name.ifBlank { n.title.ifBlank { "New Note" } }
                        if (editingLink != null) vm.edit(focus = true) { editLink(editingLink.first, editingLink.second, company.kunj.orangenotes.core.model.NOTE_LINK_PREFIX + n.id, title) }
                        else act { addNoteLink(n.id, title) }
                    },
                    onRemove = if (editingLink != null) ({ sheet = null; vm.edit { removeLink(editingLink.first, editingLink.second.start) } }) else null,
                )
            }
        }
        if (recoverPrompt) {
            EditorAlert(
                "Recently Deleted Note", "To edit this note, you'll need to recover it.", "Recover",
                onConfirm = { recoverPrompt = false; scope.launch { repo.restoreNote(noteId) } },
                onDismiss = { recoverPrompt = false },
            )
        }
    }
}
