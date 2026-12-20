package company.kunj.orangenotes.features.reminders

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.ui.GlassMenu
import company.kunj.orangenotes.core.ui.GlassMenuItem
import company.kunj.orangenotes.core.ui.GlassSheet
import company.kunj.orangenotes.core.ui.GlassSheetDetent
import company.kunj.orangenotes.core.ui.GroupedCard
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.core.ui.RowSeparator
import company.kunj.orangenotes.features.noteslist.ui.IosSwitch
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Editable copy of a reminder used by the detail / new-reminder sheet. */
data class ReminderDraft(
    val title: String = "",
    val notes: String = "",
    val hasDate: Boolean = false,
    val date: LocalDate = LocalDate.now(),
    val hasTime: Boolean = false,
    val time: LocalTime = LocalTime.of(9, 0),
    val repeat: ReminderRepeat = ReminderRepeat.NONE,
    val flagged: Boolean = false,
) {
    fun dueAt(zone: ZoneId = ZoneId.systemDefault()): Long? = if (!hasDate) null
    else if (hasTime) date.atTime(time).atZone(zone).toInstant().toEpochMilli() else date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun applyTo(r: ReminderEntity): ReminderEntity = r.copy(
        title = title.trim().ifEmpty { r.title }, notes = notes, dueAt = dueAt(), allDay = hasDate && !hasTime,
        repeat = if (hasDate) repeat else ReminderRepeat.NONE, flagged = flagged,
    )

    fun withParsed(p: ParsedReminderDate): ReminderDraft =
        copy(hasDate = true, date = p.date, hasTime = p.time != null, time = p.time ?: time, repeat = p.repeat)

    companion object {
        fun of(r: ReminderEntity, zone: ZoneId = ZoneId.systemDefault()): ReminderDraft {
            val z = r.dueAt?.let { Instant.ofEpochMilli(it).atZone(zone) }
            return ReminderDraft(
                title = r.title, notes = r.notes, hasDate = z != null, date = z?.toLocalDate() ?: LocalDate.now(zone),
                hasTime = z != null && !r.allDay, time = if (z != null && !r.allDay) z.toLocalTime() else LocalTime.of(9, 0),
                repeat = r.repeat, flagged = r.flagged,
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------- notification permission

private const val PREFS = "reminders"
private const val KEY_ASKED = "asked_notifications"

/** Asks for POST_NOTIFICATIONS (Android 13+) once, after an iOS-style explanation, the first time a dated reminder is made. */
@Stable
class NotificationGate internal constructor(private val context: Context) {
    internal var explaining by mutableStateOf(false)
    internal var request: () -> Unit = {}

    fun ensure() {
        if (Build.VERSION.SDK_INT < 33) return
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ASKED, false)) return
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
        explaining = true
    }
}

/** Remembers a [NotificationGate]; its explanation is a small glass sheet, so it works on any screen (even inside a list item). */
@Composable
fun rememberNotificationGate(): NotificationGate {
    val context = LocalContext.current
    val c = OrangeTheme.colors
    val gate = remember { NotificationGate(context.applicationContext) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    gate.request = { if (Build.VERSION.SDK_INT >= 33) runCatching { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) } }
    GlassSheet(visible = gate.explaining, onDismiss = { gate.explaining = false }) {
        Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(c.red), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.NotificationsActive, null, tint = Color.White, modifier = Modifier.size(32.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text("Allow Notifications?", style = OrangeType.title3.copy(fontWeight = FontWeight.Bold), color = c.label, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                "Orange Notes can alert you when a reminder is due. Reminders are scheduled on this phone only — nothing is sent anywhere.",
                style = OrangeType.subheadline, color = c.secondaryLabel, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(20.dp))
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(50)).background(c.accent).clickable { gate.explaining = false; gate.request() },
                contentAlignment = Alignment.Center,
            ) { Text("Continue", style = OrangeType.headline, color = c.onAccent) }
            Spacer(Modifier.height(8.dp))
            Box(
                Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(50)).clickable { gate.explaining = false },
                contentAlignment = Alignment.Center,
            ) { Text("Not Now", style = OrangeType.body, color = c.accent) }
        }
    }
    return gate
}

// ---------------------------------------------------------------------------------------------- editor sheet

/**
 * The reminder details sheet (iOS "Details"): title, notes, Date and Time switches with the graphical calendar and the
 * time wheel, Repeat, Flag, the linked note and Delete. [isNew] turns it into the New Reminder sheet with live parsing of
 * the title ("Call mom tomorrow 5pm" fills in the date; the phrase is cut from the title on save).
 */
