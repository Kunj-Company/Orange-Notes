package company.kunj.orangenotes.features.noteslist

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ChecklistFilter
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SmartFilter
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.features.folders.FoldersScreen
import company.kunj.orangenotes.features.settings.SettingsScreen
import company.kunj.orangenotes.nav.Navigator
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

/** Renders the three screens on Robolectric against an in-memory database and drives their main interactions. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScreensSmokeTest {
    @get:Rule val rule = createComposeRule()

    private val opened = ArrayList<String>()
    private val lists = ArrayList<Pair<NoteFilter, String>>()
    private var settingsOpened = 0
    private var backs = 0
    private val nav = Navigator(
        back = { backs++ }, openList = { f, t -> lists += f to t }, openNote = { id, _ -> opened += id },
        openSettings = { settingsOpened++ }, openAttachmentsBrowser = {}, openDrawing = { _, _ -> },
    )
    private lateinit var workId: String

    private fun doc(vararg lines: String) = NoteDocument(lines.map { TextBlock(text = it) })

    @Before fun setUp() = runBlocking {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        val r = AppGraph.repo
        AppGraph.settings.update { AppSettings() }
        r.ensureSeeded()
        val work = r.createFolder("Work"); workId = work.id
        r.createFolder("Projects", work.id)
        r.createFolder("Open Tasks", smartFilter = SmartFilter(checklists = ChecklistFilter.UNCHECKED))
        r.saveDocument(r.createNote().id, doc("Groceries", "milk and eggs #home", "more"))
        r.saveDocument(r.createNote(work.id).id, NoteDocument(listOf(TextBlock(text = "Sprint plan"), TextBlock(text = "ship the list screen", list = ListKind.CHECK))))
        val pinned = r.createNote(); r.saveDocument(pinned.id, doc("Pinned idea", "remember this #ideas")); r.setPinned(pinned.id, true)
        val gone = r.createNote(); r.saveDocument(gone.id, doc("Old draft", "bye")); r.deleteNote(gone.id)
        Unit
    }

    private fun show(mode: ThemeMode = ThemeMode.LIGHT, content: @Composable () -> Unit) = rule.setContent { OrangeTheme(mode) { content() } }

    private fun waitForText(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun shot(name: String) {
        runCatching {
            val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
            File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun foldersScreenShowsTreeTagsAndRecentlyDeleted() {
        show { FoldersScreen(nav) }
        waitForText("Work")
        listOf("Folders", "On My Phone", "All Notes", "Notes", "Projects", "Open Tasks", "Recently Deleted", "Tags", "All Tags", "#home", "#ideas", "Search").forEach {
            assertTrue("missing $it", rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
        shot("folders")
        rule.onNodeWithText("Work").performClick()
        assertEquals(NoteFilter.Folder(workId) to "Work", lists.last())
        rule.onNodeWithText("#home").performClick()
        assertEquals(NoteFilter.Tags(listOf("home")) to "#home", lists.last())

        rule.onNodeWithText("Work").performTouchInput { longClick() }
        waitForText("Move This Folder")
        shot("folders-menu")
        rule.onNodeWithText("Rename").performClick()
        waitForText("Rename Folder")
        rule.onNode(hasSetTextAction()).performTextReplacement("Team Work")
        rule.onNodeWithText("Save").performClick()
        waitForText("Team Work")

        rule.onNodeWithContentDescription("More").performClick()
        waitForText("Settings")
        rule.onNodeWithText("Settings").performClick()
        assertEquals(1, settingsOpened)
    }

    @Test fun newFolderSheetCreatesFolderAndSmartFolder() {
        show { FoldersScreen(nav) }
        waitForText("Work")
        rule.onNodeWithContentDescription("New Folder").performClick()
        waitForText("Make Into Smart Folder")
        shot("new-folder")
        rule.onNodeWithText("Make Into Smart Folder").performClick()
        waitForText("New Smart Folder")
        rule.onNodeWithText("Pinned Notes").performClick()
        waitForText("ENABLED FILTERS")
        shot("smart-folder")
        rule.onNodeWithContentDescription("Done").performClick()
        rule.waitUntil(10_000) { runBlocking { AppGraph.repo.observeFolders().first().any { it.name == "New Folder" && it.smartFilterJson != null } } }
    }

    @Test fun foldersEditModeShowsReorderHandles() {
        show { FoldersScreen(nav) }
        waitForText("Work")
        rule.onNodeWithText("Edit").performClick()
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Reorder")).fetchSemanticsNodes().size == 3 }
        shot("folders-edit")
        rule.onNodeWithContentDescription("Done").performClick()
        waitForText("Edit")
    }

    @Test fun notesListShowsPinnedDateSectionsAndFooter() {
        show { NotesListScreen(NoteFilter.All, "All Notes", nav) }
        waitForText("Groceries")
        listOf("All Notes", "Pinned", "Pinned idea", "Today", "Sprint plan", "3 Notes").forEach {
            assertTrue("missing $it", rule.onAllNodesWithText(it).fetchSemanticsNodes().isNotEmpty())
        }
        shot("list")
        rule.onNodeWithText("Groceries").performClick()
        assertEquals(1, opened.size)

        rule.onNodeWithText("Groceries").performTouchInput { longClick() }
        waitForText("Pin Note")
        listOf("Lock Note", "Send a Copy", "Move", "Duplicate", "Delete").forEach { rule.onNodeWithText(it).assertExists() }
        shot("list-context-menu")
        rule.onNodeWithText("Pin Note").performClick()
        rule.waitUntil(10_000) { runBlocking { AppGraph.repo.observeNotes(NoteFilter.All).first().count { it.pinned } == 2 } }
    }

    @Test fun folderActionsMenuSwitchesViewSortAndSelection() {
        show { NotesListScreen(NoteFilter.Folder(workId), "Work", nav) }
        waitForText("Sprint plan")
        rule.onNodeWithContentDescription("Folder Actions").performClick()
        waitForText("View as Gallery")
        listOf("Select Notes", "View Attachments", "Add Folder", "Move This Folder", "Rename", "Convert to Smart Folder", "Sort By", "Group By Date").forEach { rule.onNodeWithText(it).assertExists() }
        shot("list-menu")
        rule.onNodeWithText("Sort By").performClick()
        waitForText("Default (Date Edited)")
        rule.onNodeWithText("Title").performClick()
        rule.waitUntil(10_000) { runBlocking { AppGraph.settings.flow.first().folderViewPrefs["FOLDER:$workId"]?.sortBy?.name == "TITLE" } }

        rule.onNodeWithContentDescription("Folder Actions").performClick()
        waitForText("View as Gallery")
        rule.onNodeWithText("View as Gallery").performClick()
        rule.waitUntil(10_000) { runBlocking { AppGraph.settings.flow.first().galleryView } }
        waitForText("Sprint plan")
        shot("gallery")

        rule.onNodeWithContentDescription("Folder Actions").performClick()
        waitForText("Select Notes")
        rule.onNodeWithText("Select Notes").performClick()
        waitForText("Move All")
        rule.onNodeWithText("Delete All").assertExists()
        shot("select")
    }

    @Test fun recentlyDeletedOffersRecover() {
        show { NotesListScreen(NoteFilter.RecentlyDeleted, "Recently Deleted", nav) }
        waitForText("Old draft")
        assertTrue(rule.onAllNodesWithText("30 days", substring = true).fetchSemanticsNodes().isNotEmpty())
        shot("deleted")
        rule.onNodeWithText("Old draft").performClick()
        waitForText("Recover")
        rule.onNodeWithText("Recover").performClick()
        rule.waitUntil(10_000) { runBlocking { AppGraph.repo.observeNotes(NoteFilter.RecentlyDeleted).first().isEmpty() } }
    }

    @Test fun searchShowsSuggestionsAndHighlightedResults() {
        show { NotesListScreen(NoteFilter.All, "All Notes", nav) }
        waitForText("Groceries")
        rule.onNodeWithText("Search").performClick()
        waitForText("Suggested")
        listOf("Locked Notes", "Notes with Checklists", "Notes with Tags", "Notes with Drawings", "Notes with Scanned Documents", "Notes with Attachments").forEach { rule.onNodeWithText(it).assertExists() }
        shot("search-suggested")
        rule.onNode(hasSetTextAction()).performTextInput("egg")
        waitForText("Groceries")
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Suggested").fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Pinned idea").assertDoesNotExist()
        shot("search-results")
    }

    @Test fun tagViewComposesNoteWithTagPrefilled() {
        show { NotesListScreen(NoteFilter.Tags(listOf("home")), "#home", nav) }
        waitForText("Groceries")
        assertTrue(rule.onAllNodesWithText("#home").fetchSemanticsNodes().size >= 2)
        rule.onNodeWithText("#ideas").assertExists()
        shot("tags")
        rule.onNodeWithContentDescription("New Note").performClick()
        rule.waitUntil(10_000) { opened.isNotEmpty() }
        val created = runBlocking { AppGraph.repo.getSummary(opened.last())!! }
        assertEquals(listOf("home"), created.tagList); assertEquals(SystemFolders.NOTES, created.folderId)
    }

    @Test fun settingsScreenTogglesAndPicks() {
        show { SettingsScreen(nav) }
        waitForText("Sort Notes By")
        shot("settings")
        listOf("Themes", "Appearance", "Note Backgrounds", "Use Device Passcode", "Use Fingerprint or Face", "Group Notes By Date", "New Notes Start With", "Sort Checked Items", "Lines & Grids", "Auto Convert to Tag", "Math Results", "Save to Photos", "Resume Last Quick Note", "Orange Notes", "Kunj.company").forEach {
            rule.onNode(hasScrollAction()).performScrollToNode(hasText(it))
            rule.onNodeWithText(it).assertExists()
        }
        shot("settings-end")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Group Notes By Date"))
        rule.onNodeWithText("Group Notes By Date").performClick()
        rule.waitUntil(10_000) { runBlocking { !AppGraph.settings.flow.first().groupByDate } }
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Sort Notes By"))
        rule.onNodeWithText("Sort Notes By").performClick()
        waitForText("Date Created")
        rule.onNodeWithText("Date Created").performClick()
        rule.waitUntil(10_000) { runBlocking { AppGraph.settings.flow.first().sortBy.name == "DATE_CREATED" } }
        rule.onNodeWithContentDescription("Back").performClick()
        assertEquals(1, backs)
    }

    @Test fun swipeRevealsActionsAndFullSwipeDeletes() {
        show(ThemeMode.DARK) { NotesListScreen(NoteFilter.All, "All Notes", nav) }
        waitForText("Groceries")
        shot("list-dark")
        rule.onNodeWithText("Groceries").performTouchInput { down(center); repeat(8) { moveBy(Offset(-30f, 0f)) }; up() }
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Delete")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithContentDescription("Move").assertExists(); rule.onNodeWithContentDescription("Share").assertExists()
        rule.mainClock.advanceTimeBy(600)
        shot("list-swipe-dark")
        rule.onNodeWithContentDescription("Move").performClick()
        waitForText("Select a folder")
        shot("move-sheet-dark")
        rule.onAllNodesWithText("Work")[1].performClick()
        rule.waitUntil(10_000) { runBlocking { AppGraph.repo.observeNotes(NoteFilter.Folder(workId)).first().size == 2 } }

        rule.onNodeWithText("Pinned idea").performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f, durationMillis = 300) }
        rule.waitUntil(10_000) { runBlocking { AppGraph.repo.observeNotes(NoteFilter.RecentlyDeleted).first().any { it.title == "Pinned idea" } } }
    }
}
