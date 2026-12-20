package company.kunj.orangenotes.features.versions

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** iOS-style day and time labels shared by Version History and the Timeline. Pure Kotlin. */
object DayLabels {
    fun date(t: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate = Instant.ofEpochMilli(t).atZone(zone).toLocalDate()

    /** "Today", "Yesterday", "Tomorrow", a weekday within the past week, else "December 3" / "December 3, 2024". */
    fun day(d: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String {
        val diff = today.toEpochDay() - d.toEpochDay()
        return when {
            diff == 0L -> "Today"
            diff == 1L -> "Yesterday"
            diff == -1L -> "Tomorrow"
            diff in 2..6 -> d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            d.year == today.year -> d.format(DateTimeFormatter.ofPattern("MMMM d", locale))
            else -> d.format(DateTimeFormatter.ofPattern("MMMM d, yyyy", locale))
        }
    }

    fun time(t: Long, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        Instant.ofEpochMilli(t).atZone(zone).format(DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale))

    /** "Today at 3:42 PM", "Monday at 09:10", "December 3 at 3:42 PM". */
    fun dayAndTime(t: Long, now: Long, use24Hour: Boolean, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        day(date(t, zone), date(now, zone), locale) + " at " + time(t, use24Hour, zone, locale)
}
