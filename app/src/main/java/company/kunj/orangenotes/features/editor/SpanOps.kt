package company.kunj.orangenotes.features.editor

import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType

/** An inline style identity: type + argument (highlight colour / link URL). */
data class StyleKey(val type: SpanType, val arg: String? = null)

/** Pure span arithmetic. All ranges are [start, end). */
object SpanOps {
    val Span.key get() = StyleKey(type, arg)

    /** Clamps to [0, length], drops empty spans, merges overlapping / adjacent spans of the same key, sorts. */
    fun normalize(spans: List<Span>, length: Int): List<Span> {
        if (spans.isEmpty()) return spans
        val out = ArrayList<Span>(spans.size)
        val groups = LinkedHashMap<StyleKey, MutableList<Span>>()
        for (s in spans) {
            val a = s.start.coerceIn(0, length); val b = s.end.coerceIn(0, length)
            if (b > a) groups.getOrPut(s.key) { ArrayList() }.add(if (a == s.start && b == s.end) s else s.copy(start = a, end = b))
        }
        for ((_, list) in groups) {
            list.sortBy { it.start }
            var cur = list[0]
            for (i in 1 until list.size) {
                val n = list[i]
                if (n.start <= cur.end) { if (n.end > cur.end) cur = cur.copy(end = n.end) } else { out += cur; cur = n }
            }
            out += cur
        }
        out.sortWith(compareBy<Span>({ it.start }, { it.type.ordinal }, { it.end }))
        return out
    }

    /**
     * Re-maps spans after [removed] chars at [at] were replaced by [inserted] chars.
     * Text inserted strictly inside a span extends it; text inserted at either edge does not.
     */
    fun adjust(spans: List<Span>, at: Int, removed: Int, inserted: Int): List<Span> {
        if (spans.isEmpty() || (removed == 0 && inserted == 0)) return spans
        val b = at + removed
        val delta = inserted - removed
        val out = ArrayList<Span>(spans.size)
        for (s in spans) {
            val ns = if (s.start < at) s.start else if (s.start >= b) s.start + delta else at + inserted
            val ne = if (s.end <= at) s.end else if (s.end >= b) s.end + delta else at
            if (ne > ns) out += if (ns == s.start && ne == s.end) s else s.copy(start = ns, end = ne)
        }
        return out
    }

    /** Removes [type] (any argument) from [a, b), splitting spans that straddle the range. */
    fun clear(spans: List<Span>, type: SpanType, a: Int, b: Int): List<Span> {
        if (b <= a || spans.none { it.type == type && it.start < b && it.end > a }) return spans
        val out = ArrayList<Span>(spans.size + 1)
        for (s in spans) {
            if (s.type != type || s.end <= a || s.start >= b) { out += s; continue }
            if (s.start < a) out += s.copy(end = a)
            if (s.end > b) out += s.copy(start = b)
        }
        return out
    }

    /** Applies [span], replacing whatever of the same type was in its range (so one highlight colour / link per character). */
    fun add(spans: List<Span>, span: Span, length: Int): List<Span> =
        normalize(clear(spans, span.type, span.start, span.end) + span, length)

    /** Spans intersecting [a, b), shifted so that a becomes 0. */
    fun slice(spans: List<Span>, a: Int, b: Int): List<Span> {
        if (spans.isEmpty()) return spans
        val out = ArrayList<Span>()
        for (s in spans) {
            val ns = maxOf(s.start, a); val ne = minOf(s.end, b)
            if (ne > ns) out += s.copy(start = ns - a, end = ne - a)
        }
        return out
    }

    fun shift(spans: List<Span>, by: Int): List<Span> = if (by == 0 || spans.isEmpty()) spans else spans.map { it.copy(start = it.start + by, end = it.end + by) }

    /** True when every character of [a, b) carries [key]. */
    fun covers(spans: List<Span>, key: StyleKey, a: Int, b: Int): Boolean {
        if (b <= a) return false
        var pos = a
        for (s in spans.filter { it.key == key }.sortedBy { it.start }) {
            if (s.start > pos) break
            if (s.end > pos) pos = s.end
            if (pos >= b) return true
        }
        return pos >= b
    }

    /** True when every character of [a, b) carries some span of [type]. */
    fun coversType(spans: List<Span>, type: SpanType, a: Int, b: Int): Boolean {
        if (b <= a) return false
        var pos = a
        for (s in spans.filter { it.type == type }.sortedBy { it.start }) {
            if (s.start > pos) break
            if (s.end > pos) pos = s.end
            if (pos >= b) return true
        }
        return pos >= b
    }

    /**
     * Styles a character typed at a collapsed caret [at] would inherit: those of the character before the caret.
     * Links are inherited only strictly inside the link.
     */
    fun stylesAtCaret(spans: List<Span>, at: Int): Set<StyleKey> {
        if (spans.isEmpty()) return emptySet()
        val out = LinkedHashSet<StyleKey>()
        for (s in spans) {
            val inside = if (s.type == SpanType.LINK) s.start < at && at < s.end else s.start < at && at <= s.end
            if (inside) out += s.key
        }
        return out
    }

    /** Styles carried by the whole of [a, b). */
    fun stylesOver(spans: List<Span>, a: Int, b: Int): Set<StyleKey> {
        if (b <= a) return stylesAtCaret(spans, a)
        return spans.map { it.key }.distinct().filter { covers(spans, it, a, b) }.toSet()
    }

    fun spanAt(spans: List<Span>, type: SpanType, offset: Int, inclusiveEnd: Boolean = false): Span? =
        spans.firstOrNull { it.type == type && it.start <= offset && (offset < it.end || (inclusiveEnd && offset == it.end)) }
}
