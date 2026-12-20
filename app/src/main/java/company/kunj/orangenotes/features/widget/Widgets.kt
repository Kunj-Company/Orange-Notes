package company.kunj.orangenotes.features.widget

import android.content.Context
import android.graphics.Bitmap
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
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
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
import androidx.glance.text.FontStyle
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import company.kunj.orangenotes.R
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.SystemFolders
import company.kunj.orangenotes.features.integration.LaunchAction
import company.kunj.orangenotes.features.integration.NoteLauncher
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

/** Note-paper palette for widgets: white / near-black paper, orange accents. */
internal object WidgetColors {
    val paper = ColorProvider(day = Color.White, night = Color(0xFF1C1C1E))
    val accent get() = ColorProvider(day = WidgetTheme.accentDay, night = WidgetTheme.accentNight)
    val label = ColorProvider(day = Color.Black, night = Color.White)
    val secondary = ColorProvider(day = Color(0x993C3C43), night = Color(0x99EBEBF5))
    val separator = ColorProvider(day = Color(0x1F3C3C43), night = Color(0x33FFFFFF))
    val faint = ColorProvider(day = Color(0x4D3C3C43), night = Color(0x4DEBEBF5))
    val quoteBar = ColorProvider(day = Color(0x553C3C43), night = Color(0x55EBEBF5))
    val tile = ColorProvider(day = Color(0xFFF2F2F7), night = Color(0xFF2C2C2E))
    val onAccent get() = ColorProvider(day = WidgetTheme.onAccentDay, night = WidgetTheme.onAccentNight)
}

internal object WidgetKeys {
    /** Folder widget: chosen folder id; "" / absent = All Notes. */
    val folderId = stringPreferencesKey("folder_id")
    val folderName = stringPreferencesKey("folder_name")
    /** Note widget: chosen note id. */
    val noteId = stringPreferencesKey("note_id")
}

internal val SMALL = DpSize(110.dp, 110.dp)
internal val MEDIUM = DpSize(250.dp, 110.dp)
internal val LARGE = DpSize(250.dp, 250.dp)
internal val XLARGE = DpSize(300.dp, 380.dp)
private const val MAX_THUMBS = 6

/** What the Folder widget shows. */
internal class FolderState(val name: String, val count: Int, val rows: List<WidgetNoteRow>, val thumbs: Map<String, Bitmap>)

/** What the Note widget shows; content == null means "choose a note" / "not found". */
internal class NoteState(val content: WidgetNoteContent?, val banner: Bitmap?)

internal suspend fun loadThumbs(rows: List<WidgetNoteRow>): Map<String, Bitmap> {
    val out = LinkedHashMap<String, Bitmap>()
    for (r in rows) {
        if (out.size >= MAX_THUMBS) break
        val id = r.thumbnailAttachmentId ?: continue
        WidgetImages.square(id)?.let { out[r.id] = it }
    }
    return out
}

// ---------------------------------------------------------------------------------------------------------------------
// Shared pieces
// ---------------------------------------------------------------------------------------------------------------------

@Composable
internal fun WidgetCard(padding: Dp = 14.dp, onClick: Action? = null, content: @Composable () -> Unit) {
    Box(
        GlanceModifier.fillMaxSize().appWidgetBackground()
            .background(ImageProvider(R.drawable.widget_bg)).cornerRadius(24.dp).padding(padding)
            .then(if (onClick != null) GlanceModifier.clickable(onClick) else GlanceModifier),
    ) { content() }
}

/** The orange round compose button (top-right of the Folder widget). */
@Composable
internal fun ComposeButton(action: Action, size: Dp = 30.dp) {
    Box(
        GlanceModifier.size(size).background(ImageProvider(R.drawable.widget_accent_circle), colorFilter = ColorFilter.tint(WidgetColors.accent)).cornerRadius(size / 2).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(R.drawable.ic_widget_compose_white), "New note", modifier = GlanceModifier.size(size * 0.5f))
    }
}

@Composable
internal fun Separator() = Box(GlanceModifier.fillMaxWidth().height(1.dp).background(WidgetColors.separator)) {}

/** Round checklist mark: an accent disc with a tick when done, a grey ring when not. */
@Composable
internal fun CheckCircle(checked: Boolean, size: Dp) {
    if (!checked) {
        Image(ImageProvider(R.drawable.ic_widget_check_off), "To do", modifier = GlanceModifier.size(size))
        return
    }
    Box(GlanceModifier.size(size), contentAlignment = Alignment.Center) {
        Image(ImageProvider(R.drawable.ic_widget_check_disc), "Done", colorFilter = ColorFilter.tint(WidgetColors.accent), modifier = GlanceModifier.size(size))
        Image(ImageProvider(R.drawable.ic_widget_check_tick), null, colorFilter = ColorFilter.tint(WidgetColors.onAccent), modifier = GlanceModifier.size(size))
    }
}

