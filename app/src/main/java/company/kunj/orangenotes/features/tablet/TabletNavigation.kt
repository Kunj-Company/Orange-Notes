package company.kunj.orangenotes.features.tablet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.toRoute
import company.kunj.orangenotes.nav.EditorRoute
import company.kunj.orangenotes.nav.FoldersRoute
import company.kunj.orangenotes.nav.Navigator
import company.kunj.orangenotes.nav.NotesListRoute
import company.kunj.orangenotes.nav.toFilter
import company.kunj.orangenotes.nav.toRoute

object TabletNavigation {
    /**
     * Wraps the app's [Navigator] so that, while the tablet shell is showing, "open list" and "open note" fill the panes
     * (after popping any full-window screen such as Timeline or Settings) instead of pushing phone screens.
     */
    fun wrap(base: Navigator, nav: NavHostController, isTablet: () -> Boolean, state: TabletPaneState): Navigator {
        fun popToShell() { if (nav.currentBackStackEntry?.destination?.hasRoute<FoldersRoute>() == false) nav.popBackStack(FoldersRoute, inclusive = false) }
        return Navigator(
            back = base.back,
            openList = { f, t -> if (isTablet()) { popToShell(); state.showList(f, t) } else base.openList(f, t) },
            openNote = { id, focus -> if (isTablet()) { popToShell(); state.openNote(id, focus) } else base.openNote(id, focus) },
            openSettings = base.openSettings,
            openAttachmentsBrowser = base.openAttachmentsBrowser,
            openDrawing = base.openDrawing,
            openAbout = base.openAbout,
            openReminders = base.openReminders,
            openVersionHistory = base.openVersionHistory,
            openTimeline = base.openTimeline,
        )
    }
}

/** Same navigator with a different "back" (each pane decides what back means for it). */
fun Navigator.withBack(back: () -> Unit): Navigator = Navigator(
    back, openList, openNote, openSettings, openAttachmentsBrowser, openDrawing, openAbout, openReminders, openVersionHistory, openTimeline,
)

/**
 * ViewModel stores for the editor pane, one per open note. On a phone the editor's ViewModel lives as long as its back-stack
 * entry; here a note "leaves" when another one is selected, so its store is cleared then (which saves it and discards an
 * empty new note, exactly like popping the phone editor). Stores survive full-window pushes (Drawing, Version History).
 */
class TabletEditorStores : ViewModel() {
    private val stores = HashMap<String, ViewModelStore>()
    /** The note the shell currently wants open; its store is kept when its pane content leaves composition. */
    var active: String? = null

    fun owner(noteId: String): ViewModelStoreOwner {
        val s = stores.getOrPut(noteId) { ViewModelStore() }
        return object : ViewModelStoreOwner { override val viewModelStore: ViewModelStore = s }
    }

    fun release(noteId: String) { if (noteId != active) stores.remove(noteId)?.clear() }

    fun clearAll() { stores.values.forEach { it.clear() }; stores.clear(); active = null }

    override fun onCleared() = clearAll()
}

@Composable
fun rememberTabletEditorStores(): TabletEditorStores = viewModel(key = "tablet-editor-stores") { TabletEditorStores() }

/**
 * Moves what is open between the phone stack and the panes when the window crosses the 600 dp breakpoint
 * (unfolding a foldable, resizing in multi-window): phone list/editor screens become pane state and vice versa.
 */
@Composable
fun TabletModeSync(nav: NavHostController, isTablet: Boolean, state: TabletPaneState, stores: TabletEditorStores) {
    var lastTablet by rememberSaveable { mutableStateOf(isTablet) }
    LaunchedEffect(isTablet) {
        if (lastTablet == isTablet) return@LaunchedEffect
        lastTablet = isTablet
        if (isTablet) {
            var note: EditorRoute? = null
            var list: NotesListRoute? = null
            while (true) {
                val e = nav.currentBackStackEntry ?: break
                when {
                    e.destination.hasRoute<EditorRoute>() -> { if (note == null) note = e.toRoute<EditorRoute>(); nav.popBackStack() }
                    e.destination.hasRoute<NotesListRoute>() -> { if (list == null) list = e.toRoute<NotesListRoute>(); nav.popBackStack() }
                    else -> break
                }
            }
            list?.let { state.showList(it.toFilter(), it.title) }
            note?.let { state.openNote(it.noteId, false) }
        } else {
            stores.clearAll()
            if (nav.currentBackStackEntry?.destination?.hasRoute<FoldersRoute>() == true) {
                nav.navigate(state.filter.toRoute(state.title))
                state.selectedNoteId?.let { nav.navigate(EditorRoute(it, false)) }
            }
        }
    }
}
