package company.kunj.orangenotes.features.backup

import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SortBy
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.model.newId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BackupTest {
    private lateinit var workId: String
    private lateinit var lockedId: String
    private lateinit var photoNoteId: String
    private val backup = File(System.getProperty("java.io.tmpdir"), "orange-backup-test.zip")

    @Before fun setUp() = runBlocking {
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        val r = AppGraph.repo
        r.ensureSeeded()
        AppGraph.settings.update { it.copy(sortBy = SortBy.TITLE) }
        workId = r.createFolder("Work").id
        val sub = r.createFolder("Clients", workId)
        val a = r.createNote(sub.id); r.saveDocument(a.id, NoteDocument(listOf(TextBlock(text = "Plan"), TextBlock(text = "ship it", list = ListKind.CHECK, checked = true))))
        r.setPinned(a.id, true)
        val secret = r.createNote(); r.saveDocument(secret.id, NoteDocument(listOf(TextBlock(text = "Bank"), TextBlock(text = "pin is hidden"))))
        r.setLocked(secret.id, true); lockedId = secret.id
        val photo = r.createNote(); photoNoteId = photo.id
        val f = r.newAttachmentFile("jpg").apply { writeBytes(ByteArray(2048) { it.toByte() }) }
        val att = AttachmentEntity(newId(), photo.id, AttachmentKind.IMAGE, f.name, "beach.jpg", "image/jpeg", f.length(), createdAt = 1L)
        r.saveAttachment(att)
        r.saveDocument(photo.id, NoteDocument(listOf(TextBlock(text = "Beach day"), AttachmentBlock(attachmentId = att.id))))
        val gone = r.createNote(); r.saveDocument(gone.id, NoteDocument(listOf(TextBlock(text = "Old")))); r.deleteNote(gone.id)
        Unit
    }

    private fun export(password: String?) = runBlocking {
        backup.outputStream().use { BackupManager.export(it, "0.2.0", password?.toCharArray()) }
    }

    @Test fun replaceRestoresEverythingIncludingLockedNotesAndAttachments() = runBlocking {
        val res = export("hunter22")
        assertEquals(4, res.notes); assertEquals(1, res.lockedIncluded); assertEquals(1, res.attachments)
        val m = BackupManager.inspect(backup)
        assertEquals(4, m.notes); assertTrue(BackupManager.checkPassword(m, "hunter22".toCharArray()))
        assertFalse(BackupManager.checkPassword(m, "nope".toCharArray()))

        // Wipe the phone, change a setting, then restore.
        val r = AppGraph.repo
        AppGraph.db.notes().all().forEach { r.deletePermanently(it.id) }
        r.deleteFolder(workId)
        AppGraph.settings.update { it.copy(sortBy = SortBy.DATE_CREATED) }
        val imp = BackupManager.import(backup, BackupManager.ImportMode.REPLACE, "hunter22".toCharArray())
        assertEquals(4, imp.added); assertEquals(0, imp.lockedSkipped); assertEquals(1, imp.attachments)

        assertEquals(SortBy.TITLE, AppGraph.settings.flow.first().sortBy)
        val tree = r.observeFolderTree().first().map { it.folder.name to it.depth }
        assertTrue(tree.contains("Work" to 0)); assertTrue(tree.contains("Clients" to 1))
        val locked = r.getNote(lockedId)!!
        assertTrue(locked.locked); assertEquals("", locked.plainText)
        assertEquals("pin is hidden", (r.getDocument(lockedId).blocks[1] as TextBlock).text)
        val photo = r.getSummary(photoNoteId)!!
        assertEquals(listOf("IMAGE"), photo.attachmentKindList)
        val att = r.observeAttachmentsForNote(photoNoteId).first().single()
        assertEquals(2048L, r.attachmentFile(att).length())
        assertEquals(1, r.observeNotes(NoteFilter.RecentlyDeleted).first().size)
        assertTrue(r.observeNotes(NoteFilter.All).first().any { it.pinned && it.title == "Plan" })
        assertEquals(listOf("Plan"), r.search("ship").map { it.title })
    }

    @Test fun mergeAddsNewKeepsNewerAndSkipsLockedWithoutPassword() = runBlocking {
        export(null).let { assertEquals(1, it.lockedSkipped); assertEquals(3, it.notes) }
        val r = AppGraph.repo
        // A note edited after the backup must win over the backup's copy; a deleted one must come back.
        r.saveDocument(photoNoteId, NoteDocument(listOf(TextBlock(text = "Beach day v2"))))
        val plan = r.observeNotes(NoteFilter.All).first().first { it.title == "Plan" }
        r.deletePermanently(plan.id)
        val imp = BackupManager.import(backup, BackupManager.ImportMode.MERGE, null)
        assertEquals(1, imp.added)
        assertEquals("Beach day v2", r.getSummary(photoNoteId)!!.title)
        assertTrue(r.getNote(plan.id) != null)
        assertTrue(r.getNote(lockedId)!!.locked) // untouched
    }

    @Test fun rejectsFilesThatAreNotBackups() {
        val junk = File(System.getProperty("java.io.tmpdir"), "not-a-backup.zip").apply { writeText("hello") }
        val err = runCatching { BackupManager.inspect(junk) }.exceptionOrNull()
        assertTrue(err is BackupManager.BadBackupException)
    }

    @Test fun wrongPasswordImportsNothing() = runBlocking {
        export("right-pass")
        val before = AppGraph.db.notes().all().size
        val err = runCatching { BackupManager.import(backup, BackupManager.ImportMode.MERGE, "wrong".toCharArray()) }.exceptionOrNull()
        assertTrue(err is BackupManager.WrongPasswordException)
        assertEquals(before, AppGraph.db.notes().all().size)
    }

    @Test fun remindersRoundTripWithReplaceAndMerge() = runBlocking {
        val store = company.kunj.orangenotes.features.reminders.ReminderStore
        val dao = AppGraph.db.reminders()
        val linked = store.create("Call Ravi", noteId = photoNoteId, dueAt = System.currentTimeMillis() + 3_600_000L)
        val plain = store.create("Buy milk")
        val gone = store.create("Deleted one"); store.delete(gone.id)
        val res = export("pw")
        assertEquals(2, res.reminders)
        assertEquals(2, BackupManager.inspect(backup).reminders)

        // REPLACE: everything comes back, deleted ones stay out, note links survive.
        val imp = BackupManager.import(backup, BackupManager.ImportMode.REPLACE, "pw".toCharArray())
        assertEquals(2, imp.reminders)
        assertEquals(setOf("Call Ravi", "Buy milk"), dao.all().map { it.title }.toSet())
        assertEquals(photoNoteId, dao.get(linked.id)!!.noteId)
        assertTrue(dao.get(gone.id) == null)

        // MERGE: a reminder edited after the backup keeps the newer copy.
        dao.upsert(dao.get(plain.id)!!.copy(title = "Buy oat milk", updatedAt = System.currentTimeMillis() + 10_000))
        val merged = BackupManager.import(backup, BackupManager.ImportMode.MERGE, "pw".toCharArray())
        assertEquals(0, merged.reminders)
        assertEquals("Buy oat milk", dao.get(plain.id)!!.title)
    }
}