@Composable
internal fun EmptyState(title: String, subtitle: String) {
    Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(ImageProvider(R.drawable.ic_action_compose), null, colorFilter = ColorFilter.tint(WidgetColors.faint), modifier = GlanceModifier.size(24.dp))
        Spacer(GlanceModifier.height(6.dp))
        Text(title, style = TextStyle(color = WidgetColors.label, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), maxLines = 1)
        Text(subtitle, style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp, textAlign = TextAlign.Center), maxLines = 2)
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Folder widget: folder name + its most recent notes.
// ---------------------------------------------------------------------------------------------------------------------

class FolderWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE, XLARGE))
    override val previewSizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val prefs = currentState<Preferences>()
            val folderId = prefs[WidgetKeys.folderId].orEmpty()
            val savedName = prefs[WidgetKeys.folderName].orEmpty()
            // Collected inside the composition so a live widget session follows the database by itself.
            val state by remember(folderId, savedName) {
                combine(
                    AppGraph.repo.observeNotes(if (folderId.isEmpty()) NoteFilter.All else NoteFilter.Folder(folderId)),
                    AppGraph.repo.observeFolders(),
                ) { notes, folders ->
                    val name = if (folderId.isEmpty()) "All Notes" else folders.firstOrNull { it.id == folderId }?.name ?: savedName.ifEmpty { "Notes" }
                    notes to name
                }.map { (notes, name) ->
                    val rows = WidgetMapper.rows(notes, 24, System.currentTimeMillis())
                    FolderState(name, notes.size, rows, loadThumbs(rows))
                }
            }.collectAsState(initial = null)
            FolderWidgetContent(state, folderId, LocalSize.current)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val state = WidgetPreviews.folderState()
        provideContent { FolderWidgetContent(state, "", LocalSize.current) }
    }
}

@Composable
internal fun FolderWidgetContent(state: FolderState?, folderId: String, size: DpSize) {
    val context = LocalContext.current
    val small = size.width < 200.dp
    val compose = actionStartActivity(NoteLauncher.actionIntent(context, LaunchAction.NEW_NOTE, folderId))
    WidgetCard(padding = if (small) 12.dp else 14.dp) {
        Column(GlanceModifier.fillMaxSize()) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Image(ImageProvider(R.drawable.ic_widget_folder), null, colorFilter = ColorFilter.tint(WidgetColors.accent), modifier = GlanceModifier.size(18.dp))
                Spacer(GlanceModifier.width(6.dp))
                Text(
                    state?.name ?: "Notes", style = TextStyle(color = WidgetColors.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                )
                if (!small && state != null) {
                    Text("${state.count}", style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp), maxLines = 1)
                    Spacer(GlanceModifier.width(8.dp))
                }
                ComposeButton(compose, if (small) 28.dp else 30.dp)
            }
            Spacer(GlanceModifier.height(6.dp))
            when {
                state == null -> {}
                state.rows.isEmpty() -> EmptyState("No Notes", "Tap the pencil to start one.")
                small -> {
                    val fit = ((size.height.value - 52f) / 40f).toInt().coerceIn(1, 6)
                    state.rows.take(fit).forEachIndexed { i, r -> CompactRow(r, separator = i > 0, context) }
                }
                // Fixed rows sized to the widget, as on iOS (widgets don't scroll); also renders in picker previews.
                else -> {
                    val fit = ((size.height.value - 52f) / 54f).toInt().coerceIn(1, 8)
                    state.rows.take(fit).forEach { r -> FullRow(r, state.thumbs[r.id], context) }
                }
            }
        }
    }
}

@Composable
private fun CompactRow(row: WidgetNoteRow, separator: Boolean, context: Context) {
    Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(NoteLauncher.openNoteIntent(context, row.id)))) {
        if (separator) Separator()
        Text(
            row.title, style = TextStyle(color = WidgetColors.label, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1,
            modifier = GlanceModifier.padding(top = if (separator) 5.dp else 0.dp),
        )
        Text(row.date, style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp), maxLines = 1, modifier = GlanceModifier.padding(bottom = 4.dp))
    }
}

