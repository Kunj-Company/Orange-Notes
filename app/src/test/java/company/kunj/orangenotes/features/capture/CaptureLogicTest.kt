package company.kunj.orangenotes.features.capture

import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.data.ReminderEntity
import company.kunj.orangenotes.core.data.ReminderState
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.attachments.AttachmentExtra
import company.kunj.orangenotes.features.widget.CaptureWidgetMapper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class CaptureLogicTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    @Test fun dailyNoteTitleAndDocument() {
        val date = LocalDate.of(2026, 12, 21)
        assertEquals("Monday, 21 December 2026", DailyNoteFormat.title(date, Locale.UK))
        val doc = DailyNoteFormat.document(date, Locale.UK)
        assertEquals(2, doc.blocks.size)
        assertEquals(ParagraphStyle.TITLE, (doc.blocks[0] as TextBlock).style)
        assertEquals("", (doc.blocks[1] as TextBlock).text)
        assertTrue("Monday, 21 December 2026" in DailyNoteFormat.candidateTitles(date, Locale.GERMANY))
    }

    @Test fun voiceNoteTitleAndParagraphs() {
        val t = at(2026, 12, 21, 9, 41)
        assertEquals("Voice Note, 21 Dec 2026 at 9:41", VoiceNoteFormat.title("", t, zone, Locale.UK))
        assertEquals("Buy milk", VoiceNoteFormat.title("buy milk", t, zone, Locale.UK))
        val long = VoiceNoteFormat.title("remember to call the bike shop about the gears and also book the train", t, zone, Locale.UK)
        assertTrue(long.endsWith("…")); assertTrue(long.length <= 50); assertTrue(long.startsWith("Remember to call"))
        val paras = VoiceNoteFormat.paragraphs(listOf("a".repeat(200), "b".repeat(100), "c"), target = 280)
        assertEquals(2, paras.size)
        val doc = VoiceNoteFormat.document("Title", "att1", listOf("hello there", "general kenobi"))
        assertEquals("att1", (doc.blocks[1] as AttachmentBlock).attachmentId)
        assertEquals("Hello there General kenobi", (doc.blocks[2] as TextBlock).text)
        assertEquals("", (VoiceNoteFormat.document("T", "a", emptyList()).blocks[2] as TextBlock).text)
    }

    @Test fun lockScreenNoteDocument() {
        assertNull(LockScreenNote.document("   \n  ", ParagraphStyle.TITLE))
        val d = LockScreenNote.document("\nGate code\n4521\n", ParagraphStyle.TITLE)!!
        assertEquals(listOf("Gate code", "4521"), d.blocks.map { (it as TextBlock).text })
        assertEquals(ParagraphStyle.TITLE, (d.blocks[0] as TextBlock).style)
        assertEquals(ParagraphStyle.BODY, (d.blocks[1] as TextBlock).style)
    }

    @Test fun ocrPolicy() {
        fun att(kind: AttachmentKind, extra: AttachmentExtra = AttachmentExtra()) = AttachmentEntity("a", "n", kind, "f", extraJson = extra.encode(), createdAt = 0)
        assertTrue(OcrPolicy.wants(att(AttachmentKind.IMAGE)))
        assertTrue(OcrPolicy.wants(att(AttachmentKind.SCAN)))
        assertFalse(OcrPolicy.wants(att(AttachmentKind.AUDIO)))
        assertFalse(OcrPolicy.wants(att(AttachmentKind.IMAGE, AttachmentExtra(ocrText = ""))))
        assertEquals("Line one\nLine two\n\nPage two", OcrPolicy.clean(listOf("  Line one \n Line two\n\n\n\n", "", "Page two")))
        // ocrText survives a round trip next to other fields.
        val e = AttachmentExtra.decode(AttachmentExtra(pageCount = 2, ocrText = "hi").encode())
        assertEquals("hi", e.ocrText); assertEquals(2, e.pageCount)
    }

    @Test fun remindersWidgetMapping() {
        val now = at(2026, 12, 21, 12)
        fun r(id: String, due: Long?, state: ReminderState = ReminderState.ACTIVE, allDay: Boolean = false) =
            ReminderEntity(id, "R $id", dueAt = due, allDay = allDay, state = state, createdAt = 0, updatedAt = 0)
        val list = listOf(
            r("later", at(2026, 12, 24, 10)),
            r("overdue", at(2026, 12, 20, 17)),
            r("done", at(2026, 12, 21, 8), ReminderState.DONE),
            r("today", at(2026, 12, 21, 18, 30)),
            r("nodate", null),
            r("allday", LocalDate.of(2026, 12, 21).atStartOfDay(zone).toInstant().toEpochMilli(), allDay = true),
            r("suggested", at(2026, 12, 21, 9), ReminderState.SUGGESTED),
        )
        val s = CaptureWidgetMapper.reminders(list, now, zone, Locale.US)
        assertEquals(listOf("overdue", "allday", "today", "later", "nodate"), s.rows.map { it.id })
        assertEquals(3, s.dueCount)
        assertEquals(5, s.total)
        assertTrue(s.rows[0].overdue); assertFalse(s.rows[1].overdue) // all-day today is not overdue at noon
        fun n(x: String) = x.replace('\u202F', ' ')
        assertEquals("Yesterday, 5:00 PM", n(s.rows[0].due))
        assertEquals("Today", s.rows[1].due)
        assertEquals("Today, 6:30 PM", n(s.rows[2].due))
        assertEquals("Thursday, 10:00 AM", n(s.rows[3].due))
        assertEquals("", s.rows[4].due)
        val today = CaptureWidgetMapper.today(LocalDate.of(2026, 12, 21), null, emptyList(), locale = Locale.UK)
        assertEquals("MONDAY", today.weekday); assertEquals("21", today.day); assertEquals("December", today.month)
    }
}
