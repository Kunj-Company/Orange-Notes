package company.kunj.orangenotes.features.tablet

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloseFullscreen
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.editor.EditorScreen
import company.kunj.orangenotes.features.folders.FoldersScreen
import company.kunj.orangenotes.features.noteslist.NotesListScreen
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Pane motion: the same critically damped spring family as the navigation stack (core/ui/NavTransitions.kt). */
/** Widest the note's text column gets before margins appear. */
private val ReadableNoteWidth = 880.dp

private fun <T> paneSpring() = spring<T>(Spring.DampingRatioNoBouncy, 380f)

/**
 * Notes on iPad, for Android tablets and unfolded foldables.
 *
 * [PaneLayout.THREE_PANE]: folders sidebar | notes list | note. [PaneLayout.TWO_PANE]: notes list | note, with the
 * sidebar sliding over the list. The note can go full screen (sidebar and list slide away). The existing screens are
 * reused as panes; everything else (Settings, Timeline, Drawing…) still pushes over the whole window through [nav].
 */
@Composable
fun TabletShell(layout: PaneLayout, state: TabletPaneState, nav: Navigator, stores: TabletEditorStores) {
    val c = OrangeTheme.colors
    val three = layout == PaneLayout.THREE_PANE
    // Remembered callbacks below read the current layout through this, not a captured copy.
    val threeNow by rememberUpdatedState(three)
    val scope = rememberCoroutineScope()
    val backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

    // Back: leave full screen, then close the slid-over sidebar; then the activity handles it (exit).
    BackHandler(enabled = state.fullScreen || (!three && state.overlayOpen)) {
        if (!three && state.overlayOpen) state.overlayOpen = false else state.fullScreen = false
    }

    fun toggleSidebar() {
        if (threeNow) { if (state.fullScreen) { state.fullScreen = false; state.sidebarHidden = false } else state.sidebarHidden = !state.sidebarHidden }
        else { state.fullScreen = false; state.overlayOpen = !state.overlayOpen }
    }

    fun newNote() {
        scope.launch {
            val n = AppGraph.repo.createNote(PaneLogic.composeFolder(state.filter))
            state.openNote(n.id, true)
        }
    }

    fun onShortcut(s: Shortcut): Boolean {
        when (s) {
            Shortcut.NEW_NOTE -> newNote()
            Shortcut.NEW_FOLDER -> {
                state.fullScreen = false
                if (threeNow) state.sidebarHidden = false else state.overlayOpen = true
                state.newFolderRequested = true
            }
            Shortcut.SEARCH -> { state.fullScreen = false; state.overlayOpen = false; state.searchRequested = true }
            Shortcut.ESCAPE -> {
                val d = backDispatcher ?: return false
                if (!d.hasEnabledCallbacks()) return false
                d.onBackPressed()
            }
            Shortcut.PREVIOUS_NOTE -> state.step(-1)
            Shortcut.NEXT_NOTE -> state.step(1)
        }
        return true
    }

    val sidebarToggle: @Composable () -> Unit = { GlassIconButton(SidebarIcon, if (threeNow && !state.sidebarHidden && !state.fullScreen || state.overlayOpen) "Hide Sidebar" else "Show Sidebar", ::toggleSidebar) }
    val paneNav = remember(nav, state) { nav.withBack { state.overlayOpen = false } }

    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    BoxWithConstraints(
        Modifier.fillMaxSize().background(c.groupedBackground).testTag("tablet-shell")
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val s = TabletShortcuts.match(e.key, e.isCtrlPressed || e.isMetaPressed, e.isShiftPressed, e.isAltPressed) ?: return@onPreviewKeyEvent false
                onShortcut(s)
            }
            // Keep a focus target so shortcuts work while no text field is focused.
            .onFocusChanged { if (!it.hasFocus) runCatching { focus.requestFocus() } }
            .focusRequester(focus).focusable(),
    ) {
        val total = maxWidth
        val sidebarW = PaneMetrics.sidebarWidth(total)
        val listW = PaneMetrics.listWidth(total, layout)
        val sidebarShown = three && !state.sidebarHidden && !state.fullScreen
        val listShown = !state.fullScreen
        val s by animateFloatAsState(if (sidebarShown) 1f else 0f, paneSpring(), label = "sidebar")
        val l by animateFloatAsState(if (listShown) 1f else 0f, paneSpring(), label = "list")
        val moving = s != (if (sidebarShown) 1f else 0f) || l != (if (listShown) 1f else 0f)
        val hairline = c.separator

        Layout(
            contents = listOf(
                {
                    if (three && (sidebarShown || s > 0f)) Box(Modifier.testTag("pane-sidebar").clipToBounds().rightHairline(hairline)) {
                        FoldersScreen(paneNav, sidebar = remember(state) { SidebarHooks(state) { sidebarToggle() } })
                    }
                },
                {
                    if (listShown || l > 0f) Box(Modifier.testTag("pane-list").clipToBounds().rightHairline(hairline)) {
                        val listTopLeft: (@Composable () -> Unit)? = if (!sidebarShown) ({ sidebarToggle() }) else null
                        key(state.filterKey) {
                            val hooks = remember(state, state.filterKey, listTopLeft != null) { ListPaneHooks(state, state.filterKey, listTopLeft) }
                            NotesListScreen(state.filter, state.title, paneNav, pane = hooks)
                        }
                    }
                },
                {
                    // Very wide note column (full screen on a landscape tablet): keep a readable measure, centred.
                    BoxWithConstraints(Modifier.testTag("pane-editor").clipToBounds().background(c.paper)) {
                        val margin = ((maxWidth - ReadableNoteWidth) / 2).coerceAtLeast(0.dp)
                        Box(Modifier.padding(horizontal = margin)) { EditorPane(state, nav, stores, layout) }
                    }
                },
            ),
            modifier = Modifier.fillMaxSize().then(if (moving) Modifier.preferredFrameRate(FrameRateCategory.High) else Modifier),
        ) { (sidebar, list, editor), cs ->
            val h = cs.maxHeight
            val sw = sidebarW.roundToPx()
            val lw = listW.roundToPx()
            val sx = if (three) (sw * s).roundToInt() else 0
            val lx = (lw * l).roundToInt()
            val ex = sx + lx
            val ew = (cs.maxWidth - ex).coerceAtLeast(1)
            val sp = sidebar.map { it.measure(Constraints.fixed(sw, h)) }
            val lp = list.map { it.measure(Constraints.fixed(lw, h)) }
            val ep = editor.map { it.measure(Constraints.fixed(ew, h)) }
            layout(cs.maxWidth, h) {
                sp.forEach { it.place(sx - sw, 0) }
                lp.forEach { it.place(sx + lx - lw, 0) }
                ep.forEach { it.place(ex, 0) }
            }
        }

        // Slides over the whole list column, like the iPad portrait sidebar.
        if (!three) SlideOverSidebar(state, maxOf(sidebarW, listW), paneNav, sidebarToggle)
    }
}

