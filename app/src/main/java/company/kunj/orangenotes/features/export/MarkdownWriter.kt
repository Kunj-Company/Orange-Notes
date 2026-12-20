package company.kunj.orangenotes.features.export

import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TextBlock

/** How an attachment block is referenced from exported text. [embed] = `![name](path)`, otherwise a plain link. */
data class AttachmentRef(val name: String, val path: String, val embed: Boolean)

/** Ordinals of numbered-list items, shared by the Markdown, plain-text and PDF exporters. */
internal object ListNumbering {
    /** For every block: its 1-based number when it is a NUMBER list item, else 0. */
    fun numbers(blocks: List<Block>): IntArray {
        val out = IntArray(blocks.size)
        val counters = IntArray(NoteDocument.MAX_INDENT + 2)
        blocks.forEachIndexed { i, b ->
            if (b !is TextBlock || b.list == ListKind.NONE) {
                counters.fill(0)
            } else {
                val level = b.indent.coerceIn(0, NoteDocument.MAX_INDENT)
                for (l in level + 1 until counters.size) counters[l] = 0
                if (b.list == ListKind.NUMBER) { counters[level]++; out[i] = counters[level] } else counters[level] = 0
            }
        }
        return out
    }
}

/** NoteDocument -> Markdown (CommonMark + GFM tables/task lists, `==highlight==`, `<u>`). Pure Kotlin. */
internal object MarkdownWriter {
    const val INDENT = "    "
    const val DEFAULT_HIGHLIGHT = "orange"

    fun write(doc: NoteDocument, attachment: (String) -> AttachmentRef? = { null }): String {
        val blocks = doc.blocks
        val numbers = ListNumbering.numbers(blocks)
        val out = StringBuilder()
        var prev: Block? = null
        var i = 0
        while (i < blocks.size) {
            val b = blocks[i]
            if (prev != null) out.append(if (tight(prev, b)) "\n" else "\n\n")
            when (b) {
                is TextBlock -> if (isFence(b)) {
                    var j = i
                    val lines = ArrayList<String>()
                    while (j < blocks.size) {
                        val n = blocks[j]
                        if (n !is TextBlock || !isFence(n) || n.quote != b.quote) break
                        lines += n.text.split('\n'); j++
                    }
                    var fence = "```"
                    while (lines.any { it.contains(fence) }) fence += "`"
                    val q = if (b.quote) "> " else ""
                    out.append(q).append(fence)
                    for (l in lines) out.append('\n').append(q).append(l)
                    out.append('\n').append(q).append(fence)
                    i = j - 1
                } else out.append(textLine(b, numbers[i]))
                is TableBlock -> out.append(table(b))
                is DividerBlock -> out.append("---")
                is AttachmentBlock -> {
                    val ref = attachment(b.attachmentId) ?: AttachmentRef("Attachment", "attachments/${b.attachmentId}", true)
                    out.append(if (ref.embed) "!" else "").append('[').append(escape(ref.name, emptySet(), false)).append("](").append(url(ref.path)).append(')')
                }
            }
            prev = blocks[i]
            i++
        }
        return out.toString()
    }

    private fun isFence(b: TextBlock) = b.style == ParagraphStyle.MONOSPACED && b.list == ListKind.NONE

    private fun tight(a: Block, b: Block): Boolean {
        if (a !is TextBlock || b !is TextBlock || isFence(a) || isFence(b)) return false
        return (a.list != ListKind.NONE && b.list != ListKind.NONE) || (a.quote && b.quote)
    }

