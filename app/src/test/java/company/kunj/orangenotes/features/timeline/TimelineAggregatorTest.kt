package company.kunj.orangenotes.features.timeline

import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.data.VersionReason
import company.kunj.orangenotes.core.data.VersionStamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class TimelineAggregatorTest {
    private val zone = ZoneOffset.UTC
    private val H = 3_600_000L
    private val D = 24 * H
    private val today = LocalDate.of(2026, 12, 21)
    private val t0 = today.atStartOfDay(zone).toInstant().toEpochMilli() // midnight today
    private val now = t0 + 15 * H

    private fun note(id: String, created: Long, updated: Long = created, locked: Boolean = false, folder: String = "system-notes", title: String = id) =
        NoteSummary(id, folder, title, "snippet of $id", created, updated, false, locked, null, "", "", 0, 0, false, null)

    @Test fun groupsByDayNewestFirstAndCollapsesEdits() {
        val n = note("a", t0 - 2 * D + 9 * H, t0 + 14 * H)
        val versions = listOf(
            VersionStamp("v1", "a", t0 + 10 * H, t0 + 9 * H, VersionReason.AUTO),
            VersionStamp("v2", "a", t0 + 12 * H, t0 + 11 * H, VersionReason.AUTO),
            VersionStamp("v3", "a", t0 + 13 * H, t0 + 11 * H, VersionReason.BEFORE_RESTORE),
        )
        val r = TimelineAggregator.aggregate(TimelineInput(listOf(n), versions), TimelineFilter.ALL, now, zone)
        assertEquals(listOf(today, today.minusDays(2)), r.days.map { it.date })
        val todays = r.days[0].events
        val edited = todays.single { it.kind == EventKind.EDITED }
        assertEquals(3, edited.count) // 9h, 11h, 14h
        assertEquals("Edited 3 times", TimelineAggregator.actionLabel(edited))
        assertEquals(1, todays.count { it.kind == EventKind.RESTORED })
        assertEquals(todays.sortedByDescending { it.time }, todays)
        assertEquals(EventKind.CREATED, r.days[1].events.single().kind)
        assertEquals(setOf(today, today.minusDays(2)), r.activeDays)
    }

    @Test fun lockedNotesHideContentAndDailyNotesAreMarked() {
        val locked = note("l", t0 + H, title = "Secret plans", locked = true)
        val daily = note("d", t0 + 2 * H, folder = DAILY_NOTES_FOLDER_ID)
        val rem = ReminderEntity("r", "Call bank", noteId = "l", dueAt = t0 + 3 * H, createdAt = t0, updatedAt = t0)
        val att = AttachmentEntity("x", "l", AttachmentKind.IMAGE, "f.jpg", createdAt = t0 + 4 * H)
        val r = TimelineAggregator.aggregate(TimelineInput(listOf(locked, daily), reminders = listOf(rem), attachments = listOf(att)), TimelineFilter.ALL, now, zone)
        val es = r.days.single().events
        assertTrue(es.none { it.title.contains("Secret") || it.title.contains("Call bank") || it.snippet.isNotEmpty() && it.locked })
        assertEquals(LOCKED_TITLE, es.single { it.noteId == "l" && it.kind == EventKind.CREATED }.title)
        assertTrue(es.none { it.kind == EventKind.ATTACHMENTS }) // attachments of locked notes are not shown
        assertEquals(EventKind.DAILY_NOTE, es.single { it.noteId == "d" }.kind)
    }

    @Test fun remindersAttachmentsAndFilters() {
        val n = note("a", t0 - 5 * D)
        val reminders = listOf(
            ReminderEntity("due", "Pay rent", dueAt = t0 + 8 * H, createdAt = t0 - D, updatedAt = t0 - D),
            ReminderEntity("future", "Later", dueAt = t0 + 3 * D, createdAt = t0, updatedAt = t0),
            ReminderEntity("done", "Done thing", state = ReminderState.DONE, completedAt = t0 - D + H, createdAt = t0 - 2 * D, updatedAt = t0 - D + H),
            ReminderEntity("sugg", "Maybe", state = ReminderState.SUGGESTED, dueAt = t0, createdAt = t0, updatedAt = t0),
        )
        val atts = (1..6).map { AttachmentEntity("p$it", "a", AttachmentKind.IMAGE, "p$it.jpg", createdAt = t0 - 5 * D + it * H) }
        val input = TimelineInput(listOf(n), reminders = reminders, attachments = atts)
        val rem = TimelineAggregator.aggregate(input, TimelineFilter.REMINDERS, now, zone)
        assertEquals(listOf("due", "done"), rem.days.flatMap { it.events }.map { it.reminderId })
        val at = TimelineAggregator.aggregate(input, TimelineFilter.ATTACHMENTS, now, zone).days.single().events.single()
        assertEquals(6, at.count); assertEquals("p6", at.attachmentIds.first())
        assertEquals("6 Photos added", TimelineAggregator.actionLabel(at))
        val notes = TimelineAggregator.aggregate(input, TimelineFilter.NOTES, now, zone)
        assertTrue(notes.days.flatMap { it.events }.all { it.kind == EventKind.CREATED })
    }

    @Test fun windowLimitsDaysButNotDots() {
        val notes = (0 until 400).map { note("n$it", t0 - it * D + H) }
        val r = TimelineAggregator.aggregate(TimelineInput(notes), TimelineFilter.ALL, now, zone, windowStart = today.minusDays(59))
        assertEquals(60, r.days.size)
        assertEquals(400, r.activeDays.size)
        assertTrue(r.hasEarlier)
        assertFalse(TimelineAggregator.aggregate(TimelineInput(notes), TimelineFilter.ALL, now, zone, null).hasEarlier)
    }

    @Test fun thousandsOfNotesStayFast() {
        val notes = (0 until 5000).map { note("n$it", t0 - (it % 700) * D + H, t0 - (it % 300) * D + 5 * H) }
        val versions = (0 until 20000).map { VersionStamp("v$it", "n${it % 5000}", t0 - (it % 500) * D, t0 - (it % 500) * D - H, VersionReason.AUTO) }
        val start = System.nanoTime()
        TimelineAggregator.aggregate(TimelineInput(notes, versions), TimelineFilter.ALL, now, zone, today.minusDays(59))
        val ms = (System.nanoTime() - start) / 1_000_000
        assertTrue("took $ms ms", ms < 2000)
    }
}
