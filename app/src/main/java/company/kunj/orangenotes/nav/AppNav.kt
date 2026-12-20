package company.kunj.orangenotes.nav

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import company.kunj.orangenotes.core.ui.IosNavTransitions
import company.kunj.orangenotes.core.ui.IosScreenFrame
import company.kunj.orangenotes.features.about.AboutScreen
import company.kunj.orangenotes.features.attachments.AttachmentsBrowserScreen
import company.kunj.orangenotes.features.attachments.DrawingScreen
import company.kunj.orangenotes.features.editor.EditorScreen
import company.kunj.orangenotes.features.folders.FoldersScreen
import company.kunj.orangenotes.features.noteslist.NotesListScreen
import company.kunj.orangenotes.features.reminders.RemindersScreen
import company.kunj.orangenotes.features.settings.SettingsScreen
import company.kunj.orangenotes.features.tablet.PaneLayout
import company.kunj.orangenotes.features.tablet.TabletModeSync
import company.kunj.orangenotes.features.tablet.TabletNavigation
import company.kunj.orangenotes.features.tablet.TabletShell
import company.kunj.orangenotes.features.tablet.rememberTabletEditorStores
import company.kunj.orangenotes.features.tablet.rememberTabletPaneState
import company.kunj.orangenotes.features.timeline.TimelineScreen
import company.kunj.orangenotes.features.versions.VersionHistoryScreen

/**
 * startNoteId: open this note on launch (widget / shortcut / share target).
 * Windows 600 dp and wider get the iPad-style split view (features/tablet) at the root; phones keep the stack below.
 */
@Composable
/** openRemindersRequest: bump to open the Reminders screen (e.g. from a reminder notification). */
fun AppNav(startNoteId: String? = null, startNoteAutoFocus: Boolean = false, openRemindersRequest: Int = 0) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val layout = PaneLayout.forWidth(maxWidth)
    val isTablet by rememberUpdatedState(layout.isTablet)
    val panes = rememberTabletPaneState()
    val editorStores = rememberTabletEditorStores()
    val nav = rememberNavController()
    val navigator = remember(nav) {
        TabletNavigation.wrap(Navigator(
            back = { nav.popBackStack() },
            openList = { f, title -> nav.navigate(f.toRoute(title)) },
            openNote = { id, focus -> nav.navigate(EditorRoute(id, focus)) { launchSingleTop = true } },
            openSettings = { nav.navigate(SettingsRoute) { launchSingleTop = true } },
            openAttachmentsBrowser = { nav.navigate(AttachmentsBrowserRoute) },
            openDrawing = { n, a -> nav.navigate(DrawingRoute(n, a)) },
            openAbout = { nav.navigate(AboutRoute) { launchSingleTop = true } },
            openReminders = { nav.navigate(RemindersRoute) { launchSingleTop = true } },
            openVersionHistory = { id -> nav.navigate(VersionHistoryRoute(id)) { launchSingleTop = true } },
            openTimeline = { nav.navigate(TimelineRoute) { launchSingleTop = true } },
            openThemes = { nav.navigate(ThemesRoute) { launchSingleTop = true } },
        ), nav, { isTablet }, panes)
    }
    NavHost(
        nav, startDestination = FoldersRoute,
        enterTransition = IosNavTransitions.enter,
        exitTransition = IosNavTransitions.exit,
        popEnterTransition = IosNavTransitions.popEnter,
        popExitTransition = IosNavTransitions.popExit,
    ) {
        composable<FoldersRoute> { IosScreenFrame { if (layout.isTablet) TabletShell(layout, panes, navigator, editorStores) else FoldersScreen(navigator) } }
        composable<NotesListRoute> { e -> val r = e.toRoute<NotesListRoute>(); IosScreenFrame { NotesListScreen(r.toFilter(), r.title, navigator) } }
        composable<EditorRoute> { e -> val r = e.toRoute<EditorRoute>(); IosScreenFrame { EditorScreen(r.noteId, r.autoFocus, navigator) } }
        composable<SettingsRoute> { IosScreenFrame { SettingsScreen(navigator) } }
        composable<AboutRoute> { IosScreenFrame { AboutScreen(navigator) } }
        composable<TimelineRoute> { IosScreenFrame { TimelineScreen(navigator) } }
        composable<ThemesRoute> { IosScreenFrame { company.kunj.orangenotes.features.themes.ThemesScreen(navigator) } }
        composable<RemindersRoute> { IosScreenFrame { RemindersScreen(navigator) } }
        composable<VersionHistoryRoute> { e -> val r = e.toRoute<VersionHistoryRoute>(); IosScreenFrame { VersionHistoryScreen(r.noteId, navigator) } }
        composable<AttachmentsBrowserRoute> { IosScreenFrame { AttachmentsBrowserScreen(navigator) } }
        composable<DrawingRoute> { e -> val r = e.toRoute<DrawingRoute>(); IosScreenFrame { DrawingScreen(r.noteId, r.attachmentId, navigator) } }
    }
    TabletModeSync(nav, layout.isTablet, panes, editorStores)
    LaunchedEffect(startNoteId) { if (!startNoteId.isNullOrEmpty()) navigator.openNote(startNoteId, startNoteAutoFocus) }
    LaunchedEffect(openRemindersRequest) { if (openRemindersRequest > 0) navigator.openReminders() }
}