    private fun textLine(b: TextBlock, number: Int): String {
        val sb = StringBuilder()
        if (b.quote) sb.append(if (b.text.isEmpty() && b.list == ListKind.NONE && !isHeading(b)) ">" else "> ")
        if (b.list != ListKind.NONE) {
            repeat(b.indent.coerceIn(0, NoteDocument.MAX_INDENT)) { sb.append(INDENT) }
            sb.append(
                when (b.list) {
                    ListKind.BULLET -> "- "
                    ListKind.DASH -> "+ "
                    ListKind.NUMBER -> "${number.coerceAtLeast(1)}. "
                    ListKind.CHECK -> if (b.checked) "- [x] " else "- [ ] "
                    ListKind.NONE -> ""
                }
            )
        }
        val body = inline(b.text, b.spans)
        when (b.style) {
            ParagraphStyle.TITLE -> sb.append("# ").append(body)
            ParagraphStyle.HEADING -> sb.append("## ").append(body)
            ParagraphStyle.SUBHEADING -> sb.append("### ").append(body)
            else -> sb.append(escapeLineStart(body))
        }
        return sb.toString().trimEnd(' ')
    }

    private fun isHeading(b: TextBlock) = b.style == ParagraphStyle.TITLE || b.style == ParagraphStyle.HEADING || b.style == ParagraphStyle.SUBHEADING

    private val lineStartMarker = Regex("^(#{1,6}(\\s|$)|[-+](\\s|$)|>|\\||(-\\s*){3,}$)")
    private val lineStartNumber = Regex("^(\\d{1,9})([.)])(\\s|$)")

    /** Stops body text from being read back as a heading / list / quote / divider / table. */
    internal fun escapeLineStart(s: String): String {
        lineStartNumber.find(s)?.let { m -> return m.groupValues[1] + "\\" + s.substring(m.groupValues[1].length) }
        return if (lineStartMarker.containsMatchIn(s)) "\\" + s else s
    }

    private fun table(t: TableBlock): String {
        val cols = t.rows.maxOfOrNull { it.size } ?: 0
        if (cols == 0) return ""
        val sb = StringBuilder()
        t.rows.forEachIndexed { r, row ->
            if (r > 0) sb.append('\n')
            sb.append('|')
            for (c in 0 until cols) {
                val cell = row.getOrNull(c)
                val s = if (cell == null) "" else inline(cell.text, cell.spans, inTable = true)
                sb.append(' ').append(s).append(if (s.isEmpty()) "|" else " |")
            }
            if (r == 0) { sb.append("\n|"); repeat(cols) { sb.append(" --- |") } }
        }
        return sb.toString()
    }

    private val order = listOf(SpanType.LINK, SpanType.BOLD, SpanType.ITALIC, SpanType.STRIKE, SpanType.UNDERLINE, SpanType.HIGHLIGHT)
    private fun rank(t: SpanType) = order.indexOf(t)

    /** Clamps, trims surrounding whitespace out of, and merges spans so the emitted markers are valid Markdown. */
    internal fun normalise(text: String, spans: List<Span>): List<Span> {
        val trimmed = spans.mapNotNull { s ->
            var a = s.start.coerceIn(0, text.length); var e = s.end.coerceIn(0, text.length)
            while (a < e && text[a].isWhitespace()) a++
            while (e > a && text[e - 1].isWhitespace()) e--
            if (e > a) s.copy(start = a, end = e) else null
        }.sortedWith(compareBy({ it.type }, { it.arg ?: "" }, { it.start }, { it.end }))
        val merged = ArrayList<Span>()
        for (s in trimmed) {
            val last = merged.lastOrNull()
            if (last != null && last.type == s.type && last.arg == s.arg && s.start <= last.end) {
                merged[merged.size - 1] = last.copy(end = maxOf(last.end, s.end))
            } else merged += s
        }
        return merged.sortedWith(compareBy({ it.start }, { -it.end }, { rank(it.type) }))
    }

    fun inline(text: String, spans: List<Span>, inTable: Boolean = false): String {
        val norm = normalise(text, spans)
        if (text.isEmpty()) return ""
        val boundaries = HashSet<Int>()
        norm.forEach { boundaries += it.start; boundaries += it.end }
        val sb = StringBuilder()
        for (pos in 0..text.length) {
            // close later-opened (inner) spans first, then open outer spans first
            norm.filter { it.end == pos }.sortedWith(compareBy({ -it.start }, { -rank(it.type) })).forEach { sb.append(close(it)) }
            norm.filter { it.start == pos }.sortedWith(compareBy({ -it.end }, { rank(it.type) })).forEach { sb.append(open(it)) }
            if (pos < text.length) appendEscaped(sb, text, pos, boundaries, inTable)
        }
        return sb.toString()
    }

