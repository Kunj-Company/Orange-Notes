package company.kunj.orangenotes.features.versions

import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteCrypto
import company.kunj.orangenotes.core.data.VersionReason
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Base64

/** Reversible fake cipher that fails on anything it did not produce, like the real AES-GCM one. */
private object FakeCrypto : NoteCrypto {
    override fun encrypt(plain: String) = "ENC:" + Base64.getEncoder().encodeToString(plain.toByteArray())
    override fun decrypt(cipher: String): String {
        require(cipher.startsWith("ENC:")) { "not ciphertext" }
        return String(Base64.getDecoder().decode(cipher.removePrefix("ENC:")))
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class VersionsRepoTest {
    private var clock = 1_800_000_000_000L
    private val dao get() = AppGraph.db.versions()
    private val repo get() = AppGraph.repo

    @Before fun setUp() = runBlocking {
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.repo.ensureSeeded()
        AppGraph.repo.crypto = FakeCrypto
        NoteVersions.clock = { clock }
        NoteVersions.install()
    }

    @After fun tearDown() { NoteVersions.clock = { System.currentTimeMillis() } }

    private fun doc(vararg lines: String) = NoteDocument(lines.mapIndexed { i, s -> TextBlock("b$i", s) })

    @Test fun oneSnapshotPerSessionOfStoredContent() = runBlocking {
        val n = repo.createNote()
        repo.saveDocument(n.id, doc("Shopping", "milk"))          // previous content empty: no snapshot
        assertEquals(0, dao.forNote(n.id).size)
        clock += 60_000
        repo.saveDocument(n.id, doc("Shopping", "milk", "eggs"))  // first edit of a session: snapshot the stored content
        clock += 60_000
        repo.saveDocument(n.id, doc("Shopping", "milk", "eggs", "tea")) // same session: none
        var vs = dao.forNote(n.id)
        assertEquals(1, vs.size)
        assertEquals(doc("Shopping", "milk").blocks, NoteVersions.decode(vs[0])!!.blocks)
        assertEquals(VersionReason.AUTO, vs[0].reason)
        assertEquals("Shopping", vs[0].title)

        clock += 11 * 60_000
        repo.saveDocument(n.id, doc("Shopping", "milk", "eggs", "tea", "jam"))
        vs = dao.forNote(n.id)
        assertEquals(2, vs.size)
        assertEquals(4, NoteVersions.decode(vs[0])!!.blocks.size)
        // Saving identical content never snapshots.
        clock += 11 * 60_000
        repo.saveDocument(n.id, doc("Shopping", "milk", "eggs", "tea", "jam"))
        assertEquals(2, dao.forNote(n.id).size)
    }

    @Test fun restoreSnapshotsCurrentThenReplaces() = runBlocking {
        val n = repo.createNote()
        repo.saveDocument(n.id, doc("Draft", "first text"))
        clock += 60_000
        repo.saveDocument(n.id, doc("Draft", "second text"))
        val v = dao.forNote(n.id).single()
        clock += 60_000
        assertTrue(NoteVersions.restore(v.id))
        assertEquals(doc("Draft", "first text").blocks, repo.getDocument(n.id).blocks)
        val vs = dao.forNote(n.id)
        assertEquals(2, vs.size)
        assertEquals(VersionReason.BEFORE_RESTORE, vs[0].reason)
        assertEquals(doc("Draft", "second text").blocks, NoteVersions.getVersionDocument(vs[0].id)!!.blocks)
        assertEquals(2, NoteVersions.observeVersions(n.id).first().size)
    }

    @Test fun manualSnapshotSkipsDuplicates() = runBlocking {
        val n = repo.createNote()
        repo.saveDocument(n.id, doc("Plan", "a"))
        assertNotNull(NoteVersions.snapshotNow(n.id))
        assertNull(NoteVersions.snapshotNow(n.id))
        assertEquals(VersionReason.MANUAL, dao.forNote(n.id).single().reason)
        NoteVersions.deleteVersion(dao.forNote(n.id).single().id)
        assertEquals(0, dao.forNote(n.id).size)
    }

    @Test fun lockedNotesOnlyStoreCiphertext() = runBlocking {
        val n = repo.createNote()
        repo.saveDocument(n.id, doc("Diary", "secret one"))
        clock += 60_000
        repo.saveDocument(n.id, doc("Diary", "secret two"))     // plaintext version while unlocked
        assertFalse(dao.forNote(n.id).single().encrypted)
        repo.setLocked(n.id, true)                              // locking encrypts the older versions too
        assertEquals(1, dao.forNote(n.id).size)
        clock += 11 * 60_000
        repo.saveDocument(n.id, doc("Diary", "secret three"))
        val vs = dao.forNote(n.id)
        assertEquals(2, vs.size)
        for (v in vs) {
            assertTrue(v.encrypted)
            assertFalse(v.contentJson.contains("secret"))
            assertEquals("", v.title)
        }
        assertEquals(doc("Diary", "secret two").blocks, NoteVersions.getVersionDocument(vs[0].id)!!.blocks)
        // Restoring into a locked note keeps it encrypted.
        assertTrue(NoteVersions.restore(vs[1].id))
        assertEquals(doc("Diary", "secret one").blocks, repo.getDocument(n.id).blocks)
        assertFalse(repo.getNote(n.id)!!.contentJson.contains("secret"))
        assertTrue(dao.forNote(n.id).all { it.encrypted && !it.contentJson.contains("secret") })
        // Unlocking does not create a garbage version.
        val before = dao.forNote(n.id).size
        clock += 11 * 60_000
        repo.setLocked(n.id, false)
        assertEquals(before, dao.forNote(n.id).size)
    }

    @Test fun permanentDeleteRemovesVersions() = runBlocking {
        val n = repo.createNote()
        repo.saveDocument(n.id, doc("Temp", "x"))
        NoteVersions.snapshotNow(n.id)
        repo.deletePermanently(n.id)
        assertEquals(0, dao.forNote(n.id).size)
    }
}
