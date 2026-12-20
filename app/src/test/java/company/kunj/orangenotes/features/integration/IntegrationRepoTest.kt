package company.kunj.orangenotes.features.integration

import android.content.Intent
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.MainActivity
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class IntegrationRepoTest {
    private val context get() = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val settings = AppSettings()

    @Before fun setUp() = runBlocking { AppGraph.init(context, inMemory = true); AppGraph.repo.ensureSeeded() }

    @Test fun intentActionsMapToLaunchActions() {
        assertEquals(LaunchAction.NEW_CHECKLIST, LaunchAction.fromIntentAction("company.kunj.orangenotes.action.NEW_CHECKLIST"))
        assertEquals(LaunchAction.QUICK_NOTE, LaunchAction.fromIntentAction("android.intent.action.CREATE_NOTE"))
        assertNull(LaunchAction.fromIntentAction("android.intent.action.MAIN")); assertNull(LaunchAction.fromIntentAction(null))
        assertEquals("photo", LaunchAction.NEW_PHOTO.attachmentAction); assertEquals("scan", LaunchAction.SCAN_DOCUMENT.attachmentAction)
        assertNull(LaunchAction.NEW_NOTE.attachmentAction)
    }

    @Test fun newChecklistStartsWithACheckItem() = runBlocking {
        val id = NoteLauncher.createFor(LaunchAction.NEW_CHECKLIST, settings = settings)
        val note = AppGraph.repo.getNote(id)!!
        assertEquals(SystemFolders.NOTES, note.folderId)
        val first = AppGraph.repo.getDocument(id).blocks.single() as TextBlock
        assertEquals(ListKind.CHECK, first.list); assertFalse(first.checked); assertEquals("", first.text)
    }

    @Test fun newNoteUsesTheStartStyleAndRequestedFolder() = runBlocking {
        val folder = AppGraph.repo.createFolder("Work")
        val id = NoteLauncher.createFor(LaunchAction.NEW_NOTE, folder.id, settings = settings.copy(newNotesStartWith = ParagraphStyle.HEADING))
        assertEquals(folder.id, AppGraph.repo.getNote(id)!!.folderId)
        assertEquals(ParagraphStyle.HEADING, (AppGraph.repo.getDocument(id).blocks.single() as TextBlock).style)
    }

    @Test fun quickNoteResumesTheLastOneWhenEnabled() = runBlocking {
        val r = AppGraph.repo
        val first = NoteLauncher.quickNote(r, settings)
        assertEquals(SystemFolders.QUICK_NOTES, r.getNote(first)!!.folderId)
        r.saveDocument(first, NoteDocument(listOf(TextBlock(text = "quick thought"))))
        assertEquals(first, NoteLauncher.quickNote(r, settings.copy(resumeLastQuickNote = true)))
        assertEquals(first, NoteLauncher.createFor(LaunchAction.QUICK_NOTE, settings = settings))
        // Setting off: always a fresh note in Quick Notes.
        val fresh = NoteLauncher.quickNote(r, settings.copy(resumeLastQuickNote = false))
        assertNotEquals(first, fresh); assertEquals(SystemFolders.QUICK_NOTES, r.getNote(fresh)!!.folderId)
        // Locked or deleted quick notes are never resumed.
        r.deleteNote(fresh); r.setLocked(first, true)
        val another = NoteLauncher.quickNote(r, settings)
        assertTrue(another != first && another != fresh)
    }

    @Test fun openNoteIntentCarriesTheContractExtras() {
        val i = NoteLauncher.openNoteIntent(context, "abc", autoFocus = true, attachmentAction = "scan")
        assertEquals(MainActivity::class.java.name, i.component!!.className)
        assertEquals("abc", i.getStringExtra(MainActivity.EXTRA_NOTE_ID)); assertTrue(i.getBooleanExtra(MainActivity.EXTRA_AUTO_FOCUS, false))
        assertEquals("scan", i.getStringExtra(MainActivity.EXTRA_ATTACHMENT_ACTION))
        // Different notes must not be "equal" intents, or widget PendingIntents would collapse.
        assertFalse(i.filterEquals(NoteLauncher.openNoteIntent(context, "xyz")))
        assertTrue(i.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertEquals(ShortcutActivity::class.java.name, NoteLauncher.actionIntent(context, LaunchAction.NEW_PHOTO).component!!.className)
    }

    @Test fun pendingAttachmentActionIsOneShot() {
        NoteLauncher.postPendingAttachmentAction("n1", "photo")
        assertEquals(PendingAttachmentAction("n1", "photo"), NoteLauncher.pendingAttachmentAction.value)
        NoteLauncher.consumePendingAttachmentAction("other"); assertEquals("n1", NoteLauncher.pendingAttachmentAction.value?.noteId)
        NoteLauncher.consumePendingAttachmentAction("n1"); assertNull(NoteLauncher.pendingAttachmentAction.value)
        NoteLauncher.postPendingAttachmentAction("n1", null); assertNull(NoteLauncher.pendingAttachmentAction.value)
    }

    @Test fun shareTextCreatesANewNoteWithLink() = runBlocking {
        val r = AppGraph.repo
        val id = ShareSaver.save(SharedContent("https://kunj.company", "Kunj"), "check later", ShareDestination.NewNote, r, settings)!!
        val s = r.getSummary(id)!!
        assertEquals("check later", s.title); assertEquals("Kunj", s.snippet); assertEquals(SystemFolders.NOTES, s.folderId)
        val link = r.getDocument(id).blocks.last() as TextBlock
        assertEquals("https://kunj.company", link.spans.single().arg); assertEquals(SpanType.LINK, link.spans.single().type)
        assertEquals(SystemFolders.QUICK_NOTES, r.getNote(ShareSaver.save(SharedContent("x"), "", ShareDestination.QuickNote, r, settings)!!)!!.folderId)
        assertNull(ShareSaver.save(SharedContent(), "  ", ShareDestination.NewNote, r, settings))
    }

    @Test fun shareAppendsToAnExistingNoteButNeverToALockedOne() = runBlocking {
        val r = AppGraph.repo
        val n = r.createNote(); r.saveDocument(n.id, NoteDocument(listOf(TextBlock(text = "Reading list"), TextBlock(text = ""))))
        assertEquals(n.id, ShareSaver.save(SharedContent("an article"), "", ShareDestination.Existing(n.id), r, settings))
        assertEquals(listOf("Reading list", "an article"), r.getDocument(n.id).blocks.map { (it as TextBlock).text })

        r.setLocked(n.id, true)
        val other = ShareSaver.save(SharedContent("must not land in the locked note"), "", ShareDestination.Existing(n.id), r, settings)!!
        assertNotEquals(n.id, other)
        assertEquals(2, r.getDocument(n.id).blocks.size)
        assertEquals("must not land in the locked note", r.getSummary(other)!!.title)
    }

    @Test fun shareFileImportsAnAttachment() = runBlocking {
        val r = AppGraph.repo
        val src = File(context.cacheDir, "shared.txt").apply { writeText("file body") }
        val content = SharedContent(items = listOf(SharedItem(Uri.fromFile(src).toString(), "text/plain", "shared.txt")))
        val id = ShareSaver.save(content, "From Files", ShareDestination.NewNote, r, settings)!!
        val block = r.getDocument(id).blocks.last() as AttachmentBlock
        val att = r.getAttachment(block.attachmentId)!!
        assertEquals(AttachmentKind.FILE, att.kind); assertEquals("shared.txt", att.displayName); assertEquals(id, att.noteId)
        assertEquals("file body", r.attachmentFile(att).readText())
        assertEquals("From Files", r.getSummary(id)!!.title)
    }

    @Test fun readsSendAndProcessTextIntents() {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "hello https://a.io").putExtra(Intent.EXTRA_SUBJECT, "Subj")
        assertEquals(SharedContent("hello https://a.io", "Subj"), readSharedContent(send, context.contentResolver))

        val process = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").putExtra(Intent.EXTRA_PROCESS_TEXT, "picked text")
        assertEquals("picked text", readSharedContent(process, context.contentResolver).text)

        val many = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(Uri.parse("file:///sdcard/a.jpg"), Uri.parse("file:///sdcard/b.png")))
        val items = readSharedContent(many, context.contentResolver).items
        assertEquals(listOf("file:///sdcard/a.jpg", "file:///sdcard/b.png"), items.map { it.uri })
        assertEquals(listOf("a.jpg", "b.png"), items.map { it.displayName })
        assertTrue(items.all { ShareMapper.kindFor(it.mimeType, it.displayName) == AttachmentKind.IMAGE })
    }
}
