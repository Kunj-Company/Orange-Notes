package company.kunj.orangenotes.features.reminders

import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import java.security.MessageDigest
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A reminder-worthy line found in a note (pure; see [ReminderDetector]). */
data class DetectedCandidate(
    val blockId: String,
    val title: String,
    /** The date phrase in the line ("tomorrow at 5pm"), or the "remind me…" words when there is no date. */
    val sourceText: String,
    val lineText: String,
    val parsed: ParsedReminderDate?,
    val key: String,
    val confidence: Float,
)

/** Finds reminder suggestions in a note's paragraphs. Pure Kotlin, on-device only. */
object ReminderDetector {
    private val REMIND_ME = Regex("(?i)^\\s*(?:please\\s+)?(?:remind\\s+me|reminder|todo|to-do|to do)\\s*(?:to|about|that|of|:|-)?\\s+|(?<![\\p{L}])remind\\s+me\\s+(?:to|about|that|of)\\s+")
    private val ACTION = Regex(
        "(?i)(?<![\\p{L}])(?:deadline|due|meeting|meet|call|ring|pay|submit|send|email|mail|buy|book|renew|appointment|interview|exam|test|" +
            "birthday|anniversary|visit|pick\\s+up|collect|drop|return|finish|complete|review|prepare|bring|order|cancel|apply|register|" +
            "file|reply|follow\\s+up|check|schedule|attend|flight|train|bus|doctor|dentist|bill|rent|emi|fee|fees|recharge|class|" +
            "lecture|presentation|demo|standup|stand-up|sync|deliver|launch|release|ship|task|reminder|remind|party|dinner|lunch|" +
            "workshop|webinar|event|talk|session|practice|gym|medicine|pills?|vaccin\\w*|checkup|check-up|start|join|catch\\s+up|deploy)(?![\\p{L}])",
    )
    private val PAST_TENSE = Regex("(?i)(?<![\\p{L}])(?:went|was|were|did|met|called|paid|submitted|finished|completed|visited|sent|bought|attended|happened|ago)(?![\\p{L}])")

    fun detect(noteId: String, doc: NoteDocument, now: ZonedDateTime): List<DetectedCandidate> {
        val out = ArrayList<DetectedCandidate>()
        for (b in doc.blocks) {
            if (b !is TextBlock) continue
            candidate(noteId, b, now)?.let { out += it }
        }
        return out
    }

    fun candidate(noteId: String, b: TextBlock, now: ZonedDateTime): DetectedCandidate? {
        val text = b.text.trim()
        if (text.length < 3 || text.length > 280) return null
        if (b.list == ListKind.CHECK && b.checked) return null
        if (NaturalDateParser.hasPastReference(text) || PAST_TENSE.containsMatchIn(text)) return null
        val remind = REMIND_ME.find(text)
        val parsedRaw = NaturalDateParser.parse(text, now)
        val parsed = parsedRaw?.takeIf { p ->
            p.confidence >= 0.5f && (if (p.allDay) !p.date.isBefore(now.toLocalDate()) else p.dueAt >= now.toInstant().toEpochMilli())
        }
        if (parsedRaw != null && parsed == null && remind == null) return null
        val words = text.split(Regex("\\s+")).size
        val isTask = b.list == ListKind.CHECK
        val ok = when {
            remind != null -> true
            parsed == null -> false
            isTask -> true
            ACTION.containsMatchIn(NaturalDateParser.stripSpans(text, parsed.spans)) -> true
            // No action word: only short lines with a clear time ("Ravi 6pm tomorrow").
            parsed.time != null && parsed.confidence >= 0.8f && words <= 8 -> true
            else -> false
        }
        if (!ok) return null
        var title = if (parsed != null) NaturalDateParser.stripSpans(text, parsed.spans) else text
        if (remind != null) title = title.replace(REMIND_ME, " ")
        title = cleanTitle(title)
        if (title.isBlank() || title.none { it.isLetterOrDigit() }) return null
        val conf = when {
            remind != null -> 0.9f
            isTask -> maxOf(parsed!!.confidence, 0.8f)
            else -> parsed!!.confidence
        }
        return DetectedCandidate(
            blockId = b.id, title = title,
            sourceText = parsed?.phrase(text) ?: remind!!.value.trim(),
            lineText = text, parsed = parsed, key = detectionKey(noteId, b.id, text), confidence = conf,
        )
    }

