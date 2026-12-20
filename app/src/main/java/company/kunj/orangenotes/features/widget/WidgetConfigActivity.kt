package company.kunj.orangenotes.features.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.StickyNote2
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.lifecycle.lifecycleScope
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AppSettings
import company.kunj.orangenotes.core.data.FolderNode
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import kotlinx.coroutines.launch

/**
 * "Edit Widget": picks the folder for a Folder widget or the note for a Note widget.
 * Launched by the launcher when the widget is added (Note widget) or reconfigured (both).
 */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val appWidgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Backing out must leave the widget un-added.
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val provider = AppWidgetManager.getInstance(this).getAppWidgetInfo(appWidgetId)?.provider?.className
        val forNote = provider == NoteWidgetReceiver::class.java.name

        fun done(save: suspend () -> Unit) {
            lifecycleScope.launch {
                runCatching { save() }
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
                finish()
            }
        }

        setContent {
            val settings by AppGraph.settings.flow.collectAsState(AppSettings())
            OrangeTheme(settings.themeMode, settings.colorTheme) {
                if (forNote) {
                    val notes by remember { AppGraph.repo.observeNotes(NoteFilter.All) }.collectAsState(emptyList())
                    ConfigScreen("Choose Note", onClose = { finish() }) {
                        NotePickerList(notes) { note ->
                            done {
                                val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(appWidgetId)
                                updateAppWidgetState(this@WidgetConfigActivity, glanceId) { it[WidgetKeys.noteId] = note.id }
                                NoteWidget().update(this@WidgetConfigActivity, glanceId)
                            }
                        }
                    }
                } else {
                    val folders by remember { AppGraph.repo.observeFolderTree() }.collectAsState(emptyList())
                    ConfigScreen("Choose Folder", onClose = { finish() }) {
                        FolderPickerList(folders.filter { !it.isSmart }) { id, name ->
                            done {
                                val glanceId = GlanceAppWidgetManager(this@WidgetConfigActivity).getGlanceIdBy(appWidgetId)
                                updateAppWidgetState(this@WidgetConfigActivity, glanceId) { it[WidgetKeys.folderId] = id; it[WidgetKeys.folderName] = name }
                                FolderWidget().update(this@WidgetConfigActivity, glanceId)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigScreen(title: String, onClose: () -> Unit, content: @Composable (PaddingValues) -> Unit) {
    val c = OrangeTheme.colors
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    Box(Modifier.fillMaxSize().background(c.groupedBackground)) {
        Column(Modifier.fillMaxSize().padding(top = insets.calculateTopPadding())) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                GlassIconButton(Icons.Rounded.Close, "Close", onClose)
            }
            Text(title, style = OrangeType.largeTitle, color = c.label, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            content(PaddingValues(start = 16.dp, end = 16.dp, bottom = insets.calculateBottomPadding() + 24.dp))
        }
    }
}

@Composable
private fun FolderPickerList(folders: List<FolderNode>, onPick: (id: String, name: String) -> Unit) {
    val c = OrangeTheme.colors
    Column(Modifier.padding(horizontal = 16.dp)) {
        GroupedCard {
            LazyColumn {
                item("all") { PickerRow("All Notes", null, 0, locked = false, folder = true) { onPick("", "All Notes") } }
                items(folders.size, key = { folders[it].folder.id }) { i ->
                    val node = folders[i]
                    RowSeparator(52.dp)
                    PickerRow(node.folder.name, node.noteCount.toString(), node.depth, locked = false, folder = true) { onPick(node.folder.id, node.folder.name) }
                }
            }
        }
        Text("The widget shows the most recent notes in the folder you choose.", style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp))
    }
}

@Composable
private fun NotePickerList(notes: List<NoteSummary>, onPick: (NoteSummary) -> Unit) {
    val c = OrangeTheme.colors
    Column(Modifier.padding(horizontal = 16.dp)) {
        if (notes.isEmpty()) {
            Text("No Notes", style = OrangeType.title3, color = c.secondaryLabel, modifier = Modifier.padding(16.dp))
            return@Column
        }
        val now = remember { System.currentTimeMillis() }
        GroupedCard(Modifier.padding(bottom = 24.dp)) {
            LazyColumn {
                items(notes.size, key = { notes[it].id }) { i ->
                    val row = WidgetMapper.row(notes[i], now)
                    if (i > 0) RowSeparator(52.dp)
                    PickerRow(row.title, row.date, 0, locked = row.locked, folder = false) { onPick(notes[i]) }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(title: String, trailing: String?, depth: Int, locked: Boolean, folder: Boolean, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(start = 16.dp + 20.dp * depth.coerceIn(0, 5), end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (folder) Icons.Outlined.Folder else if (locked) Icons.Outlined.Lock else Icons.Outlined.StickyNote2, null, tint = c.accent, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(14.dp))
        Text(title, style = OrangeType.body, color = c.label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (trailing != null) Text(trailing, style = OrangeType.body, color = c.secondaryLabel, modifier = Modifier.padding(start = 8.dp))
    }
}