    private fun open(s: Span): String = when (s.type) {
        SpanType.BOLD -> "**"
        SpanType.ITALIC -> "*"
        SpanType.STRIKE -> "~~"
        SpanType.UNDERLINE -> "<u>"
        SpanType.HIGHLIGHT -> if (s.arg == null || s.arg == DEFAULT_HIGHLIGHT) "==" else "<mark class=\"${s.arg}\">"
        SpanType.LINK -> "["
    }

    private fun close(s: Span): String = when (s.type) {
        SpanType.BOLD -> "**"
        SpanType.ITALIC -> "*"
        SpanType.STRIKE -> "~~"
        SpanType.UNDERLINE -> "</u>"
        SpanType.HIGHLIGHT -> if (s.arg == null || s.arg == DEFAULT_HIGHLIGHT) "==" else "</mark>"
        SpanType.LINK -> "](" + url(s.arg.orEmpty()) + ")"
    }

    internal fun url(u: String): String {
        var depth = 0; var balanced = true
        for (ch in u) { if (ch == '(') depth++ else if (ch == ')') { depth--; if (depth < 0) balanced = false } }
        val plain = balanced && depth == 0 && u.none { it.isWhitespace() || it == '<' || it == '>' } && u.isNotEmpty()
        return if (plain) u else "<" + u.replace("<", "%3C").replace(">", "%3E").replace("\n", "%0A") + ">"
    }

    private fun escape(text: String, boundaries: Set<Int>, inTable: Boolean): String {
        val sb = StringBuilder()
        for (i in text.indices) appendEscaped(sb, text, i, boundaries, inTable)
        return sb.toString()
    }

    private fun appendEscaped(sb: StringBuilder, text: String, i: Int, boundaries: Set<Int>, inTable: Boolean) {
        val ch = text[i]
        val prev = if (i > 0) text[i - 1] else null
        val next = if (i + 1 < text.length) text[i + 1] else null
        val esc = when (ch) {
            '\\', '*', '`', '[', ']', '<' -> true
            '_' -> !(prev != null && next != null && prev.isLetterOrDigit() && next.isLetterOrDigit())
            '~', '=' -> prev == ch || next == ch || i in boundaries || (i + 1) in boundaries
            '|' -> inTable
            else -> false
        }
        when {
            ch == '\n' -> sb.append("<br>")
            esc -> sb.append('\\').append(ch)
            else -> sb.append(ch)
        }
    }
}

/** NoteDocument -> plain text, the way Apple Notes copies a note. Pure Kotlin. */
internal object PlainTextWriter {
    fun write(doc: NoteDocument, attachmentName: (String) -> String? = { null }): String {
        val numbers = ListNumbering.numbers(doc.blocks)
        val lines = ArrayList<String>()
        doc.blocks.forEachIndexed { i, b ->
            when (b) {
                is TextBlock -> {
                    val pad = "\t".repeat(if (b.list == ListKind.NONE) 0 else b.indent.coerceIn(0, NoteDocument.MAX_INDENT))
                    val marker = when (b.list) {
                        ListKind.NONE -> ""
                        ListKind.BULLET -> "• "
                        ListKind.DASH -> "– "
                        ListKind.NUMBER -> "${numbers[i]}. "
                        ListKind.CHECK -> if (b.checked) "☑ " else "☐ "
                    }
                    lines += pad + marker + b.text
                }
                is TableBlock -> b.rows.forEach { r -> lines += r.joinToString("\t") { it.text.replace('\n', ' ') } }
                is DividerBlock -> lines += "———"
                is AttachmentBlock -> attachmentName(b.attachmentId)?.let { lines += "[$it]" }
            }
        }
        return lines.joinToString("\n")
    }
}
