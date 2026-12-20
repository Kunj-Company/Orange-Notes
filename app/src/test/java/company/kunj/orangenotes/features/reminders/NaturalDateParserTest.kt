package company.kunj.orangenotes.features.reminders

import company.kunj.orangenotes.core.data.ReminderRepeat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Pure JVM tests. "Now" is Wednesday 16 December 2026, 10:00 in India. */
class NaturalDateParserTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = ZonedDateTime.of(2026, 12, 16, 10, 0, 0, 0, zone)

    private fun p(s: String): ParsedReminderDate = NaturalDateParser.parse(s, now) ?: throw AssertionError("no date found in \"$s\"")
    private fun none(s: String) = assertNull("expected no date in \"$s\"", NaturalDateParser.parse(s, now))

    private fun at(s: String, expected: String, repeat: ReminderRepeat = ReminderRepeat.NONE) {
        val r = p(s)
        assertFalse("\"$s\" should have a time", r.allDay)
        assertEquals("\"$s\"", LocalDateTime.parse(expected), NaturalDateParser.localDateTime(r.dueAt, zone))
        assertEquals("\"$s\" repeat", repeat, r.repeat)
    }

    private fun day(s: String, expected: String, repeat: ReminderRepeat = ReminderRepeat.NONE) {
        val r = p(s)
        assertTrue("\"$s\" should be all-day", r.allDay)
        assertEquals("\"$s\"", LocalDate.parse(expected), r.date)
        assertEquals("\"$s\" midnight", LocalDate.parse(expected).atStartOfDay(zone).toInstant().toEpochMilli(), r.dueAt)
        assertEquals("\"$s\" repeat", repeat, r.repeat)
    }

    // ---------------------------------------------------------------- relative days & parts of day
    @Test fun tomorrowAt5() = at("tomorrow at 5", "2026-12-17T17:00")
    @Test fun tmrw5pm() = at("tmrw 5pm", "2026-12-17T17:00")
    @Test fun tonight() = at("tonight", "2026-12-16T20:00")
    @Test fun tonightAt9() = at("tonight at 9", "2026-12-16T21:00")
    @Test fun thisEvening() = at("this evening", "2026-12-16T18:00")
    @Test fun tomorrowMorning() = at("tomorrow morning", "2026-12-17T09:00")
    @Test fun tomorrowEveningAt7() = at("tomorrow evening at 7", "2026-12-17T19:00")
    @Test fun tomorrowNoon() = at("tomorrow noon", "2026-12-17T12:00")
    @Test fun dayAfterTomorrow() = day("day after tomorrow", "2026-12-18")
    @Test fun tomorrowAllDay() = day("tomorrow", "2026-12-17")
    @Test fun today() = day("today", "2026-12-16")
    @Test fun eod() = at("eod", "2026-12-16T18:00")

    // ---------------------------------------------------------------- weekdays
    @Test fun nextMonday() = day("next Monday", "2026-12-21")
    @Test fun nextFridayIsNextWeek() = day("next Friday", "2026-12-25")
    @Test fun onFriday() = day("on Friday", "2026-12-18")
    @Test fun byFriday() = day("by Friday", "2026-12-18")
    @Test fun friday6pm() = at("Friday 6pm", "2026-12-18T18:00")
    @Test fun sameWeekdayLaterToday() = at("Wednesday at 11am", "2026-12-16T11:00")
    @Test fun sameWeekdayPassedGoesToNextWeek() = at("Wednesday at 9am", "2026-12-23T09:00")
    @Test fun bareSameWeekdayIsNextWeek() = day("on Wednesday", "2026-12-23")
    @Test fun abbreviationWithTime() = at("sat 10am", "2026-12-19T10:00")
    @Test fun abbreviationWithPreposition() = day("by sat", "2026-12-19")
    @Test fun thisWeekend() = day("this weekend", "2026-12-19")
    @Test fun nextWeekend() = day("next weekend", "2026-12-26")
    @Test fun nextWeek() = day("next week", "2026-12-21")
    @Test fun nextMonth() = day("next month", "2027-01-01")
    @Test fun endOfMonth() = day("end of month", "2026-12-31")
    @Test fun byEndOfTheMonth() = day("by the end of the month", "2026-12-31")

    // ---------------------------------------------------------------- durations
    @Test fun in2Hours() = at("in 2 hours", "2026-12-16T12:00")
    @Test fun in30Minutes() = at("in 30 minutes", "2026-12-16T10:30")
    @Test fun inHalfAnHour() = at("in half an hour", "2026-12-16T10:30")
    @Test fun in3Days() = day("in 3 days", "2026-12-19")
    @Test fun after2Weeks() = day("after 2 weeks", "2026-12-30")
    @Test fun inAWeek() = day("in a week", "2026-12-23")

    // ---------------------------------------------------------------- times
    @Test fun at930PassedAmFlipsToPm() = at("at 9:30", "2026-12-16T21:30")
    @Test fun nineThirtyAmPassedRollsToTomorrow() = at("9.30am", "2026-12-17T09:30")
    @Test fun noon() = at("noon", "2026-12-16T12:00")
    @Test fun midnight() = at("midnight", "2026-12-17T00:00")
    @Test fun meetingAt3() = at("Meeting at 3", "2026-12-16T15:00")
    @Test fun at8PassedBecomesEvening() = at("at 8", "2026-12-16T20:00")
    @Test fun fiveThirtyIsPm() = at("5:30", "2026-12-16T17:30")
    @Test fun twentyFourHour() = at("17:00", "2026-12-16T17:00")
    @Test fun twentyFourHourPassedRolls() = at("09:15", "2026-12-17T09:15")
    @Test fun oClock() = at("4 o'clock", "2026-12-16T16:00")
    @Test fun pmWithDots() = at("call at 7 p.m.", "2026-12-16T19:00")

    // ---------------------------------------------------------------- absolute dates (day-first)
    @Test fun dayMonth() = day("25 Dec", "2026-12-25")
    @Test fun dayOrdinalMonth() = day("25th December", "2026-12-25")
    @Test fun monthDayYear() = day("Dec 25th 2026", "2026-12-25")
    @Test fun slashDate() = day("25/12", "2026-12-25")
    @Test fun slashDateYear() = day("25/12/2026", "2026-12-25")
    @Test fun slashDateShortYear() = day("25/12/26", "2026-12-25")
    @Test fun dashDate() = day("25-12-2026", "2026-12-25")
    @Test fun dotDate() = day("05.01.2027", "2027-01-05")
    @Test fun pastDayMonthRollsToNextYear() = day("1 Jan", "2027-01-01")
    @Test fun monthDay() = day("Jan 5", "2027-01-05")
    @Test fun dayMonthFullYear() = day("5 March 2027", "2027-03-05")
    @Test fun ordinalDayOfMonth() = day("the 3rd", "2027-01-03")
    @Test fun onOrdinal() = day("Pay rent on 20th", "2026-12-20")
    @Test fun smallSlashDateWithPreposition() = day("on 10/1", "2027-01-10")
    @Test fun dateWithTime() = at("dec 31st at 11:59pm", "2026-12-31T23:59")
    @Test fun leapDay() = day("29 Feb 2028", "2028-02-29")

    // ---------------------------------------------------------------- repeats
    @Test fun everyMonday() = day("every Monday", "2026-12-21", ReminderRepeat.WEEKLY)
    @Test fun everyDayAt8() = at("every day at 8", "2026-12-17T08:00", ReminderRepeat.DAILY)
    @Test fun daily() = day("daily", "2026-12-16", ReminderRepeat.DAILY)
    @Test fun weekly() = day("weekly", "2026-12-16", ReminderRepeat.WEEKLY)
    @Test fun everyMonthOnThe1st() = day("every month on the 1st", "2027-01-01", ReminderRepeat.MONTHLY)
    @Test fun firstOfEveryMonth() = day("on the 1st of every month", "2027-01-01", ReminderRepeat.MONTHLY)
    @Test fun monthlyOnThe15th() = day("monthly on the 15th", "2027-01-15", ReminderRepeat.MONTHLY)
    @Test fun everyYear() = day("every year", "2026-12-16", ReminderRepeat.YEARLY)
    @Test fun everyWeekday() = day("every weekday", "2026-12-16", ReminderRepeat.WEEKDAYS)
    @Test fun everyFridayAt5pm() = at("every Friday at 5pm", "2026-12-18T17:00", ReminderRepeat.WEEKLY)
    @Test fun everyNight() = at("every night", "2026-12-16T20:00", ReminderRepeat.DAILY)
    @Test fun everyMorningPassedStartsTomorrow() = at("every morning", "2026-12-17T09:00", ReminderRepeat.DAILY)

    // ---------------------------------------------------------------- spans and titles
    @Test fun callMomSpansAndTitle() {
        val s = "Call mom tomorrow at 5pm"
        val r = p(s)
        assertEquals("tomorrow at 5pm", r.phrase(s))
        assertEquals("Call mom", NaturalDateParser.stripSpans(s, r.spans))
    }

    @Test fun separatedDateAndTimeMerge() {
        val s = "Call mom tomorrow about the trip at 5pm"
        val r = p(s)
        assertEquals(LocalDateTime.parse("2026-12-17T17:00"), NaturalDateParser.localDateTime(r.dueAt, zone))
        assertEquals(2, r.spans.size)
        assertEquals("Call mom about the trip", NaturalDateParser.stripSpans(s, r.spans))
    }

    @Test fun prepositionsLeaveWithThePhrase() {
        val s = "Submit report by Friday"
        assertEquals("Submit report", NaturalDateParser.stripSpans(s, p(s).spans))
        val s2 = "Pay rent on 25 Dec."
        assertEquals("Pay rent", NaturalDateParser.stripSpans(s2, p(s2).spans))
    }

    @Test fun confidenceIsHigherWithDateAndTime() {
        assertTrue(p("tomorrow").confidence >= 0.85f)
        assertTrue(p("tomorrow at 5pm").confidence > p("tomorrow").confidence)
        assertTrue(p("at 5").confidence < 0.7f)
    }

    // ---------------------------------------------------------------- false positives
    @Test fun mayAsVerb() = none("You may need 2 litres")
    @Test fun decimalQuantity() = none("Add 1.5 litres of water")
    @Test fun peopleCount() = none("Table for 3 people")
    @Test fun possessiveWeekday() = none("Read Monday's notes")
    @Test fun versionNumber() = none("Version 2.3.1 released")
    @Test fun price() = none("Costs Rs 450.50")
    @Test fun fraction() = none("Mix 1/2 cup flour")
    @Test fun twentyFourSeven() = none("Support 24/7")
    @Test fun satAsVerb() = none("We sat on the sofa")
    @Test fun sunAsNoun() = none("The sun is bright")
    @Test fun ordinalFloor() = none("Office on the 3rd floor")
    @Test fun distance() = none("Turn at 5 km")
    @Test fun aspectRatio() = none("Ratio 16:9 screen")
    @Test fun inAMinute() = none("back in a minute")
    @Test fun marchAsVerb() = none("We march on")
    @Test fun plainText() = none("Groceries and things to pack")
    @Test fun lastMondayIsPast() {
        none("Met him last Monday")
        assertTrue(NaturalDateParser.hasPastReference("Met him last Monday"))
    }
    @Test fun yesterdayIsPast() = assertTrue(NaturalDateParser.hasPastReference("Called her yesterday"))
    @Test fun agoIsPast() = assertTrue(NaturalDateParser.hasPastReference("Paid 3 days ago"))
    @Test fun futureIsNotPast() = assertFalse(NaturalDateParser.hasPastReference("Pay tomorrow"))

    @Test fun differentZone() {
        val ny = ZonedDateTime.of(2026, 12, 16, 22, 0, 0, 0, ZoneId.of("America/New_York"))
        val r = NaturalDateParser.parse("tomorrow 7am", ny)
        assertNotNull(r)
        assertEquals(ZonedDateTime.of(2026, 12, 17, 7, 0, 0, 0, ZoneId.of("America/New_York")).toInstant().toEpochMilli(), r!!.dueAt)
    }
}
