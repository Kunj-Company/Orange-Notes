package company.kunj.orangenotes.features.connections

import company.kunj.orangenotes.core.data.LinkKind
import company.kunj.orangenotes.core.model.NOTE_LINK_PREFIX
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TextBlock

/**
 * In-memory index of note titles: id -> normalised title, and mention key -> ids. The Aho–Corasick matcher over the
 * eligible keys is rebuilt lazily, only after a title actually changed. Thread-safe.
 */
internal class TitleIndex {
    private val titleById = HashMap<String, String>()
    private val keyById = HashMap<String, String>()
    private val idsByKey = HashMap<String, MutableSet<String>>()
    private val idsByNorm = HashMap<String, MutableSet<String>>()
    private var matcher: TitleMatcher? = null

    @Synchronized fun put(id: String, title: String) {
        val norm = TextNorm.normalizeTitle(title)
        val oldNorm = titleById[id]
        if (oldNorm == norm) return
        remove(id)
        titleById[id] = norm
        if (norm.isNotEmpty()) idsByNorm.getOrPut(norm) { HashSet() } += id
        val key = TextNorm.mentionKey(title)
        if (key != null) {
            keyById[id] = key
            val set = idsByKey.getOrPut(key) { HashSet() }
            if (set.isEmpty()) matcher = null
            set += id
        }
    }

    @Synchronized fun remove(id: String) {
        titleById.remove(id)?.let { n -> idsByNorm[n]?.let { it -= id; if (it.isEmpty()) idsByNorm.remove(n) } }
        val key = keyById.remove(id) ?: return
        val set = idsByKey[key] ?: return
        set -= id
        if (set.isEmpty()) { idsByKey.remove(key); matcher = null }
    }

    @Synchronized fun clear() { titleById.clear(); keyById.clear(); idsByKey.clear(); idsByNorm.clear(); matcher = null }

    /** Mention key of the note's title, or null when the title is not eligible for automatic mentions. */
    @Synchronized fun keyOf(id: String): String? = keyById[id]
    @Synchronized fun idsForKey(key: String): Set<String> = idsByKey[key]?.toSet().orEmpty()
    /** Notes whose normalised title equals [title]'s (used to resolve "[[Title]]"). */
    @Synchronized fun idsWithTitle(title: String): Set<String> = idsByNorm[TextNorm.normalizeTitle(title)]?.toSet().orEmpty()
    @Synchronized fun size(): Int = titleById.size

    @Synchronized fun matcher(): TitleMatcher = matcher ?: TitleMatcher(idsByKey.keys).also { matcher = it }
}

/** Outgoing edges of one note. Pure: everything it needs is passed in. */
internal object LinkExtractor {

    fun noteIdOf(arg: String?): String? = arg?.takeIf { it.startsWith(NOTE_LINK_PREFIX) }?.removePrefix(NOTE_LINK_PREFIX)?.takeIf { it.isNotBlank() }

    /** Targets of explicit note links (LINK spans "orangenotes://note/<id>") in paragraphs and table cells. */
    fun linkTargets(doc: NoteDocument): Set<String> {
        val out = LinkedHashSet<String>()
        fun scan(spans: List<Span>) { for (s in spans) if (s.type == SpanType.LINK) noteIdOf(s.arg)?.let { out += it } }
        for (b in doc.blocks) when (b) {
            is TextBlock -> scan(b.spans)
            is TableBlock -> b.rows.forEach { r -> r.forEach { scan(it.spans) } }
            else -> {}
        }
        return out
    }

    /** True for characters covered by any LINK span: linked text is not a "mention". */
    fun linkMask(text: String, spans: List<Span>): BooleanArray? {
        val links = spans.filter { it.type == SpanType.LINK }
        if (links.isEmpty()) return null
        val m = BooleanArray(text.length)
        for (s in links) for (i in s.start.coerceAtLeast(0) until s.end.coerceAtMost(text.length)) m[i] = true
        return m
    }

    /** Every searchable piece of text in the document with its spans (paragraphs, then table cells). */
    fun texts(doc: NoteDocument): Sequence<Pair<String, List<Span>>> = sequence {
        for (b in doc.blocks) when (b) {
            is TextBlock -> if (b.text.isNotEmpty()) yield(b.text to b.spans)
            is TableBlock -> for (r in b.rows) for (c in r) if (c.text.isNotEmpty()) yield(c.text to c.spans)
            else -> {}
        }
    }

    /** Notes whose title the document mentions in plain (unlinked) text. */
    fun mentionTargets(doc: NoteDocument, selfId: String, titles: TitleIndex): Set<String> {
        val matcher = titles.matcher()
        if (matcher.size == 0) return emptySet()
        val keys = LinkedHashSet<String>()
        for ((text, spans) in texts(doc)) for (m in matcher.findNonOverlapping(text, linkMask(text, spans))) keys += m.key
        val out = LinkedHashSet<String>()
        for (k in keys) for (id in titles.idsForKey(k)) if (id != selfId) out += id
        return out
    }

    /** All outgoing edges: explicit links, plus mentions of notes that are not already linked. Never to itself. */
    fun edges(selfId: String, doc: NoteDocument, titles: TitleIndex): List<Pair<String, LinkKind>> {
        val links = linkTargets(doc) - selfId
        val mentions = mentionTargets(doc, selfId, titles) - links
        return links.map { it to LinkKind.LINK } + mentions.map { it to LinkKind.MENTION }
    }
}

/** A one-line excerpt with the interesting part at [hlStart, hlEnd). */
internal data class Snippet(val text: String, val hlStart: Int, val hlEnd: Int)

