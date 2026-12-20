package company.kunj.orangenotes.features.timeline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.features.noteslist.ui.OverlayHost
import company.kunj.orangenotes.features.versions.NoteVersions
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimelineShotTest {
    @get:Rule val rule = createComposeRule()
    private val opened = ArrayList<String>()
    private var reminders = 0
    private val nav = Navigator({}, { _, _ -> }, { id, _ -> opened += id }, {}, {}, { _, _ -> }, openReminders = { reminders++ })

    @After fun tearDown() { NoteVersions.clock = { System.currentTimeMillis() } }

    private fun shot(name: String) {
        repeat(5) { Thread.sleep(100); rule.mainClock.advanceTimeBy(100); rule.waitForIdle() }
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun seed() = runBlocking {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.settings.update { AppSettings() }
        val r = AppGraph.repo
        r.ensureSeeded()
        NoteVersions.install()
        val now = System.currentTimeMillis()
        val H = 3_600_000L
        val notesDao = AppGraph.db.notes()
        suspend fun note(title: String, body: String, createdAgo: Long, editedAgo: Long = createdAgo, locked: Boolean = false): String {
            val n = r.createNote()
            r.saveDocument(n.id, NoteDocument(listOf(TextBlock(text = title), TextBlock(text = body))))
            if (locked) r.setLocked(n.id, true)
            val e = notesDao.get(n.id)!!
            notesDao.update(e.copy(createdAt = now - createdAgo, updatedAt = now - editedAgo))
            return n.id
        }
        note("Grocery list", "Milk, eggs, bananas", 2 * H)
        val trip = note("Munnar trip", "Leave Thursday night", 26 * H, 3 * H)
        note("Bank details", "secret", 27 * H, locked = true)
        note("Reading notes", "Deep Work, chapter 3", 5 * 24 * H)
        note("Gift ideas", "Cycling gloves", 9 * 24 * H, 2 * 24 * H)
        // Edits: snapshots with older noteUpdatedAt values make "Edited N times".
        val dao = AppGraph.db.versions()
        listOf(6 * H, 5 * H, 4 * H).forEachIndexed { i, ago ->
            dao.upsert(company.kunj.orangenotes.core.data.NoteVersionEntity("v$i", trip, now - ago + 60_000, now - ago, "Munnar trip", "{}"))
        }
        // Photos.
        val ids = (1..3).map { i ->
            val f = r.newAttachmentFile("png")
            val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            Canvas(bmp).apply {
                drawColor(listOf(Color.rgb(255, 160, 80), Color.rgb(90, 170, 120), Color.rgb(90, 140, 220))[i - 1])
                drawCircle(48f, 48f, 24f, Paint().apply { color = Color.WHITE; alpha = 160 })
            }
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            AttachmentEntity("img$i", trip, AttachmentKind.IMAGE, f.name, mimeType = "image/png", width = 96, height = 96, createdAt = now - 3 * H - i * 60_000).also { r.saveAttachment(it) }.id
        }
        r.saveDocument(trip, NoteDocument(listOf(TextBlock(text = "Munnar trip"), TextBlock(text = "Leave Thursday night")) + ids.map { AttachmentBlock(attachmentId = it) }), touch = false)
        val rem = AppGraph.db.reminders()
        rem.upsert(ReminderEntity("r1", "Call the homestay", noteId = trip, dueAt = now - H, createdAt = now - 30 * H, updatedAt = now - 30 * H))
        rem.upsert(ReminderEntity("r2", "Renew bus pass", state = ReminderState.DONE, completedAt = now - 25 * H, createdAt = now - 50 * H, updatedAt = now - 25 * H))
    }

    private fun render(mode: ThemeMode, suffix: String) {
        seed()
        rule.setContent { OrangeTheme(mode) { OverlayHost { TimelineScreen(nav) } } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Grocery list").fetchSemanticsNodes().isNotEmpty() }
        shot("timeline$suffix")
        rule.onNodeWithText("Reminders").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Grocery list").fetchSemanticsNodes().isEmpty() }
        shot("timeline-reminders$suffix")
        rule.onNodeWithText("Call the homestay").performClick()
        assertEquals(1, reminders)
        rule.onNodeWithText("All").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Grocery list").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Grocery list").performClick()
        assertEquals(1, opened.size)
    }

    @Test fun light() = render(ThemeMode.LIGHT, "")
    @Test fun dark() = render(ThemeMode.DARK, "-dark")
}
