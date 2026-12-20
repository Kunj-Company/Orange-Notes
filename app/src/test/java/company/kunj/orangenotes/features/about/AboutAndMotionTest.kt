package company.kunj.orangenotes.features.about

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.nav.AppNav
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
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
class AboutAndMotionTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = runBlocking {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.settings.update { AppSettings() }
        AppGraph.repo.ensureSeeded()
    }

    private fun shot(name: String) = runCatching {
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitFor(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test fun aboutPageShowsPeopleLinksAndChangelog() {
        var backs = 0
        val nav = Navigator({ backs++ }, { _, _ -> }, { _, _ -> }, {}, {}, { _, _ -> })
        rule.setContent { OrangeTheme(ThemeMode.LIGHT) { AboutScreen(nav) } }
        waitFor("Orange Notes")
        shot("about")
        listOf("Abhiram", "twilighty-abhi", "@TwilightyAbhi", "Kunj-Company", "kunj.company", "WHAT'S NEW").forEach {
            rule.onNode(hasScrollAction()).performScrollToNode(hasText(it, substring = true))
        }
        shot("about-changelog")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Version 0.1.0"))
        rule.onNodeWithText("Version 0.1.0").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("First release", substring = true))
        rule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backs == 1)
    }

    @Test fun pushAndCascadeBackThroughSettingsToAbout() {
        rule.setContent { OrangeTheme(ThemeMode.LIGHT) { AppNav() } }
        waitFor("Folders")
        rule.onNodeWithContentDescription("More").performClick()
        waitFor("Settings")
        rule.onNodeWithText("Settings").performClick()
        // Freeze the clock mid-push to look at the frame.
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(140)
        shot("motion-push-mid")
        rule.mainClock.autoAdvance = true
        waitFor("Sort Notes By")
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("About Orange Notes"))
        rule.onNodeWithText("About Orange Notes").performClick()
        waitFor("WHAT'S NEW")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(120)
        shot("motion-back-mid")
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("About Orange Notes").fetchSemanticsNodes().isNotEmpty())
        assertTrue(rule.onAllNodesWithText("WHAT'S NEW").fetchSemanticsNodes().isEmpty())
    }
}
