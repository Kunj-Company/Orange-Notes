package company.kunj.orangenotes.features.export

import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.HighlightColors
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TableCell
import company.kunj.orangenotes.core.model.TextBlock

/**
 * Markdown -> NoteDocument for the subset [MarkdownWriter] emits (and what people usually paste): ATX headings, bullet /
 * numbered / task lists with nesting, block quotes, fenced code, GFM tables, dividers, bold / italic / strike / highlight /
 * underline / links. Every source line becomes its own paragraph (Notes has no soft-wrapped paragraphs). Pure Kotlin.
 */
internal object MarkdownParser {
    private val quoteRe = Regex("^ {0,3}> ?")
    private val fenceRe = Regex("^\\s*(`{3,}|~{3,})(.*)$")
    private val dividerRe = Regex("^(?:(?:-\\s*){3,}|(?:\\*\\s*){3,}|(?:_\\s*){3,})$")
    private val bulletRe = Regex("^([-*+])(?:\\s+|$)")
    private val numberRe = Regex("^(\\d{1,9})[.)](?:\\s+|$)")
    private val checkRe = Regex("^\\[([ xX])](?:\\s+|$)")
    private val headingRe = Regex("^(#{1,6})(?:\\s+|$)")
    private val closingHashesRe = Regex("\\s+#+\\s*$")
    private val tableSepRe = Regex("^\\|?\\s*:?-+:?\\s*(?:\\|\\s*:?-+:?\\s*)*\\|?$")

    private class Line(raw: String) {
        val quote: Boolean
        /** Text after any block-quote markers, leading whitespace kept. */
        val rest: String
        init {
            var s = raw; var q = false
            while (true) { val m = quoteRe.find(s) ?: break; q = true; s = s.substring(m.range.last + 1) }
            quote = q; rest = s
        }
        val indentWidth: Int get() { var w = 0; for (ch in rest) { if (ch == ' ') w++ else if (ch == '\t') w += 4 else break }; return w }
        val trimmed: String get() = rest.trim()
        val isBlank: Boolean get() = !quote && rest.isBlank()
        fun listMatch(): MatchResult? = bulletRe.find(trimmed) ?: numberRe.find(trimmed)
    }

    fun parse(markdown: String): NoteDocument {
        val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n').map { Line(it) }
        val unit = indentUnit(lines)
        val blocks = ArrayList<Block>()
        var blankRun = 0
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.isBlank) { blankRun++; i++; continue }
            repeat(if (blocks.isEmpty()) blankRun / 2 else (blankRun - 1) / 2) { blocks += TextBlock() }
            blankRun = 0
            val t = line.trimmed

            val fence = fenceRe.find(line.rest)
            if (fence != null && (fence.groupValues[1][0] == '~' || !fence.groupValues[2].contains('`'))) {
                val marker = fence.groupValues[1]
                val pad = line.rest.length - line.rest.trimStart().length
                var j = i + 1
                while (j < lines.size) {
                    val l = lines[j]
                    val lt = l.trimmed
                    if (lt.length >= marker.length && lt.all { it == marker[0] }) break
                    var text = l.rest
                    var strip = 0
                    while (strip < pad && strip < text.length && text[strip] == ' ') strip++
                    text = text.substring(strip)
                    blocks += TextBlock(text = text, style = ParagraphStyle.MONOSPACED, quote = line.quote)
                    j++
                }
                i = j + 1
                continue
            }

            if (dividerRe.matches(t)) { blocks += DividerBlock(); i++; continue }

            if (t.contains('|') && i + 1 < lines.size && lines[i + 1].trimmed.contains('-') && tableSepRe.matches(lines[i + 1].trimmed) &&
                splitRow(lines[i + 1].trimmed).size == splitRow(t).size
            ) {
                val rows = ArrayList<List<String>>()
                rows += splitRow(t)
                var j = i + 2
                while (j < lines.size && !lines[j].isBlank && lines[j].trimmed.contains('|')) { rows += splitRow(lines[j].trimmed); j++ }
                val cols = rows[0].size
                blocks += TableBlock(rows = rows.map { r -> List(cols) { c -> r.getOrNull(c)?.let { val (tx, sp) = inline(it); TableCell(tx, sp) } ?: TableCell() } })
                i = j
                continue
            }

