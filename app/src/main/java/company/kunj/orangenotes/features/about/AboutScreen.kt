package company.kunj.orangenotes.features.about

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Tag
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.R
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.noteslist.ui.BackButton
import company.kunj.orangenotes.features.noteslist.ui.GroupCaption
import company.kunj.orangenotes.features.noteslist.ui.LargeTitleScaffold
import company.kunj.orangenotes.features.noteslist.ui.SearchUiState
import company.kunj.orangenotes.nav.Navigator

/** People, links and project info shown on the About page. Edit here. */
object AboutInfo {
    const val TAGLINE = "Apple Notes, reimagined for Android."
    const val AUTHOR = "Abhiram"
    const val AUTHOR_ALIAS = "Twilighty Abhi"
    const val AUTHOR_ROLE = "Design & development"
    const val AUTHOR_GITHUB = "https://github.com/twilighty-abhi"
    const val AUTHOR_X = "https://x.com/TwilightyAbhi"
    const val STUDIO = "Kunj.company"
    const val STUDIO_LINE = "Simple tools for a simpler life, without breaking the bank."
    const val STUDIO_GITHUB = "https://github.com/Kunj-Company"
    const val STUDIO_SITE = "https://kunj.company"
    val libraries = listOf(
        "Jetpack Compose", "Room", "jsoup", "DataStore", "Navigation", "Glance", "androidx.ink", "Media3", "Biometric",
        "Coil", "Haze", "ML Kit Document Scanner", "ML Kit Text Recognition", "Reorderable", "kotlinx.serialization",
    )
}

/** Release notes, newest first. */
object Changelog {
    data class Release(val version: String, val date: String, val title: String, val items: List<String>)

    val releases = listOf(
        Release(
            "0.3.2", "21 Dec 2026", "Make it yours",
            listOf(
                "Ten colour themes, from Classic yellow to Matcha, Paper and Midnight",
                "Wallpaper theme that follows your Android wallpaper colours",
                "Live theme previews and a smooth fade when you switch",
                "Widgets follow your theme",
            ),
        ),
        Release(
            "0.3.1", "21 Dec 2026", "Back, the iOS way",
            listOf(
                "Going back slides the page off to the right, like iOS, instead of shrinking it into a card",
                "The back swipe follows your finger",
                "No more ghosting under glass buttons during transitions",
            ),
        ),
        Release(
            "0.3.0", "21 Dec 2026", "A memory for everything",
            listOf(
                "Tablet view: sidebar, list and note side by side, with a full-screen editor",
                "Reminders tab with natural-language entry and reminders found in your notes",
                "Version history with a word-level Show Changes view and restore",
                "Timeline of notes, edits, reminders and photos by day",
                "Backlinks with [[Title]], mentions and related notes",
                "Daily Notes, Voice Notes, searchable text in photos and scans, web clipper",
                "Quick Note from the lock screen",
                "Today, Reminders, Pinned Notes and Capture widgets",
                "All of it runs on your phone: nothing is sent to any server or AI",
            ),
        ),
        Release(
            "0.2.0", "20 Dec 2026", "Smoother, safer, more at home",
            listOf(
                "Spring-based screen transitions tuned for 120 Hz displays, with a high frame-rate hint while they run",
                "Back now cascades: the page shrinks into a card and slides away as the one beneath rises out of the dim",
                "Predictive back gesture scrubs the transition under your finger",
                "New opening animation: the app rises out of the splash screen",
                "Export a complete backup (notes, folders, attachments, settings) to one .zip file",
                "Import a backup: add it to your notes or replace everything; locked notes travel encrypted with a backup password",
                "Redesigned Folder, Note and Quick Note widgets with thumbnails, checklists and an orange compose button",
                "Live widget previews in the widget picker",
                "This About page and release notes",
            ),
        ),
        Release(
            "0.1.0", "20 Dec 2026", "First release",
            listOf(
                "Folders, subfolders, Smart Folders, tags and Recently Deleted",
                "List and gallery views, pinned notes, swipe actions, multi-select and full-text search",
                "Rich editor: styles, highlights, lists, checklists, tables, dividers, links, note links, math results, find & replace",
                "Attachments: photos, videos, camera, document scanner, audio recording, files, scan text and drawing",
                "Locked notes with biometrics or a custom password, encrypted on device",
                "Share, Markdown, PDF and print export",
                "Widgets, launcher shortcuts, Quick Settings tile and share target",
            ),
        ),
    )
}

