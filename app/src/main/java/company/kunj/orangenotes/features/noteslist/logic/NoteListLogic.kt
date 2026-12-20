package company.kunj.orangenotes.features.noteslist.logic

import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.RECENTLY_DELETED_DAYS
import company.kunj.orangenotes.core.data.SortBy
import company.kunj.orangenotes.core.data.SortDirection
import java.time.Instant
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

/** The date buckets Apple Notes uses for "Group By Date", in display order. */
sealed interface DateSection {
    val label: String

    data object Today : DateSection { override val label = "Today" }
    data object Yesterday : DateSection { override val label = "Yesterday" }
    data object Previous7Days : DateSection { override val label = "Previous 7 Days" }
    data object Previous30Days : DateSection { override val label = "Previous 30 Days" }
    /** A month of the current year, older than 30 days. */
    data class MonthOfYear(val month: Month) : DateSection {
        override val label: String get() = month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    }
    data class Year(val year: Int) : DateSection { override val label: String get() = year.toString() }
}

object DateGrouping {
    private fun day(ms: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun sectionFor(timeMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): DateSection {
        val d = day(timeMs, zone)
        val today = day(nowMs, zone)
        val age = ChronoUnit.DAYS.between(d, today)
        return when {
            age <= 0 -> DateSection.Today
            age == 1L -> DateSection.Yesterday
            age <= 7 -> DateSection.Previous7Days
            age <= 30 -> DateSection.Previous30Days
            d.year == today.year -> DateSection.MonthOfYear(d.month)
            else -> DateSection.Year(d.year)
        }
    }

    /** Buckets [items] keeping their order; sections appear in the order their first item does. */
    fun <T> group(items: List<T>, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), time: (T) -> Long): List<Pair<DateSection, List<T>>> {
        val out = LinkedHashMap<DateSection, MutableList<T>>()
        for (i in items) out.getOrPut(sectionFor(time(i), nowMs, zone)) { ArrayList() } += i
        return out.map { it.key to it.value }
    }
}

/** One card of notes with an optional bold header above it. */
data class NoteGroup(val key: String, val header: String?, val notes: List<NoteSummary>)

data class NoteSections(val pinned: List<NoteSummary>, val groups: List<NoteGroup>) {
    val total: Int get() = pinned.size + groups.sumOf { it.notes.size }
    val all: List<NoteSummary> get() = pinned + groups.flatMap { it.notes }
}

object NoteListLogic {
    /** The timestamp a sort order groups and labels by. Title sort shows the edit date but has no date sections. */
    fun sortTime(n: NoteSummary, sortBy: SortBy): Long = if (sortBy == SortBy.DATE_CREATED) n.createdAt else n.updatedAt

    /**
     * Splits an already sorted list into the Pinned section and date sections.
     * [separatePinned] is false for Recently Deleted (nothing is pinned there).
     */
    fun buildSections(
        sorted: List<NoteSummary>,
        sortBy: SortBy,
        groupByDate: Boolean,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        separatePinned: Boolean = true,
    ): NoteSections {
        val pinned = if (separatePinned) sorted.filter { it.pinned } else emptyList()
        val rest = if (separatePinned) sorted.filter { !it.pinned } else sorted
        val groups = when {
            rest.isEmpty() -> emptyList()
            groupByDate && sortBy != SortBy.TITLE ->
                DateGrouping.group(rest, nowMs, zone) { sortTime(it, sortBy) }.map { (s, ns) -> NoteGroup(s.label, s.label, ns) }
            // iOS titles the remainder "Notes" only when a Pinned section sits above it.
            else -> listOf(NoteGroup("notes", if (pinned.isNotEmpty()) "Notes" else null, rest))
        }
        return NoteSections(pinned, groups)
    }

    fun countLabel(count: Int): String = when (count) { 0 -> "No Notes"; 1 -> "1 Note"; else -> "$count Notes" }

    fun directionLabel(sortBy: SortBy, dir: SortDirection): String = when {
        sortBy == SortBy.TITLE -> if (dir == SortDirection.DEFAULT) "Ascending" else "Descending"
        else -> if (dir == SortDirection.DEFAULT) "Newest First" else "Oldest First"
    }

