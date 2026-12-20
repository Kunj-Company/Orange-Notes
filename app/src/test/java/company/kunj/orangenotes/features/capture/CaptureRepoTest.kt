package company.kunj.orangenotes.features.capture

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.attachments.AttachmentExtra
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class CaptureRepoTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        AppGraph.init(ctx, inMemory = true)
        ctx.getSharedPreferences("daily_notes", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun seedingCreatesDailyFolder() = runBlocking {
        AppGraph.repo.ensureSeeded()
        assertEquals("Daily Notes", AppGraph.repo.getFolder(SystemFolders.DAILY)?.name)
    }

    @Test fun todayNoteIsCreatedOnceAndReused() = runBlocking {
        val id = DailyNotes.todayNoteId()
        val n = AppGraph.repo.getNote(id)!!
        assertEquals(SystemFolders.DAILY, n.folderId)
        assertEquals(DailyNoteFormat.title(LocalDate.now()), n.title)
        assertEquals(id, DailyNotes.todayNoteId())
        assertEquals(id, DailyNotes.findNoteId(LocalDate.now()))
        // Mapping lost (restore / new device): found again by its date title in the Daily Notes folder.
        ctx.getSharedPreferences("daily_notes", Context.MODE_PRIVATE).edit().clear().commit()
        assertEquals(id, DailyNotes.todayNoteId())
        // Deleted -> a fresh one.
        AppGraph.repo.deleteNote(id)
        assertNotEquals(id, DailyNotes.todayNoteId())
    }

    @Test fun pastDayNoteSitsOnThatDay() = runBlocking {
        assertNull(DailyNotes.findNoteId(LocalDate.now().minusDays(1)))
        val id = DailyNotes.yesterdayNoteId()
        val n = AppGraph.repo.getNote(id)!!
        val day = java.time.Instant.ofEpochMilli(n.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
        assertEquals(LocalDate.now().minusDays(1), day)
    }

    @Test fun voiceNoteSavesAudioThenTranscript() = runBlocking {
        val f = AppGraph.repo.newAttachmentFile("m4a").apply { writeBytes(ByteArray(64)) }
        val id = VoiceNoteSaver.save(f, "audio/mp4", 4200, listOf(100, 2000, 30000), listOf("pick up the film rolls", "tomorrow morning"))
        val doc = AppGraph.repo.getDocument(id)
        val att = AppGraph.repo.getAttachment((doc.blocks[1] as AttachmentBlock).attachmentId)!!
        assertEquals(AttachmentKind.AUDIO, att.kind)
        assertEquals("Pick up the film rolls Tomorrow morning", (doc.blocks[2] as TextBlock).text)
        assertEquals(listOf(id), AppGraph.repo.search("film").map { it.id })
        assertEquals(SystemFolders.NOTES, AppGraph.repo.getNote(id)!!.folderId)
    }

    @Test fun ocrTextBecomesSearchable() = runBlocking {
        val repo = AppGraph.repo
        val n = repo.createNote()
        val file = repo.newAttachmentFile("jpg").apply { writeBytes(ByteArray(8)) }
        val a = AttachmentEntity("img-1", n.id, AttachmentKind.IMAGE, file.name, createdAt = 0)
        repo.saveAttachment(a)
        repo.saveDocument(n.id, NoteDocument(listOf(TextBlock(text = "Receipt"), AttachmentBlock(attachmentId = a.id))))
        assertTrue(repo.search("cardamom").isEmpty())
        // What OcrIndexer stores after recognising the photo, followed by its re-save.
        repo.saveAttachment(a.copy(extraJson = AttachmentExtra(ocrText = "2 x cardamom tea").encode()))
        repo.saveDocument(n.id, repo.getDocument(n.id), touch = false)
        assertEquals(listOf(n.id), repo.search("cardamom").map { it.id })
    }

    @Test fun pcmToWav() {
        val pcm = File(ctx.cacheDir, "t.pcm").apply { writeBytes(ByteArray(3200)) }
        val wav = File(ctx.cacheDir, "t.wav")
        PcmAudio.toWav(pcm, wav, 16000)
        val b = wav.readBytes()
        assertEquals(44 + 3200, b.size)
        assertEquals("RIFF", String(b, 0, 4)); assertEquals("WAVE", String(b, 8, 4)); assertEquals("data", String(b, 36, 4))
    }
}
