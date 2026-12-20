package company.kunj.orangenotes.features.versions

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.features.noteslist.ui.OverlayHost
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class VersionsShotTest {
    @get:Rule val rule = createComposeRule()
    private var backs = 0
    private val nav = Navigator({ backs++ }, { _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> })

    @After fun tearDown() { NoteVersions.clock = { System.currentTimeMillis() } }

    private fun shot(name: String) {
        rule.waitForIdle()
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun t(text: String, style: ParagraphStyle = ParagraphStyle.BODY, list: ListKind = ListKind.NONE, checked: Boolean = false, id: String) =
        TextBlock(id, text, style = style, list = list, checked = checked)

    private fun seed(): String = runBlocking {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.settings.update { AppSettings() }
        AppGraph.repo.ensureSeeded()
        NoteVersions.install()
        val now = System.currentTimeMillis()
        var clock = now - 9 * 86_400_000L
        NoteVersions.clock = { clock }
        val r = AppGraph.repo
        val n = r.createNote()
        val title = t("Weekend in Munnar", ParagraphStyle.TITLE, id = "t")
        val steps = listOf(
            listOf(title, t("Leaving Friday morning.", id = "a")),
            listOf(title, t("Leaving Friday morning by bus.", id = "a"), t("Packing", ParagraphStyle.HEADING, id = "h"), t("Rain jacket", list = ListKind.CHECK, id = "c1")),
            listOf(title, t("Leaving Friday morning by bus.", id = "a"), t("Packing", ParagraphStyle.HEADING, id = "h"), t("Rain jacket", list = ListKind.CHECK, checked = true, id = "c1"), t("Camera and charger", list = ListKind.CHECK, id = "c2")),
            listOf(title, t("Leaving Thursday night by the sleeper bus, back Sunday.", id = "a"), t("Packing", ParagraphStyle.HEADING, id = "h"), t("Rain jacket", list = ListKind.CHECK, checked = true, id = "c1"), t("Camera and charger", list = ListKind.CHECK, id = "c2"), t("Tea estate walk at sunrise", list = ListKind.BULLET, id = "p1")),
            listOf(title, t("Leaving Thursday night by the sleeper bus, back Sunday.", id = "a"), t("Packing", ParagraphStyle.HEADING, id = "h"), t("Rain jacket", list = ListKind.CHECK, checked = true, id = "c1"), t("Camera, charger and spare batteries", list = ListKind.CHECK, id = "c2"), t("Plan", ParagraphStyle.SUBHEADING, id = "s"), t("Tea estate walk at sunrise", list = ListKind.NUMBER, id = "p1"), t("Top Station viewpoint", list = ListKind.NUMBER, id = "p2")),
        )
        val gaps = listOf(0L, 3 * 86_400_000L, 4 * 86_400_000L, 86_400_000L + 3_600_000L, 40 * 60_000L)
        steps.forEachIndexed { i, blocks -> clock += gaps[i]; r.saveDocument(n.id, NoteDocument(blocks)) }
        clock = now - 30 * 60_000L
        NoteVersions.snapshotNow(n.id)
        clock = now
        n.id
    }

    private fun render(mode: ThemeMode, suffix: String) {
        val id = seed()
        rule.setContent { OrangeTheme(mode) { OverlayHost { VersionHistoryScreen(id, nav) } } }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Current Version").fetchSemanticsNodes().isNotEmpty() }
        shot("versions-list$suffix")
        rule.onAllNodesWithText("Weekend in Munnar").fetchSemanticsNodes()
        // Open the oldest version and show the changes against the current note.
        val rows = rule.onAllNodesWithText("Weekend in Munnar")
        rows.fetchSemanticsNodes().size.let { assertTrue(it >= 2) }
        rule.onAllNodesWithText("+", substring = true).onFirst().performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Show Changes").fetchSemanticsNodes().isNotEmpty() }
        shot("versions-preview$suffix")
        rule.onNodeWithText("Show Changes").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Added since").fetchSemanticsNodes().isNotEmpty() }
        shot("versions-diff$suffix")
        rule.onNodeWithText("Restore").performClick()
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Restore This Version?").fetchSemanticsNodes().isNotEmpty() }
        shot("versions-restore-alert$suffix")
    }

    @Test fun light() = render(ThemeMode.LIGHT, "")
    @Test fun dark() = render(ThemeMode.DARK, "-dark")
}
