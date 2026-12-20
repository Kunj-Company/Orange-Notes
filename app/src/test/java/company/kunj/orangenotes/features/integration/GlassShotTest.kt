package company.kunj.orangenotes.features.integration

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.ui.GlassCapsule
import company.kunj.orangenotes.core.ui.GlassCapsuleItem
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.GlassMenuDivider
import company.kunj.orangenotes.core.ui.GlassMenuItem
import company.kunj.orangenotes.core.ui.GlassMenuPanel
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.core.ui.scrollEdgeFade
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Renders the glass kit to PNGs in <tmp>/orange-shots for eyeballing (Robolectric shows the no-blur fallback material). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassShotTest {
    @get:Rule val rule = createComposeRule()

    @Composable
    private fun Demo() {
        val c = OrangeTheme.colors
        Box(Modifier.fillMaxSize().background(c.groupedBackground)) {
            Column(Modifier.fillMaxSize().scrollEdgeFade(top = 96.dp, bottom = 96.dp).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.height(64.dp))
                Text("Folders", style = OrangeType.largeTitle, color = c.label)
                GroupedCard {
                    for (i in 0 until 9) {
                        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Folder, null, tint = c.accent)
                            Text("Folder $i", style = OrangeType.body, color = c.label, modifier = Modifier.padding(start = 12.dp).weight(1f))
                            Text("${i * 3}", style = OrangeType.body, color = c.secondaryLabel)
                        }
                        RowSeparator(52.dp)
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.Rounded.ArrowBackIosNew, "Back", {})
                Box(Modifier.weight(1f))
                GlassCapsule { GlassCapsuleItem(Icons.Outlined.IosShare, "Share", {}); GlassCapsuleItem(Icons.Rounded.MoreHoriz, "More", {}) }
                Box(Modifier.width(8.dp))
                GlassIconButton(Icons.Rounded.Check, "Done", {}, filled = true)
            }
            GlassMenuPanel(
                listOf(
                    GlassMenuItem("Pin Note", Icons.Outlined.PushPin), GlassMenuItem("Lock", Icons.Outlined.Lock),
                    GlassMenuItem("Sort By", subtitle = "Date Edited", children = listOf(GlassMenuItem("Title"))),
                    GlassMenuDivider, GlassMenuItem("Delete", Icons.Rounded.Delete, destructive = true),
                ), {}, Modifier.align(Alignment.TopEnd).padding(top = 76.dp, end = 16.dp).width(250.dp),
            )
            Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassSurface(Modifier.weight(1f).height(48.dp), RoundedCornerShape(50)) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Search, null, tint = c.secondaryLabel)
                        Text("Search", style = OrangeType.body, color = c.secondaryLabel, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Box(Modifier.width(12.dp))
                GlassIconButton(Icons.Rounded.Edit, "New note", {}, size = 48.dp)
            }
        }
    }

    private fun shoot(name: String) {
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun light() { rule.setContent { OrangeTheme(ThemeMode.LIGHT) { Demo() } }; rule.waitForIdle(); shoot("glass-light") }
    @Test fun dark() { rule.setContent { OrangeTheme(ThemeMode.DARK) { Demo() } }; rule.waitForIdle(); shoot("glass-dark") }
}