    fun cleanTitle(s: String): String {
        val t = NaturalDateParser.tidy(s.replace(REMIND_ME, " ").replace(Regex("^[\\s•*\\-–]+"), ""))
        return t.replaceFirstChar { it.uppercaseChar() }
    }

    fun normalise(text: String): String = text.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** Stable key of a detected line: note + paragraph + normalised text. */
    fun detectionKey(noteId: String, blockId: String, text: String): String {
        val md = MessageDigest.getInstance("SHA-256").digest("$noteId|$blockId|${normalise(text)}".toByteArray())
        return md.take(16).joinToString("") { "%02x".format(it) }
    }
}

/** Repeats, notification times, list sections and labels — pure and time-zone aware. */
object ReminderRules {
    const val ALL_DAY_HOUR = 9

    /** When the notification for [r] should fire (snooze wins; all-day ones at 9:00), or null for undated reminders. */
    fun fireAt(r: ReminderEntity, zone: ZoneId = ZoneId.systemDefault()): Long? {
        r.snoozedUntil?.let { return it }
        val due = r.dueAt ?: return null
        return if (r.allDay) localDate(due, zone).atTime(ALL_DAY_HOUR, 0).atZone(zone).toInstant().toEpochMilli() else due
    }

    fun localDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** The next occurrence after the current one: advances at least once, then until it is in the future. */
    fun nextOccurrence(dueAt: Long, allDay: Boolean, repeat: ReminderRepeat, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long? {
        if (repeat == ReminderRepeat.NONE) return null
        var t = Instant.ofEpochMilli(dueAt).atZone(zone)
        val anchorDay = t.dayOfMonth
        val now = Instant.ofEpochMilli(nowMillis).atZone(zone)
        fun step(z: ZonedDateTime): ZonedDateTime = when (repeat) {
            ReminderRepeat.DAILY -> z.plusDays(1)
            ReminderRepeat.WEEKDAYS -> { var n = z.plusDays(1); while (n.dayOfWeek == DayOfWeek.SATURDAY || n.dayOfWeek == DayOfWeek.SUNDAY) n = n.plusDays(1); n }
            ReminderRepeat.WEEKLY -> z.plusWeeks(1)
            ReminderRepeat.MONTHLY -> z.plusMonths(1).let { n -> n.withDayOfMonth(anchorDay.coerceAtMost(n.toLocalDate().lengthOfMonth())) }
            ReminderRepeat.YEARLY -> z.plusYears(1)
            ReminderRepeat.NONE -> z
        }
        t = step(t)
        var guard = 0
        while (guard++ < 5000) {
            val future = if (allDay) !t.toLocalDate().isBefore(now.toLocalDate()) else t.isAfter(now)
            if (future) break
            t = step(t)
        }
        return t.toInstant().toEpochMilli()
    }

    enum class Section(val title: String) { OVERDUE("Overdue"), TODAY("Today"), TOMORROW("Tomorrow"), THIS_WEEK("This Week"), LATER("Later"), NO_DATE("No Date") }

    fun isOverdue(r: ReminderEntity, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val due = r.dueAt ?: return false
        return if (r.allDay) localDate(due, zone).isBefore(localDate(nowMillis, zone)) else due < nowMillis
    }

    fun section(r: ReminderEntity, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Section {
        val due = r.dueAt ?: return Section.NO_DATE
        if (isOverdue(r, nowMillis, zone)) return Section.OVERDUE
        val today = localDate(nowMillis, zone)
        val d = localDate(due, zone)
        return when {
            d == today -> Section.TODAY
            d == today.plusDays(1) -> Section.TOMORROW
            d.isBefore(today.plusDays(7)) -> Section.THIS_WEEK
            else -> Section.LATER
        }
    }

    /** Active and due today or overdue (the badge count). */
    fun isDueToday(r: ReminderEntity, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val due = r.dueAt ?: return false
        return !localDate(due, zone).isAfter(localDate(nowMillis, zone))
    }

    fun repeatLabel(r: ReminderRepeat): String = when (r) {
        ReminderRepeat.NONE -> "Never"; ReminderRepeat.DAILY -> "Daily"; ReminderRepeat.WEEKDAYS -> "Weekdays"
        ReminderRepeat.WEEKLY -> "Weekly"; ReminderRepeat.MONTHLY -> "Monthly"; ReminderRepeat.YEARLY -> "Yearly"
    }

    fun timeLabel(t: LocalTime, is24h: Boolean, locale: Locale = Locale.getDefault()): String =
        t.format(DateTimeFormatter.ofPattern(if (is24h) "HH:mm" else "h:mm a", locale)).replace("am", "AM").replace("pm", "PM")

    /** "Today", "Tomorrow, 5:00 PM", "Friday, 9:00 AM", "25 Dec, 9:00 AM", "3 Jan 2028". */
    fun dueLabel(dueAt: Long, allDay: Boolean, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault(), is24h: Boolean = false, locale: Locale = Locale.getDefault()): String {
        val z = Instant.ofEpochMilli(dueAt).atZone(zone)
        val today = localDate(nowMillis, zone)
        val d = z.toLocalDate()
        val day = when {
            d == today -> "Today"
            d == today.plusDays(1) -> "Tomorrow"
            d == today.minusDays(1) -> "Yesterday"
            d.isAfter(today) && d.isBefore(today.plusDays(7)) -> d.format(DateTimeFormatter.ofPattern("EEEE", locale))
            d.year == today.year -> d.format(DateTimeFormatter.ofPattern("d MMM", locale))
            else -> d.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
        }
        return if (allDay) day else "$day, ${timeLabel(z.toLocalTime(), is24h, locale)}"
    }

    /** Short chip text: "Tomorrow 5 PM", "Today", "Fri 9:30 AM". */
    fun shortLabel(dueAt: Long, allDay: Boolean, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault(), is24h: Boolean = false, locale: Locale = Locale.getDefault()): String {
        val z = Instant.ofEpochMilli(dueAt).atZone(zone)
        val today = localDate(nowMillis, zone)
        val d = z.toLocalDate()
        val day = when {
            d == today -> "Today"
            d == today.plusDays(1) -> "Tomorrow"
            d.isAfter(today) && d.isBefore(today.plusDays(7)) -> d.format(DateTimeFormatter.ofPattern("EEE", locale))
            d.year == today.year -> d.format(DateTimeFormatter.ofPattern("d MMM", locale))
            else -> d.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale))
        }
        if (allDay) return day
        val t = z.toLocalTime()
        val time = if (is24h) timeLabel(t, true, locale) else {
            val h = if (t.hour % 12 == 0) 12 else t.hour % 12
            (if (t.minute == 0) "$h" else "$h:%02d".format(t.minute)) + if (t.hour < 12) " AM" else " PM"
        }
        return "$day $time"
    }

    fun minutesFrom(nowMillis: Long, minutes: Long) = nowMillis + minutes * 60_000L

    /** 9:00 tomorrow. */
    fun tomorrowMorning(nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
        localDate(nowMillis, zone).plusDays(1).atTime(ALL_DAY_HOUR, 0).atZone(zone).toInstant().toEpochMilli()

    fun startOfDay(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()) = date.atStartOfDay(zone).toInstant().toEpochMilli()

}
