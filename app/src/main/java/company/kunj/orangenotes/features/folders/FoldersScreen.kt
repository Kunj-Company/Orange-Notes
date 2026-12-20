package company.kunj.orangenotes.features.folders

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.FolderNode
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.data.TagInfo
import company.kunj.orangenotes.core.ui.GlassCapsule
import company.kunj.orangenotes.core.ui.GlassCapsuleItem
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.noteslist.SearchContent
import company.kunj.orangenotes.features.noteslist.rememberNoteActions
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
import company.kunj.orangenotes.features.noteslist.ui.SwipeAction
import company.kunj.orangenotes.features.noteslist.ui.SwipeRow
import company.kunj.orangenotes.features.noteslist.ui.TagChip
import company.kunj.orangenotes.features.noteslist.ui.cardShape
import company.kunj.orangenotes.features.noteslist.ui.menuAnchor
import company.kunj.orangenotes.features.noteslist.ui.rememberAnchor
import company.kunj.orangenotes.features.noteslist.ui.rememberDialogs
import company.kunj.orangenotes.features.noteslist.ui.rememberSwipeCoordinator
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.features.tablet.SidebarHooks
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

private const val ALL_NOTES_KEY = "row:all"
private const val DELETED_KEY = "row:deleted"

/** One row of the folders card. */
private sealed interface FolderRowModel {
    val key: String
    data class All(val count: Int) : FolderRowModel { override val key = ALL_NOTES_KEY }
    data class Folder(val node: FolderNode) : FolderRowModel { override val key get() = node.folder.id }
    data class Deleted(val count: Int) : FolderRowModel { override val key = DELETED_KEY }
}

