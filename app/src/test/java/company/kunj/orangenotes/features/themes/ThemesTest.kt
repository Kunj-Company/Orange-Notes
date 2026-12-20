package company.kunj.orangenotes.features.themes

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.ui.ColorTheme
import company.kunj.orangenotes.core.ui.ColorThemes
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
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
class ThemesTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = runBlocking {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.settings.update { AppSettings() }
    }

    private fun shot(name: String) = runCatching {
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun everyThemeHasDistinctReadableAccents() {
        val accents = ColorTheme.entries.filter { it != ColorTheme.WALLPAPER }.map { ColorThemes.palette(it, false).accent }
        assertEquals(accents.size, accents.toSet().size)
        assertEquals(ColorTheme.ORANGE, ColorTheme.of("NOPE"))
        // Highlights keep their own colours whatever the accent.
        assertEquals(ColorThemes.palette(ColorTheme.ORANGE, false).highlight("orange"), ColorThemes.palette(ColorTheme.OCEAN, false).highlight("orange"))
        assertNotEquals(ColorThemes.palette(ColorTheme.PAPER, true).paper, ColorThemes.palette(ColorTheme.ORANGE, true).paper)
    }

    @Test fun pickingAThemeSavesItAndRecolours() {
        val nav = Navigator({}, { _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> })
        rule.setContent {
            val s by AppGraph.settings.flow.collectAsState(AppSettings())
            OrangeTheme(ThemeMode.LIGHT, s.colorTheme) { ThemesScreen(nav) }
        }
        rule.waitUntil(10_000) { rule.onAllNodesWithText("Matcha").fetchSemanticsNodes().isNotEmpty() }
        shot("themes-light")
        rule.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Matcha theme"))
        rule.onNodeWithContentDescription("Matcha theme").performClick()
        rule.waitUntil(5_000) { runBlocking { AppGraph.settings.flow.first().colorTheme } == "MATCHA" }
        rule.mainClock.advanceTimeBy(600)
        rule.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Orange theme"))
        shot("themes-matcha")
    }
}
