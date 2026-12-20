package company.kunj.orangenotes.features.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import company.kunj.orangenotes.R
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.features.integration.LaunchAction
import company.kunj.orangenotes.features.integration.NoteLauncher
import kotlinx.coroutines.flow.map

/** Note-paper palette for widgets: white / near-black paper, orange header text. */
internal object WidgetColors {
    val paper = ColorProvider(day = Color.White, night = Color(0xFF1C1C1E))
    val accent = ColorProvider(day = Color(0xFFFF8D28), night = Color(0xFFFF9230))
    val label = ColorProvider(day = Color.Black, night = Color.White)
    val secondary = ColorProvider(day = Color(0x993C3C43), night = Color(0x99EBEBF5))
    val separator = ColorProvider(day = Color(0x1F3C3C43), night = Color(0x33FFFFFF))
    val tile = ColorProvider(day = Color(0xFFF2F2F7), night = Color(0xFF2C2C2E))
    val onAccent = ColorProvider(day = Color.White, night = Color.White)
}

internal object WidgetKeys {
    /** Folder widget: chosen folder id; "" / absent = All Notes. */
    val folderId = stringPreferencesKey("folder_id")
    val folderName = stringPreferencesKey("folder_name")
    /** Note widget: chosen note id. */
    val noteId = stringPreferencesKey("note_id")
}

private val SMALL = DpSize(110.dp, 110.dp)
private val MEDIUM = DpSize(250.dp, 110.dp)
private val LARGE = DpSize(250.dp, 250.dp)
private val XLARGE = DpSize(300.dp, 380.dp)

@Composable
private fun WidgetCard(padding: Dp = 14.dp, onClick: Action? = null, content: @Composable () -> Unit) {
    Box(
        GlanceModifier.fillMaxSize().background(WidgetColors.paper).cornerRadius(24.dp).padding(padding)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier),
    ) { content() }
}

@Composable
private fun WidgetHeader(title: String, action: Action?, actionDescription: String) {
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = TextStyle(color = WidgetColors.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        if (action != null) Image(
            ImageProvider(R.drawable.ic_action_compose), actionDescription, colorFilter = ColorFilter.tint(WidgetColors.accent),
            modifier = GlanceModifier.size(28.dp).padding(3.dp).clickable(action),
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Folder widget: folder name + its most recent notes.
// ---------------------------------------------------------------------------------------------------------------------

class FolderWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE, XLARGE))
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val folderId = prefs[WidgetKeys.folderId].orEmpty()
            val savedName = prefs[WidgetKeys.folderName].orEmpty()
            // Collected inside the composition so a live widget session follows the database by itself.
            val notes by remember(folderId) {
                AppGraph.repo.observeNotes(if (folderId.isEmpty()) NoteFilter.All else NoteFilter.Folder(folderId))
            }.collectAsState(initial = null)
            val name by remember(folderId, savedName) {
                AppGraph.repo.observeFolders().map { fs -> if (folderId.isEmpty()) "All Notes" else fs.firstOrNull { it.id == folderId }?.name ?: savedName.ifEmpty { "Notes" } }
            }.collectAsState(initial = if (folderId.isEmpty()) "All Notes" else savedName.ifEmpty { "Notes" })
            val size = LocalSize.current
            val rows = notes?.let { WidgetMapper.rows(it, 24, System.currentTimeMillis()) }
            FolderWidgetContent(name, folderId, rows, size)
        }
    }
}

@Composable
private fun FolderWidgetContent(folderName: String, folderId: String, rows: List<WidgetNoteRow>?, size: DpSize) {
    val context = LocalContext.current
    val narrow = size.width < 200.dp
    WidgetCard {
        Column(GlanceModifier.fillMaxSize()) {
            WidgetHeader(folderName, actionStartActivity(NoteLauncher.actionIntent(context, LaunchAction.NEW_NOTE, folderId)), "New note")
            when {
                rows == null -> {}
                rows.isEmpty() -> Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No Notes", style = TextStyle(color = WidgetColors.secondary, fontSize = 14.sp))
                }
                else -> LazyColumn(GlanceModifier.fillMaxSize()) {
                    items(rows, itemId = { it.id.hashCode().toLong() }) { row -> FolderWidgetRow(row, narrow, context) }
                }
            }
        }
    }
}

@Composable
private fun FolderWidgetRow(row: WidgetNoteRow, narrow: Boolean, context: Context) {
    Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(NoteLauncher.openNoteIntent(context, row.id)))) {
        Box(GlanceModifier.fillMaxWidth().height(1.dp).background(WidgetColors.separator)) {}
        Row(GlanceModifier.fillMaxWidth().padding(top = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            if (row.locked) {
                Image(ImageProvider(R.drawable.ic_widget_lock), "Locked", colorFilter = ColorFilter.tint(WidgetColors.secondary), modifier = GlanceModifier.size(14.dp))
                Spacer(GlanceModifier.width(4.dp))
            }
            Text(row.title, style = TextStyle(color = WidgetColors.label, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        }
        Text(
            if (narrow) row.date else row.date + "  " + row.snippet,
            style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp), maxLines = 1, modifier = GlanceModifier.padding(bottom = 5.dp),
        )
    }
}

class FolderWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FolderWidget()
}

// ---------------------------------------------------------------------------------------------------------------------
// Note widget: one chosen note (title + beginning of the body).
// ---------------------------------------------------------------------------------------------------------------------

class NoteWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val noteId = currentState<Preferences>()[WidgetKeys.noteId].orEmpty()
            val loaded by remember(noteId) {
                AppGraph.repo.observeNote(noteId).map { Loaded(WidgetMapper.noteContent(it, System.currentTimeMillis())) }
            }.collectAsState(initial = null)
            NoteWidgetContent(noteId, loaded, LocalSize.current)
        }
    }
}

