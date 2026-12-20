package company.kunj.orangenotes.features.widget

import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** One row of the Reminders widget. */
data class WidgetReminderRow(
    val id: String, val title: String, val due: String, val overdue: Boolean, val today: Boolean,
    val noteId: String? = null, val flagged: Boolean = false,
)

/** What the Reminders widget shows: rows (overdue, today, upcoming, then undated) and the due-now count. */
data class RemindersWidgetState(val rows: List<WidgetReminderRow>, val dueCount: Int, val total: Int)

/** What the Today widget shows. [lines] exclude the date title; noteId == null means today's note doesn't exist yet. */
data class TodayWidgetState(
    val weekday: String, val day: String, val month: String, val fullDate: String,
    val noteId: String?, val lines: List<WidgetLine>, val locked: Boolean = false,
)

/** Pure mapping for the capture widgets (unit-tested). */
object CaptureWidgetMapper {
    private fun startOfDay(d: LocalDate, zone: ZoneId) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    fun isOverdue(r: ReminderEntity, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val due = r.dueAt ?: return false
        return if (r.allDay) Instant.ofEpochMilli(due).atZone(zone).toLocalDate().isBefore(Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate())
        else due < nowMs
    }

    /** "Today, 5:00 PM", "Yesterday", "Tomorrow, 9:00 AM", "Wednesday", "24 Dec". */
    fun dueLabel(r: ReminderEntity, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val due = r.dueAt ?: return ""
        val t = Instant.ofEpochMilli(due).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val day = t.toLocalDate()
        val time = if (r.allDay) "" else ", " + DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(t)
        val name = when {
            day == today -> "Today"
            day == today.minusDays(1) -> "Yesterday"
            day == today.plusDays(1) -> "Tomorrow"
            day.isAfter(today) && day.isBefore(today.plusDays(7)) -> day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            day.year == today.year -> DateTimeFormatter.ofPattern("d MMM", locale).format(day)
            else -> DateTimeFormatter.ofPattern("d MMM yyyy", locale).format(day)
        }
        return name + time
    }

    fun reminders(all: List<ReminderEntity>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault(), limit: Int = 12): RemindersWidgetState {
        val open = all.filter { it.state == ReminderState.ACTIVE && !it.deleted }
        val endToday = startOfDay(Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate().plusDays(1), zone)
        val dated = open.filter { it.dueAt != null }.sortedBy { it.dueAt }
        val undated = open.filter { it.dueAt == null }.sortedBy { it.createdAt }
        val rows = (dated + undated).take(limit).map { r ->
            WidgetReminderRow(
                r.id, r.title.trim().ifEmpty { "New Reminder" }, dueLabel(r, nowMs, zone, locale), isOverdue(r, nowMs, zone),
                today = r.dueAt != null && r.dueAt < endToday, noteId = r.noteId, flagged = r.flagged,
            )
        }
        val due = dated.count { it.dueAt!! < endToday }
        return RemindersWidgetState(rows, due, open.size)
    }

    fun today(date: LocalDate, noteId: String?, lines: List<WidgetLine>, locked: Boolean = false, locale: Locale = Locale.getDefault()): TodayWidgetState =
        TodayWidgetState(
            weekday = date.dayOfWeek.getDisplayName(TextStyle.FULL, locale).uppercase(locale),
            day = date.dayOfMonth.toString(),
            month = date.month.getDisplayName(TextStyle.FULL, locale),
            fullDate = DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(date),
            noteId = noteId, lines = lines, locked = locked,
        )
}
