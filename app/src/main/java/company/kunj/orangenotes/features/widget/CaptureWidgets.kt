package company.kunj.orangenotes.features.widget

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.compose.ui.graphics.Color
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import company.kunj.orangenotes.R
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.features.capture.DailyNotes
import company.kunj.orangenotes.features.capture.TodayActivity
import company.kunj.orangenotes.features.capture.voiceNoteIntent
import company.kunj.orangenotes.features.integration.LaunchAction
import company.kunj.orangenotes.features.integration.NoteLauncher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate

// =====================================================================================================================
// Capture widgets (features/capture): Today, Reminders, Pinned Notes, Capture buttons. Same paper-card visual system as
// the Folder / Note / Quick Note widgets in Widgets.kt.
// =====================================================================================================================

private val overdueRed = ColorProvider(day = Color(0xFFFF3B30), night = Color(0xFFFF453A))
private val labelStyle = TextStyle(color = WidgetColors.label, fontSize = 14.sp)
private val secondaryStyle = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp)

@Composable
private fun HeaderRow(icon: Int, title: String, trailing: @Composable () -> Unit = {}) {
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Image(ImageProvider(icon), null, colorFilter = ColorFilter.tint(WidgetColors.accent), modifier = GlanceModifier.size(17.dp))
        Spacer(GlanceModifier.width(6.dp))
        Text(title, style = TextStyle(color = WidgetColors.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.defaultWeight())
        trailing()
    }
}

/** Round orange (or tile-grey) button with a glyph. */
@Composable
private fun RoundButton(icon: Int, description: String, action: Action, size: Dp, primary: Boolean) {
    Box(
        GlanceModifier.size(size).then(if (primary) GlanceModifier.background(ImageProvider(R.drawable.widget_accent_circle), colorFilter = ColorFilter.tint(WidgetColors.accent)) else GlanceModifier.background(ImageProvider(R.drawable.widget_tile_circle)))
            .cornerRadius(size / 2).clickable(action),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            ImageProvider(icon), description, colorFilter = ColorFilter.tint(if (primary) WidgetColors.onAccent else WidgetColors.accent),
            modifier = GlanceModifier.size(size * 0.46f),
        )
    }
}

// ---------------------------------------------------------------------------------------------------------------------
// Today widget: the date, calendar-style, and the first lines of today's daily note. Tap opens it (creating it if needed).
// ---------------------------------------------------------------------------------------------------------------------

class TodayWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))
    override val previewSizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initial = CaptureWidgetMapper.today(LocalDate.now(), null, emptyList())
        provideContent {
            // Any note change re-reads today's note (it may have been created, edited, deleted or the day rolled over).
            val state by remember {
                AppGraph.repo.observeNotes(NoteFilter.All).map { todayState() }
            }.collectAsState(initial = initial)
            TodayWidgetContent(state, LocalSize.current)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val state = CaptureWidgetPreviews.today()
        provideContent { TodayWidgetContent(state, LocalSize.current) }
    }
}