internal object Snippets {
    /** ~[radius] characters either side of [start, end) of [text], cut at word boundaries, with ellipses. */
    fun around(text: String, start: Int, end: Int, radius: Int = 48): Snippet {
        val flat = text.replace('\n', ' ')
        var a = (start - radius).coerceAtLeast(0)
        var b = (end + radius).coerceAtMost(flat.length)
        if (a > 0) { val sp = flat.indexOf(' ', a); if (sp in a until start) a = sp + 1 }
        if (b < flat.length) { val sp = flat.lastIndexOf(' ', b); if (sp > end) b = sp }
        val pre = if (a > 0) "…" else ""
        val post = if (b < flat.length) "…" else ""
        val body = flat.substring(a, b)
        return Snippet(pre + body + post, pre.length + (start - a), pre.length + (end - a))
    }

    /** Context for an explicit link to [targetId] in [doc], or null if there is none. */
    fun forLink(doc: NoteDocument, targetId: String): Snippet? {
        for ((text, spans) in LinkExtractor.texts(doc)) {
            val s = spans.firstOrNull { it.type == SpanType.LINK && LinkExtractor.noteIdOf(it.arg) == targetId } ?: continue
            return around(text, s.start.coerceIn(0, text.length), s.end.coerceIn(0, text.length))
        }
        return null
    }

    /** Context for the first unlinked mention of [key] in [doc]. */
    fun forMention(doc: NoteDocument, key: String): Snippet? {
        val m = TitleMatcher(listOf(key))
        for ((text, spans) in LinkExtractor.texts(doc)) {
            val hit = m.findAll(text, LinkExtractor.linkMask(text, spans)).firstOrNull() ?: continue
            return around(text, hit.start, hit.end)
        }
        return null
    }
}

/** Converts a plain-text mention into a real note link. */
internal object MentionLinker {
    /** [doc] with a LINK span to [targetId] over the first unlinked occurrence of [key] in a paragraph, or null if none. */
    fun linkFirst(doc: NoteDocument, key: String, targetId: String): NoteDocument? {
        val m = TitleMatcher(listOf(key))
        val blocks = doc.blocks.toMutableList()
        for ((i, b) in blocks.withIndex()) {
            if (b is TextBlock) {
                val hit = m.findAll(b.text, LinkExtractor.linkMask(b.text, b.spans)).firstOrNull() ?: continue
                blocks[i] = b.copy(spans = b.spans + Span(hit.start, hit.end, SpanType.LINK, NOTE_LINK_PREFIX + targetId))
                return doc.copy(blocks = blocks)
            }
            if (b is TableBlock) {
                for ((r, row) in b.rows.withIndex()) for ((c, cell) in row.withIndex()) {
                    val hit = m.findAll(cell.text, LinkExtractor.linkMask(cell.text, cell.spans)).firstOrNull() ?: continue
                    val rows = b.rows.map { it.toMutableList() }.toMutableList()
                    rows[r][c] = cell.copy(spans = cell.spans + Span(hit.start, hit.end, SpanType.LINK, NOTE_LINK_PREFIX + targetId))
                    blocks[i] = b.copy(rows = rows)
                    return doc.copy(blocks = blocks)
                }
            }
        }
        return null
    }
}

/**
 * "[[Title]]" wiki-link syntax while typing. Pure functions over a paragraph's text and caret, used by the editor.
 */
object WikiLinks {
    /** A literal "[[title]]" at [start, end). */
    data class Closed(val start: Int, val end: Int, val title: String)

    private const val MAX_QUERY = 60

    /** When the caret follows an unclosed "[[query": (offset of "[[", query). Drives the note picker. */
    fun openQuery(text: String, caret: Int, spans: List<Span> = emptyList()): Pair<Int, String>? {
        if (caret < 2 || caret > text.length) return null
        val head = text.substring(0, caret)
        val at = head.lastIndexOf("[[")
        if (at < 0) return null
        val q = head.substring(at + 2)
        if (q.length > MAX_QUERY || q.startsWith(" ") || q.contains(']') || q.contains('\n') || q.contains('[')) return null
        if (spans.any { it.type == SpanType.LINK && at >= it.start && at < it.end }) return null
        return at to q
    }

    /** When the text just before [caret] is a complete "[[Title]]" (the user typed the closing brackets). */
    fun closedBefore(text: String, caret: Int): Closed? {
        if (caret < 5 || caret > text.length) return null
        if (!text.startsWith("]]", caret - 2)) return null
        val at = text.lastIndexOf("[[", caret - 3)
        if (at < 0) return null
        return innerTitle(text.substring(at, caret))?.let { Closed(at, caret, it) }
    }

    /** "Title" for a raw "[[ Title ]]", or null if [raw] is not exactly one wiki link. */
    fun innerTitle(raw: String): String? {
        if (!raw.startsWith("[[") || !raw.endsWith("]]") || raw.length < 5) return null
        val inner = raw.substring(2, raw.length - 2)
        if (inner.contains('[') || inner.contains(']') || inner.contains('\n')) return null
        val t = inner.trim().replace(Regex("\\s+"), " ")
        return t.takeIf { it.isNotEmpty() && it.length <= 120 }
    }

    /** Title to offer as "Create “…”" for a picker [query]: null when blank or a note with that title exists. */
    fun createCandidate(query: String, existingTitles: Collection<String>): String? {
        val t = query.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty() || t.length > 120) return null
        val norm = TextNorm.normalizeTitle(t)
        if (norm.isEmpty() || existingTitles.any { TextNorm.normalizeTitle(it) == norm }) return null
        return t
    }
}
