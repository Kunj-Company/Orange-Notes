package company.kunj.orangenotes.features.export

import android.content.Context
import company.kunj.orangenotes.core.model.NoteDocument

/** CONTRACT for "Send a Copy" / export / print. STUBS. noteId's document is loaded inside (caller ensures unlocked). */
object NoteExport {
    /** Markdown text of a document (also used by "Copy as Markdown"). */
    fun toMarkdown(doc: NoteDocument): String = ""
    /** Plain text of a document. */
    fun toPlainText(doc: NoteDocument): String = ""
    /** Parses pasted Markdown into blocks (headings, lists, checklists, bold/italic, quotes, tables, links). */
    fun fromMarkdown(markdown: String): NoteDocument = NoteDocument()
    /** Android share sheet with the note as text (+ image attachments). */
    suspend fun shareNote(context: Context, noteId: String) {}
    suspend fun exportMarkdownFile(context: Context, noteId: String) {}
    suspend fun exportPdf(context: Context, noteId: String) {}
    suspend fun print(context: Context, noteId: String) {}
}