@Composable
internal fun TodayWidgetContent(state: TodayWidgetState, size: DpSize) {
    val context = LocalContext.current
    val open = actionStartActivity(TodayActivity.intent(context))
    val wide = size.width >= 200.dp
    val tall = size.height >= 200.dp
    WidgetCard(onClick = open) {
        when {
            !wide -> Column(GlanceModifier.fillMaxSize()) {
                Text(state.weekday, style = TextStyle(color = WidgetColors.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                Text(state.day, style = TextStyle(color = WidgetColors.label, fontSize = 34.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                Spacer(GlanceModifier.defaultWeight())
                TodayLines(state, budgetLines = ((size.height.value - 78f) / 21f).toInt().coerceIn(1, 3), compact = true)
            }
            !tall -> Row(GlanceModifier.fillMaxSize()) {
                Column(GlanceModifier.width(76.dp).fillMaxHeight()) {
                    Text(state.weekday, style = TextStyle(color = WidgetColors.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    Text(state.day, style = TextStyle(color = WidgetColors.label, fontSize = 38.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    Text(state.month, style = secondaryStyle, maxLines = 1)
                }
                Box(GlanceModifier.width(1.dp).fillMaxHeight().background(WidgetColors.separator)) {}
                Spacer(GlanceModifier.width(12.dp))
                Column(GlanceModifier.defaultWeight().fillMaxHeight()) {
                    Text("Today's Note", style = TextStyle(color = WidgetColors.label, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.padding(bottom = 4.dp))
                    TodayLines(state, budgetLines = ((size.height.value - 52f) / 20f).toInt().coerceIn(1, 4), compact = false)
                }
            }
            else -> Column(GlanceModifier.fillMaxSize()) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(GlanceModifier.defaultWeight()) {
                        Text(state.weekday, style = TextStyle(color = WidgetColors.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                        Text(state.fullDate, style = TextStyle(color = WidgetColors.label, fontSize = 20.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    }
                    ComposeButton(open, 30.dp)
                }
                Spacer(GlanceModifier.height(8.dp))
                Separator()
                Spacer(GlanceModifier.height(8.dp))
                TodayLines(state, budgetLines = ((size.height.value - 92f) / 21f).toInt().coerceIn(1, 14), compact = false)
            }
        }
    }
}

@Composable
private fun TodayLines(state: TodayWidgetState, budgetLines: Int, compact: Boolean) {
    when {
        state.locked -> Text("This note is locked.", style = secondaryStyle, maxLines = 1)
        state.lines.isEmpty() -> Column {
            Text(if (state.noteId == null) "Nothing yet today" else "Empty so far", style = TextStyle(color = WidgetColors.label, fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            Text("Tap to write today's note.", style = secondaryStyle, maxLines = 2)
        }
        else -> state.lines.take(budgetLines).forEach { NoteLine(it) }
    }
}

internal suspend fun todayState(date: LocalDate = LocalDate.now()): TodayWidgetState {
    val noteId = runCatching { DailyNotes.findNoteId(date) }.getOrNull() ?: return CaptureWidgetMapper.today(date, null, emptyList())
    val n = AppGraph.repo.getNote(noteId)
    return when {
        n == null || n.deletedAt != null -> CaptureWidgetMapper.today(date, null, emptyList())
        n.locked -> CaptureWidgetMapper.today(date, n.id, emptyList(), locked = true)
        else -> CaptureWidgetMapper.today(date, n.id, WidgetMapper.bodyLines(NoteDocument.decode(n.contentJson)))
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TodayWidget()
}

// ---------------------------------------------------------------------------------------------------------------------
// Reminders widget: overdue, today and upcoming reminders; the ring completes one.
// ---------------------------------------------------------------------------------------------------------------------

internal val ReminderIdKey = ActionParameters.Key<String>("reminder_id")

/** Completes a reminder from the widget. */
class CompleteReminderAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ReminderIdKey] ?: return
        if (!AppGraph.isInitialised) AppGraph.init(context)
        // Same path as the app and the notification: cancels the alarm, rolls repeats forward, ticks the checklist item.
        company.kunj.orangenotes.features.reminders.ReminderStore.complete(id)
        runCatching { RemindersWidget().updateAll(context) }
        WidgetUpdater.notifyChanged(context)
    }
}

class RemindersWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))
    override val previewSizeMode = SizeMode.Responsive(setOf(SMALL, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val state by remember {
                AppGraph.db.reminders().observeAll().map { CaptureWidgetMapper.reminders(it, System.currentTimeMillis()) }
            }.collectAsState(initial = null)
            RemindersWidgetContent(state, LocalSize.current)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val state = CaptureWidgetPreviews.reminders()
        provideContent { RemindersWidgetContent(state, LocalSize.current) }
    }
}

@Composable
internal fun RemindersWidgetContent(state: RemindersWidgetState?, size: DpSize) {
    val context = LocalContext.current
    val small = size.width < 200.dp
    WidgetCard(padding = if (small) 12.dp else 14.dp, onClick = actionStartActivity(NoteLauncher.openAppIntent(context))) {
        Column(GlanceModifier.fillMaxSize()) {
            HeaderRow(R.drawable.ic_widget_bell, "Reminders") {
                if (state != null && state.dueCount > 0) Text(
                    "${state.dueCount}", style = TextStyle(color = WidgetColors.label, fontSize = 22.sp, fontWeight = FontWeight.Bold), maxLines = 1,
                )
            }
            Spacer(GlanceModifier.height(6.dp))
            when {
                state == null -> {}
                state.rows.isEmpty() -> Column(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(ImageProvider(R.drawable.ic_widget_done_all), null, colorFilter = ColorFilter.tint(WidgetColors.accent), modifier = GlanceModifier.size(28.dp))
                    Spacer(GlanceModifier.height(6.dp))
                    Text("All Done", style = TextStyle(color = WidgetColors.label, fontSize = 14.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    Text("No reminders due.", style = secondaryStyle.copy(textAlign = TextAlign.Center), maxLines = 1)
                }
                else -> {
                    val rowH = if (small) 40f else 44f
                    val fit = ((size.height.value - 50f) / rowH).toInt().coerceIn(1, 8)
                    state.rows.take(fit).forEachIndexed { i, r -> ReminderRow(r, separator = i > 0, compact = small, context) }
                    val more = state.total - minOf(fit, state.rows.size)
                    if (more > 0 && !small) Text("$more more", style = secondaryStyle, maxLines = 1, modifier = GlanceModifier.padding(start = 30.dp, top = 2.dp))
                }
            }
        }
    }
}

@Composable
private fun ReminderRow(r: WidgetReminderRow, separator: Boolean, compact: Boolean, context: Context) {
    val open = actionStartActivity(if (r.noteId != null) NoteLauncher.openNoteIntent(context, r.noteId) else NoteLauncher.openAppIntent(context))
    Column(GlanceModifier.fillMaxWidth()) {
        if (separator) Row(GlanceModifier.fillMaxWidth()) { Spacer(GlanceModifier.width(30.dp)); Separator() }
        Row(GlanceModifier.fillMaxWidth().padding(vertical = if (compact) 4.dp else 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                GlanceModifier.size(26.dp).cornerRadius(13.dp).clickable(actionRunCallback<CompleteReminderAction>(actionParametersOf(ReminderIdKey to r.id))),
                contentAlignment = Alignment.Center,
            ) {
                Image(ImageProvider(if (r.overdue) R.drawable.ic_widget_reminder_ring else R.drawable.ic_widget_check_off), "Complete", modifier = GlanceModifier.size(20.dp))
            }
            Spacer(GlanceModifier.width(4.dp))
            Column(GlanceModifier.defaultWeight().clickable(open)) {
                Text(r.title, style = labelStyle.copy(fontSize = if (compact) 13.sp else 14.sp), maxLines = 1)
                if (r.due.isNotEmpty()) Text(
                    r.due, maxLines = 1,
                    style = TextStyle(color = if (r.overdue) overdueRed else WidgetColors.secondary, fontSize = if (compact) 11.sp else 12.sp),
                )
            }
            if (r.flagged && !compact) Image(ImageProvider(R.drawable.ic_widget_flag), "Flagged", colorFilter = ColorFilter.tint(WidgetColors.accent), modifier = GlanceModifier.size(14.dp))
        }
    }
}

class RemindersWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RemindersWidget()
}

// ---------------------------------------------------------------------------------------------------------------------
// Pinned Notes widget: pinned notes as tiles with thumbnails.
// ---------------------------------------------------------------------------------------------------------------------

internal class PinnedState(val rows: List<WidgetNoteRow>, val thumbs: Map<String, Bitmap>)

class PinnedNotesWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(SMALL, MEDIUM, LARGE))
    override val previewSizeMode = SizeMode.Responsive(setOf(MEDIUM, LARGE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            val state by remember {
                AppGraph.repo.observeNotes(NoteFilter.All).map { notes ->
                    val rows = WidgetMapper.rows(notes.filter { it.pinned }, 8, System.currentTimeMillis())
                    PinnedState(rows, loadThumbs(rows))
                }
            }.collectAsState(initial = null)
            PinnedNotesContent(state, LocalSize.current)
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val state = CaptureWidgetPreviews.pinned()
        provideContent { PinnedNotesContent(state, LocalSize.current) }
    }
}

@Composable
internal fun PinnedNotesContent(state: PinnedState?, size: DpSize) {
    val context = LocalContext.current
    val small = size.width < 200.dp
    val tall = size.height >= 200.dp
    WidgetCard(padding = if (small) 12.dp else 14.dp) {
        Column(GlanceModifier.fillMaxSize()) {
            HeaderRow(R.drawable.ic_widget_pin, "Pinned") {
                if (state != null && !small) Text("${state.rows.size}", style = TextStyle(color = WidgetColors.secondary, fontSize = 13.sp), maxLines = 1)
            }
            Spacer(GlanceModifier.height(8.dp))
            when {
                state == null -> {}
                state.rows.isEmpty() -> EmptyState("No Pinned Notes", "Swipe right on a note to pin it.")
                small -> {
                    val fit = ((size.height.value - 48f) / 40f).toInt().coerceIn(1, 5)
                    state.rows.take(fit).forEachIndexed { i, r ->
                        Column(GlanceModifier.fillMaxWidth().clickable(actionStartActivity(NoteLauncher.openNoteIntent(context, r.id)))) {
                            if (i > 0) Separator()
                            Text(r.title, style = labelStyle.copy(fontWeight = FontWeight.Bold), maxLines = 1, modifier = GlanceModifier.padding(top = if (i > 0) 5.dp else 0.dp))
                            Text(r.date, style = secondaryStyle, maxLines = 1, modifier = GlanceModifier.padding(bottom = 4.dp))
                        }
                    }
                }
                else -> {
                    val cols = if (size.width >= 300.dp && !tall) 3 else 2
                    val rows = if (tall) 2 else 1
                    for (row in 0 until rows) {
                        if (row > 0) Spacer(GlanceModifier.height(8.dp))
                        Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                            for (col in 0 until cols) {
                                if (col > 0) Spacer(GlanceModifier.width(8.dp))
                                val r = state.rows.getOrNull(row * cols + col)
                                if (r == null) Box(GlanceModifier.defaultWeight().fillMaxHeight()) {}
                                else PinnedTile(r, state.thumbs[r.id], context, GlanceModifier.defaultWeight().fillMaxHeight(), showThumb = tall || size.height >= 150.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinnedTile(r: WidgetNoteRow, thumb: Bitmap?, context: Context, modifier: GlanceModifier, showThumb: Boolean) {
    Column(
        modifier.background(ImageProvider(R.drawable.widget_tile_bg)).cornerRadius(16.dp).padding(10.dp)
            .clickable(actionStartActivity(NoteLauncher.openNoteIntent(context, r.id))),
    ) {
        if (thumb != null && showThumb) {
            Image(ImageProvider(thumb), null, contentScale = ContentScale.Crop, modifier = GlanceModifier.fillMaxWidth().defaultWeight().cornerRadius(10.dp))
            Spacer(GlanceModifier.height(6.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (r.locked) {
                Image(ImageProvider(R.drawable.ic_widget_lock), "Locked", colorFilter = ColorFilter.tint(WidgetColors.secondary), modifier = GlanceModifier.size(12.dp))
                Spacer(GlanceModifier.width(3.dp))
            }
            Text(r.title, style = TextStyle(color = WidgetColors.label, fontSize = 13.sp, fontWeight = FontWeight.Bold), maxLines = if (thumb != null && showThumb) 1 else 2)
        }
        if (thumb == null || !showThumb) {
            Text(r.snippet, style = TextStyle(color = WidgetColors.secondary, fontSize = 12.sp), maxLines = if (showThumb) 3 else 2, modifier = GlanceModifier.padding(top = 2.dp))
            Spacer(GlanceModifier.defaultWeight())
        }
        Text(r.date, style = TextStyle(color = WidgetColors.secondary, fontSize = 11.sp), maxLines = 1)
    }
}

class PinnedNotesWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PinnedNotesWidget()
}

// ---------------------------------------------------------------------------------------------------------------------
// Capture widget (1x1 / 2x1): Voice Note, Quick Note, Photo.
// ---------------------------------------------------------------------------------------------------------------------

internal val CAPTURE_TINY = DpSize(57.dp, 57.dp)
internal val CAPTURE_WIDE = DpSize(130.dp, 57.dp)
internal val CAPTURE_SQUARE = DpSize(110.dp, 110.dp)

class CaptureWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Responsive(setOf(CAPTURE_TINY, CAPTURE_WIDE, CAPTURE_SQUARE))
    override val previewSizeMode = SizeMode.Responsive(setOf(CAPTURE_TINY, CAPTURE_WIDE))

    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { CaptureWidgetContent(LocalSize.current) }
    override suspend fun providePreview(context: Context, widgetCategory: Int) = provideContent { CaptureWidgetContent(LocalSize.current) }
}

@Composable
internal fun CaptureWidgetContent(size: DpSize) {
    val context = LocalContext.current
    val voice = actionStartActivity(voiceNoteIntent(context))
    val quick = actionStartActivity(NoteLauncher.actionIntent(context, LaunchAction.QUICK_NOTE))
    val photo = actionStartActivity(NoteLauncher.actionIntent(context, LaunchAction.NEW_PHOTO))
    val minSide = minOf(size.width, size.height)
    when {
        // 1x1: one big Voice Note button.
        size.width < 100.dp -> WidgetCard(padding = 8.dp) {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                RoundButton(R.drawable.ic_action_mic, "Voice Note", voice, (minSide - 16.dp).coerceIn(32.dp, 72.dp), primary = true)
            }
        }
        // 2x1: three buttons in a row.
        size.height < 100.dp -> WidgetCard(padding = 8.dp) {
            val button = minOf(size.height - 16.dp, (size.width - 16.dp) / 3 - 6.dp).coerceIn(30.dp, 56.dp)
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) { RoundButton(R.drawable.ic_action_mic, "Voice Note", voice, button, primary = true) }
                Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) { RoundButton(R.drawable.ic_action_compose, "Quick Note", quick, button, primary = false) }
                Box(GlanceModifier.defaultWeight(), contentAlignment = Alignment.Center) { RoundButton(R.drawable.ic_action_camera, "Photo", photo, button, primary = false) }
            }
        }
        // Square: a big Voice Note button over Quick Note and Photo.
        else -> WidgetCard(padding = 10.dp) {
            Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    GlanceModifier.fillMaxWidth().defaultWeight().background(ImageProvider(R.drawable.widget_tile_accent_bg), colorFilter = ColorFilter.tint(WidgetColors.accent)).cornerRadius(18.dp).clickable(voice),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(ImageProvider(R.drawable.ic_action_mic), "Voice Note", colorFilter = ColorFilter.tint(WidgetColors.onAccent), modifier = GlanceModifier.size(26.dp))
                        if (size.height >= 150.dp) Text("Voice Note", style = TextStyle(color = WidgetColors.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    }
                }
                Spacer(GlanceModifier.height(8.dp))
                Row(GlanceModifier.fillMaxWidth().height((size.height * 0.36f).coerceIn(34.dp, 64.dp))) {
                    SmallTile(R.drawable.ic_action_compose, "Quick Note", quick, GlanceModifier.defaultWeight().fillMaxHeight())
                    Spacer(GlanceModifier.width(8.dp))
                    SmallTile(R.drawable.ic_action_camera, "Photo", photo, GlanceModifier.defaultWeight().fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun SmallTile(icon: Int, label: String, action: Action, modifier: GlanceModifier) {
    Box(modifier.background(ImageProvider(R.drawable.widget_tile_bg)).cornerRadius(14.dp).clickable(action), contentAlignment = Alignment.Center) {
        Image(ImageProvider(icon), label, colorFilter = ColorFilter.tint(WidgetColors.accent), modifier = GlanceModifier.size(20.dp))
    }
}

class CaptureWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CaptureWidget()
}

// ---------------------------------------------------------------------------------------------------------------------
// Picker previews (Android 15+): real data when there is some, otherwise tidy samples. Locked notes never appear.
// ---------------------------------------------------------------------------------------------------------------------

internal object CaptureWidgetPreviews {
    private fun now() = System.currentTimeMillis()

    fun sampleToday(date: LocalDate = LocalDate.now()) = CaptureWidgetMapper.today(
        date, "sample", listOf(
            WidgetLine(WidgetLineKind.TEXT, "Slow morning, long ride along the backwaters."),
            WidgetLine(WidgetLineKind.CHECK, "Call the bike shop", checked = true),
            WidgetLine(WidgetLineKind.CHECK, "Draft the meetup talk"),
            WidgetLine(WidgetLineKind.HEADING, "Ideas"),
            WidgetLine(WidgetLineKind.BULLET, "Widget for pinned notes", marker = "•"),
            WidgetLine(WidgetLineKind.BULLET, "Offline voice notes", marker = "•"),
        ),
    )

    val sampleReminders = RemindersWidgetState(
        listOf(
            WidgetReminderRow("r1", "Renew bike insurance", "Yesterday", overdue = true, today = true),
            WidgetReminderRow("r2", "Call Amma", "Today, 6:30 PM", overdue = false, today = true),
            WidgetReminderRow("r3", "Pick up film rolls", "Tomorrow, 10:00 AM", overdue = false, today = false),
            WidgetReminderRow("r4", "Book train tickets", "Friday", overdue = false, today = false, flagged = true),
            WidgetReminderRow("r5", "Water the plants", "", overdue = false, today = false),
        ),
        dueCount = 2, total = 5,
    )

    val samplePinned = listOf(
        WidgetNoteRow("p1", "Packing list", "Yesterday", "Rain jacket, camera, cycling shoes", false, pinned = true),
        WidgetNoteRow("p2", "Book ideas", "Thursday", "A quiet novel about a lighthouse keeper", false, pinned = true),
        WidgetNoteRow("p3", "Wi-Fi at the office", "Monday", WidgetMapper.LOCKED_TEXT, true, pinned = true),
        WidgetNoteRow("p4", "Recipes", "12/14/26", "Kerala fish curry, appam", false, pinned = true),
    )

    suspend fun today(): TodayWidgetState {
        if (!AppGraph.isInitialised) return sampleToday()
        val date = LocalDate.now()
        val id = runCatching { DailyNotes.findNoteId(date) }.getOrNull() ?: return sampleToday(date)
        val n = AppGraph.repo.getNote(id)?.takeIf { !it.locked && it.deletedAt == null } ?: return sampleToday(date)
        val lines = WidgetMapper.bodyLines(NoteDocument.decode(n.contentJson))
        return if (lines.size < 2) sampleToday(date) else CaptureWidgetMapper.today(date, id, lines)
    }

    suspend fun reminders(): RemindersWidgetState {
        if (!AppGraph.isInitialised) return sampleReminders
        val real = runCatching { CaptureWidgetMapper.reminders(AppGraph.db.reminders().all(), now()) }.getOrNull()
        return if (real == null || real.rows.size < 2) sampleReminders else real
    }

    suspend fun pinned(): PinnedState {
        if (!AppGraph.isInitialised) return PinnedState(samplePinned, emptyMap())
        val notes = runCatching { AppGraph.repo.observeNotes(NoteFilter.All).first() }.getOrDefault(emptyList()).filter { it.pinned && !it.locked }
        if (notes.size < 2) return PinnedState(samplePinned, emptyMap())
        val rows = WidgetMapper.rows(notes, 6, now())
        return PinnedState(rows, loadThumbs(rows))
    }

}