/** 0.5 dp separator on the trailing edge of a pane (iPad column divider). */
private fun Modifier.rightHairline(color: Color) = drawWithContent {
    drawContent()
    val w = 0.5.dp.toPx()
    drawRect(color, topLeft = Offset(size.width - w, 0f), size = androidx.compose.ui.geometry.Size(w, size.height))
}

/** Two-pane: the folders sidebar slides in over the list with a dim over the rest of the window. */
@Composable
private fun SlideOverSidebar(state: TabletPaneState, width: androidx.compose.ui.unit.Dp, nav: Navigator, toggle: @Composable () -> Unit) {
    val p by animateFloatAsState(if (state.overlayOpen) 1f else 0f, paneSpring(), label = "overlay")
    val dark = OrangeTheme.colors.isDark
    val edge = OrangeTheme.colors.separator
    if (!state.overlayOpen && p <= 0.001f) return
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier.fillMaxSize().drawWithContent { drawRect(Color.Black.copy(alpha = (if (dark) 0.5f else 0.22f) * p)) }
                .pointerInput(Unit) { detectTapGestures { state.overlayOpen = false } },
        )
        Box(
            Modifier.width(width).fillMaxHeight().testTag("pane-sidebar")
                .graphicsLayer { translationX = -size.width * (1f - p) }
                .shadow(if (p > 0.01f) 24.dp else 0.dp)
                .background(OrangeTheme.colors.groupedBackground)
                .rightHairline(edge),
        ) {
            FoldersScreen(nav, sidebar = remember(state) { SidebarHooks(state) { toggle() } })
        }
    }
}

/** The note column: the selected note in the editor, or a calm placeholder. */
@Composable
private fun EditorPane(state: TabletPaneState, nav: Navigator, stores: TabletEditorStores, layout: PaneLayout) {
    val selected = state.selectedNoteId
    SideEffect { stores.active = state.selectedNoteId }
    AnimatedContent(
        targetState = selected,
        transitionSpec = { fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) togetherWith fadeOut(spring(stiffness = Spring.StiffnessMedium)) },
        label = "note",
    ) { id ->
        if (id == null) NoNoteSelected()
        else {
            val owner = remember(id) { stores.owner(id) }
            DisposableEffect(id) { onDispose { stores.release(id) } }
            val editorNav = remember(nav, id) { nav.withBack { state.closeNote(id) } }
            val full by rememberUpdatedState(state.fullScreen)
            androidx.compose.runtime.CompositionLocalProvider(LocalViewModelStoreOwner provides owner) {
                EditorScreen(
                    id, state.autoFocus && id == state.selectedNoteId, editorNav,
                    paneLeading = {
                        GlassIconButton(
                            if (full) Icons.Rounded.CloseFullscreen else Icons.Rounded.OpenInFull,
                            if (full) "Exit Full Screen" else "Full Screen",
                            { state.fullScreen = !state.fullScreen; state.overlayOpen = false },
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun NoNoteSelected() {
    val c = OrangeTheme.colors
    Box(Modifier.fillMaxSize().background(c.paper), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No Note Selected", style = OrangeType.title3, color = c.tertiaryLabel, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text("Choose a note from the list, or press Ctrl+N for a new one.", style = OrangeType.footnote, color = c.tertiaryLabel, textAlign = TextAlign.Center)
        }
    }
}