private class Loaded(val content: WidgetNoteContent?)

@Composable
private fun NoteWidgetContent(noteId: String, loaded: Loaded?, size: DpSize) {
    val context = LocalContext.current
    val note = loaded?.content
    val open: Action = if (note != null) actionStartActivity(NoteLauncher.openNoteIntent(context, note.id))
    else actionStartActivity(NoteLauncher.openAppIntent(context))
    WidgetCard(onClick = open) {
        when {
            loaded == null -> {}
            note == null -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (noteId.isEmpty()) "Choose a Note" else "Note Not Found", style = TextStyle(color = WidgetColors.label, fontSize = 14.sp, fontWeight = FontWeight.Bold))
                Text("Touch and hold to edit the widget", style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp))
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (note.locked) {
                        Image(ImageProvider(R.drawable.ic_widget_lock), "Locked", colorFilter = ColorFilter.tint(WidgetColors.accent), modifier = GlanceModifier.size(15.dp))
                        Spacer(GlanceModifier.width(4.dp))
                    }
                    Text(note.title, style = TextStyle(color = WidgetColors.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = if (size.height > 200.dp) 2 else 1)
                }
                Text(note.date, style = TextStyle(color = WidgetColors.secondary, fontSize = 11.sp), maxLines = 1, modifier = GlanceModifier.padding(top = 1.dp, bottom = 4.dp))
                Text(note.body, style = TextStyle(color = if (note.locked) WidgetColors.secondary else WidgetColors.label, fontSize = 13.sp), maxLines = ((size.height.value - 70f) / 17f).toInt().coerceIn(2, 20))
            }
        }
    }
}

class NoteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NoteWidget()
}

// ---------------------------------------------------------------------------------------------------------------------
// Quick Note / quick actions widget: compose shortcuts (and the latest Quick Notes when there is room).
// ---------------------------------------------------------------------------------------------------------------------

class QuickActionsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val size = LocalSize.current
            val quick by remember {
                AppGraph.repo.observeNotes(NoteFilter.Folder(company.kunj.orangenotes.core.data.SystemFolders.QUICK_NOTES))
            }.collectAsState(initial = emptyList())
            QuickActionsContent(size, WidgetMapper.rows(quick, 12, System.currentTimeMillis()))
        }
    }
}

private class QuickAction(val action: LaunchAction, val icon: Int, val label: String)

private val quickActions = listOf(
    QuickAction(LaunchAction.QUICK_NOTE, R.drawable.ic_action_compose, "Quick Note"),
    QuickAction(LaunchAction.NEW_CHECKLIST, R.drawable.ic_action_checklist, "Checklist"),
    QuickAction(LaunchAction.NEW_PHOTO, R.drawable.ic_action_camera, "Photo"),
    QuickAction(LaunchAction.SCAN_DOCUMENT, R.drawable.ic_action_scan, "Scan"),
)

@Composable
private fun QuickActionsContent(size: DpSize, quickNotes: List<WidgetNoteRow>) {
    val context = LocalContext.current
    val wide = size.width >= 200.dp
    val tall = size.height >= 200.dp
    WidgetCard(padding = 12.dp) {
        Column(GlanceModifier.fillMaxSize()) {
            if (wide) {
                Row(GlanceModifier.fillMaxWidth().then(if (tall) GlanceModifier.height(64.dp) else GlanceModifier.fillMaxHeight())) {
                    quickActions.forEachIndexed { i, a ->
                        if (i > 0) Spacer(GlanceModifier.width(8.dp))
                        QuickTile(a, context, primary = i == 0, modifier = GlanceModifier.defaultWeight().fillMaxHeight(), showLabel = size.height >= 100.dp)
                    }
                }
            } else {
                // 2 x 2 grid on small widgets.
                for (r in 0..1) {
                    if (r > 0) Spacer(GlanceModifier.height(8.dp))
                    Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                        for (col in 0..1) {
                            if (col > 0) Spacer(GlanceModifier.width(8.dp))
                            QuickTile(quickActions[r * 2 + col], context, primary = r == 0 && col == 0, modifier = GlanceModifier.defaultWeight().fillMaxHeight(), showLabel = false)
                        }
                    }
                }
            }
            if (wide && tall) {
                Text("Quick Notes", style = TextStyle(color = WidgetColors.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.padding(top = 10.dp, bottom = 4.dp, start = 2.dp))
                if (quickNotes.isEmpty()) Text("No Quick Notes", style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp), modifier = GlanceModifier.padding(start = 2.dp))
                else LazyColumn(GlanceModifier.fillMaxSize()) {
                    items(quickNotes, itemId = { it.id.hashCode().toLong() }) { row -> FolderWidgetRow(row, narrow = false, context = context) }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(a: QuickAction, context: Context, primary: Boolean, modifier: GlanceModifier, showLabel: Boolean) {
    Column(
        modifier.background(if (primary) WidgetColors.accent else WidgetColors.tile).cornerRadius(16.dp)
            .clickable(actionStartActivity(NoteLauncher.actionIntent(context, a.action))),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(ImageProvider(a.icon), a.label, colorFilter = ColorFilter.tint(if (primary) WidgetColors.onAccent else WidgetColors.accent), modifier = GlanceModifier.size(24.dp))
        if (showLabel) Text(a.label, style = TextStyle(color = if (primary) WidgetColors.onAccent else WidgetColors.label, fontSize = 11.sp), maxLines = 1, modifier = GlanceModifier.padding(top = 3.dp))
    }
}

class QuickActionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickActionsWidget()
}
