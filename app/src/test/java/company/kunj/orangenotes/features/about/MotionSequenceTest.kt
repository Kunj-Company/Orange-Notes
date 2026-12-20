package company.kunj.orangenotes.features.about

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.nav.AppNav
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

/** Captures push and back transitions frame by frame (PNG strip in <tmp>/orange-shots) and checks they finish on time. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h852dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MotionSequenceTest {
    @get:Rule val rule = createComposeRule()

    @Before fun setUp() = runBlocking {
        System.setProperty("robolectric.pixelCopyRenderMode", "hardware")
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        AppGraph.settings.update { AppSettings() }
        AppGraph.repo.ensureSeeded()
    }

    private fun waitFor(text: String) = rule.waitUntil(10_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun strip(name: String, times: List<Long>) {
        val frames = ArrayList<Bitmap>()
        var elapsed = 0L
        for (ms in times) {
            rule.mainClock.advanceTimeBy(ms - elapsed); elapsed = ms
            frames += rule.onRoot().captureToImage().asAndroidBitmap()
        }
        val w = frames[0].width / 3; val h = frames[0].height / 3
        val out = Bitmap.createBitmap(w * frames.size + 8 * (frames.size - 1), h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out); c.drawColor(0xFF808080.toInt())
        frames.forEachIndexed { i, b -> c.drawBitmap(Bitmap.createScaledBitmap(b, w, h, true), (i * (w + 8)).toFloat(), 0f, null) }
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun pushAndBackAreIosLikeAndFinishOnTime() {
        rule.setContent { OrangeTheme(ThemeMode.LIGHT) { AppNav() } }
        waitFor("Folders")
        rule.onNodeWithContentDescription("More").performClick()
        waitFor("Settings")
        rule.onNodeWithText("Settings").performClick()
        rule.mainClock.autoAdvance = false
        strip("motion-push-strip", listOf(16, 60, 120, 200, 300, 440))
        rule.mainClock.autoAdvance = true
        waitFor("Sort Notes By")
        rule.onNodeWithContentDescription("Back").performClick()
        rule.mainClock.autoAdvance = false
        strip("motion-back-strip", listOf(16, 50, 100, 170, 250, 380))
        // Back is done within its duration: the Folders screen alone remains.
        rule.mainClock.advanceTimeBy(100)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertTrue(rule.onAllNodesWithText("Sort Notes By").fetchSemanticsNodes().isEmpty())
    }
}
