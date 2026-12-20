package company.kunj.orangenotes.features.export

import android.content.Context
import company.kunj.orangenotes.core.model.NoteDocument

/** CONTRACT for "Send a Copy" / export / print. noteId's document is loaded inside (caller ensures unlocked). */
object NoteExport {
    /** Markdown text of a document (also used by "Copy as Markdown"). */
    fun toMarkdown(doc: NoteDocument): String = MarkdownWriter.write(doc)
    /** Plain text of a document. */
    fun toPlainText(doc: NoteDocument): String = PlainTextWriter.write(doc)
    /** Parses pasted Markdown into blocks (headings, lists, checklists, bold/italic, quotes, tables, links). */
    fun fromMarkdown(markdown: String): NoteDocument = MarkdownParser.parse(markdown)
    /** Android share sheet with the note as text (+ its attachments). */
    suspend fun shareNote(context: Context, noteId: String) = ExportActions.shareNote(context, noteId)
    /** Shares "<title>.md", or "<title>.zip" (Markdown + Attachments/ folder) when the note has attachments. */
    suspend fun exportMarkdownFile(context: Context, noteId: String) = ExportActions.exportMarkdown(context, noteId)
    /** Renders the note to a paginated A4 PDF and opens the share sheet (Save to Files / Drive / send). */
    suspend fun exportPdf(context: Context, noteId: String) = ExportActions.exportPdf(context, noteId)
    /** System print dialog. Needs an Activity context; otherwise falls back to [exportPdf]. */
    suspend fun print(context: Context, noteId: String) = ExportActions.print(context, noteId)
}