@Composable
fun ReminderEditorSheet(
    visible: Boolean,
    initial: ReminderDraft,
    isNew: Boolean,
    noteTitle: String?,
    onDismiss: () -> Unit,
    onSave: (ReminderDraft) -> Unit,
    onDelete: (() -> Unit)? = null,
    onOpenNote: (() -> Unit)? = null,
) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val is24h = remember { android.text.format.DateFormat.is24HourFormat(context) }
    var draft by remember(initial) { mutableStateOf(initial) }
    var dateTouched by remember(initial) { mutableStateOf(!isNew || initial.hasDate) }
    var parsedSpans by remember(initial) { mutableStateOf<List<IntRange>?>(null) }
    var expanded by remember(initial) { mutableStateOf<String?>(null) }
    var repeatMenu by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    fun onTitle(t: String) {
        draft = draft.copy(title = t)
        if (isNew && !dateTouched) {
            val p = NaturalDateParser.parse(t, System.currentTimeMillis())
            if (p != null) { draft = draft.withParsed(p).copy(title = t); parsedSpans = p.spans }
            else if (parsedSpans != null) { draft = draft.copy(hasDate = false, hasTime = false, repeat = ReminderRepeat.NONE); parsedSpans = null }
        }
    }
    LaunchedEffect(initial, visible) { if (visible && isNew && initial.title.isNotBlank() && !initial.hasDate) onTitle(initial.title) }

    fun save() {
        var d = draft
        val spans = parsedSpans
        if (isNew && spans != null) d = d.copy(title = ReminderDetector.cleanTitle(NaturalDateParser.stripSpans(d.title, spans)).ifBlank { d.title })
        if (d.title.isBlank()) d = d.copy(title = "New Reminder")
        onSave(d)
    }

    GlassSheet(visible = visible, onDismiss = onDismiss, detents = listOf(GlassSheetDetent.Fraction(0.94f))) {
        // Header: Cancel · Details · Done
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Cancel", style = OrangeType.body, color = c.accent, modifier = Modifier.clip(RoundedCornerShape(50)).clickable(onClick = onDismiss).padding(horizontal = 12.dp, vertical = 10.dp))
            Text(if (isNew) "New Reminder" else "Details", style = OrangeType.headline, color = c.label, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(if (isNew) "Add" else "Done", style = OrangeType.headline, color = c.accent, modifier = Modifier.clip(RoundedCornerShape(50)).clickable { save() }.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
            Spacer(Modifier.height(8.dp))
            GroupedCard {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp)) {
                    if (draft.title.isEmpty()) Text("Title", style = OrangeType.body, color = c.tertiaryLabel)
                    BasicTextField(
                        draft.title, ::onTitle, textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                RowSeparator()
                Box(Modifier.fillMaxWidth().heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 13.dp)) {
                    if (draft.notes.isEmpty()) Text("Notes", style = OrangeType.body, color = c.tertiaryLabel)
                    BasicTextField(
                        draft.notes, { draft = draft.copy(notes = it) }, textStyle = OrangeType.body.copy(color = c.label), cursorBrush = SolidColor(c.accent),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (isNew && parsedSpans != null && draft.hasDate) {
                Spacer(Modifier.height(8.dp))
                ParsePreviewChip(draft, Modifier.padding(start = 6.dp))
            }
            Spacer(Modifier.height(22.dp))
            GroupedCard {
                SwitchRow(Icons.Rounded.CalendarMonth, c.red, "Date",
                    subtitle = if (draft.hasDate) draft.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)) else null,
                    checked = draft.hasDate,
                    onToggle = { on ->
                        dateTouched = true; parsedSpans = null
                        draft = if (on) draft.copy(hasDate = true) else draft.copy(hasDate = false, hasTime = false, repeat = ReminderRepeat.NONE)
                        expanded = if (on) "date" else null
                    },
                    onClickRow = { if (draft.hasDate) expanded = if (expanded == "date") null else "date" },
                )
                AnimatedVisibility(expanded == "date" && draft.hasDate, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    IosCalendar(draft.date, { dateTouched = true; parsedSpans = null; draft = draft.copy(date = it) })
                }
                RowSeparator(56.dp)
                SwitchRow(Icons.Rounded.Schedule, c.blue, "Time",
                    subtitle = if (draft.hasTime) ReminderRules.timeLabel(draft.time, is24h) else null,
                    checked = draft.hasTime,
                    onToggle = { on ->
                        dateTouched = true; parsedSpans = null
                        draft = if (on) draft.copy(hasTime = true, hasDate = true, time = if (draft.hasTime) draft.time else defaultTime()) else draft.copy(hasTime = false)
                        expanded = if (on) "time" else null
                    },
                    onClickRow = { if (draft.hasTime) expanded = if (expanded == "time") null else "time" },
                )
                AnimatedVisibility(expanded == "time" && draft.hasTime, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                    IosTimeWheel(draft.time, is24h, { dateTouched = true; parsedSpans = null; draft = draft.copy(time = it) })
                }
            }
            Spacer(Modifier.height(22.dp))
            GroupedCard {
                Box {
                    ValueRow(Icons.Rounded.Repeat, c.gray, "Repeat", ReminderRules.repeatLabel(draft.repeat), enabled = draft.hasDate) { repeatMenu = true }
                    Box(Modifier.align(Alignment.CenterEnd)) {
                        GlassMenu(repeatMenu, { repeatMenu = false }, ReminderRepeat.entries.map { rp ->
                            GlassMenuItem(ReminderRules.repeatLabel(rp), checked = draft.repeat == rp) { repeatMenu = false; dateTouched = true; draft = draft.copy(repeat = rp) }
                        }, width = 200.dp)
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            GroupedCard {
                SwitchRow(Icons.Rounded.Flag, c.accent, "Flag", null, draft.flagged, { draft = draft.copy(flagged = it) }, onClickRow = { draft = draft.copy(flagged = !draft.flagged) })
            }
            if (noteTitle != null) {
                Spacer(Modifier.height(22.dp))
                GroupedCard {
                    ValueRow(Icons.Outlined.Description, c.accent, "Note", noteTitle, enabled = onOpenNote != null, chevron = onOpenNote != null) { onOpenNote?.invoke() }
                }
            }
            if (onDelete != null) {
                Spacer(Modifier.height(22.dp))
                GroupedCard {
                    Box(Modifier.fillMaxWidth().clickable(onClick = onDelete).heightIn(min = 52.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.CenterStart) {
                        Text("Delete Reminder", style = OrangeType.body, color = c.red)
                    }
                }
            }
        }
    }
    LaunchedEffect(visible) { if (visible && isNew) runCatching { kotlinx.coroutines.delay(250); focus.requestFocus() } }
}

private fun defaultTime(): LocalTime = LocalTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)

/** "⏰ Tomorrow, 5:00 PM ⟳" — what the typed text will be scheduled for. */
@Composable
fun ParsePreviewChip(draft: ReminderDraft, modifier: Modifier = Modifier) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val due = draft.dueAt() ?: return
    val label = ReminderRules.dueLabel(due, !draft.hasTime, System.currentTimeMillis(), is24h = android.text.format.DateFormat.is24HourFormat(context))
    Row(
        modifier.clip(RoundedCornerShape(50)).background(c.accent.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CalendarMonth, null, tint = c.accent, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, style = OrangeType.footnote.copy(fontWeight = FontWeight.SemiBold), color = c.accent, maxLines = 1)
        if (draft.repeat != ReminderRepeat.NONE) {
            Spacer(Modifier.width(4.dp))
            Icon(Icons.Rounded.Repeat, ReminderRules.repeatLabel(draft.repeat), tint = c.accent, modifier = Modifier.size(14.dp))
        }
    }
}

@Composable
private fun RowIcon(icon: ImageVector, tint: Color) {
    Box(Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(tint), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(19.dp))
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, tint: Color, title: String, subtitle: String?, checked: Boolean, onToggle: (Boolean) -> Unit, onClickRow: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClickRow).heightIn(min = 56.dp).padding(start = 14.dp, end = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon, tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
            Text(title, style = OrangeType.body, color = c.label)
            if (subtitle != null) Text(subtitle, style = OrangeType.footnote, color = c.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IosSwitch(checked, onToggle)
    }
}

@Composable
private fun ValueRow(icon: ImageVector, tint: Color, title: String, value: String, enabled: Boolean = true, chevron: Boolean = false, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).heightIn(min = 56.dp).padding(start = 14.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(icon, tint.copy(alpha = if (enabled) 1f else 0.4f))
        Spacer(Modifier.width(12.dp))
        Text(title, style = OrangeType.body, color = c.label.copy(alpha = if (enabled) 1f else 0.4f), modifier = Modifier.weight(1f))
        Text(value, style = OrangeType.body, color = c.secondaryLabel.copy(alpha = if (enabled) 1f else 0.4f), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp).weight(1f, fill = false))
        Icon(if (chevron) Icons.Rounded.ChevronRight else Icons.Rounded.UnfoldMore, null, tint = c.gray3, modifier = Modifier.padding(start = 4.dp).size(20.dp))
    }
}

