package company.kunj.orangenotes.features.tablet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.nav.NotesListRoute
import company.kunj.orangenotes.nav.toFilter
import company.kunj.orangenotes.nav.toRoute

/**
 * Everything the split view shows: the list filter, the open note, sidebar and full-screen flags. Hoisted above the
 * NavHost (AppNav) and saved with rememberSaveable, so it survives pushes, rotation, fold/unfold and process death.
 */
@Stable
class TabletPaneState internal constructor(
    filter: NoteFilter,
    title: String,
    noteId: String?,
    autoFocus: Boolean,
    sidebarHidden: Boolean,
    overlayOpen: Boolean,
    fullScreen: Boolean,
    internal var shownKey: String?,
    internal var autoSelectPending: Boolean,
) {
    var filter by mutableStateOf(filter); private set
    var title by mutableStateOf(title); private set
    var selectedNoteId by mutableStateOf(noteId); private set
    /** Open the selected note with the keyboard up (new note). */
    var autoFocus by mutableStateOf(autoFocus); private set
    /** Three-pane: the user collapsed the sidebar. */
    var sidebarHidden by mutableStateOf(sidebarHidden)
    /** Two-pane: the sidebar is slid over the list. */
    var overlayOpen by mutableStateOf(overlayOpen)
    /** The note takes the whole window (iPad's expand button). */
    var fullScreen by mutableStateOf(fullScreen)

    /** Ids in the order the list pane shows them (written by the list). */
    var visibleIds: List<String> = emptyList(); private set

    /** One-shot requests from keyboard shortcuts, consumed by the panes. */
    internal var searchRequested by mutableStateOf(false)
    internal var newFolderRequested by mutableStateOf(false)

    val filterKey: String get() = PaneLogic.key(filter)

    fun showList(f: NoteFilter, newTitle: String) {
        if (PaneLogic.key(f) != filterKey) autoSelectPending = true
        filter = f; title = newTitle
        overlayOpen = false
        fullScreen = false
    }

    fun openNote(id: String, focus: Boolean) {
        selectedNoteId = id; autoFocus = focus
        autoSelectPending = false
        overlayOpen = false
    }

    fun clearNote() { selectedNoteId = null; autoFocus = false }

    /** The editor pane asked to go "back" for [id] (deleted, gone, or closed): show its neighbour. */
    fun closeNote(id: String) {
        if (selectedNoteId != id) return
        selectedNoteId = PaneLogic.neighbor(visibleIds, visibleIds, id)
        autoFocus = false
        if (selectedNoteId == null) fullScreen = false
    }

    /** Moves the selection through the list (keyboard). */
    fun step(delta: Int) {
        PaneLogic.step(visibleIds, selectedNoteId, delta)?.let { selectedNoteId = it; autoFocus = false }
    }

    /** Called by the list pane whenever its (sorted, filtered) notes change. */
    fun onListShown(key: String, ids: List<String>) {
        val sel = selectedNoteId
        if (key != filterKey) return
        if (key != shownKey) {
            shownKey = key
            visibleIds = ids
            if (autoSelectPending) {
                autoSelectPending = false
                if (sel == null || sel !in ids) { selectedNoteId = ids.firstOrNull(); autoFocus = false }
            }
            return
        }
        if (sel != null && sel in visibleIds && sel !in ids) {
            // The open note left this list (deleted, moved, unpinned away by a filter): select the next sensible one.
            selectedNoteId = PaneLogic.neighbor(visibleIds, ids, sel)
            autoFocus = false
        }
        visibleIds = ids
    }

    internal fun consumeSearch(): Boolean = searchRequested.also { searchRequested = false }
    internal fun consumeNewFolder(): Boolean = newFolderRequested.also { newFolderRequested = false }

    companion object {
        fun initial() = TabletPaneState(
            NoteFilter.Folder(SystemFolders.NOTES), "Notes", null, false,
            sidebarHidden = false, overlayOpen = false, fullScreen = false, shownKey = null, autoSelectPending = true,
        )

        val Saver: Saver<TabletPaneState, Any> = Saver(
            save = { s ->
                val r = s.filter.toRoute(s.title)
                arrayListOf<Any>(r.kind, r.arg, r.title, s.selectedNoteId.orEmpty(), s.autoFocus, s.sidebarHidden, s.overlayOpen, s.fullScreen, s.shownKey.orEmpty(), s.autoSelectPending)
            },
            restore = { v ->
                @Suppress("UNCHECKED_CAST") val l = v as List<Any>
                val r = NotesListRoute(l[0] as String, l[1] as String, l[2] as String)
                TabletPaneState(
                    r.toFilter(), r.title, (l[3] as String).ifEmpty { null }, l[4] as Boolean,
                    l[5] as Boolean, l[6] as Boolean, l[7] as Boolean, (l[8] as String).ifEmpty { null }, l[9] as Boolean,
                )
            },
        )
    }
}

@Composable
fun rememberTabletPaneState(): TabletPaneState = rememberSaveable(saver = TabletPaneState.Saver) { TabletPaneState.initial() }

/** What the notes list needs to act as the middle pane. Null on phones. */
@Stable
class ListPaneHooks internal constructor(private val state: TabletPaneState, private val key: String, val topLeft: (@Composable () -> Unit)?) {
    /** Highlighted row (the note open in the editor pane). */
    val selectedNoteId: String? get() = state.selectedNoteId
    /** Report the notes in display order. */
    fun onNotesShown(ids: List<String>) = state.onListShown(key, ids)
    /** Read in composition; true while Ctrl+F is waiting for the list to open search. */
    val searchRequested: Boolean get() = state.searchRequested
    fun consumeSearchRequest(): Boolean = state.consumeSearch()
}

/** What the folders screen needs to act as the sidebar. Null on phones. */
@Stable
class SidebarHooks internal constructor(private val state: TabletPaneState, val topLeft: (@Composable () -> Unit)?) {
    /** The list shown in the middle pane; its row is highlighted. */
    val selected: NoteFilter get() = state.filter
    val newFolderRequested: Boolean get() = state.newFolderRequested
    fun consumeNewFolderRequest(): Boolean = state.consumeNewFolder()
}
