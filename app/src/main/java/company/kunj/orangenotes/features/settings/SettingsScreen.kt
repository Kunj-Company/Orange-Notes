package company.kunj.orangenotes.features.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.CheckedItemsSort
import company.kunj.orangenotes.core.data.SortDirection
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.noteslist.ui.BackButton
import company.kunj.orangenotes.features.noteslist.ui.Dialogs
import company.kunj.orangenotes.features.noteslist.ui.DialogsHost
import company.kunj.orangenotes.features.noteslist.ui.GroupCaption
import company.kunj.orangenotes.features.noteslist.ui.IosSwitch
import company.kunj.orangenotes.features.noteslist.ui.LargeTitleScaffold
import company.kunj.orangenotes.features.noteslist.ui.MenuAction
import company.kunj.orangenotes.features.noteslist.ui.MenuSpec
import company.kunj.orangenotes.features.noteslist.ui.OverlayHost
import company.kunj.orangenotes.features.noteslist.ui.SearchUiState
import company.kunj.orangenotes.features.noteslist.ui.menuAnchor
import company.kunj.orangenotes.features.noteslist.ui.rememberAnchor
import company.kunj.orangenotes.features.noteslist.ui.rememberDialogs
import company.kunj.orangenotes.features.security.NoteLock
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.launch

/** In-app equivalent of iOS Settings > Apps > Notes, backed by [AppSettings]. */
@Composable
fun SettingsScreen(nav: Navigator) = OverlayHost {
    val c = OrangeTheme.colors
    val scope = rememberCoroutineScope()
    val dialogs = rememberDialogs()
    val s by remember { AppGraph.settings.flow }.collectAsStateWithLifecycle(AppSettings())
    val unlocked by NoteLock.sessionUnlocked.collectAsStateWithLifecycle()
    fun set(change: (AppSettings) -> AppSettings) { scope.launch { AppGraph.settings.update(change) } }
    val L = SettingsLabels

    LargeTitleScaffold(
        title = "Settings",
        listState = rememberLazyListState(),
        search = remember { SearchUiState() },
        onCompose = {},
        searchContent = { _: PaddingValues -> },
        topLeft = { BackButton(nav.back) },
        showBottomBar = false,
    ) {
        item(key = "appearance") {
            Group("Appearance") {
                Row(
                    Modifier.fillMaxWidth().clickable { nav.openThemes() }.heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Themes", style = OrangeType.body, color = c.label, modifier = Modifier.weight(1f))
                    Box(Modifier.size(14.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.accent))
                    Text(
                        company.kunj.orangenotes.core.ui.ColorTheme.of(s.colorTheme).title, style = OrangeType.body, color = c.secondaryLabel,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                    Icon(androidx.compose.material.icons.Icons.Rounded.ChevronRight, null, tint = c.gray3, modifier = Modifier.size(24.dp))
                }
                RowSeparator()
                PickRow("Appearance", L.theme(s.themeMode), dialogs, ThemeMode.entries.map { m -> MenuAction(L.theme(m), checked = s.themeMode == m) { set { it.copy(themeMode = m) } } })
                RowSeparator()
                PickRow(
                    "Note Backgrounds", L.noteBackground(s.lightNoteBackgroundInDark), dialogs,
                    listOf(false, true).map { v -> MenuAction(L.noteBackground(v), checked = s.lightNoteBackgroundInDark == v) { set { it.copy(lightNoteBackgroundInDark = v) } } },
                )
            }
            GroupCaption("Choose Light to keep notes on white paper while the app is in Dark Mode.")
        }
        item(key = "password-method") {
            company.kunj.orangenotes.features.security.NotesPasswordSettings(Modifier.padding(start = 16.dp, end = 16.dp, top = 28.dp))
        }
        item(key = "password") {
            Group(null) {
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = unlocked) { NoteLock.lockNow() }.heightIn(min = 52.dp).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Text("Lock Now", style = OrangeType.body, color = c.accent.copy(alpha = if (unlocked) 1f else 0.4f)) }
            }
            GroupCaption("Locks every unlocked note again right away.")
        }
        item(key = "viewing") {
            Group("Viewing") {
                PickRow("Sort Notes By", L.sortBy(s.sortBy), dialogs, L.sortOptions.map { v -> MenuAction(L.sortBy(v), checked = s.sortBy == v) { set { it.copy(sortBy = v) } } })
                RowSeparator()
                PickRow(
                    "Sort Order", L.direction(s.sortBy, s.sortDirection), dialogs,
                    SortDirection.entries.map { d -> MenuAction(L.direction(s.sortBy, d), checked = s.sortDirection == d) { set { it.copy(sortDirection = d) } } },
                )
                RowSeparator()
                ToggleRow("Group Notes By Date", s.groupByDate) { v -> set { it.copy(groupByDate = v) } }
                RowSeparator()
                PickRow(
                    "New Notes Start With", L.startStyle(s.newNotesStartWith), dialogs,
                    L.startStyles.map { v -> MenuAction(L.startStyle(v), checked = s.newNotesStartWith == v) { set { it.copy(newNotesStartWith = v) } } },
                )
                RowSeparator()
                PickRow(
                    "Sort Checked Items", L.checkedSort(s.checkedItemsSort), dialogs,
                    CheckedItemsSort.entries.map { v -> MenuAction(L.checkedSort(v), checked = s.checkedItemsSort == v) { set { it.copy(checkedItemsSort = v) } } },
                )
                RowSeparator()
                PickRow(
                    "Lines & Grids", L.paper(s.defaultPaperStyle), dialogs,
                    L.paperStyles.map { v -> MenuAction(L.paper(v), checked = s.defaultPaperStyle == v) { set { it.copy(defaultPaperStyle = v) } } },
                )
            }
            GroupCaption("Lines & Grids sets the paper style for new notes. Sort Checked Items moves completed checklist items to the bottom automatically.")
        }
        item(key = "tags") {
            Group(null) { ToggleRow("Auto Convert to Tag", s.autoConvertTags) { v -> set { it.copy(autoConvertTags = v) } } }
            GroupCaption("Automatically convert text to a tag when you type # followed by a word and a space.")
        }
        item(key = "math") {
            Group(null) {
                PickRow(
                    "Math Results", L.mathResults(s.mathResults), dialogs,
                    listOf(true, false).map { v -> MenuAction(L.mathResults(v), checked = s.mathResults == v) { set { it.copy(mathResults = v) } } },
                )
            }
            GroupCaption("Solve expressions when you type an equals sign in a note.")
        }
        item(key = "media") {
            Group("Media") { ToggleRow("Save to Photos", s.savePhotosToGallery) { v -> set { it.copy(savePhotosToGallery = v) } } }
            GroupCaption("Save photos and videos taken in Orange Notes to your photo gallery.")
        }
        item(key = "quick") {
            Group("Quick Notes") { ToggleRow("Resume Last Quick Note", s.resumeLastQuickNote) { v -> set { it.copy(resumeLastQuickNote = v) } } }
            GroupCaption("Starting a Quick Note reopens your most recent one instead of creating a new note.")
        }
        item(key = "reminders") {
            Group("Reminders") { ToggleRow("Find Reminders in Notes", s.detectRemindersInNotes) { v -> set { it.copy(detectRemindersInNotes = v) } } }
            GroupCaption("Suggest reminders for dates and tasks you write in notes. Notes are read on this phone only — nothing is sent anywhere.")
        }
        item(key = "lockscreen") { company.kunj.orangenotes.features.capture.LockScreenSettingsGroup() }
        item(key = "backup") { company.kunj.orangenotes.features.backup.BackupGroup(dialogs) }
        item(key = "about-link") {
            Group(null) {
                Row(
                    Modifier.fillMaxWidth().clickable { nav.openAbout() }.heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("About Orange Notes", style = OrangeType.body, color = c.label, modifier = Modifier.weight(1f))
                    Icon(androidx.compose.material.icons.Icons.Rounded.ChevronRight, null, tint = c.gray3, modifier = Modifier.size(24.dp))
                }
            }
            GroupCaption("Who made this, links, and what's new in each version.")
        }
        item(key = "about") { AboutFooter() }
    }
    DialogsHost(dialogs)
}

