package company.kunj.orangenotes.features.widget

import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class WidgetMapperTest {
    private val zone = ZoneId.of("UTC")
    private val locale = Locale.US
    private fun at(y: Int, mo: Int, d: Int, h: Int = 12, mi: Int = 0) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()
    private val now = at(2026, 12, 20, 15, 30) // a Sunday

    private fun note(id: String, title: String = id, snippet: String = "", updated: Long = now, locked: Boolean = false, pinned: Boolean = false, deleted: Long? = null) =
        NoteSummary(id, "f", title, snippet, updated, updated, pinned, locked, deleted, "", "", 0, 0, false, null)

    @Test fun dateLabels() {
        fun label(t: Long) = WidgetMapper.dateLabel(t, now, zone, locale)
        assertTrue(label(at(2026, 12, 20, 9, 5)).replace('\u202F', ' ').startsWith("9:05"))
        assertEquals("Yesterday", label(at(2026, 12, 19, 23, 59)))
        assertEquals("Friday", label(at(2026, 12, 18)))
        assertEquals("Monday", label(at(2026, 12, 14)))
        // A week ago and older: a short date, not a weekday.
        assertEquals("12/13/26", label(at(2026, 12, 13)))
        assertEquals("1/2/25", label(at(2025, 1, 2)))
    }

    @Test fun rowsAreNewestFirstPinnedLeadDeletedDroppedAndLimited() {
        val notes = listOf(
            note("old", updated = at(2026, 12, 1)),
            note("new", updated = at(2026, 12, 20, 10)),
            note("pinned", updated = at(2026, 11, 1), pinned = true),
            note("gone", updated = at(2026, 12, 20, 11), deleted = now),
            note("mid", updated = at(2026, 12, 10)),
        )
        assertEquals(listOf("pinned", "new", "mid", "old"), WidgetMapper.rows(notes, 10, now, zone, locale).map { it.id })
        assertEquals(listOf("pinned", "new"), WidgetMapper.rows(notes, 2, now, zone, locale).map { it.id })
        assertTrue(WidgetMapper.rows(notes, 0, now, zone, locale).isEmpty())
    }

    @Test fun rowTextFallbacks() {
        val r = WidgetMapper.row(note("a", title = "  ", snippet = " "), now, zone, locale)
        assertEquals("New Note", r.title); assertEquals("No additional text", r.snippet)
        val full = WidgetMapper.row(note("b", title = "Groceries", snippet = "milk, eggs"), now, zone, locale)
        assertEquals("Groceries", full.title); assertEquals("milk, eggs", full.snippet); assertFalse(full.locked)
    }

    @Test fun lockedRowsNeverShowASnippet() {
        // Even if a snippet somehow survived in the database, the widget must not show it.
        val r = WidgetMapper.row(note("s", title = "Passwords", snippet = "bank pin 1234", locked = true), now, zone, locale)
        assertTrue(r.locked); assertEquals("Passwords", r.title); assertEquals("Locked", r.snippet)
    }

    @Test fun bodyTextDropsTheTitleAndKeepsListMarkers() {
        val doc = NoteDocument(listOf(
            TextBlock(text = "Trip"), TextBlock(text = "Pack:"),
            TextBlock(text = "passport", list = ListKind.CHECK, checked = true), TextBlock(text = "charger", list = ListKind.CHECK),
            TextBlock(text = "one", list = ListKind.NUMBER), TextBlock(text = "two", list = ListKind.NUMBER),
            TextBlock(text = "nested", list = ListKind.BULLET, indent = 1),
            DividerBlock(), AttachmentBlock(attachmentId = "a1"),
        ))
        assertEquals("Pack:\n☑ passport\n☐ charger\n1. one\n2. two\n  • nested\n———\n[Attachment]", WidgetMapper.bodyText(doc))
        assertEquals("", WidgetMapper.bodyText(NoteDocument(listOf(TextBlock(text = "Only a title")))))
        assertTrue(WidgetMapper.bodyText(NoteDocument(listOf(TextBlock(text = "T"), TextBlock(text = "x".repeat(900)))), maxChars = 100).let { it.length == 101 && it.endsWith("…") })
    }

    @Test fun noteWidgetContent() {
        val doc = NoteDocument(listOf(TextBlock(text = "Ideas"), TextBlock(text = "first idea")))
        val open = NoteEntity(id = "n", title = "Ideas", contentJson = doc.encode(), createdAt = now, updatedAt = now)
        val c = WidgetMapper.noteContent(open, now, zone, locale)!!
        assertEquals("Ideas", c.title); assertEquals("first idea", c.body); assertFalse(c.locked)

        assertNull(WidgetMapper.noteContent(null, now, zone, locale))
        assertNull(WidgetMapper.noteContent(open.copy(deletedAt = now), now, zone, locale))
        assertEquals("No additional text", WidgetMapper.noteContent(open.copy(contentJson = NoteDocument(listOf(TextBlock(text = "Ideas"))).encode()), now, zone, locale)!!.body)
    }

    @Test fun lockedNoteWidgetNeverExposesContent() {
        // contentJson of a locked note is ciphertext; here it is even readable JSON to prove it is not decoded at all.
        val doc = NoteDocument(listOf(TextBlock(text = "Secret"), TextBlock(text = "the launch code")))
        val locked = NoteEntity(id = "n", title = "Secret", contentJson = doc.encode(), locked = true, createdAt = now, updatedAt = now)
        val c = WidgetMapper.noteContent(locked, now, zone, locale)!!
        assertTrue(c.locked); assertEquals("Secret", c.title)
        assertEquals("This note is locked.", c.body)
        assertFalse(c.body.contains("launch code"))
    }

}

class WidgetLinesTest {
    @org.junit.Test fun bodyLinesSkipTitleAndKeepStructure() {
        val doc = company.kunj.orangenotes.core.model.NoteDocument(listOf(
            company.kunj.orangenotes.core.model.TextBlock(text = "Trip"),
            company.kunj.orangenotes.core.model.TextBlock(text = "Pack", style = company.kunj.orangenotes.core.model.ParagraphStyle.HEADING),
            company.kunj.orangenotes.core.model.TextBlock(text = "jacket", list = company.kunj.orangenotes.core.model.ListKind.CHECK, checked = true),
            company.kunj.orangenotes.core.model.TextBlock(text = "one", list = company.kunj.orangenotes.core.model.ListKind.NUMBER),
            company.kunj.orangenotes.core.model.TextBlock(text = "two", list = company.kunj.orangenotes.core.model.ListKind.NUMBER),
            company.kunj.orangenotes.core.model.TextBlock(text = ""),
            company.kunj.orangenotes.core.model.DividerBlock(),
        ))
        val lines = WidgetMapper.bodyLines(doc)
        org.junit.Assert.assertEquals(
            listOf(WidgetLineKind.HEADING, WidgetLineKind.CHECK, WidgetLineKind.NUMBER, WidgetLineKind.NUMBER, WidgetLineKind.DIVIDER),
            lines.map { it.kind },
        )
        org.junit.Assert.assertTrue(lines[1].checked)
        org.junit.Assert.assertEquals(listOf("1.", "2."), lines.filter { it.kind == WidgetLineKind.NUMBER }.map { it.marker })
    }
}
