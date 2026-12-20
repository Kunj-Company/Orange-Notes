package company.kunj.orangenotes.features.reminders

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.runBlocking
import org.junit.After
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
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RemindersShotTest {
    @get:Rule val rule = createComposeRule()
    private var noteId = ""
    private val opened = ArrayList<String>()
    private val nav = Navigator({}, { _, _ -> }, { id, _ -> opened += id }, {}, {}, { _, _ -> })

    @Before fun setUp() = runBlocking {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.settings.update { AppSettings() }
        AppGraph.repo.ensureSeeded()
        ReminderStore.debounceMs = 0
        Reminders.install(ApplicationProvider.getApplicationContext())
        val z = ZoneId.systemDefault()
        val today = LocalDate.now(z)
        fun at(days: Long, h: Int, m: Int = 0) = today.plusDays(days).atTime(h, m).atZone(z).toInstant().toEpochMilli()
        val n = AppGraph.repo.createNote()
        noteId = n.id
        AppGraph.repo.saveDocument(n.id, NoteDocument(listOf(
            TextBlock(text = "Trip to Kochi", style = ParagraphStyle.TITLE),
            TextBlock(id = "pack", text = "Pack chargers tomorrow evening", list = ListKind.CHECK),
            TextBlock(id = "cab", text = "Book cab on Friday at 6am"),
        )))
        ReminderStore.awaitIdle()
        val s = ReminderStore
        s.create("Pay electricity bill", dueAt = at(-1, 18), flagged = true)
        s.create("Call Amma", dueAt = at(0, 23, 30), noteId = n.id)
        s.create("Water the plants", dueAt = at(0, 0), allDay = true, repeat = ReminderRepeat.DAILY)
        s.create("Submit GST form", dueAt = at(1, 11))
        s.create("Team sync", dueAt = at(3, 15), repeat = ReminderRepeat.WEEKLY)
        s.create("Renew passport", dueAt = at(40, 0), allDay = true, flagged = true)
        s.create("Buy a new kettle")
        val done = s.create("Order groceries", dueAt = at(0, 1)); s.complete(done.id)
        Unit
    }

    @After fun tearDown() { ReminderStore.debounceMs = 1500 }

    private fun shot(name: String) = runCatching {
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    private fun render(mode: ThemeMode) {
        rule.setContent { OrangeTheme(mode) { RemindersScreen(nav) } }
        waitFor("Found in Your Notes")
        waitFor("Call Amma")
        rule.waitForIdle()
    }

    @Test fun lightScreen() {
        render(ThemeMode.LIGHT)
        shot("reminders-light")
        // Suggestions are listed with the note's title.
        assertTrue(rule.onAllNodesWithText("Pack chargers").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("Overdue").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun darkScreen() {
        render(ThemeMode.DARK)
        shot("reminders-dark")
    }

    @Test fun addSuggestionAndFilterTiles() {
        render(ThemeMode.LIGHT)
        rule.onAllNodesWithText("Add")[0].performClick()
        rule.waitUntil(5_000) { runBlocking { AppGraph.db.reminders().forNote(noteId).count { it.state == ReminderState.ACTIVE } } >= 2 }
        rule.onNodeWithText("Flagged").performClick()
        rule.waitForIdle()
        shot("reminders-flagged")
        assertTrue(rule.onAllNodesWithText("Submit GST form").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("Renew passport").fetchSemanticsNodes().isNotEmpty())
    }

    @Test fun newReminderBarParsesAndStripsThePhrase() {
        render(ThemeMode.LIGHT)
        rule.onAllNodes(hasSetTextAction())[0].performTextInput("Call the plumber tomorrow at 5pm")
        waitFor("Tomorrow, 5:00")
        shot("reminders-typing")
        rule.onNodeWithContentDescription("Add Reminder").performClick()
        rule.waitUntil(5_000) { runBlocking { AppGraph.db.reminders().all().any { it.title == "Call the plumber" } } }
        val r = runBlocking { AppGraph.db.reminders().all().first { it.title == "Call the plumber" } }
        val due = java.time.Instant.ofEpochMilli(r.dueAt!!).atZone(ZoneId.systemDefault())
        assertEquals(LocalDate.now().plusDays(1), due.toLocalDate()); assertEquals(17, due.hour)
    }

    @Test fun noteStripShowsRemindersAndSuggestions() {
        rule.setContent {
            OrangeTheme(ThemeMode.LIGHT) {
                Column(Modifier.fillMaxWidth().background(OrangeTheme.colors.paper).padding(vertical = 16.dp)) { NoteRemindersStrip(noteId, nav) }
            }
        }
        waitFor("Add reminder:")
        shot("reminders-strip")
        assertTrue(rule.onAllNodesWithText("Call Amma").fetchSemanticsNodes().isNotEmpty())
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Dismiss Suggestion"))[0].performScrollTo().performClick()
        rule.waitUntil(5_000) { runBlocking { AppGraph.db.reminders().forNote(noteId).count { it.state == ReminderState.DISMISSED } } == 1 }
    }
}
