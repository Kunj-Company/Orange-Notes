package company.kunj.orangenotes.features.connections

import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.LinkKind
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.core.model.NOTE_LINK_PREFIX
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ConnectionsEngineTest {
    private val repo get() = AppGraph.repo
    private val links get() = AppGraph.db.links()

    @Before fun setUp() = runBlocking {
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        repo.ensureSeeded()
        ConnectionsEngine.debounceMs = 60_000 // tests flush explicitly
        ConnectionsEngine.titleRescanDelayMs = 0
        NoteConnections.install()
        ConnectionsEngine.awaitLoaded()
    }

    @After fun tearDown() { ConnectionsEngine.debounceMs = 600; ConnectionsEngine.titleRescanDelayMs = 1500 }

    private suspend fun note(vararg lines: String, folder: String = SystemFolders.NOTES): String {
        val n = repo.createNote(folder)
        repo.saveDocument(n.id, NoteDocument(lines.mapIndexed { i, t -> TextBlock(text = t, style = if (i == 0) ParagraphStyle.TITLE else ParagraphStyle.BODY) }))
        return n.id
    }

    private suspend fun edgesFrom(id: String) = links.outgoing(id).map { it.targetId to it.kind }.toSet()

    private suspend fun eventually(what: String, check: suspend () -> Boolean) {
        repeat(250) { if (check()) return; delay(20) }
        throw AssertionError("timed out: $what")
    }

    @Test fun savesMaintainLinkAndMentionEdges() = runBlocking {
        val a = note("Trip to Munnar", "Leaving Friday")
        val b = note("Packing list", "Rain jacket for the trip to munnar.")
        val c = repo.createNote().id
        repo.saveDocument(c, NoteDocument(listOf(TextBlock(text = "Budget"), TextBlock(text = "See Munnar plan", spans = listOf(Span(4, 15, SpanType.LINK, NOTE_LINK_PREFIX + a))))))
        ConnectionsEngine.flushPending()
        assertEquals(setOf(a to LinkKind.MENTION), edgesFrom(b))
        assertEquals(setOf(a to LinkKind.LINK), edgesFrom(c))
        assertTrue(edgesFrom(a).isEmpty())
        assertEquals(2, NoteConnections.observeBacklinkCount(a).first())

        // Recently Deleted sources are not counted; restoring brings them back.
        repo.deleteNote(c)
        assertEquals(1, NoteConnections.observeBacklinkCount(a).first())
        repo.restoreNote(c)
        assertEquals(2, NoteConnections.observeBacklinkCount(a).first())

        // Editing the text away removes the mention.
        repo.saveDocument(b, NoteDocument(listOf(TextBlock(text = "Packing list"), TextBlock(text = "Rain jacket."))))
        ConnectionsEngine.flushPending()
        assertTrue(edgesFrom(b).isEmpty())

        // Permanent delete drops every edge touching the note.
        repo.deletePermanently(a)
        assertTrue(links.all().isEmpty())
    }

    @Test fun lockedNotesContributeNothingButStayTargets() = runBlocking {
        val a = note("Kochi Water Metro", "Ferry timings")
        val b = note("Commute", "Take the kochi water metro to Vyttila")
        ConnectionsEngine.flushPending()
        assertEquals(setOf(a to LinkKind.MENTION), edgesFrom(b))
        repo.setLocked(b, true)
        ConnectionsEngine.flushPending()
        assertTrue(edgesFrom(b).isEmpty())
        repo.setLocked(a, true)
        val d = note("Weekend", "kochi water metro sunset ride")
        ConnectionsEngine.flushPending()
        assertEquals(setOf(a to LinkKind.MENTION), edgesFrom(d))
    }

    @Test fun titleRenameRescansMentions() = runBlocking {
        val a = note("Project Phoenix", "Kickoff notes")
        val b = note("Standup", "Project Phoenix is blocked on design")
        val c = note("Ideas", "The new name will be Project Firebird")
        ConnectionsEngine.flushPending()
        assertEquals(setOf(a to LinkKind.MENTION), edgesFrom(b))
        assertTrue(edgesFrom(c).isEmpty())

        repo.saveDocument(a, NoteDocument(listOf(TextBlock(text = "Project Firebird", style = ParagraphStyle.TITLE), TextBlock(text = "Kickoff notes"))))
        ConnectionsEngine.reindex(a) // title changes -> background rescan of affected notes
        eventually("old mention removed, new mention added") { edgesFrom(b).isEmpty() && edgesFrom(c) == setOf(a to LinkKind.MENTION) }

        // A brand-new note whose title already appears elsewhere gets its mentions too.
        val e = note("Vyttila Hub", "Bus terminal")
        ConnectionsEngine.reindex(e)
        val f = note("Errands", "Pick up parcel near Vyttila hub")
        ConnectionsEngine.flushPending()
        eventually("new note found") { edgesFrom(f).contains(e to LinkKind.MENTION) }
    }

    @Test fun mentionConvertsToRealLink() = runBlocking {
        val a = note("Munnar Trek", "Day 1")
        val b = note("Journal", "Booked a jeep for the munnar trek tomorrow.")
        ConnectionsEngine.flushPending()
        assertEquals(setOf(a to LinkKind.MENTION), edgesFrom(b))
        assertTrue(NoteConnections.linkMention(b, a))
        val blk = repo.getDocument(b).blocks[1] as TextBlock
        val s = blk.spans.single { it.type == SpanType.LINK }
        assertEquals("munnar trek", blk.text.substring(s.start, s.end))
        assertEquals(NOTE_LINK_PREFIX + a, s.arg)
        assertEquals(setOf(a to LinkKind.LINK), edgesFrom(b))
        assertFalse(NoteConnections.linkMention(b, a))

        val footer = buildFooter(a, links.incoming(a))
        assertEquals(listOf(b), footer.linked.map { it.id })
        assertTrue(footer.mentions.isEmpty())
    }

    @Test fun backfillIndexesExistingNotesAndRelated() = runBlocking {
        // Notes written while the feature was not installed (an upgrade from an older version).
        ConnectionsEngine.uninstall()
        val a = note("Trip to Munnar", "Trek to Top Station, tea estate walk, homestay. #travel")
        val b = note("Vagamon weekend", "Pine forest trek, tea estate, homestay booking #travel")
        note("Tax filing", "Form 16 and deductions")
        val d = note("Shopping", "Buy shoes for the trip to munnar")
        assertTrue(links.all().isEmpty())
        NoteConnections.install()
        ConnectionsEngine.awaitLoaded()
        assertEquals(setOf(a to LinkKind.MENTION), edgesFrom(d))
        val rel = ConnectionsEngine.related.related(a, 5)
        assertEquals(b, rel.first().id)
        val footer = buildFooter(a, links.incoming(a))
        assertEquals(listOf(d), footer.mentions.map { it.id })
        assertTrue(footer.related.any { it.id == b && it.reason == "Shares #travel" })
        assertFalse(footer.related.any { it.id == d }) // already shown under Mentioned In
    }

    @Test fun resolveOrCreateFindsOrMakesNotes() = runBlocking {
        val a = note("Kochi Metro", "Lines")
        ConnectionsEngine.flushPending()
        assertEquals(a, resolveOrCreateLinkedNote("kochi  metro", SystemFolders.NOTES))
        val folder = repo.createFolder("Travel")
        val created = resolveOrCreateLinkedNote("Water Metro", folder.id, excludeId = a)
        val n = repo.getNote(created)!!
        assertEquals("Water Metro", n.title)
        assertEquals(folder.id, n.folderId)
        assertEquals(created, resolveOrCreateLinkedNote("water metro", SystemFolders.NOTES))
    }
}