/**
 * Root screen: folder tree, tags, Recently Deleted, bottom search + compose.
 * [sidebar] non-null = tablet sidebar (features/tablet): highlights the list shown beside it, no bottom search bar.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FoldersScreen(nav: Navigator, sidebar: SidebarHooks? = null) = OverlayHost {
    val c = OrangeTheme.colors
    val repo = AppGraph.repo
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val dialogs = rememberDialogs()
    val actions = rememberNoteActions(nav, dialogs)
    val search = remember { SearchUiState() }
    val listState = rememberLazyListState()
    val swipes = rememberSwipeCoordinator()

    val tree by remember { repo.observeFolderTree() }.collectAsStateWithLifecycle(emptyList())
    val allCount by remember { repo.observeNotes(NoteFilter.All).map { it.size } }.collectAsStateWithLifecycle(0)
    val deletedCount by remember { repo.observeDeletedCount() }.collectAsStateWithLifecycle(0)
    val tags by remember { repo.observeTags() }.collectAsStateWithLifecycle(emptyList())
    val settings by remember { AppGraph.settings.flow }.collectAsStateWithLifecycle(AppSettings())
    val unlocked by NoteLock.sessionUnlocked.collectAsStateWithLifecycle()

    var editing by rememberSaveable { mutableStateOf(false) }
    var accountCollapsed by rememberSaveable { mutableStateOf(false) }
    var tagsCollapsed by rememberSaveable { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf<NewFolderRequest?>(null) }
    // Tablet sidebar: the row of the list shown in the middle pane is highlighted; Ctrl+Shift+N asks for a new folder.
    val selKey = sidebar?.selected?.let { f -> when (f) { NoteFilter.All -> ALL_NOTES_KEY; NoteFilter.RecentlyDeleted -> DELETED_KEY; is NoteFilter.Folder -> f.folderId; is NoteFilter.Smart -> f.folderId; else -> null } }
    if (sidebar?.newFolderRequested == true) LaunchedEffect(Unit) { if (sidebar.consumeNewFolderRequest()) newFolder = NewFolderRequest() }
    var smartRequest by remember { mutableStateOf<SmartFolderRequest?>(null) }
    var pickRequest by remember { mutableStateOf<FolderPickRequest?>(null) }
    /** Order of user folder ids while a reorder drag is in flight. */
    var dragOrder by remember { mutableStateOf<List<String>?>(null) }

    val userIds = remember(tree) { tree.filter { !it.isSystem }.map { it.folder.id } }
    val rows: List<FolderRowModel> = remember(tree, settings.foldersCollapsed, editing, dragOrder, allCount, deletedCount) {
        val shown = if (editing) tree else FolderLogic.visible(tree, settings.foldersCollapsed)
        val byId = shown.associateBy { it.folder.id }
        val quick = byId[SystemFolders.QUICK_NOTES]?.takeIf { it.noteCount > 0 }
        val notes = byId[SystemFolders.NOTES]
        val users = (dragOrder?.takeIf { editing }?.mapNotNull { byId[it] } ?: shown.filter { !it.isSystem })
        buildList {
            quick?.let { add(FolderRowModel.Folder(it)) }
            add(FolderRowModel.All(allCount))
            notes?.let { add(FolderRowModel.Folder(it)) }
            users.forEach { add(FolderRowModel.Folder(it)) }
            if (deletedCount > 0) add(FolderRowModel.Deleted(deletedCount))
        }
    }

    val reorderState = rememberReorderableLazyListState(listState) { from, to ->
        val f = from.key as? String ?: return@rememberReorderableLazyListState
        val t = to.key as? String ?: return@rememberReorderableLazyListState
        val current = dragOrder ?: userIds
        if (f in current && t in current) dragOrder = FolderLogic.reorder(current, f, t)
    }

    // ----- actions -----

    fun openFolder(n: FolderNode) = nav.openList(if (n.isSmart) NoteFilter.Smart(n.folder.id) else NoteFilter.Folder(n.folder.id), n.folder.name)

    fun rename(n: FolderNode) {
        dialogs.prompt = PromptSpec("Rename Folder", initial = n.folder.name, placeholder = "Name", onConfirm = { name -> scope.launch { repo.renameFolder(n.folder.id, name) } })
    }

    fun move(n: FolderNode) {
        pickRequest = FolderPickRequest(
            "Move “${n.folder.name}”", "Select a new location for this folder.", FolderLogic.folderTargets(tree, n.folder.id),
            currentId = n.folder.parentId, allowTopLevel = true, currentIsTopLevel = n.folder.parentId == null,
            onPick = { target -> scope.launch { repo.moveFolder(n.folder.id, target) } },
        )
    }

    fun delete(n: FolderNode) {
        val subtree = FolderLogic.descendants(tree, n.folder.id)
        val noteCount = if (n.isSmart) 0 else tree.filter { it.folder.id == n.folder.id || it.folder.id in subtree }.filter { !it.isSmart }.sumOf { it.noteCount }
        val go = { scope.launch { repo.deleteFolder(n.folder.id) }; Unit }
        when {
            n.isSmart -> dialogs.confirm("Delete Smart Folder?", "The notes shown in “${n.folder.name}” won't be deleted.", "Delete", onConfirm = go)
            noteCount == 0 && subtree.isEmpty() -> go()
            else -> dialogs.confirm("Delete Folder?", "All notes and any subfolders in “${n.folder.name}” will be moved to Recently Deleted.", "Delete Folder", onConfirm = go)
        }
    }

    fun editSmart(n: FolderNode) {
        n.folder.smartFilterJson?.let(repo::decodeSmart)?.let { smartRequest = SmartFolderRequest(SmartFilterEditorState.forExisting(n.folder.name, it), n.folder.id) }
    }

    fun folderMenu(n: FolderNode): List<MenuEntry> = buildList {
        if (n.isSmart) add(MenuAction("Edit Smart Folder", Icons.Outlined.Settings) { editSmart(n) })
        add(MenuAction("Move This Folder", Icons.Outlined.DriveFileMove) { move(n) })
        add(MenuAction("Rename", Icons.Outlined.Edit) { rename(n) })
        if (!n.isSmart) add(MenuAction("New Folder", Icons.Outlined.CreateNewFolder) { newFolder = NewFolderRequest(n.folder.id, n.folder.name) })
        add(MenuSeparator)
        add(MenuAction("Delete", Icons.Outlined.Delete, destructive = true) { delete(n) })
    }

    fun tagMenu(t: TagInfo): List<MenuEntry> = listOf(
        MenuAction("Rename Tag", Icons.Outlined.Edit) {
            dialogs.prompt = PromptSpec(
                "Rename Tag", "This tag will be renamed in all notes and Smart Folders.", initial = t.name, placeholder = "Tag", confirmLabel = "Rename",
                onConfirm = { name -> scope.launch { FolderOps.renameTag(t.name, name) } },
            )
        },
        MenuAction("Create Smart Folder", Icons.Outlined.Settings) { smartRequest = SmartFolderRequest(SmartFilterEditorState.forNew("#${t.name}", listOf(t.name))) },
        MenuSeparator,
        MenuAction("Delete Tag", Icons.Outlined.Delete, destructive = true) {
            dialogs.confirm("Delete Tag?", "“#${t.name}” will be deleted from all notes and Smart Folders.", "Delete") { scope.launch { FolderOps.deleteTag(t.name) } }
        },
    )

    fun toggleCollapsed(id: String) { scope.launch { AppGraph.settings.update { it.copy(foldersCollapsed = FolderLogic.toggleCollapsed(it.foldersCollapsed, id)) } } }

    val moreAnchor = rememberAnchor()
    LargeTitleScaffold(
        title = "Folders",
        listState = listState,
        search = search,
        onCompose = { actions.create(SystemFolders.NOTES) },
        topLeft = { sidebar?.topLeft?.invoke() },
        showBottomBar = sidebar == null,
        searchContent = { padding -> SearchContent(search, padding, actions, unlocked) },
        topRight = {
            if (editing) {
                GlassIconButton(Icons.Rounded.Check, "Done", { editing = false; dragOrder = null }, filled = true)
            } else {
                GlassTextButton("Edit", { swipes.closeAll(); editing = true }, enabled = userIds.isNotEmpty() || tags.isNotEmpty())
                GlassCapsule {
                    GlassCapsuleItem(Icons.Outlined.CreateNewFolder, "New Folder", { newFolder = NewFolderRequest() })
                    Box(Modifier.menuAnchor(moreAnchor)) {
                        GlassCapsuleItem(Icons.Rounded.MoreHoriz, "More", {
                            dialogs.menu = MenuSpec(
                                listOf(
                                    MenuAction("View Attachments", Icons.Outlined.AttachFile) { nav.openAttachmentsBrowser() },
                                    MenuSeparator,
                                    MenuAction("Settings", Icons.Outlined.Settings) { nav.openSettings() },
                                ),
                                moreAnchor.value,
                            )
                        })
                    }
                }
            }
        },
    ) {
        item(key = "reminders", contentType = "reminders") {
            company.kunj.orangenotes.features.home.QuickTiles(nav, Modifier.animateItem())
        }
        item(key = "h:account", contentType = "header") {
            CollapsibleHeader("On My Phone", Modifier.animateItem(), collapsed = accountCollapsed) { accountCollapsed = !accountCollapsed }
        }
        if (!accountCollapsed) itemsIndexed(rows, key = { _, r -> r.key }, contentType = { _, _ -> "folder" }) { i, row ->
            val shape = cardShape(i, rows.size)
            val separator: @Composable (Int) -> Unit = { depth -> if (i < rows.lastIndex) RowSeparator(58.dp + 22.dp * depth) }
            when (row) {
                is FolderRowModel.All -> Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(shape).background(if (selKey == row.key) c.accent else c.card)) {
                    FolderRowContent(Icons.Outlined.FolderCopy, "All Notes", row.count, 0, Modifier.clickable(enabled = !editing) { nav.openList(NoteFilter.All, "All Notes") }, dimmed = editing, highlighted = selKey == row.key)
                    separator(0)
                }
                is FolderRowModel.Deleted -> Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(shape).background(if (selKey == row.key) c.accent else c.card)) {
                    FolderRowContent(Icons.Outlined.Delete, "Recently Deleted", row.count, 0, Modifier.clickable(enabled = !editing) { nav.openList(NoteFilter.RecentlyDeleted, "Recently Deleted") }, dimmed = editing, highlighted = selKey == row.key)
                    separator(0)
                }
                is FolderRowModel.Folder -> {
                    val n = row.node
                    val editable = !n.isSystem
                    val collapsed = n.folder.id in settings.foldersCollapsed
                    if (editing && editable) {
                        ReorderableItem(reorderState, key = row.key) { dragging ->
                            val anchor = rememberAnchor()
                            Column(
                                Modifier.padding(horizontal = 16.dp).zIndex(if (dragging) 1f else 0f)
                                    .shadow(if (dragging) 14.dp else 0.dp, if (dragging) RoundedCornerShape(18.dp) else shape)
                                    .clip(if (dragging) RoundedCornerShape(18.dp) else shape).background(c.card)
                            ) {
                                FolderRowContent(folderIcon(n), n.folder.name, n.noteCount, n.depth, Modifier, trailing = {
                                    Box(
                                        Modifier.menuAnchor(anchor).size(28.dp).clip(CircleShape).border(1.5.dp, c.accent, CircleShape)
                                            .clickable { dialogs.menu = MenuSpec(folderMenu(n), anchor.value, title = n.folder.name) },
                                        contentAlignment = Alignment.Center,
                                    ) { Icon(Icons.Rounded.MoreHoriz, "Actions for ${n.folder.name}", tint = c.accent, modifier = Modifier.size(20.dp)) }
                                    Spacer(Modifier.width(14.dp))
                                    Icon(
                                        Icons.Rounded.DragHandle, "Reorder", tint = c.gray3,
                                        modifier = Modifier.size(26.dp).draggableHandle(
                                            onDragStarted = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); dragOrder = userIds },
                                            onDragStopped = { dragOrder?.let { order -> scope.launch { repo.reorderFolders(order); dragOrder = null } } },
                                        ),
                                    )
                                })
                                if (!dragging) separator(n.depth)
                            }
                        }
                    } else {
                        val on = selKey == row.key && !editing
                        Column(Modifier.animateItem().padding(horizontal = 16.dp).clip(shape).background(if (on) c.accent else c.card)) {
                            val trailing = if (editable && !editing) listOf(
                                SwipeAction(Icons.Outlined.Folder, "Move", c.purple) { move(n) },
                                SwipeAction(Icons.Outlined.Delete, "Delete", c.red) { delete(n) },
                            ) else emptyList()
                            SwipeRow(row.key, swipes, if (on) c.accent else c.card, trailing = trailing, enabled = !editing) {
                                FolderRowContent(
                                    folderIcon(n), n.folder.name, n.noteCount, n.depth,
                                    Modifier.combinedClickable(
                                        enabled = !editing,
                                        onClick = { openFolder(n) },
                                        onLongClick = {
                                            if (editable) { swipes.closeAll(); haptics.performHapticFeedback(HapticFeedbackType.LongPress); dialogs.menu = MenuSpec(folderMenu(n), title = n.folder.name) }
                                        },
                                    ),
                                    dimmed = editing,
                                    highlighted = on,
                                    expanded = if (n.hasChildren) !collapsed else null,
                                    onToggle = { toggleCollapsed(n.folder.id) },
                                )
                            }
                            separator(n.depth)
                        }
                    }
                }
            }
        }

        if (tags.isNotEmpty()) {
            item(key = "h:tags", contentType = "header") {
                CollapsibleHeader("Tags", Modifier.animateItem(), collapsed = tagsCollapsed) { tagsCollapsed = !tagsCollapsed }
            }
            if (!tagsCollapsed) item(key = "tags", contentType = "tags") {
                FlowRow(
                    Modifier.animateItem().padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.card).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TagChip("All Tags", selected = sidebar?.selected == NoteFilter.Tags(emptyList()), onCard = true, modifier = Modifier.clip(CircleShape).clickable(enabled = !editing) { nav.openList(NoteFilter.Tags(emptyList()), "All Tags") })
                    tags.forEach { t ->
                        val anchor = rememberAnchor()
                        fun menu() { haptics.performHapticFeedback(HapticFeedbackType.LongPress); dialogs.menu = MenuSpec(tagMenu(t), anchor.value, title = "#${t.name}") }
                        TagChip(
                            "#${t.name}", selected = sidebar?.selected == NoteFilter.Tags(listOf(t.name)), onCard = true,
                            modifier = Modifier.menuAnchor(anchor).clip(CircleShape).combinedClickable(
                                onClick = { if (editing) menu() else nav.openList(NoteFilter.Tags(listOf(t.name)), "#${t.name}") },
                                onLongClick = { menu() },
                            ),
                        )
                    }
                }
            }
        }
    }

    NewFolderSheet(
        newFolder, onDismiss = { newFolder = null },
        onCreate = { name, parent -> scope.launch { repo.createFolder(name, parent) } },
        onMakeSmart = { name, parent -> smartRequest = SmartFolderRequest(SmartFilterEditorState.forNew(name), parentId = parent) },
    )
    SmartFolderSheet(smartRequest, onDismiss = { smartRequest = null }) { req, st -> scope.launch { FolderOps.saveSmartFolder(req, st) } }
    FolderPickerSheet(pickRequest) { pickRequest = null }
    DialogsHost(dialogs)
}

