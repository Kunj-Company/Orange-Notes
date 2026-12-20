package company.kunj.orangenotes.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import company.kunj.orangenotes.features.attachments.AttachmentsBrowserScreen
import company.kunj.orangenotes.features.attachments.DrawingScreen
import company.kunj.orangenotes.features.editor.EditorScreen
import company.kunj.orangenotes.features.folders.FoldersScreen
import company.kunj.orangenotes.features.noteslist.NotesListScreen
import company.kunj.orangenotes.features.settings.SettingsScreen

/** startNoteId: open this note on launch (widget / shortcut / share target). */
@Composable
fun AppNav(startNoteId: String? = null, startNoteAutoFocus: Boolean = false) {
    val nav = rememberNavController()
    val navigator = remember(nav) {
        Navigator(
            back = { nav.popBackStack() },
            openList = { f, title -> nav.navigate(f.toRoute(title)) },
            openNote = { id, focus -> nav.navigate(EditorRoute(id, focus)) { launchSingleTop = true } },
            openSettings = { nav.navigate(SettingsRoute) },
            openAttachmentsBrowser = { nav.navigate(AttachmentsBrowserRoute) },
            openDrawing = { n, a -> nav.navigate(DrawingRoute(n, a)) },
        )
    }
    NavHost(
        nav, startDestination = FoldersRoute,
        enterTransition = company.kunj.orangenotes.core.ui.IosNavTransitions.enter,
        exitTransition = company.kunj.orangenotes.core.ui.IosNavTransitions.exit,
        popEnterTransition = company.kunj.orangenotes.core.ui.IosNavTransitions.popEnter,
        popExitTransition = company.kunj.orangenotes.core.ui.IosNavTransitions.popExit,
    ) {
        composable<FoldersRoute> { FoldersScreen(navigator) }
        composable<NotesListRoute> { e -> val r = e.toRoute<NotesListRoute>(); NotesListScreen(r.toFilter(), r.title, navigator) }
        composable<EditorRoute> { e -> val r = e.toRoute<EditorRoute>(); EditorScreen(r.noteId, r.autoFocus, navigator) }
        composable<SettingsRoute> { SettingsScreen(navigator) }
        composable<AttachmentsBrowserRoute> { AttachmentsBrowserScreen(navigator) }
        composable<DrawingRoute> { e -> val r = e.toRoute<DrawingRoute>(); DrawingScreen(r.noteId, r.attachmentId, navigator) }
    }
    androidx.compose.runtime.LaunchedEffect(startNoteId) { if (!startNoteId.isNullOrEmpty()) navigator.openNote(startNoteId, startNoteAutoFocus) }
}
