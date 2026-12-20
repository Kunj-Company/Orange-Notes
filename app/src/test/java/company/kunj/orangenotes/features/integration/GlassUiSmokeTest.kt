package company.kunj.orangenotes.features.integration

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.ui.GlassBackdropHost
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.GlassMenu
import company.kunj.orangenotes.core.ui.GlassMenuDivider
import company.kunj.orangenotes.core.ui.GlassMenuItem
import company.kunj.orangenotes.core.ui.GlassSheet
import company.kunj.orangenotes.core.ui.GlassSheetDetent
import company.kunj.orangenotes.core.ui.LocalGlassBackdrop
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.glassSource
import company.kunj.orangenotes.core.ui.scrollEdgeFade
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.features.security.NotesPasswordSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Composes the glass kit for real (Robolectric) to catch crashes in the Haze wiring, the menu popup and the sheet dialog. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class GlassUiSmokeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun glassBlursARegisteredSourceAndMenuAndSheetWork() {
        var clicks = 0
        var pinned = false
        var menuOpen by mutableStateOf(false)
        var sheetOpen by mutableStateOf(false)
        var showList by mutableStateOf(true)
        var hasSource = false
        compose.setContent {
            OrangeTheme(ThemeMode.DARK) {
                GlassBackdropHost {
                    hasSource = LocalGlassBackdrop.current!!.hasSource
                    Box(Modifier.fillMaxSize()) {
                        if (showList) LazyColumn(Modifier.fillMaxSize().glassSource().scrollEdgeFade(top = 80.dp, bottom = 80.dp)) { items(40) { Text("Row $it") } }
                        Box(Modifier.align(Alignment.TopEnd).padding(16.dp)) {
                            GlassIconButton(Icons.Rounded.MoreHoriz, "More", { clicks++; menuOpen = true })
                            GlassMenu(menuOpen, { menuOpen = false }, listOf(
                                GlassMenuItem("Pin Note", Icons.Rounded.PushPin) { pinned = true },
                                GlassMenuItem("Move", children = listOf(GlassMenuItem("Work"), GlassMenuItem("Personal"))),
                                GlassMenuDivider,
                                GlassMenuItem("Delete", Icons.Rounded.Delete, destructive = true),
                            ))
                        }
                        GlassSheet(sheetOpen, { sheetOpen = false }, detents = listOf(GlassSheetDetent.Medium, GlassSheetDetent.Large)) { Text("Sheet body") }
                    }
                }
            }
        }
        compose.waitForIdle()
        assertTrue("glassSource must register with the root backdrop", hasSource)

        compose.onNodeWithContentDescription("More").assertIsDisplayed().performClick()
        compose.waitForIdle()
        assertEquals(1, clicks)
        compose.onNodeWithText("Delete").assertIsDisplayed()
        // Submenu: rows are replaced by the children, with a back row.
        compose.onNodeWithText("Move").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Personal").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Pin Note").performClick()
        compose.waitForIdle()
        assertTrue(pinned); assertFalse(menuOpen)

        sheetOpen = true
        compose.waitForIdle()
        compose.onNodeWithText("Sheet body").assertIsDisplayed()
        sheetOpen = false
        compose.waitForIdle()

        // Without a source, glass falls back to the plain tint.
        showList = false
        compose.waitForIdle()
        assertFalse(hasSource)
        compose.onNodeWithContentDescription("More").assertIsDisplayed()
    }

    @Test fun passwordSettingsRenderBothStates() {
        AppGraph.init(ApplicationProvider.getApplicationContext(), inMemory = true)
        NoteLock.install()
        NoteLock.password.clear()
        compose.setContent { OrangeTheme { NotesPasswordSettings() } }
        compose.onNodeWithText("Use Device Passcode").assertIsDisplayed()
        compose.onNodeWithText("Use Custom Password").assertIsDisplayed().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Set Notes Password").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()

        NoteLock.password.set("pw", "hint")
        compose.waitForIdle()
        compose.onNodeWithText("Change Password…").assertIsDisplayed()
        compose.onNodeWithText("Reset Password…").assertIsDisplayed()
        NoteLock.password.clear()
    }
}
