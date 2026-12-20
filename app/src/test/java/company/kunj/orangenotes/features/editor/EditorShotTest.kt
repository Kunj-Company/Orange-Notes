package company.kunj.orangenotes.features.editor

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
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TableCell
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders a rich sample note in light and dark for eyeballing (PNG in <tmp>/orange-shots). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorShotTest {
    @get:Rule val rule = createComposeRule()
    private val nav = Navigator({}, { _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> })

    private fun render(mode: ThemeMode, name: String) {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        val id = runBlocking {
            AppGraph.settings.update { AppSettings() }
            AppGraph.repo.ensureSeeded()
            val n = AppGraph.repo.createNote()
            AppGraph.repo.saveDocument(n.id, NoteDocument(listOf(
                TextBlock(text = "Trip to Munnar", style = ParagraphStyle.TITLE),
                TextBlock(text = "Leaving Friday, back Sunday #travel", spans = listOf(Span(8, 14, SpanType.BOLD), Span(21, 27, SpanType.HIGHLIGHT, "orange"))),
                TextBlock(text = "Packing", style = ParagraphStyle.HEADING),
                TextBlock(text = "Rain jacket", list = ListKind.CHECK, checked = true),
                TextBlock(text = "Camera and charger", list = ListKind.CHECK),
                TextBlock(text = "Cycling shoes", list = ListKind.CHECK),
                TextBlock(text = "Plan", style = ParagraphStyle.SUBHEADING),
                TextBlock(text = "Tea estate walk", list = ListKind.NUMBER),
                TextBlock(text = "Top Station viewpoint", list = ListKind.NUMBER),
                TextBlock(text = "start before sunrise", list = ListKind.BULLET, indent = 1),
                TextBlock(text = "Slow down and look around.", quote = true),
                DividerBlock(),
                TableBlock(rows = listOf(listOf(TableCell("Item"), TableCell("Cost")), listOf(TableCell("Stay"), TableCell("4200")))),
                TextBlock(text = "4200 + 1800 =", style = ParagraphStyle.MONOSPACED),
            )))
            n.id
        }
        rule.setContent { OrangeTheme(mode) { EditorScreen(id, false, nav) } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Packing").fetchSemanticsNodes().isNotEmpty() }
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun light() = render(ThemeMode.LIGHT, "editor")
    @Test fun dark() = render(ThemeMode.DARK, "editor-dark")
}
