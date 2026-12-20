package company.kunj.orangenotes.features.integration

import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TextBlock

/** One shared stream (content:// or file:// uri as a string so this stays plain Kotlin). */
data class SharedItem(val uri: String, val mimeType: String = "", val displayName: String = "")

/** What another app handed us through the share sheet / text-selection menu, already pulled out of the Intent. */
data class SharedContent(val text: String = "", val subject: String = "", val items: List<SharedItem> = emptyList()) {
    val isEmpty: Boolean get() = text.isBlank() && subject.isBlank() && items.isEmpty()
}

/** Pure mapping from shared content to note blocks. */
object ShareMapper {
    private val urlRegex = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"']+""")
    private const val TRAILING = ".,;:!?)]}>'\""

    /** Builds [SharedContent] from the raw parts of an ACTION_SEND / SEND_MULTIPLE / PROCESS_TEXT intent. */
    fun fromParts(text: CharSequence?, subject: CharSequence?, processText: CharSequence?, items: List<SharedItem>): SharedContent {
        val body = (processText ?: text)?.toString()?.replace("\r\n", "\n")?.replace('\r', '\n')?.trim('\n', ' ', '\t').orEmpty()
        val subj = subject?.toString()?.trim().orEmpty()
        // Browsers send the page title as the subject and the URL as the text; a subject repeated inside the text is noise.
        return SharedContent(body, if (subj.isNotEmpty() && body.contains(subj)) "" else subj, items.filter { it.uri.isNotBlank() }.distinctBy { it.uri })
    }

    fun kindFor(mimeType: String, displayName: String = ""): AttachmentKind {
        val mime = mimeType.lowercase()
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return when {
            mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp") -> AttachmentKind.IMAGE
            mime.startsWith("video/") || ext in setOf("mp4", "mov", "mkv", "webm", "3gp") -> AttachmentKind.VIDEO
            mime.startsWith("audio/") || ext in setOf("m4a", "mp3", "wav", "ogg", "aac", "flac", "opus") -> AttachmentKind.AUDIO
            else -> AttachmentKind.FILE
        }
    }

    /** LINK spans for every URL in [text]; "www." links get an https:// target. Trailing punctuation is left out. */
    fun linkSpans(text: String): List<Span> = urlRegex.findAll(text).mapNotNull { m ->
        var end = m.range.last + 1
        while (end > m.range.first && text[end - 1] in TRAILING) {
            // Keep a closing bracket that balances one inside the URL (…/Foo_(bar)).
            if (text[end - 1] == ')' && text.substring(m.range.first, end).count { it == '(' } >= text.substring(m.range.first, end).count { it == ')' }) break
            end--
        }
        val url = text.substring(m.range.first, end)
        if (url.length < 5 || !url.contains('.')) null
        else Span(m.range.first, end, SpanType.LINK, if (url.startsWith("www.", ignoreCase = true)) "https://$url" else url)
    }.toList()

    /** The paragraphs for the typed [comment], the subject and the shared text, in that order. No title styling. */
    fun paragraphs(content: SharedContent, comment: String): List<String> {
        val out = ArrayList<String>()
        comment.trim().takeIf { it.isNotEmpty() }?.let { out += it.split('\n') }
        content.subject.takeIf { it.isNotBlank() }?.let { out += it }
        content.text.takeIf { it.isNotBlank() }?.let { out += it.split('\n') }
        return out.map { it.trimEnd() }
    }

    /**
     * Blocks to store. [attachmentIds] are the already-imported attachments, in order.
     * For a new note the first paragraph takes [firstStyle] ("New Notes Start With"); appended content is all body text.
     */
    fun buildBlocks(content: SharedContent, comment: String, attachmentIds: List<String>, newNote: Boolean, firstStyle: ParagraphStyle = ParagraphStyle.TITLE): List<Block> {
        val lines = paragraphs(content, comment)
        val blocks = ArrayList<Block>()
        var first = newNote
        for (line in lines) {
            if (first && line.isBlank()) continue
            blocks += TextBlock(text = line, spans = linkSpans(line), style = if (first) firstStyle else ParagraphStyle.BODY)
            first = false
        }
        // A new note always starts with a text paragraph so it has somewhere to type a title.
        if (newNote && blocks.isEmpty()) blocks += TextBlock(style = firstStyle)
        attachmentIds.forEach { blocks += AttachmentBlock(attachmentId = it) }
        return blocks
    }

    /** [doc] with [blocks] added at the end; trailing empty paragraphs of the existing note are dropped first. */
    fun append(doc: NoteDocument, blocks: List<Block>): NoteDocument {
        if (blocks.isEmpty()) return doc
        val kept = doc.blocks.dropLastWhile { it is TextBlock && it.text.isBlank() && doc.blocks.size > 1 && it !== doc.blocks.first() }
        return doc.copy(blocks = kept + blocks)
    }

    /** One-line description of what is being saved, for the share sheet preview. */
    fun summary(content: SharedContent): String {
        val n = content.items.size
        val files = when {
            n == 0 -> ""
            n == 1 -> content.items[0].displayName.ifBlank {
                when (kindFor(content.items[0].mimeType)) { AttachmentKind.IMAGE -> "1 Photo"; AttachmentKind.VIDEO -> "1 Video"; AttachmentKind.AUDIO -> "1 Recording"; else -> "1 File" }
            }
            content.items.all { kindFor(it.mimeType, it.displayName) == AttachmentKind.IMAGE } -> "$n Photos"
            else -> "$n Items"
        }
        val text = content.text.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
        return listOf(content.subject, text, files).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Nothing to save" }
    }
}
