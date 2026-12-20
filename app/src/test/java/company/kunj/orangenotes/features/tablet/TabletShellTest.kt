package company.kunj.orangenotes.features.tablet

import androidx.compose.ui.test.performScrollToNode
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.nav.AppNav
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The iPad-style split view on tablet / unfolded widths, driven through the real AppNav. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w1280dp-h800dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletShellTest {
    @get:Rule val rule = createComposeRule()

    private fun doc(vararg lines: String) = NoteDocument(lines.map { TextBlock(text = it) })

    @Before fun setUp() = runBlocking {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        val r = AppGraph.repo
        AppGraph.settings.update { AppSettings() }
        r.ensureSeeded()
        val work = r.createFolder("Work")
        r.createFolder("Travel")
        r.saveDocument(r.createNote(work.id).id, NoteDocument(listOf(TextBlock(text = "Sprint plan"), TextBlock(text = "ship the tablet layout", list = ListKind.CHECK))))
        r.saveDocument(r.createNote(work.id).id, doc("Standup notes", "Talked about the split view"))
        r.saveDocument(r.createNote().id, doc("Groceries", "milk, eggs, bread #home"))
        r.saveDocument(r.createNote().id, doc("Book list", "Piranesi, The Overstory"))
        val p = r.createNote(); r.saveDocument(p.id, doc("Trip to Munnar", "Pack a jacket #travel")); r.setPinned(p.id, true)
    }

    private fun shot(name: String) = runCatching {
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun waitForTag(tag: String) = rule.waitUntil(10_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
    private fun inPane(pane: String, text: String): SemanticsNodeInteraction =
        rule.onNode(hasText(text, substring = true) and hasAnyAncestor(hasTestTag(pane)), useUnmergedTree = true)
    private fun inPaneExists(pane: String, text: String) =
        rule.onAllNodes(hasText(text, substring = true) and hasAnyAncestor(hasTestTag(pane)), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun launch(theme: ThemeMode = ThemeMode.LIGHT) {
        rule.setContent { OrangeTheme(theme) { AppNav() } }
        waitForTag("tablet-shell")
        rule.waitUntil(10_000) { inPaneExists("pane-list", "Groceries") }
    }

    @Test fun threePaneShowsSidebarListAndNote() {
        launch()
        assertTrue(rule.onAllNodesWithTag("pane-sidebar").fetchSemanticsNodes().isNotEmpty())
        assertTrue(inPaneExists("pane-sidebar", "Work"))
        assertTrue(inPaneExists("pane-list", "Book list"))
        // The first note of the list opens in the note column (pinned first), like iPad.
        rule.waitUntil(10_000) { inPaneExists("pane-editor", "Pack a jacket") }
        rule.waitForIdle()
        shot("tablet-landscape-light")
    }

    @Test fun selectingFolderThenNoteFillsTheEditorPane() {
        launch()
        inPane("pane-sidebar", "Work").performClick()
        rule.waitUntil(10_000) { inPaneExists("pane-list", "Standup notes") }
        assertTrue(!inPaneExists("pane-list", "Groceries"))
        inPane("pane-list", "Standup notes").performClick()
        rule.waitUntil(10_000) { inPaneExists("pane-editor", "Talked about the split view") }
        // Still the split view: nothing was pushed.
        assertTrue(rule.onAllNodesWithTag("tablet-shell").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isEmpty())
        shot("tablet-folder-note")
    }

    @Test fun composeCreatesNoteInThePane() {
        launch()
        val before = runBlocking { AppGraph.repo.observeNotes(NoteFilter.All).first().size }
        rule.onNodeWithContentDescription("New Note").performClick()
        rule.waitUntil(10_000) { runBlocking { AppGraph.repo.observeNotes(NoteFilter.All).first().size } == before + 1 }
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithTag("pane-list").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isEmpty())
        // The new (empty) note replaced the pinned one in the note column.
        rule.waitUntil(10_000) { !inPaneExists("pane-editor", "Pack a jacket") }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun keyboardShortcutsMoveBetweenNotesAndCreate() {
        launch()
        rule.waitUntil(10_000) { inPaneExists("pane-editor", "Pack a jacket") }
        val shell = rule.onAllNodesWithTag("tablet-shell").onFirst()
        shell.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.RightBracket) } }
        rule.waitUntil(10_000) { !inPaneExists("pane-editor", "Pack a jacket") }
        shell.performKeyInput { withKeyDown(Key.AltLeft) { pressKey(Key.DirectionUp) } }
        rule.waitUntil(10_000) { inPaneExists("pane-editor", "Pack a jacket") }
        val before = runBlocking { AppGraph.repo.observeNotes(NoteFilter.All).first().size }
        shell.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.N) } }
        rule.waitUntil(10_000) { runBlocking { AppGraph.repo.observeNotes(NoteFilter.All).first().size } == before + 1 }
    }

    @Test fun fullScreenHidesSidebarAndList() {
        launch()
        rule.waitUntil(10_000) { inPaneExists("pane-editor", "Pack a jacket") }
        rule.onNodeWithContentDescription("Full Screen").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("pane-list").fetchSemanticsNodes().isEmpty() }
        assertTrue(rule.onAllNodesWithTag("pane-sidebar").fetchSemanticsNodes().isEmpty())
        rule.waitForIdle()
        shot("tablet-fullscreen")
        rule.onNodeWithContentDescription("Exit Full Screen").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("pane-list").fetchSemanticsNodes().isNotEmpty() }
    }

    @Config(qualifiers = "w800dp-h1280dp-xhdpi")
    @Test fun portraitTwoPaneSidebarSlidesOver() {
        launch(ThemeMode.DARK)
        // Two columns: no sidebar until asked for.
        assertTrue(rule.onAllNodesWithTag("pane-sidebar").fetchSemanticsNodes().isEmpty())
        rule.waitUntil(10_000) { inPaneExists("pane-editor", "Pack a jacket") }
        rule.waitForIdle()
        shot("tablet-portrait-dark")
        rule.onNodeWithContentDescription("Show Sidebar").performClick()
        waitForTag("pane-sidebar")
        rule.waitForIdle()
        shot("tablet-portrait-dark-sidebar")
        inPane("pane-sidebar", "Work").performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("pane-sidebar").fetchSemanticsNodes().isEmpty() }
        rule.waitUntil(10_000) { inPaneExists("pane-list", "Sprint plan") }
    }

    @Config(qualifiers = "w393dp-h852dp-xhdpi")
    @Test fun phoneWidthKeepsTheNavigationStack() {
        rule.setContent { OrangeTheme(ThemeMode.LIGHT) { AppNav() } }
        waitFor("Folders")
        assertTrue(rule.onAllNodesWithTag("tablet-shell").fetchSemanticsNodes().isEmpty())
        // Folder rows load asynchronously and may sit below the quick tiles on a short phone screen.
        rule.waitUntil(10_000) {
            runCatching<Unit> { rule.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText("Work")) }.isSuccess
        }
        rule.onAllNodesWithText("Work").onFirst().performClick()
        waitFor("Standup notes")
        // The list was pushed: it has a Back button and the folders screen is gone.
        rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("On My Phone").fetchSemanticsNodes().isEmpty() }
        assertEquals(0, rule.onAllNodesWithTag("pane-list").fetchSemanticsNodes().size)
    }
}
