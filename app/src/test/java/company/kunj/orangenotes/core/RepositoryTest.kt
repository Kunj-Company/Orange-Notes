package company.kunj.orangenotes.core

import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.data.ChecklistFilter
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SmartFilter
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RepositoryTest {
    @Before fun setUp() = runBlocking { AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true); AppGraph.repo.ensureSeeded() }

    private fun doc(vararg lines: String) = NoteDocument(lines.map { TextBlock(text = it) })

    @Test fun deriveTitleSnippetTagsAndSearch() = runBlocking {
        val r = AppGraph.repo
        val n = r.createNote()
        r.saveDocument(n.id, doc("Groceries", "milk and eggs #home", "more"))
        val s = r.getSummary(n.id)!!
        assertEquals("Groceries", s.title); assertEquals("milk and eggs #home", s.snippet); assertEquals(listOf("home"), s.tagList)
        assertEquals(listOf(n.id), r.search("egg").map { it.id })
        assertEquals(1, r.observeTags().first().single().noteCount)
        assertEquals(1, r.observeNotes(NoteFilter.Tags(listOf("HOME"))).first().size)
    }

    @Test fun deleteRestoreAndLock() = runBlocking {
        val r = AppGraph.repo
        val n = r.createNote(); r.saveDocument(n.id, doc("Secret", "body text"))
        r.deleteNote(n.id)
        assertTrue(r.observeNotes(NoteFilter.All).first().isEmpty()); assertEquals(1, r.observeNotes(NoteFilter.RecentlyDeleted).first().size)
        r.restoreNote(n.id); r.setLocked(n.id, true)
        assertEquals("", r.getSummary(n.id)!!.snippet); assertTrue(r.search("body").isEmpty())
        assertEquals("body text", (r.getDocument(n.id).blocks[1] as TextBlock).text)
        r.deletePermanently(n.id); assertNull(r.getNote(n.id))
    }

    @Test fun smartFolderAndFolderDelete() = runBlocking {
        val r = AppGraph.repo
        val f = r.createFolder("Work"); val sub = r.createFolder("Sub", f.id)
        val n = r.createNote(sub.id); r.saveDocument(n.id, NoteDocument(listOf(TextBlock(text = "Todo"), TextBlock(text = "a", list = ListKind.CHECK))))
        val smart = r.createFolder("Open", smartFilter = SmartFilter(checklists = ChecklistFilter.UNCHECKED))
        assertEquals(1, r.observeNotes(NoteFilter.Smart(smart.id)).first().size)
        assertEquals(1, r.observeFolderTree().first().first { it.folder.id == smart.id }.noteCount)
        assertEquals(false, r.moveFolder(f.id, sub.id))
        r.deleteFolder(f.id)
        assertNull(r.getFolder(sub.id)); assertEquals(SystemFolders.NOTES, r.getNote(n.id)!!.folderId); assertTrue(r.getNote(n.id)!!.deletedAt != null)
    }
}