@Composable
fun AboutScreen(nav: Navigator) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val version = remember {
        runCatching {
            val p = context.packageManager.getPackageInfo(context.packageName, 0)
            "${p.versionName} (${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(p)})"
        }.getOrDefault("")
    }
    fun open(url: String) = runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    var expanded by rememberSaveable { mutableStateOf(Changelog.releases.first().version) }

    LargeTitleScaffold(
        title = "About",
        listState = rememberLazyListState(),
        search = remember { SearchUiState() },
        onCompose = {},
        searchContent = { _: PaddingValues -> },
        topLeft = { BackButton(nav.back) },
        showBottomBar = false,
    ) {
        item(key = "hero") {
            Column(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(96.dp)
                Spacer(Modifier.height(14.dp))
                Text("Orange Notes", style = OrangeType.title2, color = c.label)
                if (version.isNotEmpty()) Text("Version $version", style = OrangeType.subheadline, color = c.secondaryLabel)
                Spacer(Modifier.height(8.dp))
                Text(AboutInfo.TAGLINE, style = OrangeType.callout, color = c.secondaryLabel, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 40.dp))
            }
        }
        item(key = "author") {
            GroupCaption("Made by", header = true)
            GroupedCard(Modifier.padding(horizontal = 16.dp)) {
                PersonRow(monogram = "A", name = AboutInfo.AUTHOR, subtitle = "${AboutInfo.AUTHOR_ALIAS} · ${AboutInfo.AUTHOR_ROLE}")
                RowSeparator(68.dp)
                LinkRow(Icons.Rounded.Code, "GitHub", "twilighty-abhi") { open(AboutInfo.AUTHOR_GITHUB) }
                RowSeparator(52.dp)
                LinkRow(Icons.Rounded.Tag, "X (Twitter)", "@TwilightyAbhi") { open(AboutInfo.AUTHOR_X) }
            }
        }
        item(key = "studio") {
            GroupCaption("A Kunj.company app", header = true)
            GroupedCard(Modifier.padding(horizontal = 16.dp)) {
                PersonRow(monogram = "K", name = AboutInfo.STUDIO, subtitle = AboutInfo.STUDIO_LINE)
                RowSeparator(68.dp)
                LinkRow(Icons.Rounded.Code, "GitHub", "Kunj-Company") { open(AboutInfo.STUDIO_GITHUB) }
                RowSeparator(52.dp)
                LinkRow(Icons.Rounded.Language, "Website", "kunj.company") { open(AboutInfo.STUDIO_SITE) }
            }
        }
        item(key = "changelog-header") { GroupCaption("What's New", header = true) }
        Changelog.releases.forEach { r ->
            item(key = "release-${r.version}") {
                ReleaseCard(r, expanded == r.version) { expanded = if (expanded == r.version) "" else r.version }
            }
        }
        item(key = "libs") {
            GroupCaption("Acknowledgements", header = true)
            GroupedCard(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    "Built with " + AboutInfo.libraries.joinToString(", ") + ". Thank you to everyone who makes and maintains them.",
                    style = OrangeType.subheadline, color = c.secondaryLabel, modifier = Modifier.padding(16.dp),
                )
            }
        }
        item(key = "footer") {
            Text(
                "Made with care by ${AboutInfo.AUTHOR} · ${AboutInfo.STUDIO}\n© 2026",
                style = OrangeType.footnote, color = c.tertiaryLabel, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 28.dp, bottom = 12.dp),
            )
        }
    }
}

/** The adaptive launcher icon (background + foreground layers) drawn as an iOS-style rounded square. */
@Composable
fun AppIcon(size: androidx.compose.ui.unit.Dp) {
    // Adaptive layers are 108dp with the visible area in the middle 72dp, so draw them 1.5x and clip.
    val layer = size * 1.5f
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.2237f)), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.requiredSize(layer))
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(layer))
    }
}

@Composable
private fun PersonRow(monogram: String, name: String, subtitle: String) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(c.accent), contentAlignment = Alignment.Center) {
            Text(monogram, style = OrangeType.headline, color = Color.White)
        }
        Column(Modifier.padding(start = 12.dp).weight(1f)) {
            Text(name, style = OrangeType.headline, color = c.label)
            Text(subtitle, style = OrangeType.subheadline, color = c.secondaryLabel)
        }
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 50.dp).padding(start = 16.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = c.accent, modifier = Modifier.size(22.dp))
        Text(title, style = OrangeType.body, color = c.label, modifier = Modifier.padding(start = 14.dp).weight(1f))
        Text(value, style = OrangeType.body, color = c.secondaryLabel, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, tint = c.gray3, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun ReleaseCard(r: Changelog.Release, open: Boolean, onToggle: () -> Unit) {
    val c = OrangeTheme.colors
    val turn by animateFloatAsState(if (open) 0f else -90f, label = "chevron")
    GroupedCard(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Version ${r.version}", style = OrangeType.headline, color = c.label)
                    if (r == Changelog.releases.first()) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "NEW", style = OrangeType.caption.copy(fontWeight = FontWeight.Bold), color = Color.White,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(c.accent).padding(horizontal = 7.dp, vertical = 1.dp),
                        )
                    }
                }
                Text("${r.date} · ${r.title}", style = OrangeType.subheadline, color = c.secondaryLabel)
            }
            Icon(Icons.Rounded.KeyboardArrowDown, if (open) "Collapse" else "Expand", tint = c.gray, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                r.items.forEach { item ->
                    Row {
                        Box(Modifier.padding(top = 8.dp).size(5.dp).clip(CircleShape).background(c.accent))
                        Text(item, style = OrangeType.subheadline, color = c.label, modifier = Modifier.padding(start = 10.dp))
                    }
                }
            }
        }
    }
}
