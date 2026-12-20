package company.kunj.orangenotes.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/** New stable id for notes, folders, blocks and attachments (sync-ready). */
fun newId(): String = UUID.randomUUID().toString()

enum class ParagraphStyle { TITLE, HEADING, SUBHEADING, BODY, MONOSPACED }

enum class ListKind { NONE, BULLET, DASH, NUMBER, CHECK }

enum class SpanType { BOLD, ITALIC, UNDERLINE, STRIKE, HIGHLIGHT, LINK }

/**
 * Inline formatting over [start, end) of a paragraph's text.
 * [arg]: HIGHLIGHT -> one of [HighlightColors] names; LINK -> a URL, or "orangenotes://note/<noteId>" for note links.
 */
@Serializable
data class Span(val start: Int, val end: Int, val type: SpanType, val arg: String? = null)

object HighlightColors { val names = listOf("purple", "pink", "orange", "mint", "blue") }

const val NOTE_LINK_PREFIX = "orangenotes://note/"

@Serializable
sealed interface Block { val id: String }

@Serializable
@SerialName("p")
data class TextBlock(
    override val id: String = newId(),
    val text: String = "",
    val spans: List<Span> = emptyList(),
    val style: ParagraphStyle = ParagraphStyle.BODY,
    val list: ListKind = ListKind.NONE,
    val checked: Boolean = false,
    /** List / paragraph indent level, 0..MAX_INDENT. */
    val indent: Int = 0,
    val quote: Boolean = false,
    /** For HEADING/SUBHEADING/TITLE: the section under it is collapsed. */
    val collapsed: Boolean = false,
) : Block

@Serializable
data class TableCell(val text: String = "", val spans: List<Span> = emptyList())

@Serializable
@SerialName("table")
data class TableBlock(
    override val id: String = newId(),
    val rows: List<List<TableCell>> = List(2) { List(2) { TableCell() } },
) : Block

@Serializable
@SerialName("att")
data class AttachmentBlock(
    override val id: String = newId(),
    val attachmentId: String,
    /** Apple Notes "View as": large (inline preview) or small (compact chip). */
    val large: Boolean = true,
) : Block

/** Horizontal divider line (iOS 27 "Insert Divider Line"). */
@Serializable
@SerialName("hr")
data class DividerBlock(override val id: String = newId()) : Block

@Serializable
data class NoteDocument(val blocks: List<Block> = emptyList(), val version: Int = 1) {
    companion object {
        const val MAX_INDENT = 6
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = false; classDiscriminator = "t" }
        fun decode(s: String): NoteDocument =
            if (s.isBlank()) NoteDocument() else runCatching { json.decodeFromString<NoteDocument>(s) }.getOrElse { NoteDocument() }
        fun empty(firstStyle: ParagraphStyle = ParagraphStyle.TITLE) = NoteDocument(listOf(TextBlock(style = firstStyle)))
    }
    fun encode(): String = json.encodeToString(serializer(), this)
}

/** Everything the list / search / smart folders need, derived from the document on every save. */
data class DerivedNoteInfo(
    val title: String,
    val snippet: String,
    val plainText: String,
    val tags: List<String>,
    val checkedCount: Int,
    val uncheckedCount: Int,
    val attachmentIds: List<String>,
    val hasTable: Boolean,
)

object DocumentText {
    private val tagRegex = Regex("(?<![\\p{L}\\p{N}_#])#([\\p{L}\\p{N}_-]{1,64})")

    fun tagsIn(text: String): List<String> = tagRegex.findAll(text).map { it.groupValues[1] }.toList()

    fun derive(doc: NoteDocument): DerivedNoteInfo {
        val lines = ArrayList<String>()
        var checked = 0; var unchecked = 0; var hasTable = false
        val atts = ArrayList<String>()
        for (b in doc.blocks) when (b) {
            is TextBlock -> {
                lines += b.text
                if (b.list == ListKind.CHECK) { if (b.checked) checked++ else unchecked++ }
            }
            is TableBlock -> { hasTable = true; b.rows.forEach { r -> lines += r.joinToString(" ") { it.text } } }
            is AttachmentBlock -> atts += b.attachmentId
            is DividerBlock -> {}
        }
        val nonBlank = lines.map { it.trim() }.filter { it.isNotEmpty() }
        val title = nonBlank.firstOrNull()?.take(200) ?: ""
        val snippet = nonBlank.drop(1).firstOrNull()?.take(200) ?: ""
        val plain = lines.joinToString("\n")
        val tags = tagsIn(plain).distinctBy { it.lowercase() }
        return DerivedNoteInfo(title, snippet, plain, tags, checked, unchecked, atts, hasTable)
    }
}