@Composable
private fun FullRow(row: WidgetNoteRow, thumb: Bitmap?, context: Context) {
    Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(NoteLauncher.openNoteIntent(context, row.id)))) {
        Separator()
        Row(GlanceModifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(GlanceModifier.defaultWeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (row.locked) {
                        Image(ImageProvider(R.drawable.ic_widget_lock), "Locked", colorFilter = ColorFilter.tint(WidgetColors.secondary), modifier = GlanceModifier.size(13.dp))
                        Spacer(GlanceModifier.width(4.dp))
                    }
                    Text(row.title, style = TextStyle(color = WidgetColors.label, fontSize = 15.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                }
                Row(GlanceModifier.padding(top = 1.dp)) {
                    Text(row.date, style = TextStyle(color = WidgetColors.label, fontSize = 13.sp), maxLines = 1)
                    Spacer(GlanceModifier.width(6.dp))
                    Text(row.snippet, style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp), maxLines = 1)
                }
            }
            if (thumb != null) {
                Spacer(GlanceModifier.width(8.dp))
                Image(ImageProvider(thumb), null, contentScale = ContentScale.Crop, modifier = GlanceModifier.size(40.dp).cornerRadius(8.dp))
            }
        }
    }
}

class FolderWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FolderWidget()
}

// ---------------------------------------------------------------------------------------------------------------------
// Note widget: one chosen note — title, date, optional picture banner, then its lines (checklists drawn as circles).
// ---------------------------------------------------------------------------------------------------------------------

class NoteWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))
    override val previewSizeMode = SizeMode.Responsive(setOf(SMALL, LARGE))
    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val noteId = currentState<Preferences>()[WidgetKeys.noteId].orEmpty()
            val state by remember(noteId) {
                AppGraph.repo.observeNote(noteId).map { n ->
                    val content = WidgetMapper.noteContent(n, System.currentTimeMillis())
                    NoteState(content, if (content != null && !content.locked) WidgetImages.banner(content.thumbnailAttachmentId) else null)
                }
            }.collectAsState(initial = null)
            NoteWidgetContent(noteId, state, LocalSize.current)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val state = WidgetPreviews.noteState()
        provideContent { NoteWidgetContent(state.content?.id ?: "preview", state, LocalSize.current) }
    }
}

@Composable
internal fun NoteWidgetContent(noteId: String, state: NoteState?, size: DpSize) {
    val context = LocalContext.current
    val note = state?.content
    val open: Action = if (note != null) actionStartActivity(NoteLauncher.openNoteIntent(context, note.id))
    else actionStartActivity(NoteLauncher.openAppIntent(context))
    val tall = size.height >= 200.dp
    WidgetCard(onClick = open) {
        when {
            state == null -> {}
            note == null -> EmptyState(if (noteId.isEmpty()) "Choose a Note" else "Note Not Found", "Touch and hold to edit the widget.")
            else -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (note.locked) {
                        Image(ImageProvider(R.drawable.ic_widget_lock), "Locked", colorFilter = ColorFilter.tint(WidgetColors.accent), modifier = GlanceModifier.size(15.dp))
                        Spacer(GlanceModifier.width(4.dp))
                    }
                    Text(note.title, style = TextStyle(color = WidgetColors.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = if (tall) 2 else 1)
                }
                Text(note.date, style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp), maxLines = 1, modifier = GlanceModifier.padding(top = 1.dp, bottom = 6.dp))
                var budget = size.height.value - 82f
                val banner = state.banner
                if (banner != null && tall && size.width >= 200.dp) {
                    Image(ImageProvider(banner), null, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxWidth().height(84.dp).cornerRadius(12.dp))
                    Spacer(GlanceModifier.height(8.dp))
                    budget -= 92f
                }
                when {
                    note.locked -> Text("This note is locked.", style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp))
                    note.lines.isEmpty() -> Text(WidgetMapper.NO_TEXT, style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp))
                    else -> note.lines.take((budget / 21f).toInt().coerceIn(1, 20)).forEach { NoteLine(it) }
                }
            }
        }
    }
}

