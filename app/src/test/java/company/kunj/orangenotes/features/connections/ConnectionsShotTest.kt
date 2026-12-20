package company.kunj.orangenotes.features.connections

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.NOTE_LINK_PREFIX
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.features.editor.EditorScreen
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** A note with backlinks, a mention and related notes, light + dark (PNG in <tmp>/orange-shots/connections-*.png). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ConnectionsShotTest {
    @get:Rule val rule = createComposeRule()
    private val nav = Navigator({}, { _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> })

    private suspend fun note(title: String, vararg body: TextBlock): String {
        val n = AppGraph.repo.createNote()
        AppGraph.repo.saveDocument(n.id, NoteDocument(listOf(TextBlock(text = title, style = ParagraphStyle.TITLE)) + body))
        return n.id
    }

    private fun render(mode: ThemeMode, name: String) {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        val id = runBlocking {
            AppGraph.settings.update { AppSettings() }
            AppGraph.repo.ensureSeeded()
            ConnectionsEngine.debounceMs = 60_000
            NoteConnections.install()
            ConnectionsEngine.awaitLoaded()
            val a = note("Trip to Munnar", TextBlock(text = "Leaving Friday, back Sunday. Tea estate walk and the Top Station trek. #travel"))
            val linkText = "Weekend in Munnar"
            note("Packing list", TextBlock(text = "Rain jacket, camera and charger for the $linkText trip.", spans = listOf(Span(40, 40 + linkText.length, SpanType.LINK, NOTE_LINK_PREFIX + a))))
            note("Budget 2026", TextBlock(text = "Homestay 4200, jeep to Top Station 1800 — see trip to Munnar for dates."))
            note("Vagamon weekend", TextBlock(text = "Pine forest walk, tea estate, a short trek and homestay booking. #travel"))
            note("Trekking gear", TextBlock(text = "Shoes for the trek, tea flask, head torch for Top Station at sunrise."))
            note("Income tax", TextBlock(text = "Form 16 and deductions before July."))
            ConnectionsEngine.flushPending()
            a
        }
        rule.setContent { OrangeTheme(mode) { EditorScreen(id, false, nav) } }
        rule.waitUntil(15_000) { rule.onAllNodesWithText("Related Notes").fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        Thread.sleep(400)
        rule.waitForIdle()
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
        ConnectionsEngine.debounceMs = 600
    }

    @Test fun light() = render(ThemeMode.LIGHT, "connections-light")
    @Test fun dark() = render(ThemeMode.DARK, "connections-dark")
}