// ---------------------------------------------------------------------------------------------- shared host

/**
 * Opens [ReminderEditorSheet] for an existing reminder by id (rows, chips) and saves / deletes through [ReminderStore].
 */
@Stable
class ReminderDetailState {
    var reminder by mutableStateOf<ReminderEntity?>(null)
    var visible by mutableStateOf(false)
    fun open(r: ReminderEntity) { reminder = r; visible = true }
    fun close() { visible = false }
}

@Composable
fun ReminderDetailHost(state: ReminderDetailState, gate: NotificationGate?, onOpenNote: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val r = state.reminder ?: return
    var noteTitle by remember(r.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(r.id) {
        noteTitle = r.noteId?.let { AppGraph.repo.getNote(it) }?.takeIf { it.deletedAt == null }?.let { n -> if (n.locked) "Locked Note" else n.title.ifBlank { "New Note" } }
    }
    ReminderEditorSheet(
        visible = state.visible, initial = remember(r) { ReminderDraft.of(r) }, isNew = false, noteTitle = noteTitle,
        onDismiss = { state.close() },
        onSave = { d -> state.close(); scope.launch { ReminderStore.save(d.applyTo(r)) }; if (d.hasDate) gate?.ensure() },
        onDelete = { state.close(); scope.launch { ReminderStore.delete(r.id) } },
        onOpenNote = r.noteId?.takeIf { noteTitle != null }?.let { id -> { state.close(); onOpenNote(id) } },
    )
}