            blocks += paragraph(line, unit)
            i++
        }
        if (blocks.isNotEmpty()) repeat(blankRun / 2) { blocks += TextBlock() }
        return NoteDocument(blocks)
    }

    /** Spaces per nesting level, taken from the shallowest indented list item in the text. */
    private fun indentUnit(lines: List<Line>): Int {
        var min = Int.MAX_VALUE
        for (l in lines) { if (l.isBlank) continue; val w = l.indentWidth; if (w in 1 until min && l.listMatch() != null) min = w }
        return if (min == Int.MAX_VALUE) 4 else min.coerceIn(2, 4)
    }

    private fun paragraph(line: Line, unit: Int): TextBlock {
        var s = line.trimmed
        var list = ListKind.NONE
        var checked = false
        var indent = 0
        val bullet = bulletRe.find(s)
        val number = if (bullet == null) numberRe.find(s) else null
        if (bullet != null) {
            s = s.substring(bullet.range.last + 1)
            list = if (bullet.groupValues[1] == "+") ListKind.DASH else ListKind.BULLET
            checkRe.find(s)?.let { m -> list = ListKind.CHECK; checked = m.groupValues[1] != " "; s = s.substring(m.range.last + 1) }
        } else if (number != null) {
            s = s.substring(number.range.last + 1)
            list = ListKind.NUMBER
        }
        if (list != ListKind.NONE) indent = (line.indentWidth / unit).coerceIn(0, NoteDocument.MAX_INDENT)
        var style = ParagraphStyle.BODY
        headingRe.find(s)?.let { m ->
            style = when (m.groupValues[1].length) { 1 -> ParagraphStyle.TITLE; 2 -> ParagraphStyle.HEADING; else -> ParagraphStyle.SUBHEADING }
            s = s.substring(m.range.last + 1).replace(closingHashesRe, "")
            if (s.isNotEmpty() && s.all { it == '#' }) s = ""
        }
        val (text, spans) = inline(s.trim())
        return TextBlock(text = text, spans = spans, style = style, list = list, checked = checked, indent = indent, quote = line.quote)
    }

    internal fun splitRow(row: String): List<String> {
        var s = row.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|") && !s.endsWith("\\|")) s = s.substring(0, s.length - 1)
        val cells = ArrayList<String>()
        val cur = StringBuilder()
        var k = 0
        while (k < s.length) {
            val ch = s[k]
            if (ch == '\\' && k + 1 < s.length && s[k + 1] == '|') { cur.append('|'); k += 2; continue }
            if (ch == '\\' && k + 1 < s.length) { cur.append(ch).append(s[k + 1]); k += 2; continue }
            if (ch == '|') { cells += cur.toString().trim(); cur.setLength(0) } else cur.append(ch)
            k++
        }
        cells += cur.toString().trim()
        return cells
    }

    // ---------- inline ----------

    private sealed interface Tok
    private class Txt(val s: String) : Tok
    /** Symmetric delimiter (`**`, `*`, `~~`, `==`); becomes literal [raw] when it finds no partner. */
    private class Delim(val type: SpanType, val raw: String, val canOpen: Boolean, val canClose: Boolean) : Tok { var role = 0 }
    private class TagOpen(val type: SpanType, val arg: String?) : Tok
    private class TagClose(val type: SpanType) : Tok
    private class LinkOpen : Tok
    private class LinkClose(val url: String) : Tok

    private val brRe = Regex("^<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val markOpenRe = Regex("^<mark(?:\\s+[^>]*)?>", RegexOption.IGNORE_CASE)
    private val autolinkRe = Regex("^<((?:https?://|mailto:|orangenotes://)[^\\s<>]+)>")

    fun inline(src: String): Pair<String, List<Span>> {
        val toks = ArrayList<Tok>()
        tokenize(src, toks)
        // pair up symmetric delimiters per type (independent toggles, so overlapping spans survive)
        val pending = HashMap<SpanType, Delim>()
        for (t in toks) if (t is Delim) {
            val open = pending[t.type]
            if (open != null && t.canClose) { open.role = 1; t.role = 2; pending.remove(t.type) }
            else if (t.canOpen) pending[t.type] = t
        }
        val sb = StringBuilder()
        val spans = ArrayList<Span>()
        val starts = HashMap<SpanType, Pair<Int, String?>>()
        val linkStarts = ArrayList<Int>()
        fun closeSpan(type: SpanType) { starts.remove(type)?.let { (st, arg) -> if (sb.length > st) spans += Span(st, sb.length, type, arg) } }
        for (t in toks) when (t) {
            is Txt -> sb.append(t.s)
            is Delim -> when (t.role) {
                1 -> starts[t.type] = sb.length to (if (t.type == SpanType.HIGHLIGHT) MarkdownWriter.DEFAULT_HIGHLIGHT else null)
                2 -> closeSpan(t.type)
                else -> sb.append(t.raw)
            }
            is TagOpen -> { closeSpan(t.type); starts[t.type] = sb.length to t.arg }
            is TagClose -> closeSpan(t.type)
            is LinkOpen -> linkStarts += sb.length
            is LinkClose -> { val st = linkStarts.removeAt(linkStarts.size - 1); if (sb.length > st) spans += Span(st, sb.length, SpanType.LINK, t.url) }
        }
        for (type in starts.keys.toList()) closeSpan(type)
        return sb.toString() to spans.sortedWith(compareBy({ it.start }, { -it.end }, { it.type }))
    }

    private fun isPunct(c: Char) = c.code in 33..126 && !c.isLetterOrDigit()

    private fun tokenize(s: String, out: MutableList<Tok>) {
        val text = StringBuilder()
        fun flush() { if (text.isNotEmpty()) { out += Txt(text.toString()); text.setLength(0) } }
        var i = 0
        while (i < s.length) {
            val ch = s[i]
            when {
                ch == '\\' && i + 1 < s.length && isPunct(s[i + 1]) -> { text.append(s[i + 1]); i += 2 }
                ch == '<' -> {
                    val rest = s.substring(i)
                    val br = brRe.find(rest); val mark = markOpenRe.find(rest); val auto = autolinkRe.find(rest)
                    when {
                        br != null -> { text.append('\n'); i += br.value.length }
                        rest.startsWith("<u>", true) -> { flush(); out += TagOpen(SpanType.UNDERLINE, null); i += 3 }
                        rest.startsWith("</u>", true) -> { flush(); out += TagClose(SpanType.UNDERLINE); i += 4 }
                        rest.startsWith("</mark>", true) -> { flush(); out += TagClose(SpanType.HIGHLIGHT); i += 7 }
                        mark != null -> {
                            flush()
                            val tag = mark.value.lowercase()
                            out += TagOpen(SpanType.HIGHLIGHT, HighlightColors.names.firstOrNull { tag.contains(it) } ?: MarkdownWriter.DEFAULT_HIGHLIGHT)
                            i += mark.value.length
                        }
                        auto != null -> { flush(); out += LinkOpen(); out += Txt(auto.groupValues[1]); out += LinkClose(auto.groupValues[1]); i += auto.value.length }
                        else -> { text.append(ch); i++ }
                    }
                }
                ch == '`' -> {
                    var n = 1
                    while (i + n < s.length && s[i + n] == '`') n++
                    val fence = "`".repeat(n)
                    val end = s.indexOf(fence, i + n)
                    if (end < 0) { text.append(fence); i += n } else {
                        var code = s.substring(i + n, end)
                        if (code.length > 2 && code.startsWith(" ") && code.endsWith(" ")) code = code.substring(1, code.length - 1)
                        text.append(code); i = end + n
                    }
                }
                ch == '[' || (ch == '!' && i + 1 < s.length && s[i + 1] == '[') -> {
                    val open = if (ch == '!') i + 1 else i
                    val link = matchLink(s, open)
                    if (link == null) { text.append(ch); i++ } else {
                        flush()
                        out += LinkOpen()
                        val label = s.substring(open + 1, link.labelEnd)
                        if (ch == '!' && label.isBlank()) out += Txt(link.url.substringAfterLast('/').ifEmpty { "Image" }) else tokenize(label, out)
                        out += LinkClose(link.url)
                        i = link.end
                    }
                }
                ch == '*' || ch == '_' || ch == '~' || ch == '=' -> {
                    var n = 1
                    while (i + n < s.length && s[i + n] == ch) n++
                    val before = if (i > 0) s[i - 1] else null
                    val after = if (i + n < s.length) s[i + n] else null
                    var canOpen = after != null && !after.isWhitespace()
                    var canClose = before != null && !before.isWhitespace()
                    if (ch == '_') { canOpen = canOpen && (before == null || !before.isLetterOrDigit()); canClose = canClose && (after == null || !after.isLetterOrDigit()) }
                    if ((ch == '~' || ch == '=') && n != 2 || n > 3) { text.append(s, i, i + n) } else {
                        flush()
                        when (ch) {
                            '~' -> out += Delim(SpanType.STRIKE, "~~", canOpen, canClose)
                            '=' -> out += Delim(SpanType.HIGHLIGHT, "==", canOpen, canClose)
                            else -> {
                                val c = ch.toString()
                                if (n >= 2) out += Delim(SpanType.BOLD, c + c, canOpen, canClose)
                                if (n == 1 || n == 3) out += Delim(SpanType.ITALIC, c, canOpen, canClose)
                            }
                        }
                    }
                    i += n
                }
                else -> { text.append(ch); i++ }
            }
        }
        flush()
    }

    private class LinkMatch(val labelEnd: Int, val url: String, val end: Int)

    /** s[open] == '['. Finds `[label](url)` with balanced brackets / parentheses. */
    private fun matchLink(s: String, open: Int): LinkMatch? {
        var depth = 0
        var k = open
        var labelEnd = -1
        while (k < s.length) {
            val c = s[k]
            if (c == '\\') { k += 2; continue }
            if (c == '[') depth++ else if (c == ']') { depth--; if (depth == 0) { labelEnd = k; break } }
            k++
        }
        if (labelEnd < 0 || labelEnd + 1 >= s.length || s[labelEnd + 1] != '(') return null
        var p = labelEnd + 2
        if (p < s.length && s[p] == '<') {
            val close = s.indexOf('>', p)
            if (close < 0 || close + 1 >= s.length || s[close + 1] != ')') return null
            return LinkMatch(labelEnd, s.substring(p + 1, close).replace("%3C", "<").replace("%3E", ">").replace("%0A", "\n"), close + 2)
        }
        var paren = 1
        val start = p
        while (p < s.length) {
            val c = s[p]
            if (c == '(') paren++ else if (c == ')') { paren--; if (paren == 0) break }
            p++
        }
        if (p >= s.length) return null
        // drop an optional "title" part
        val url = s.substring(start, p).trim().let { u -> val sp = u.indexOf(' '); if (sp > 0) u.substring(0, sp) else u }
        return LinkMatch(labelEnd, url, p + 1)
    }
}