/**
 * Folder row: accent glyph, name, right-aligned count and chevron. A parent folder's chevron is a disclosure control
 * that rotates and collapses its subfolders ([expanded] non-null); [trailing] replaces count/chevron in Edit mode.
 */
@Composable
private fun FolderRowContent(
    icon: ImageVector,
    name: String,
    count: Int,
    depth: Int,
    modifier: Modifier = Modifier,
    dimmed: Boolean = false,
    /** Tablet sidebar selection: accent row, white glyphs. */
    highlighted: Boolean = false,
    expanded: Boolean? = null,
    onToggle: () -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = OrangeTheme.colors
    val alpha = if (dimmed) 0.45f else 1f
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(start = 16.dp + 22.dp * depth, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = (if (highlighted) c.onAccent else c.accent).copy(alpha = alpha), modifier = Modifier.size(27.dp))
        Spacer(Modifier.width(15.dp))
        Text(name, style = OrangeType.body, color = (if (highlighted) c.onAccent else c.label).copy(alpha = alpha), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (trailing != null) { trailing(); Spacer(Modifier.width(4.dp)) } else {
            Text(count.toString(), style = OrangeType.body, color = if (highlighted) c.onAccent.copy(alpha = 0.85f) else c.secondaryLabel.copy(alpha = c.secondaryLabel.alpha * alpha), modifier = Modifier.padding(start = 8.dp))
            if (expanded != null) {
                val angle by animateFloatAsState(if (expanded) 90f else 0f, spring(dampingRatio = 0.8f), label = "disclosure")
                Box(Modifier.size(36.dp).clip(CircleShape).clickable(remember { MutableInteractionSource() }, indication = null, enabled = !dimmed, onClick = onToggle), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.ChevronRight, if (expanded) "Collapse" else "Expand", tint = (if (highlighted) c.onAccent else c.accent).copy(alpha = alpha), modifier = Modifier.size(24.dp).rotate(angle))
                }
            } else {
                Icon(Icons.Rounded.ChevronRight, null, tint = if (highlighted) c.onAccent else c.gray3.copy(alpha = alpha), modifier = Modifier.padding(start = 6.dp, end = 6.dp).size(24.dp))
            }
        }
    }
}