@Composable
private fun Group(header: String?, content: @Composable ColumnScope.() -> Unit) {
    if (header != null) GroupCaption(header, header = true) else Spacer(Modifier.height(26.dp))
    GroupedCard(Modifier.padding(horizontal = 16.dp), content = content)
}

@Composable
private fun ToggleRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = OrangeTheme.colors
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.heightIn(min = 52.dp).padding(start = 16.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = OrangeType.body, color = c.label, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        IosSwitch(checked, onChange)
    }
}

/** Row with a current value that opens a pick-one pull-down menu anchored to the value. */
@Composable
private fun PickRow(title: String, value: String, dialogs: Dialogs, options: List<MenuAction>) {
    val c = OrangeTheme.colors
    val anchor = rememberAnchor()
    Row(
        Modifier.fillMaxWidth().clickable { dialogs.menu = MenuSpec(options, anchor.value) }.heightIn(min = 52.dp).padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = OrangeType.body, color = c.label, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
        Row(Modifier.menuAnchor(anchor).padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(value, style = OrangeType.body, color = c.secondaryLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.width(2.dp))
            Icon(Icons.Rounded.UnfoldMore, null, tint = c.secondaryLabel, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun AboutFooter() {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty() }
    Column(Modifier.fillMaxWidth().padding(top = 36.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        company.kunj.orangenotes.features.about.AppIcon(60.dp)
        Spacer(Modifier.height(12.dp))
        Text("Orange Notes", style = OrangeType.headline, color = c.label)
        if (version.isNotEmpty()) Text("Version $version", style = OrangeType.footnote, color = c.secondaryLabel)
        Spacer(Modifier.height(4.dp))
        Text("Kunj.company", style = OrangeType.footnote, color = c.secondaryLabel, textAlign = TextAlign.Center)
    }
}
