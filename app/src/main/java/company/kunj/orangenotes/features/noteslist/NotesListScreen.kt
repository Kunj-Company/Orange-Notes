package company.kunj.orangenotes.features.noteslist

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.ViewList
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.FolderViewPrefs
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.RECENTLY_DELETED_DAYS
import company.kunj.orangenotes.core.data.SortBy
import company.kunj.orangenotes.core.data.SortDirection
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.data.TagMatch
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.folders.FolderLogic
import company.kunj.orangenotes.features.folders.FolderOps
import company.kunj.orangenotes.features.folders.FolderPickRequest
import company.kunj.orangenotes.features.folders.FolderPickerSheet
import company.kunj.orangenotes.features.folders.SmartFilterEditorState
import company.kunj.orangenotes.features.folders.SmartFolderRequest
import company.kunj.orangenotes.features.folders.SmartFolderSheet
import company.kunj.orangenotes.features.noteslist.logic.NoteListLogic
import company.kunj.orangenotes.features.noteslist.logic.NoteSections
import company.kunj.orangenotes.features.noteslist.logic.TagSelection
import company.kunj.orangenotes.features.noteslist.ui.BackButton
import company.kunj.orangenotes.features.noteslist.ui.CollapsibleHeader
import company.kunj.orangenotes.features.noteslist.ui.DialogsHost
import company.kunj.orangenotes.features.noteslist.ui.GlassTextButton
import company.kunj.orangenotes.features.noteslist.ui.LargeTitleScaffold
import company.kunj.orangenotes.features.noteslist.ui.MenuAction
import company.kunj.orangenotes.features.noteslist.ui.MenuEntry
import company.kunj.orangenotes.features.noteslist.ui.MenuSeparator
import company.kunj.orangenotes.features.noteslist.ui.MenuSpec
import company.kunj.orangenotes.features.noteslist.ui.OverlayHost
import company.kunj.orangenotes.features.noteslist.ui.PromptSpec
import company.kunj.orangenotes.features.noteslist.ui.SearchUiState
import company.kunj.orangenotes.features.noteslist.ui.SegmentedControl
import company.kunj.orangenotes.features.noteslist.ui.SwipeAction
import company.kunj.orangenotes.features.noteslist.ui.SwipeRow
import company.kunj.orangenotes.features.noteslist.ui.TagChip
import company.kunj.orangenotes.features.noteslist.ui.cardShape
import company.kunj.orangenotes.features.noteslist.ui.menuAnchor
import company.kunj.orangenotes.features.noteslist.ui.rememberAnchor
import company.kunj.orangenotes.features.noteslist.ui.rememberDialogs
import company.kunj.orangenotes.features.noteslist.ui.rememberSwipeCoordinator
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.features.tablet.ListPaneHooks
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Notes list for a filter (list/gallery, pinned, date groups, swipe actions, context menus, multi-select, search).
 * [pane] non-null = middle pane of the tablet split view (features/tablet): highlights the open note, reports the order.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NotesListScreen(filter: NoteFilter, title: String, nav: Navigator, pane: ListPaneHooks? = null) = OverlayHost {
    val c = OrangeTheme.colors
    val repo = AppGraph.repo
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val dialogs = rememberDialogs()
    val actions = rememberNoteActions(nav, dialogs)
    val search = remember { SearchUiState() }
    val listState = rememberLazyListState()
    val swipes = rememberSwipeCoordinator()
    val use24 = rememberUse24Hour()

    val isDeleted = filter is NoteFilter.RecentlyDeleted
    var tagSel by remember(filter) { mutableStateOf((filter as? NoteFilter.Tags)?.let { TagSelection(it.names, matchAll = it.matchAll) } ?: TagSelection()) }
    val effectiveFilter: NoteFilter = if (filter is NoteFilter.Tags) tagSel.toFilter() else filter

    val settings by remember { AppGraph.settings.flow }.collectAsStateWithLifecycle(AppSettings())
    val rawNotes by remember(effectiveFilter) { repo.observeNotes(effectiveFilter) }.collectAsStateWithLifecycle(null)
    val tree by remember { repo.observeFolderTree() }.collectAsStateWithLifecycle(emptyList())
    val allTags by remember { repo.observeTags() }.collectAsStateWithLifecycle(emptyList())
    val unlocked by NoteLock.sessionUnlocked.collectAsStateWithLifecycle()
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(60_000); value = System.currentTimeMillis() } }

    val folderId = (filter as? NoteFilter.Folder)?.folderId ?: (filter as? NoteFilter.Smart)?.folderId
    val node = folderId?.let { id -> tree.firstOrNull { it.folder.id == id } }
    val folderNames = remember(tree) { tree.associate { it.folder.id to it.folder.name } }
    val screenTitle = when (filter) {
        is NoteFilter.Tags -> tagSel.title
        else -> node?.folder?.name ?: title.ifBlank { if (isDeleted) "Recently Deleted" else "Notes" }
    }

    val prefsKey = NoteListLogic.prefsKey(filter)
    val prefs = settings.folderViewPrefs[prefsKey] ?: FolderViewPrefs()
    val sortBy = prefs.sortBy ?: settings.sortBy
    val sortDir = prefs.sortDirection ?: settings.sortDirection
    val groupByDate = prefs.groupByDate ?: settings.groupByDate
    fun updatePrefs(change: (FolderViewPrefs) -> FolderViewPrefs) {
        scope.launch { AppGraph.settings.update { s -> s.copy(folderViewPrefs = s.folderViewPrefs + (prefsKey to change(s.folderViewPrefs[prefsKey] ?: FolderViewPrefs()))) } }
    }

    val sections: NoteSections = remember(rawNotes, tagSel, sortBy, sortDir, groupByDate, now / 3_600_000) {
        val list = tagSel.apply(rawNotes.orEmpty())
        if (isDeleted) NoteListLogic.buildSections(list, SortBy.DATE_EDITED, false, now, separatePinned = false)
        else NoteListLogic.buildSections(repo.sort(list, sortBy, sortDir), sortBy, groupByDate, now)
    }
    val showFolder = NoteListLogic.showsFolderLine(filter)
    val scopeIds = remember(sections) { sections.all.mapTo(HashSet()) { it.id } }

    var pinnedCollapsed by rememberSaveable { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var pickRequest by remember { mutableStateOf<FolderPickRequest?>(null) }
    var smartRequest by remember { mutableStateOf<SmartFolderRequest?>(null) }
    fun endSelection() { selecting = false; selected = emptySet() }
    LaunchedEffect(sections) { if (selected.isNotEmpty()) selected = selected intersect scopeIds }
    if (pane != null) {
        LaunchedEffect(sections, rawNotes != null) { if (rawNotes != null) pane.onNotesShown(sections.all.map { it.id }) }
        if (pane.searchRequested) LaunchedEffect(Unit) { if (pane.consumeSearchRequest()) search.active = true }
    }

    // ----- actions -----

    fun requestMove(notes: List<NoteSummary>, onDone: () -> Unit = {}) {
        if (notes.isEmpty()) return
        val single = notes.singleOrNull()
        pickRequest = FolderPickRequest(
            title = "Select a folder",
            subtitle = single?.displayTitle() ?: "${notes.size} Notes",
            targets = FolderLogic.noteTargets(tree),
            currentId = if (isDeleted) null else notes.map { it.folderId }.distinct().singleOrNull(),
            onPick = { target -> if (target != null) { actions.move(notes.map { it.id }, target, isDeleted); onDone() } },
        )
    }

    fun deleteNotes(notes: List<NoteSummary>, onDone: () -> Unit = {}) {
        if (isDeleted) actions.deleteForever(notes.map { it.id }, onDone) else { actions.delete(notes.map { it.id }); onDone() }
    }

    fun rowDate(n: NoteSummary) = rowDateText(n, NoteListLogic.sortTime(n, sortBy), now, use24)

    fun noteMenu(n: NoteSummary): MenuSpec {
        val items: List<MenuEntry> = if (isDeleted) listOf(
            MenuAction("Recover", Icons.Outlined.Restore) { actions.recover(listOf(n.id)) },
            MenuAction("Move", Icons.Outlined.Folder) { requestMove(listOf(n)) },
            MenuSeparator,
            MenuAction("Delete", Icons.Outlined.Delete, destructive = true) { deleteNotes(listOf(n)) },
        ) else listOf(
            MenuAction(if (n.pinned) "Unpin Note" else "Pin Note", Icons.Outlined.PushPin) { actions.setPinned(listOf(n.id), !n.pinned) },
            MenuAction(if (n.locked) "Remove Lock" else "Lock Note", if (n.locked) Icons.Outlined.LockOpen else Icons.Outlined.Lock) { actions.toggleLock(n) },
            MenuAction("Send a Copy", Icons.Outlined.IosShare) { actions.share(n) },
            MenuAction("Move", Icons.Outlined.Folder) { requestMove(listOf(n)) },
            MenuAction("Duplicate", Icons.Outlined.ContentCopy, enabled = !n.locked) { actions.duplicate(n) },
            MenuSeparator,
            MenuAction("Delete", Icons.Outlined.Delete, destructive = true) { deleteNotes(listOf(n)) },
        )
        return MenuSpec(items, preview = { NotePreviewCard(n, rowDate(n), if (showFolder) folderNames[n.folderId] else null) })
    }

    fun onNoteClick(n: NoteSummary) {
        if (selecting) selected = if (n.id in selected) selected - n.id else selected + n.id else actions.open(n)
    }

    fun onNoteLongClick(n: NoteSummary) {
        if (selecting) return
        swipes.closeAll()
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        dialogs.menu = noteMenu(n)
    }

    fun compose() {
        val target = (filter as? NoteFilter.Folder)?.folderId?.takeIf { node?.isSmart == false } ?: SystemFolders.NOTES
        val tags = when (filter) {
            is NoteFilter.Tags -> tagSel.composeText
            is NoteFilter.Smart -> node?.folder?.smartFilterJson?.let(repo::decodeSmart)
                ?.takeIf { it.tagMatch == TagMatch.ALL || it.tags.size == 1 }?.tags?.joinToString(" ") { "#$it" }.orEmpty()
            else -> ""
        }
        actions.create(target, tags)
    }

    fun folderMenu(): List<MenuEntry> {
        val items = ArrayList<MenuEntry>()
        items += if (settings.galleryView) MenuAction("View as List", Icons.Outlined.ViewList) { scope.launch { AppGraph.settings.update { it.copy(galleryView = false) } } }
        else MenuAction("View as Gallery", Icons.Outlined.GridView) { scope.launch { AppGraph.settings.update { it.copy(galleryView = true) } } }
        items += MenuAction("Select Notes", Icons.Outlined.CheckCircle, enabled = sections.total > 0) { swipes.closeAll(); selecting = true }
        if (isDeleted) {
            items += MenuSeparator
            items += MenuAction("Delete All", Icons.Outlined.Delete, destructive = true, enabled = sections.total > 0) { deleteNotes(sections.all) }
            return items
        }
        items += MenuAction("View Attachments", Icons.Outlined.AttachFile) { nav.openAttachmentsBrowser() }
        val n = node
        val folderItems = ArrayList<MenuEntry>()
        if (n != null && !n.isSmart && !n.isSystem) {
            folderItems += MenuAction("Add Folder", Icons.Outlined.CreateNewFolder) {
                dialogs.prompt = PromptSpec("New Folder", "Enter a name for this folder.", placeholder = "Name", onConfirm = { name -> scope.launch { repo.createFolder(name, n.folder.id) } })
            }
        }
        if (n != null && !n.isSystem) {
            folderItems += MenuAction("Move This Folder", Icons.Outlined.DriveFileMove) {
                pickRequest = FolderPickRequest(
                    "Move “${n.folder.name}”", "Select a new location for this folder.", FolderLogic.folderTargets(tree, n.folder.id),
                    currentId = n.folder.parentId, allowTopLevel = true, currentIsTopLevel = n.folder.parentId == null,
                    onPick = { target -> scope.launch { repo.moveFolder(n.folder.id, target) } },
                )
            }
            folderItems += MenuAction("Rename", Icons.Outlined.Edit) {
                dialogs.prompt = PromptSpec("Rename Folder", initial = n.folder.name, placeholder = "Name", onConfirm = { name -> scope.launch { repo.renameFolder(n.folder.id, name) } })
            }
        }
        if (n != null && n.isSmart) {
            folderItems += MenuAction("Edit Smart Folder", Icons.Outlined.Settings) {
                n.folder.smartFilterJson?.let(repo::decodeSmart)?.let { smartRequest = SmartFolderRequest(SmartFilterEditorState.forExisting(n.folder.name, it), n.folder.id) }
            }
        } else if (n != null && !n.isSystem) {
            folderItems += MenuAction("Convert to Smart Folder", Icons.Outlined.Settings) {
                val blocker = FolderLogic.convertBlocker(n, rawNotes.orEmpty())
                if (blocker != null) dialogs.info("Can't Convert Folder", blocker)
                else dialogs.confirm(
                    "Convert to Smart Folder?",
                    "The notes in “${n.folder.name}” will move to the Notes folder and be tagged #${FolderLogic.tagNameFor(n.folder.name)}. This can't be undone.",
                    "Convert", destructive = false,
                ) {
                    scope.launch { FolderOps.convertToSmart(n); nav.back(); nav.openList(NoteFilter.Smart(n.folder.id), n.folder.name) }
                }
            }
        }
        if (filter is NoteFilter.Tags) {
            folderItems += MenuAction("Create Smart Folder", Icons.Outlined.Settings, enabled = tagSel.included.isNotEmpty()) {
                val st = SmartFilterEditorState.forNew(tagSel.included.joinToString(" ") { "#$it" }, tagSel.included)
                    .withTagMatch(if (tagSel.matchAll) TagMatch.ALL else TagMatch.ANY)
                smartRequest = SmartFolderRequest(st)
            }
        }
        if (folderItems.isNotEmpty()) { items += MenuSeparator; items += folderItems }
        items += MenuSeparator
        items += MenuAction(
            "Sort By", Icons.Outlined.SwapVert, value = NoteListLogic.sortLabel(sortBy),
            submenu = buildList {
                add(MenuAction("Default (${NoteListLogic.sortLabel(settings.sortBy)})", checked = prefs.sortBy == null) { updatePrefs { it.copy(sortBy = null, sortDirection = null) } })
                SortBy.entries.forEach { s -> add(MenuAction(NoteListLogic.sortLabel(s), checked = prefs.sortBy == s) { updatePrefs { it.copy(sortBy = s) } }) }
                add(MenuSeparator)
                SortDirection.entries.forEach { d -> add(MenuAction(NoteListLogic.directionLabel(sortBy, d), checked = sortDir == d) { updatePrefs { it.copy(sortDirection = d) } }) }
            },
        )
        items += MenuAction(
            "Group By Date", Icons.Outlined.CalendarToday, value = if (groupByDate) "On" else "Off",
            submenu = listOf(
                MenuAction("Default (${if (settings.groupByDate) "On" else "Off"})", checked = prefs.groupByDate == null) { updatePrefs { it.copy(groupByDate = null) } },
                MenuAction("On", checked = prefs.groupByDate == true) { updatePrefs { it.copy(groupByDate = true) } },
                MenuAction("Off", checked = prefs.groupByDate == false) { updatePrefs { it.copy(groupByDate = false) } },
            ),
        )
        return items
    }

    // ----- rows -----

    @Composable
    fun LazyItemScope.ListRow(n: NoteSummary, index: Int, count: Int) {
        val open = pane != null && !selecting && n.id == pane.selectedNoteId
        val rowBg = if (open) c.accent.copy(alpha = if (c.isDark) 0.34f else 0.22f).compositeOver(c.card) else c.card
        Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(cardShape(index, count)).background(rowBg)) {
            val leading = if (isDeleted) emptyList() else listOf(
                SwipeAction(Icons.Outlined.PushPin, if (n.pinned) "Unpin" else "Pin", c.accent) { actions.setPinned(listOf(n.id), !n.pinned) },
            )
            val trailing = if (isDeleted) listOf(
                SwipeAction(Icons.Outlined.Folder, "Move", c.purple) { requestMove(listOf(n)) },
                SwipeAction(Icons.Outlined.Delete, "Delete", c.red) { deleteNotes(listOf(n)) },
            ) else listOf(
                SwipeAction(Icons.Outlined.IosShare, "Share", c.blue) { actions.share(n) },
                SwipeAction(Icons.Outlined.Folder, "Move", c.purple) { requestMove(listOf(n)) },
                SwipeAction(Icons.Outlined.Delete, "Delete", c.red) { deleteNotes(listOf(n)) },
            )
            SwipeRow(n.id, swipes, rowBg, leading = leading, trailing = trailing, enabled = !selecting) {
                NoteRowContent(
                    n, AnnotatedString(n.displayTitle()), rowDate(n), AnnotatedString(n.displaySnippet()),
                    modifier = Modifier.combinedClickable(onClick = { onNoteClick(n) }, onLongClick = { onNoteLongClick(n) }),
                    folderName = if (showFolder) folderNames[n.folderId] else null,
                    selected = if (selecting) n.id in selected else null, unlocked = unlocked,
                )
            }
            if (index < count - 1) RowSeparator(16.dp)
        }
    }

    val columns = if (LocalConfiguration.current.screenWidthDp >= 420) 3 else 2

    fun LazyListScope.noteItems(notes: List<NoteSummary>) {
        if (settings.galleryView) {
            items(notes.chunked(columns), key = { row -> "g:" + row.first().id }, contentType = { "tiles" }) { row ->
                Row(Modifier.animateItem().fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    row.forEach { n ->
                        NoteTile(
                            n, rowDate(n),
                            Modifier.weight(1f).combinedClickable(remember { MutableInteractionSource() }, indication = null, onClick = { onNoteClick(n) }, onLongClick = { onNoteLongClick(n) }),
                            selected = if (selecting) n.id in selected else null, unlocked = unlocked,
                        )
                    }
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        } else {
            itemsIndexed(notes, key = { _, n -> n.id }, contentType = { _, _ -> "note" }) { i, n -> ListRow(n, i, notes.size) }
        }
    }

    val selectBar: @Composable () -> Unit = {
        val chosen = sections.all.filter { it.id in selected }
        val none = chosen.isEmpty()
        val targets = if (none) sections.all else chosen
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GlassTextButton(if (none) "Move All" else "Move", { requestMove(targets, ::endSelection) }, enabled = targets.isNotEmpty(), height = 48.dp)
            Spacer(Modifier.weight(1f))
            if (!none && !isDeleted) {
                val allPinned = chosen.all { it.pinned }
                GlassIconButton(Icons.Outlined.PushPin, if (allPinned) "Unpin" else "Pin", { actions.setPinned(chosen.map { it.id }, !allPinned); endSelection() }, size = 48.dp)
                Spacer(Modifier.weight(1f))
            }
            if (!none && isDeleted) {
                GlassTextButton("Recover", { actions.recover(chosen.map { it.id }); endSelection() }, height = 48.dp)
                Spacer(Modifier.weight(1f))
            }
            GlassTextButton(
                if (none) "Delete All" else "Delete",
                {
                    if (none && !isDeleted) dialogs.confirm("Delete All Notes?", "All ${targets.size} notes in this list will be moved to Recently Deleted.", "Delete All") { deleteNotes(targets, ::endSelection) }
                    else deleteNotes(targets, ::endSelection)
                },
                color = c.red, enabled = targets.isNotEmpty(), height = 48.dp,
            )
        }
    }

    val moreAnchor = rememberAnchor()
    LargeTitleScaffold(
        title = screenTitle,
        listState = listState,
        search = search,
        onCompose = ::compose,
        showCompose = !isDeleted,
        searchContent = { padding ->
            SearchContent(search, padding, actions, unlocked, scopeName = screenTitle.takeIf { filter !is NoteFilter.All }, scopeIds = scopeIds.takeIf { filter !is NoteFilter.All })
        },
        topLeft = { if (pane != null && !selecting) pane.topLeft?.invoke() else BackButton { if (selecting) endSelection() else nav.back() } },
        topRight = {
            if (selecting) GlassIconButton(Icons.Rounded.Check, "Done", ::endSelection, filled = true)
            else GlassIconButton(Icons.Rounded.MoreHoriz, "Folder Actions", { swipes.closeAll(); dialogs.menu = MenuSpec(folderMenu(), moreAnchor.value) }, Modifier.menuAnchor(moreAnchor))
        },
        bottomBar = if (selecting) selectBar else null,
    ) {
        if (isDeleted) item(key = "h:banner") {
            Text(
                "Notes are available here for $RECENTLY_DELETED_DAYS days. After that time, notes will be permanently deleted.",
                style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.animateItem().padding(horizontal = 20.dp).padding(top = 2.dp, bottom = 10.dp),
            )
        }
        if (filter is NoteFilter.Tags) item(key = "h:tags") {
            Column(Modifier.animateItem()) {
                LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    item(key = "all") {
                        TagChip("All Tags", selected = tagSel.isAllTags, modifier = Modifier.clip(CircleShape).clickable { tagSel = tagSel.clear() })
                    }
                    items(allTags, key = { it.name.lowercase() }) { t ->
                        val st = tagSel.stateOf(t.name)
                        TagChip(
                            "#${t.name}", selected = st == TagSelection.State.INCLUDED, struck = st == TagSelection.State.EXCLUDED,
                            modifier = Modifier.animateItem().clip(CircleShape).clickable { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); tagSel = tagSel.cycle(t.name) },
                        )
                    }
                }
                if (tagSel.included.size > 1) {
                    SegmentedControl(
                        listOf(true to "Match All Tags", false to "Match Any Tag"), tagSel.matchAll, { tagSel = tagSel.copy(matchAll = it) },
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(),
                    )
                }
            }
        }
        if (unlocked && !isDeleted && sections.all.any { it.locked }) item(key = "h:lock") {
            Row(
                Modifier.animateItem().padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.card)
                    .clickable { NoteLock.lockNow() }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.LockOpen, null, tint = c.accent, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Text("Lock Now", style = OrangeType.body, color = c.accent)
            }
        }
        if (sections.pinned.isNotEmpty()) {
            item(key = "h:pinned", contentType = "header") {
                CollapsibleHeader("Pinned", Modifier.animateItem(), collapsed = pinnedCollapsed) { pinnedCollapsed = !pinnedCollapsed }
            }
            if (!pinnedCollapsed) noteItems(sections.pinned)
        }
        sections.groups.forEach { g ->
            if (g.header != null) item(key = "h:${g.key}", contentType = "header") { CollapsibleHeader(g.header, Modifier.animateItem()) }
            else item(key = "h:${g.key}", contentType = "gap") { Spacer(Modifier.height(8.dp)) }
            noteItems(g.notes)
        }
        if (rawNotes != null) item(key = "h:footer", contentType = "footer") {
            Column(Modifier.animateItem().fillMaxWidth().padding(top = if (sections.total == 0) 120.dp else 22.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (sections.total == 0) {
                    Text("No Notes", style = OrangeType.title2, color = c.secondaryLabel, textAlign = TextAlign.Center)
                } else {
                    Text(NoteListLogic.countLabel(sections.total), style = OrangeType.footnote, color = c.secondaryLabel, textAlign = TextAlign.Center)
                }
            }
        }
    }

    FolderPickerSheet(pickRequest) { pickRequest = null }
    SmartFolderSheet(smartRequest, onDismiss = { smartRequest = null }) { req, st ->
        scope.launch {
            val id = FolderOps.saveSmartFolder(req, st)
            if (req.folderId == null) nav.openList(NoteFilter.Smart(id), st.name)
        }
    }
    DialogsHost(dialogs)
}
