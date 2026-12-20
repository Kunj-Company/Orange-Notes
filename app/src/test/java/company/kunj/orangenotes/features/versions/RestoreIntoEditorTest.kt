package company.kunj.orangenotes.features.versions

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.editor.EditorViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The open editor shows restored content when it comes back to the foreground, and does not overwrite it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class RestoreIntoEditorTest {
    private fun waitUntil(cond: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!cond()) {
            shadowOf(Looper.getMainLooper()).idle()
            check(System.currentTimeMillis() < end) { "timed out" }
            Thread.sleep(10)
        }
    }

    private fun texts(d: NoteDocument) = d.blocks.map { (it as TextBlock).text }

    @Test fun editorPicksUpRestoredVersion() {
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        NoteVersions.install()
        var clock = 1_800_000_000_000L
        NoteVersions.clock = { clock }
        try {
            val id = runBlocking {
                AppGraph.repo.ensureSeeded()
                val n = AppGraph.repo.createNote()
                AppGraph.repo.saveDocument(n.id, NoteDocument(listOf(TextBlock("t", "Recipe"), TextBlock("a", "old line"))))
                clock += 60_000
                AppGraph.repo.saveDocument(n.id, NoteDocument(listOf(TextBlock("t", "Recipe"), TextBlock("a", "new line"), TextBlock("b", "more"))))
                n.id
            }
            val vm = EditorViewModel(id, false)
            waitUntil { vm.loaded }
            assertEquals(listOf("Recipe", "new line", "more"), texts(vm.editor.document))

            val versionId = runBlocking { AppGraph.db.versions().forNote(id).single().id }
            assertTrue(runBlocking { NoteVersions.restore(versionId) })
            vm.onResume()
            waitUntil { texts(vm.editor.document) == listOf("Recipe", "old line") }
            // Nothing stale gets written back.
            Thread.sleep(600); shadowOf(Looper.getMainLooper()).idle()
            assertEquals(listOf("Recipe", "old line"), texts(runBlocking { AppGraph.repo.getDocument(id) }))
        } finally {
            NoteVersions.clock = { System.currentTimeMillis() }
        }
    }
}
