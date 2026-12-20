package company.kunj.orangenotes.features.noteslist

import company.kunj.orangenotes.core.data.NoteFilter
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.SortBy
import company.kunj.orangenotes.core.data.SortDirection
import company.kunj.orangenotes.features.noteslist.logic.DateGrouping
import company.kunj.orangenotes.features.noteslist.logic.DateSection
import company.kunj.orangenotes.features.noteslist.logic.NoteDateFormat
import company.kunj.orangenotes.features.noteslist.logic.NoteListLogic
import company.kunj.orangenotes.features.noteslist.logic.TagSelection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.Month
import java.time.ZoneId
import java.util.Locale

class NoteListLogicTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2026, 12, 20, 15, 30)

    private fun note(id: String, updated: Long, created: Long = updated, pinned: Boolean = false, tags: String = "", title: String = id) =
        NoteSummary(id, "system-notes", title, "", created, updated, pinned, false, null, tags, "", 0, 0, false, null)

    @Test fun sectionsFollowIosBuckets() {
        fun s(ms: Long) = DateGrouping.sectionFor(ms, now, zone)
        assertEquals(DateSection.Today, s(at(2026, 12, 20, 0, 1)))
        assertEquals(DateSection.Today, s(now + 5_000))
        assertEquals(DateSection.Yesterday, s(at(2026, 12, 19, 23, 59)))
        assertEquals(DateSection.Previous7Days, s(at(2026, 12, 18)))
        assertEquals(DateSection.Previous7Days, s(at(2026, 12, 13)))
        assertEquals(DateSection.Previous30Days, s(at(2026, 12, 12)))
        assertEquals(DateSection.Previous30Days, s(at(2026, 11, 20)))
        assertEquals(DateSection.MonthOfYear(Month.NOVEMBER), s(at(2026, 11, 19)))
        assertEquals(DateSection.MonthOfYear(Month.JANUARY), s(at(2026, 1, 1)))
        assertEquals(DateSection.Year(2025), s(at(2025, 12, 31)))
    }

    @Test fun sectionLabelsMatchIos() {
        assertEquals("Previous 7 Days", DateSection.Previous7Days.label)
        assertEquals("Previous 30 Days", DateSection.Previous30Days.label)
        assertEquals("October", DateSection.MonthOfYear(Month.OCTOBER).label)
        assertEquals("2024", DateSection.Year(2024).label)
    }

    @Test fun earlyJanuaryPutsLastYearInYearSection() {
        val jan = at(2027, 1, 3)
        assertEquals(DateSection.Previous30Days, DateGrouping.sectionFor(at(2026, 12, 20), jan, zone))
        assertEquals(DateSection.Year(2026), DateGrouping.sectionFor(at(2026, 11, 1), jan, zone))
    }

    @Test fun buildSectionsSeparatesPinnedAndGroupsByDate() {
        val notes = listOf(
            note("a", at(2026, 12, 20, 9)), note("p", at(2026, 12, 19), pinned = true), note("b", at(2026, 12, 19)),
            note("c", at(2026, 12, 15)), note("d", at(2026, 10, 2)), note("e", at(2024, 5, 5)),
        )
        val s = NoteListLogic.buildSections(notes, SortBy.DATE_EDITED, true, now, zone)
        assertEquals(listOf("p"), s.pinned.map { it.id })
        assertEquals(listOf("Today", "Yesterday", "Previous 7 Days", "October", "2024"), s.groups.map { it.header })
        assertEquals(6, s.total)
        assertEquals(listOf("p", "a", "b", "c", "d", "e"), s.all.map { it.id })
    }

    @Test fun groupingUsesCreatedDateWhenSortedByCreated() {
        val n = note("a", updated = at(2026, 12, 20), created = at(2025, 3, 1))
        assertEquals("2025", NoteListLogic.buildSections(listOf(n), SortBy.DATE_CREATED, true, now, zone).groups.single().header)
        assertEquals("Today", NoteListLogic.buildSections(listOf(n), SortBy.DATE_EDITED, true, now, zone).groups.single().header)
    }

    @Test fun titleSortAndGroupingOffGiveOneFlatGroup() {
        val notes = listOf(note("a", at(2026, 12, 20)), note("b", at(2024, 1, 1)))
        val byTitle = NoteListLogic.buildSections(notes, SortBy.TITLE, true, now, zone)
        assertEquals(1, byTitle.groups.size); assertNull(byTitle.groups[0].header)
        val off = NoteListLogic.buildSections(notes + note("p", now, pinned = true), SortBy.DATE_EDITED, false, now, zone)
        assertEquals("Notes", off.groups.single().header)
        val deleted = NoteListLogic.buildSections(listOf(note("p", now, pinned = true)), SortBy.DATE_EDITED, false, now, zone, separatePinned = false)
        assertTrue(deleted.pinned.isEmpty()); assertEquals(1, deleted.total)
    }

    @Test fun reversedOrderKeepsSectionOrderOfTheList() {
        val notes = listOf(note("old", at(2024, 1, 1)), note("new", at(2026, 12, 20)))
        assertEquals(listOf("2024", "Today"), NoteListLogic.buildSections(notes, SortBy.DATE_EDITED, true, now, zone).groups.map { it.header })
    }

    @Test fun countAndSortLabels() {
        assertEquals("No Notes", NoteListLogic.countLabel(0)); assertEquals("1 Note", NoteListLogic.countLabel(1)); assertEquals("42 Notes", NoteListLogic.countLabel(42))
        assertEquals("Newest First", NoteListLogic.directionLabel(SortBy.DATE_EDITED, SortDirection.DEFAULT))
        assertEquals("Oldest First", NoteListLogic.directionLabel(SortBy.DATE_CREATED, SortDirection.REVERSED))
        assertEquals("Ascending", NoteListLogic.directionLabel(SortBy.TITLE, SortDirection.DEFAULT))
        assertEquals("Descending", NoteListLogic.directionLabel(SortBy.TITLE, SortDirection.REVERSED))
    }

    @Test fun prefsKeyAndFolderLine() {
        assertEquals("FOLDER:x", NoteListLogic.prefsKey(NoteFilter.Folder("x")))
        assertEquals("SMART:s", NoteListLogic.prefsKey(NoteFilter.Smart("s")))
        assertEquals("TAGS", NoteListLogic.prefsKey(NoteFilter.Tags(listOf("a"))))
        assertFalse(NoteListLogic.showsFolderLine(NoteFilter.Folder("x")))
        assertTrue(NoteListLogic.showsFolderLine(NoteFilter.All))
        assertTrue(NoteListLogic.showsFolderLine(NoteFilter.Tags(emptyList())))
        assertFalse(NoteListLogic.showsFolderLine(NoteFilter.RecentlyDeleted))
    }

    @Test fun rowDateLikeIos() {
        fun f(ms: Long, h24: Boolean = true) = NoteDateFormat.rowDate(ms, now, zone, Locale.US, h24)
        assertEquals("10:42", f(at(2026, 12, 20, 10, 42)))
        assertEquals("10:42 AM", f(at(2026, 12, 20, 10, 42), h24 = false))
        assertEquals("Yesterday", f(at(2026, 12, 19, 23, 0)))
        assertEquals("Thursday", f(at(2026, 12, 17)))
        assertEquals("Monday", f(at(2026, 12, 14)))
        assertEquals("12/13/26", f(at(2026, 12, 13)))
        assertEquals("5/5/24", f(at(2024, 5, 5)))
    }

    @Test fun daysRemainingCountsDownFromThirty() {
        val day = 86_400_000L
        assertEquals(30, NoteDateFormat.daysRemaining(now, now))
        assertEquals("30 days", NoteDateFormat.daysRemainingLabel(now - day + 1, now))
        assertEquals("29 days", NoteDateFormat.daysRemainingLabel(now - day, now))
        assertEquals("1 day", NoteDateFormat.daysRemainingLabel(now - 29 * day, now))
        assertEquals("Less than a day", NoteDateFormat.daysRemainingLabel(now - 31 * day, now))
    }

    @Test fun tagSelectionCyclesAndFilters() {
        var s = TagSelection(listOf("work"))
        assertEquals("#work", s.title); assertEquals("#work", s.composeText)
        assertEquals(TagSelection.State.INCLUDED, s.stateOf("WORK"))
        s = s.cycle("ideas")
        assertEquals(listOf("work", "ideas"), s.included); assertEquals("Tags", s.title); assertEquals("#work #ideas", s.composeText)
        s = s.cycle("Work")
        assertEquals(TagSelection.State.EXCLUDED, s.stateOf("work")); assertEquals(listOf("ideas"), s.toFilter().names)
        val notes = listOf(note("a", now, tags = ",ideas,"), note("b", now, tags = ",ideas,WORK,"))
        assertEquals(listOf("a"), s.apply(notes).map { it.id })
        s = s.cycle("work")
        assertEquals(TagSelection.State.OFF, s.stateOf("work")); assertEquals(2, s.apply(notes).size)
        assertTrue(s.clear().isAllTags); assertEquals("All Tags", s.clear().title)
    }
}
