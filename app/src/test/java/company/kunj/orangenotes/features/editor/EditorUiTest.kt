package company.kunj.orangenotes.features.editor

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.input.key.Key
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Drives the real editor UI: typing, Enter / Backspace across blocks, focus hand-off, toolbar formatting, autosave. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class EditorUiTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var noteId: String
    private val nav = Navigator({}, { _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> })

    @Before fun setUp() = runBlocking {
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.repo.ensureSeeded()
        noteId = AppGraph.repo.createNote().id
    }

    private fun fields() = rule.onAllNodes(hasSetTextAction())
    private fun fieldText(i: Int): String = fields()[i].fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text ?: ""
    private fun doc() = runBlocking { AppGraph.repo.getDocument(noteId) }
    /** Lets the debounced autosave (a delay on the main looper + a Room transaction on its executor) finish. */
    private fun awaitSaved(condition: () -> Boolean) {
        repeat(100) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(200))
            rule.waitForIdle()
            if (condition()) return
            Thread.sleep(20)
        }
        throw AssertionError("autosave did not reach the expected state; stored = " + doc().blocks)
    }
    private fun start() {
        rule.setContent { OrangeTheme { EditorScreen(noteId, true, nav) } }
        rule.waitUntil(5_000) { fields().fetchSemanticsNodes().isNotEmpty() }
    }

    @Test fun typeSplitMergeAndAutosave() {
        start()
        fields().assertCountEquals(1)
        rule.waitForIdle()
        fields()[0].assertIsFocused()
        fields()[0].performTextInput("Hello")
        assertEquals("Hello", fieldText(0)) // the hidden sentinel never shows
        fields()[0].performTextInput("\n")
        rule.waitForIdle()
        fields().assertCountEquals(2)
        fields()[1].assertIsFocused()
        fields()[1].performTextInput("World")
        assertEquals("Hello", fieldText(0)); assertEquals("World", fieldText(1))

        // Enter in the middle of a paragraph splits it and moves the caret to the new block.
        awaitSaved { doc().blocks.size == 2 }
        val d = doc()
        assertEquals(listOf("Hello", "World"), d.blocks.map { (it as TextBlock).text })

        // Soft-keyboard backspace at position 0 = the sentinel gets deleted: first clears the text, then merges up.
        fields()[1].performTextReplacement("")
        rule.waitForIdle()
        fields().assertCountEquals(2)
        fields()[1].performTextReplacement("")
        rule.waitForIdle()
        fields().assertCountEquals(1)
        fields()[0].assertIsFocused()
        fields()[0].performTextInput("!")
        assertEquals("Hello!", fieldText(0)) // caret landed at the end of the previous paragraph
    }

    @Test fun hardwareBackspaceAtStartMergesAndKeepsCaret() {
        start()
        fields()[0].performTextInput("ab")
        fields()[0].performTextInput("\n")
        rule.waitForIdle()
        fields()[1].performTextInput("cd")
        // caret to start of second paragraph, then Backspace
        fields()[1].performKeyInput { repeat(2) { pressKey(Key.DirectionLeft) } }
        fields()[1].performKeyInput { pressKey(Key.Backspace) }
        rule.waitForIdle()
        fields().assertCountEquals(1)
        assertEquals("abcd", fieldText(0))
        fields()[0].assertIsFocused()
        fields()[0].performTextInput("X")
        assertEquals("abXcd", fieldText(0))
    }

    @Test fun autoListAndToolbarFormatting() {
        start()
        fields()[0].performTextInput("Title")
        fields()[0].performTextInput("\n")
        rule.waitForIdle()
        fields()[1].performTextInput("-")
        fields()[1].performTextInput(" ")
        rule.waitForIdle()
        assertEquals("", fieldText(1))
        rule.onNodeWithContentDescription("Bold").performClick()
        fields()[1].performTextInput("milk")
        rule.onNodeWithContentDescription("Checklist").performClick()
        rule.waitForIdle()
        awaitSaved { (doc().blocks.getOrNull(1) as? TextBlock)?.list == ListKind.CHECK }
        val b = doc().blocks[1] as TextBlock
        assertEquals("milk", b.text)
        assertTrue(b.spans.any { it.type == SpanType.BOLD && it.start == 0 && it.end == 4 })
        // Enter continues the checklist; Enter on the empty item leaves it.
        fields()[1].performTextInput("\n")
        rule.waitForIdle()
        fields().assertCountEquals(3)
        fields()[2].assertIsFocused()
        fields()[2].performTextInput("\n")
        rule.waitForIdle()
        fields().assertCountEquals(3)
        awaitSaved { (doc().blocks.getOrNull(2) as? TextBlock)?.list == ListKind.NONE && doc().blocks.size == 3 }
    }

    @Test fun tableFormatPanelFindAndMenus() {
        start()
        fields()[0].performTextInput("Groceries cat")
        rule.onNodeWithContentDescription("Add table").performClick()
        rule.waitForIdle()
        fields().assertCountEquals(6) // title + 4 cells + trailing paragraph
        fields()[1].assertIsFocused()
        fields()[1].performTextInput("cat")
        fields()[1].performTextInput("\n") // Return moves to the next cell
        rule.waitForIdle()
        fields()[2].assertIsFocused()
        fields()[2].performTextInput("x")
        awaitSaved { (doc().blocks.getOrNull(1) as? company.kunj.orangenotes.core.model.TableBlock)?.rows?.get(0)?.map { it.text } == listOf("cat", "x") }

        // Format panel: paragraph style chip applies to the caret's paragraph.
        fields()[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Aa").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Format").assertExists()
        rule.onNodeWithText("Heading").performClick()
        awaitSaved { (doc().blocks[0] as TextBlock).style == company.kunj.orangenotes.core.model.ParagraphStyle.HEADING }
        rule.onNodeWithContentDescription("Close").performClick()

        // Note Actions menu -> Find in Note.
        rule.onNodeWithContentDescription("Note actions").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Lines & Grids").assertExists()
        rule.onNodeWithText("Find in Note").performClick()
        rule.waitForIdle()
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Find in Note", substring = true)).performTextInput("cat")
        rule.waitForIdle()
        rule.onNodeWithText("1 of 2").assertExists()
        rule.onNodeWithContentDescription("Next match").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("2 of 2").assertExists()
    }

    @Test fun deletedNoteIsReadOnlyAndOffersRecover() {
        runBlocking {
            AppGraph.repo.saveDocument(noteId, company.kunj.orangenotes.core.model.NoteDocument(listOf(TextBlock(text = "Old note"))))
            AppGraph.repo.deleteNote(noteId)
        }
        rule.setContent { OrangeTheme { EditorScreen(noteId, false, nav) } }
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("Old note")).fetchSemanticsNodes().isNotEmpty() }
        fields().assertCountEquals(0) // read-only: nothing is editable
        rule.onNodeWithText("Old note").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("Recently Deleted Note").assertExists()
        rule.onNodeWithText("Recover").performClick()
        awaitSaved { runBlocking { AppGraph.repo.getNote(noteId)?.deletedAt == null } }
    }

    @Test fun lockedNoteShowsPlaceholder() {
        runBlocking {
            AppGraph.repo.saveDocument(noteId, company.kunj.orangenotes.core.model.NoteDocument(listOf(TextBlock(text = "Secret"))))
            AppGraph.repo.setLocked(noteId, true)
        }
        company.kunj.orangenotes.features.security.NoteLock.lockNow()
        rule.setContent { OrangeTheme { EditorScreen(noteId, false, nav) } }
        rule.waitUntil(5_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("This note is locked")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("View Note").assertExists()
        fields().assertCountEquals(0)
    }
}