    fun sortLabel(sortBy: SortBy): String = when (sortBy) {
        SortBy.DATE_EDITED -> "Date Edited"; SortBy.DATE_CREATED -> "Date Created"; SortBy.TITLE -> "Title"
    }

    /** Stable key for per-folder view options. */
    fun prefsKey(filter: NoteFilter): String = when (filter) {
        NoteFilter.All -> "ALL"
        is NoteFilter.Folder -> "FOLDER:${filter.folderId}"
        is NoteFilter.Tags -> "TAGS"
        is NoteFilter.Smart -> "SMART:${filter.folderId}"
        NoteFilter.RecentlyDeleted -> "DELETED"
    }

    /** Aggregate views show which folder each note lives in. */
    fun showsFolderLine(filter: NoteFilter): Boolean = when (filter) {
        is NoteFilter.Folder -> filter.includeSubfolders
        NoteFilter.RecentlyDeleted -> false
        else -> true
    }
}

object NoteDateFormat {
    private const val DAY_MS = 86_400_000L

    /** Row date like iOS: time for today, "Yesterday", weekday within the last week, otherwise a short date. */
    fun rowDate(
        timeMs: Long,
        nowMs: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
        use24Hour: Boolean = true,
    ): String {
        val t = Instant.ofEpochMilli(timeMs).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val age = ChronoUnit.DAYS.between(t.toLocalDate(), today)
        return when {
            age <= 0 -> DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale).format(t)
            age == 1L -> "Yesterday"
            age < 7 -> t.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale).format(t)
        }
    }

    /** Whole days left before a Recently Deleted note is purged (0 once it is due). */
    fun daysRemaining(deletedAtMs: Long, nowMs: Long): Int =
        (RECENTLY_DELETED_DAYS - ((nowMs - deletedAtMs).coerceAtLeast(0) / DAY_MS).toInt()).coerceIn(0, RECENTLY_DELETED_DAYS)

    fun daysRemainingLabel(deletedAtMs: Long, nowMs: Long): String = when (val d = daysRemaining(deletedAtMs, nowMs)) {
        0 -> "Less than a day"
        1 -> "1 day"
        else -> "$d days"
    }
}

/** Tag browser selection: tap cycles a chip off → included → excluded → off. */
data class TagSelection(val included: List<String> = emptyList(), val excluded: List<String> = emptyList(), val matchAll: Boolean = true) {
    enum class State { OFF, INCLUDED, EXCLUDED }

    private fun List<String>.has(t: String) = any { it.equals(t, true) }
    private fun List<String>.without(t: String) = filterNot { it.equals(t, true) }

    fun stateOf(tag: String): State = when {
        included.has(tag) -> State.INCLUDED
        excluded.has(tag) -> State.EXCLUDED
        else -> State.OFF
    }

    fun cycle(tag: String): TagSelection = when (stateOf(tag)) {
        State.OFF -> copy(included = included + tag)
        State.INCLUDED -> copy(included = included.without(tag), excluded = excluded + tag)
        State.EXCLUDED -> copy(excluded = excluded.without(tag))
    }

    val isAllTags: Boolean get() = included.isEmpty() && excluded.isEmpty()
    fun clear() = TagSelection(matchAll = matchAll)

    /** The repository filter for the included tags; exclusions are applied by [apply]. */
    fun toFilter(): NoteFilter.Tags = NoteFilter.Tags(included, matchAll)

    fun apply(notes: List<NoteSummary>): List<NoteSummary> =
        if (excluded.isEmpty()) notes else notes.filter { n -> n.tagList.none { excluded.has(it) } }

    val title: String get() = when {
        isAllTags -> "All Tags"
        included.size == 1 && excluded.isEmpty() -> "#${included[0]}"
        else -> "Tags"
    }

    /** Text pre-filled into a note composed from this view ("#work #ideas"). */
    val composeText: String get() = included.joinToString(" ") { "#$it" }
}
