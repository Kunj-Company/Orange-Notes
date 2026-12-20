package company.kunj.orangenotes.features.reminders

import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderRepeat
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class ReminderLogicTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, zone)
    private val nowMs = now.toInstant().toEpochMilli()
    private fun ms(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant().toEpochMilli()

    private fun cand(text: String, list: ListKind = ListKind.NONE, checked: Boolean = false) =
        ReminderDetector.candidate("note", TextBlock(id = "b", text = text, list = list, checked = checked), now)

    @Test fun checklistItemWithDate() {
        val c = cand("Buy milk tomorrow", ListKind.CHECK)!!
        assertEquals("Buy milk", c.title)
        assertEquals("tomorrow", c.sourceText)
        assertTrue(c.parsed!!.allDay)
    }

    @Test fun checkedChecklistItemIsIgnored() = assertNull(cand("Buy milk tomorrow", ListKind.CHECK, checked = true))

    @Test fun actionLineWithDateAndTime() {
        val c = cand("Dentist appointment on Friday at 4pm")!!
        assertEquals("Dentist appointment", c.title)
        assertEquals(ms("2026-12-18T16:00"), c.parsed!!.dueAt)
    }

    @Test fun remindMeWithoutDate() {
        val c = cand("Remind me to call Ravi about the invoice")!!
        assertEquals("Call Ravi about the invoice", c.title)
        assertNull(c.parsed)
    }

    @Test fun remindMeWithDate() {
        val c = cand("remind me to renew passport by 25/12")!!
        assertEquals("Renew passport", c.title)
        assertEquals(ms("2026-12-25T00:00"), c.parsed!!.dueAt)
    }

    @Test fun indianUsage() {
        assertEquals("Pay electricity bill", cand("Pay electricity bill by 5th")!!.title)
        assertEquals("Submit assignment", cand("Submit assignment tmrw 5pm")!!.title)
        assertEquals("Last date for fee payment", cand("Last date for fee payment 25 Dec")!!.title)
    }

    @Test fun pastTenseIsIgnored() {
        assertNull(cand("Went to the dentist on Monday"))
        assertNull(cand("Called the bank yesterday"))
        assertNull(cand("Meeting was at 3pm"))
    }

    @Test fun pastDateIsIgnored() = assertNull(cand("Pay rent 1/12/2026"))
    @Test fun passedTimeTodayIsIgnored() = assertNull(cand("Standup today at 9am"))
    @Test fun proseWithoutActionOrTimeIsIgnored() = assertNull(cand("The weather on Friday looked nice"))
    @Test fun shortTimedLineWithoutAction() = assertEquals("Ravi", cand("Ravi tomorrow 6pm")!!.title)
    @Test fun dateOnlyLineHasNoTitle() = assertNull(cand("Tomorrow"))
    @Test fun noDateNoAction() = assertNull(cand("Milk, eggs, bread"))
    @Test fun falsePositiveQuantities() = assertNull(cand("Buy 1.5 litres of milk for 3 people"))

    @Test fun detectWholeDocumentOnePerBlock() {
        val doc = NoteDocument(listOf(
            TextBlock(id = "t", text = "Plans", style = ParagraphStyle.TITLE),
            TextBlock(id = "a", text = "Buy milk tomorrow", list = ListKind.CHECK),
            TextBlock(id = "b", text = "Call dentist on Friday at 4pm"),
            TextBlock(id = "c", text = "Random thoughts"),
        ))
        val cs = ReminderDetector.detect("n1", doc, now)
        assertEquals(listOf("a", "b"), cs.map { it.blockId })
    }

    @Test fun detectionKeyIsStableAndTextSensitive() {
        val k1 = ReminderDetector.detectionKey("n", "b", "Call mom  tomorrow!")
        assertEquals(k1, ReminderDetector.detectionKey("n", "b", "call mom tomorrow"))
        assertNotEquals(k1, ReminderDetector.detectionKey("n", "b", "call mom friday"))
        assertNotEquals(k1, ReminderDetector.detectionKey("n", "c", "call mom tomorrow"))
    }

    // ---------------------------------------------------------------- rules

    private fun r(due: Long?, allDay: Boolean = false, repeat: ReminderRepeat = ReminderRepeat.NONE, snooze: Long? = null) =
        ReminderEntity("x", "t", dueAt = due, allDay = allDay, repeat = repeat, snoozedUntil = snooze, createdAt = 0, updatedAt = 0)

    @Test fun fireAtAllDayIsNineAm() = assertEquals(ms("2026-12-17T09:00"), ReminderRules.fireAt(r(ms("2026-12-17T00:00"), allDay = true), zone))
    @Test fun fireAtSnoozeWins() = assertEquals(123L, ReminderRules.fireAt(r(ms("2026-12-17T10:00"), snooze = 123L), zone))
    @Test fun fireAtNoDate() = assertNull(ReminderRules.fireAt(r(null), zone))

    @Test fun nextOccurrences() {
        val d = ms("2026-12-16T08:00")
        assertEquals(ms("2026-12-17T08:00"), ReminderRules.nextOccurrence(d, false, ReminderRepeat.DAILY, nowMs, zone))
        assertEquals(ms("2026-12-23T08:00"), ReminderRules.nextOccurrence(d, false, ReminderRepeat.WEEKLY, nowMs, zone))
        assertEquals(ms("2027-01-16T08:00"), ReminderRules.nextOccurrence(d, false, ReminderRepeat.MONTHLY, nowMs, zone))
        assertEquals(ms("2027-12-16T08:00"), ReminderRules.nextOccurrence(d, false, ReminderRepeat.YEARLY, nowMs, zone))
        // Friday -> Monday for weekdays.
        assertEquals(ms("2026-12-21T08:00"), ReminderRules.nextOccurrence(ms("2026-12-18T08:00"), false, ReminderRepeat.WEEKDAYS, nowMs, zone))
        // Long overdue daily reminder catches up to the future.
        assertEquals(ms("2026-12-17T08:00"), ReminderRules.nextOccurrence(ms("2026-12-01T08:00"), false, ReminderRepeat.DAILY, nowMs, zone))
        // Monthly on the 31st stays on month ends.
        assertEquals(ms("2027-02-28T00:00"), ReminderRules.nextOccurrence(ms("2027-01-31T00:00"), true, ReminderRepeat.MONTHLY, nowMs, zone))
        assertNull(ReminderRules.nextOccurrence(d, false, ReminderRepeat.NONE, nowMs, zone))
    }

    @Test fun sections() {
        assertEquals(ReminderRules.Section.OVERDUE, ReminderRules.section(r(ms("2026-12-16T09:00")), nowMs, zone))
        assertEquals(ReminderRules.Section.TODAY, ReminderRules.section(r(ms("2026-12-16T00:00"), allDay = true), nowMs, zone))
        assertEquals(ReminderRules.Section.TODAY, ReminderRules.section(r(ms("2026-12-16T18:00")), nowMs, zone))
        assertEquals(ReminderRules.Section.TOMORROW, ReminderRules.section(r(ms("2026-12-17T18:00")), nowMs, zone))
        assertEquals(ReminderRules.Section.THIS_WEEK, ReminderRules.section(r(ms("2026-12-20T18:00")), nowMs, zone))
        assertEquals(ReminderRules.Section.LATER, ReminderRules.section(r(ms("2027-01-20T18:00")), nowMs, zone))
        assertEquals(ReminderRules.Section.NO_DATE, ReminderRules.section(r(null), nowMs, zone))
        assertEquals(ReminderRules.Section.OVERDUE, ReminderRules.section(r(ms("2026-12-15T00:00"), allDay = true), nowMs, zone))
    }

    @Test fun labels() {
        val l = Locale.UK
        assertEquals("Today", ReminderRules.dueLabel(ms("2026-12-16T00:00"), true, nowMs, zone, locale = l))
        assertEquals("Tomorrow, 5:00 PM", ReminderRules.dueLabel(ms("2026-12-17T17:00"), false, nowMs, zone, locale = l))
        assertEquals("Friday, 9:30 AM", ReminderRules.dueLabel(ms("2026-12-18T09:30"), false, nowMs, zone, locale = l))
        assertEquals("25 Jan", ReminderRules.dueLabel(ms("2027-01-25T00:00"), true, nowMs, zone, locale = l).let { if (it == "25 Jan 2027") "25 Jan" else it })
        assertEquals("Tomorrow, 17:00", ReminderRules.dueLabel(ms("2026-12-17T17:00"), false, nowMs, zone, is24h = true, locale = l))
        assertEquals("Tomorrow 5 PM", ReminderRules.shortLabel(ms("2026-12-17T17:00"), false, nowMs, zone, locale = l))
        assertEquals("Fri 9:30 AM", ReminderRules.shortLabel(ms("2026-12-18T09:30"), false, nowMs, zone, locale = l))
    }

    @Test fun dueTodayCountsOverdue() {
        assertTrue(ReminderRules.isDueToday(r(ms("2026-12-10T09:00")), nowMs, zone))
        assertTrue(ReminderRules.isDueToday(r(ms("2026-12-16T23:00")), nowMs, zone))
        assertTrue(!ReminderRules.isDueToday(r(ms("2026-12-17T09:00")), nowMs, zone))
    }

    @Test fun smartListFilters() {
        val all = listOf(
            r(ms("2026-12-16T18:00")).copy(id = "today"),
            r(ms("2026-12-20T18:00")).copy(id = "later", flagged = true),
            r(null).copy(id = "nodate"),
            r(ms("2026-12-16T08:00")).copy(id = "done", state = ReminderState.DONE, completedAt = 5),
            r(ms("2026-12-16T08:00")).copy(id = "sugg", state = ReminderState.SUGGESTED),
        )
        assertEquals(listOf("today"), filterFor(SmartList.TODAY, all, nowMs, zone).map { it.id })
        assertEquals(listOf("today", "later"), filterFor(SmartList.SCHEDULED, all, nowMs, zone).map { it.id })
        assertEquals(listOf("today", "later", "nodate"), filterFor(SmartList.ALL, all, nowMs, zone).map { it.id })
        assertEquals(listOf("later"), filterFor(SmartList.FLAGGED, all, nowMs, zone).map { it.id })
        assertEquals(listOf("done"), filterFor(SmartList.COMPLETED, all, nowMs, zone).map { it.id })
    }

    @Test fun draftRoundTrip() {
        val e = r(ms("2026-12-17T17:30")).copy(title = "Call", repeat = ReminderRepeat.WEEKLY, flagged = true)
        val d = ReminderDraft.of(e, zone)
        assertTrue(d.hasDate && d.hasTime)
        assertEquals(ms("2026-12-17T17:30"), d.dueAt(zone))
        val off = d.copy(hasDate = false).applyTo(e)
        assertNull(off.dueAt); assertEquals(ReminderRepeat.NONE, off.repeat)
        assertNotNull(ReminderDraft.of(r(ms("2026-12-17T00:00"), allDay = true), zone).takeIf { it.hasDate && !it.hasTime })
    }
}
