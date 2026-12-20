package company.kunj.orangenotes.features.widget

import company.kunj.orangenotes.core.data.NoteEntity
import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TextBlock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/** One row of the Folder widget. */
data class WidgetNoteRow(
    val id: String, val title: String, val date: String, val snippet: String, val locked: Boolean,
    val thumbnailAttachmentId: String? = null,
    val pinned: Boolean = false,
)

enum class WidgetLineKind { TEXT, HEADING, BULLET, NUMBER, CHECK, QUOTE, DIVIDER, ATTACHMENT, TABLE }

/** One rendered line of the Note widget. [marker] is the bullet / number text for list lines. */
data class WidgetLine(val kind: WidgetLineKind, val text: String, val checked: Boolean = false, val indent: Int = 0, val marker: String = "")

/** What the single-Note widget shows. */
data class WidgetNoteContent(
    val id: String, val title: String, val body: String, val date: String, val locked: Boolean,
    val lines: List<WidgetLine> = emptyList(),
    val thumbnailAttachmentId: String? = null,
)

/** Pure mapping from notes to what widgets display. Locked notes never expose content. */
object WidgetMapper {
    const val UNTITLED = "New Note"
    const val LOCKED_TEXT = "Locked"
    const val NO_TEXT = "No additional text"

    /** iOS list dates: a time for today, "Yesterday", the weekday within the last week, otherwise a short date. */
    fun dateLabel(timeMs: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
        val t = Instant.ofEpochMilli(timeMs).atZone(zone)
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        val day: LocalDate = t.toLocalDate()
        return when {
            day == today -> DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(t)
            day == today.minusDays(1) -> "Yesterday"
            day.isAfter(today.minusDays(7)) && day.isBefore(today) -> day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale).format(t)
        }
    }

    fun row(n: NoteSummary, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): WidgetNoteRow =
        WidgetNoteRow(
            id = n.id,
            title = n.title.trim().ifEmpty { UNTITLED },
            date = dateLabel(n.updatedAt, nowMs, zone, locale),
            // Belt and braces: the repository already blanks the snippet of locked notes.
            snippet = if (n.locked) LOCKED_TEXT else n.snippet.trim().ifEmpty { NO_TEXT },
            locked = n.locked,
            thumbnailAttachmentId = if (n.locked) null else n.thumbnailAttachmentId,
            pinned = n.pinned,
        )

    /** Most recently edited first (pinned notes lead, as in the app), deleted notes dropped, at most [limit]. */
    fun rows(notes: List<NoteSummary>, limit: Int, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): List<WidgetNoteRow> =
        notes.asSequence().filter { it.deletedAt == null }
            .sortedWith(compareByDescending<NoteSummary> { it.pinned }.thenByDescending { it.updatedAt })
            .take(limit.coerceAtLeast(0)).map { row(it, nowMs, zone, locale) }.toList()

    /** The body of a note as plain lines (title line removed), list markers included. Never called for locked notes. */
    fun bodyText(doc: NoteDocument, maxChars: Int = 600): String {
        val lines = ArrayList<String>()
        var number = 0
        for (b in doc.blocks) {
            when (b) {
                is TextBlock -> {
                    number = if (b.list == ListKind.NUMBER) number + 1 else 0
                    val marker = when (b.list) {
                        ListKind.NONE -> ""
                        ListKind.BULLET -> "• "
                        ListKind.DASH -> "– "
                        ListKind.NUMBER -> "$number. "
                        ListKind.CHECK -> if (b.checked) "☑ " else "☐ "
                    }
                    if (b.text.isNotBlank() || b.list != ListKind.NONE) lines += "  ".repeat(b.indent.coerceIn(0, 3)) + marker + b.text.trim()
                }
                is TableBlock -> b.rows.forEach { r -> lines += r.joinToString("  |  ") { it.text.trim() } }
                is AttachmentBlock -> lines += "[Attachment]"
                is DividerBlock -> lines += "———"
            }
        }
        // The first non-blank line is the title, which the widget shows separately.
        val body = lines.dropWhile { it.isBlank() }.drop(1).joinToString("\n").trim('\n')
        return if (body.length > maxChars) body.take(maxChars).trimEnd() + "…" else body
    }

    /** Content for the Note widget, or null when the note is gone / in Recently Deleted. */
    fun noteContent(n: NoteEntity?, nowMs: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): WidgetNoteContent? {
        if (n == null || n.deletedAt != null) return null
        val title = n.title.trim().ifEmpty { UNTITLED }
        val date = dateLabel(n.updatedAt, nowMs, zone, locale)
        // A locked note's contentJson is ciphertext: never decode or show it.
        if (n.locked) return WidgetNoteContent(n.id, title, "This note is locked.", date, locked = true)
        val doc = NoteDocument.decode(n.contentJson)
        return WidgetNoteContent(
            n.id, title, bodyText(doc).ifEmpty { NO_TEXT }, date, locked = false,
            lines = bodyLines(doc), thumbnailAttachmentId = n.thumbnailAttachmentId,
        )
    }

    /** The body of a note as structured lines for the Note widget (title removed). Never called for locked notes. */
    fun bodyLines(doc: NoteDocument, max: Int = 30): List<WidgetLine> {
        val out = ArrayList<WidgetLine>()
        var number = 0
        var titleSkipped = false
        for (b in doc.blocks) {
            if (out.size >= max) break
            when (b) {
                is TextBlock -> {
                    number = if (b.list == ListKind.NUMBER) number + 1 else 0
                    if (!titleSkipped) { if (b.text.isNotBlank()) titleSkipped = true; continue }
                    val indent = b.indent.coerceIn(0, 3)
                    val text = b.text.trim()
                    out += when {
                        b.list == ListKind.CHECK -> WidgetLine(WidgetLineKind.CHECK, text, b.checked, indent)
                        b.list == ListKind.BULLET -> WidgetLine(WidgetLineKind.BULLET, text, indent = indent, marker = if (indent % 2 == 0) "•" else "◦")
                        b.list == ListKind.DASH -> WidgetLine(WidgetLineKind.BULLET, text, indent = indent, marker = "–")
                        b.list == ListKind.NUMBER -> WidgetLine(WidgetLineKind.NUMBER, text, indent = indent, marker = "$number.")
                        text.isEmpty() -> continue
                        b.quote -> WidgetLine(WidgetLineKind.QUOTE, text, indent = indent)
                        b.style == ParagraphStyle.HEADING || b.style == ParagraphStyle.SUBHEADING || b.style == ParagraphStyle.TITLE -> WidgetLine(WidgetLineKind.HEADING, text)
                        else -> WidgetLine(WidgetLineKind.TEXT, text, indent = indent)
                    }
                }
                is TableBlock -> if (titleSkipped) b.rows.take(4).forEach { r -> out += WidgetLine(WidgetLineKind.TABLE, r.joinToString("  ·  ") { it.text.trim() }) }
                is AttachmentBlock -> if (titleSkipped) out += WidgetLine(WidgetLineKind.ATTACHMENT, "Attachment")
                is DividerBlock -> if (titleSkipped) out += WidgetLine(WidgetLineKind.DIVIDER, "")
            }
        }
        return out
    }
}