@Composable
internal fun NoteLine(line: WidgetLine) {
    val body = TextStyle(color = WidgetColors.label, fontSize = 13.sp)
    val pad = GlanceModifier.padding(start = (line.indent * 12).dp, bottom = 3.dp)
    when (line.kind) {
        WidgetLineKind.CHECK -> Row(pad, verticalAlignment = Alignment.CenterVertically) {
            CheckCircle(line.checked, 15.dp)
            Spacer(GlanceModifier.width(6.dp))
            Text(
                line.text, maxLines = 1,
                style = if (line.checked) body.copy(color = WidgetColors.secondary, textDecoration = TextDecoration.LineThrough) else body,
            )
        }
        WidgetLineKind.BULLET, WidgetLineKind.NUMBER -> Row(pad) {
            Text(line.marker, style = body.copy(color = WidgetColors.secondary), modifier = GlanceModifier.width(if (line.kind == WidgetLineKind.NUMBER) 20.dp else 12.dp))
            Text(line.text, style = body, maxLines = 1)
        }
        WidgetLineKind.HEADING -> Text(line.text, style = body.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.padding(top = 2.dp, bottom = 3.dp))
        WidgetLineKind.QUOTE -> Row(pad, verticalAlignment = Alignment.CenterVertically) {
            Box(GlanceModifier.width(3.dp).height(16.dp).background(WidgetColors.quoteBar)) {}
            Spacer(GlanceModifier.width(6.dp))
            Text(line.text, style = body.copy(color = WidgetColors.secondary), maxLines = 1)
        }
        WidgetLineKind.DIVIDER -> Box(GlanceModifier.padding(vertical = 5.dp).fillMaxWidth()) { Separator() }
        WidgetLineKind.ATTACHMENT -> Text("Attachment", style = body.copy(color = WidgetColors.secondary, fontStyle = FontStyle.Italic), maxLines = 1, modifier = pad)
        WidgetLineKind.TABLE -> Text(line.text, style = body.copy(color = WidgetColors.secondary, fontSize = 12.sp), maxLines = 1, modifier = pad)
        WidgetLineKind.TEXT -> Text(line.text, style = body, maxLines = 2, modifier = pad)
    }
}

class NoteWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NoteWidget()
}

// ---------------------------------------------------------------------------------------------------------------------
// Quick Note widget: compose shortcuts (and the latest Quick Notes when there is room).
// ---------------------------------------------------------------------------------------------------------------------

class QuickActionsWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))
    override val previewSizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val quick by remember { AppGraph.repo.observeNotes(NoteFilter.Folder(SystemFolders.QUICK_NOTES)) }.collectAsState(initial = emptyList())
            QuickActionsContent(LocalSize.current, WidgetMapper.rows(quick, 12, System.currentTimeMillis()))
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val rows = WidgetPreviews.quickRows()
        provideContent { QuickActionsContent(LocalSize.current, rows) }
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
internal fun QuickActionsContent(size: DpSize, quickNotes: List<WidgetNoteRow>) {
    val context = LocalContext.current
    val wide = size.width >= 200.dp
    val tall = size.height >= 200.dp
    WidgetCard(padding = 10.dp) {
        Column(GlanceModifier.fillMaxSize()) {
            if (wide) {
                Row(GlanceModifier.fillMaxWidth().then(if (tall) GlanceModifier.height(72.dp) else GlanceModifier.fillMaxHeight())) {
                    quickActions.forEachIndexed { i, a ->
                        if (i > 0) Spacer(GlanceModifier.width(8.dp))
                        QuickTile(a, context, primary = i == 0, modifier = GlanceModifier.defaultWeight().fillMaxHeight(), showLabel = size.height >= 90.dp)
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
                Text(
                    "Quick Notes", style = TextStyle(color = WidgetColors.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    modifier = GlanceModifier.padding(top = 12.dp, bottom = 4.dp, start = 4.dp),
                )
                if (quickNotes.isEmpty()) Text("No Quick Notes yet", style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp), modifier = GlanceModifier.padding(start = 4.dp))
                else Column(GlanceModifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    val fit = ((size.height.value - 140f) / 54f).toInt().coerceIn(1, 6)
                    quickNotes.take(fit).forEach { row -> FullRow(row, null, context) }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(a: QuickAction, context: Context, primary: Boolean, modifier: GlanceModifier, showLabel: Boolean) {
    Column(
        modifier.then(
            if (primary) GlanceModifier.background(ImageProvider(R.drawable.widget_tile_accent_bg), colorFilter = ColorFilter.tint(WidgetColors.accent))
            else GlanceModifier.background(ImageProvider(R.drawable.widget_tile_bg)),
        ).cornerRadius(18.dp)
            .clickable(actionStartActivity(NoteLauncher.actionIntent(context, a.action))),
        verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Image(ImageProvider(a.icon), a.label, colorFilter = ColorFilter.tint(if (primary) WidgetColors.onAccent else WidgetColors.accent), modifier = GlanceModifier.size(24.dp))
        if (showLabel) Text(
            a.label, maxLines = 1, modifier = GlanceModifier.padding(top = 4.dp),
            style = TextStyle(color = if (primary) WidgetColors.onAccent else WidgetColors.label, fontSize = 12.sp, fontWeight = FontWeight.Medium),
        )
    }
}

class QuickActionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuickActionsWidget()
}
