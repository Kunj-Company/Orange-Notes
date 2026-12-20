package company.kunj.orangenotes.features.attachments

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.NoteDocument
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
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Composes the attachment block views, the browser, the viewer and the insert sheets on Robolectric and drives their menus. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AttachmentsUiSmokeTest {
    @get:Rule val rule = createComposeRule()

    private val app: Application get() = ApplicationProvider.getApplicationContext()
    private val openedNotes = ArrayList<String>()
    private val openedDrawings = ArrayList<String>()
    private val nav = Navigator(back = {}, openList = { _, _ -> }, openNote = { id, _ -> openedNotes += id }, openSettings = {}, openAttachmentsBrowser = {}, openDrawing = { _, a -> openedDrawings += a })
    private lateinit var noteId: String
    private lateinit var image: AttachmentEntity
    private lateinit var drawing: AttachmentEntity

    @Before fun setUp() = runBlocking {
        AppGraph.init(app, inMemory = true)
        val repo = AppGraph.repo
        repo.ensureSeeded()
        noteId = repo.createNote().id
        fun png(name: String, w: Int, h: Int): File = File(app.cacheDir, name).also { f ->
            f.outputStream().use { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF22AA66.toInt()) }.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        image = AttachmentImport.import(app, noteId, Uri.fromFile(png("p.png", 400, 300)), name = "Sunset.png", mime = "image/png")!!
        assertEquals(AttachmentKind.IMAGE, image.kind); assertEquals(400, image.width)
        drawing = AttachmentImport.import(app, noteId, Uri.fromFile(png("d.png", 200, 100)), AttachmentKind.DRAWING, name = "Drawing.png", mime = "image/png")!!.copy(displayName = "Sketch").also { repo.saveAttachment(it) }
        val audio = repo.newAttachmentFile("m4a").apply { writeBytes(ByteArray(900)) }
        repo.saveAttachment(AttachmentEntity("aud", noteId, AttachmentKind.AUDIO, audio.name, "", "audio/mp4", 900, durationMs = 65_000,
            extraJson = AttachmentExtra(transcript = "Buy oat milk tomorrow", waveform = listOf(10, 80, 100, 40)).encode(), createdAt = 5))
        val txt = repo.newAttachmentFile("txt").apply { writeText("hello") }
        repo.saveAttachment(AttachmentEntity("txt", noteId, AttachmentKind.FILE, txt.name, "notes.txt", "text/plain", 5, createdAt = 6))
        repo.saveDocument(noteId, NoteDocument(listOf(TextBlock(text = "Has attachments"), AttachmentBlock(attachmentId = image.id), AttachmentBlock(attachmentId = "aud"), AttachmentBlock(attachmentId = "txt"), AttachmentBlock(attachmentId = drawing.id))))
    }

    /** Attachments arrive through Room flows on a background thread: wait for the UI to catch up. */
    private fun waitForText(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun waitForDescription(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithContentDescription(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun blockViewsShowCardsAndLongPressMenus() {
        var toggled = 0; var deleted = 0
        rule.setContent {
            OrangeTheme {
                Column {
                    AttachmentBlockView(image.id, large = true, nav = nav, onToggleSize = { toggled++ })
                    AttachmentBlockView("aud", large = true, nav = nav)
                    AttachmentBlockView("txt", large = false, nav = nav, onDelete = { deleted++ })
                    AttachmentBlockView(drawing.id, large = false, nav = nav)
                    AttachmentBlockView("missing-id", large = true, nav = nav)
                    AttachmentThumbnail(image.id, Modifier.size(44.dp))
                }
            }
        }
        waitForText("New Recording")
        rule.onNodeWithText("New Recording").assertIsDisplayed()
        rule.onNodeWithContentDescription("Play").assertIsDisplayed()
        rule.onNodeWithText("notes.txt").assertIsDisplayed()
        rule.onNodeWithText("Plain Text • 5 bytes").assertIsDisplayed()
        rule.onNodeWithText("Sketch").assertIsDisplayed()
        rule.onNodeWithText("Drawing • 373 bytes").assertExists()
        // expandable transcript on the audio card
        assertEquals(0, rule.onAllNodesWithText("Buy oat milk tomorrow").fetchSemanticsNodes().size)
        rule.onNodeWithText("Transcript").performClick()
        rule.onNodeWithText("Buy oat milk tomorrow").assertIsDisplayed()
        // long-press menu of a file card: rename + delete
        rule.onNodeWithText("notes.txt").performTouchInput { longClick() }
        listOf("Copy", "Share", "Save to Files", "Rename", "Delete").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText("Delete").performClick()
        assertEquals(1, deleted)
        rule.onNodeWithText("notes.txt").performTouchInput { longClick() }
        rule.onNodeWithText("Rename").performClick()
        rule.onNodeWithText("Rename Attachment").assertIsDisplayed()
        rule.onNodeWithText("Save").performClick()
        // image: View as Small
        rule.onAllNodesWithContentDescription("Sunset.png")[0].performTouchInput { longClick() }
        rule.onNodeWithText("Save to Photos").assertIsDisplayed()
        rule.onNodeWithText("View as Small").performClick()
        assertEquals(1, toggled)
        // tapping a drawing asks the navigator for the canvas
        rule.onNodeWithText("Sketch").performClick()
        assertEquals(listOf(drawing.id), openedDrawings)
    }

    @Test fun imageOpensInFullScreenViewer() {
        rule.setContent { OrangeTheme { AttachmentBlockView(image.id, large = true, nav = nav) } }
        waitForDescription("Sunset.png")
        rule.onNodeWithContentDescription("Sunset.png").performClick()
        waitForDescription("Close")
        rule.onNodeWithContentDescription("Close").assertIsDisplayed()
        rule.onNodeWithContentDescription("More").performClick()
        rule.onNodeWithText("Save to Photos").assertIsDisplayed()
    }

    @Test fun browserFiltersByCategoryAndShowsInNote() {
        rule.setContent { OrangeTheme { AttachmentsBrowserScreen(nav) } }
        waitForText("Attachments")
        rule.onNodeWithText("Attachments").assertIsDisplayed()
        listOf("Photos & Videos", "Scans", "Recordings").forEach { rule.onNodeWithText(it).assertIsDisplayed() }
        rule.onNodeWithText("Scans").performClick()
        rule.onNodeWithText("No Scans").assertIsDisplayed()
        rule.onNodeWithText("Recordings").performClick()
        waitForText("Audio Recording • 1:05")
        rule.onNodeWithText("Audio Recording • 1:05").assertIsDisplayed()
        rule.onNodeWithText("Documents").performClick()
        waitForText("notes.txt")
        rule.onNodeWithText("notes.txt").performTouchInput { longClick() }
        rule.onNodeWithText("Show in Note").performClick()
        assertEquals(listOf(noteId), openedNotes)
        // tap opens the viewer, whose Show in Note button also navigates
        rule.onNodeWithText("notes.txt").performClick()
        waitForText("Open")
        rule.onNodeWithText("Open").assertIsDisplayed()
        rule.onNodeWithText("Show in Note").performClick()
        assertEquals(listOf(noteId, noteId), openedNotes)
    }

    @Test fun inserterSheetsAppear() {
        val inserted = ArrayList<AttachmentEntity>()
        rule.setContent {
            OrangeTheme {
                val inserter = rememberAttachmentInserter(noteId, onInserted = { inserted += it })
                Column {
                    Text("camera", Modifier.clickable { inserter.takePhotoOrVideo() })
                    RecordingSheet(noteId) { }
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithText("Tap to Record").assertIsDisplayed()
        rule.onNodeWithText("00:00.00").assertIsDisplayed()
        rule.onNodeWithContentDescription("Done").assertIsDisplayed()
        assertTrue(inserted.isEmpty())
    }

    @Test fun cameraChooserOffersPhotoAndVideo() {
        rule.setContent {
            OrangeTheme {
                val inserter = rememberAttachmentInserter(noteId, onInserted = { })
                Text("camera", Modifier.clickable { inserter.takePhotoOrVideo() })
            }
        }
        rule.onNodeWithText("camera").performClick()
        rule.onNodeWithText("Take Photo").assertIsDisplayed()
        rule.onNodeWithText("Record Video").assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(0, rule.onAllNodesWithText("Take Photo").fetchSemanticsNodes().size)
    }
}
