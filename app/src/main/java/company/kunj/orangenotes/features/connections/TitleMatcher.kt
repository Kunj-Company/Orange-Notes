package company.kunj.orangenotes.features.connections

/** A whole-word occurrence of [key] at [start, end) of the scanned text (original coordinates). */
internal data class TitleMatch(val start: Int, val end: Int, val key: String)

/**
 * Aho–Corasick automaton over normalised note titles ([TextNorm.normalizeTitle] keys). One pass over a note's text finds
 * every title it contains, case-insensitively and only on word boundaries, in O(text + matches) whatever the number of
 * titles — a 10k-character note against 5,000 titles scans in a few milliseconds.
 */
internal class TitleMatcher(keys: Collection<String>) {
    private val patterns: Array<String> = keys.filter { it.isNotEmpty() }.distinct().toTypedArray()
    private val goto = HashMap<Long, Int>()
    private val fail: IntArray
    /** Pattern index ending exactly at the node, or -1. */
    private val out: IntArray
    /** Nearest proper suffix node that ends a pattern (0 = none). */
    private val dict: IntArray

    val size: Int get() = patterns.size

    init {
        val outL = ArrayList<Int>().apply { add(-1) }
        var nodes = 1
        for ((pi, p) in patterns.withIndex()) {
            var s = 0
            for (c in p) {
                val k = key(s, c)
                val nx = goto[k]
                s = nx ?: run { goto[k] = nodes; outL += -1; nodes++ }
            }
            outL[s] = pi
        }
        out = outL.toIntArray()
        fail = IntArray(nodes)
        dict = IntArray(nodes)
        // BFS over the trie, children grouped by parent
        val children = HashMap<Int, MutableList<Pair<Char, Int>>>()
        for ((k, v) in goto) children.getOrPut((k ushr 16).toInt()) { ArrayList() } += (k and 0xFFFF).toInt().toChar() to v
        val queue = ArrayDeque<Int>()
        for ((_, child) in children[0].orEmpty()) { fail[child] = 0; queue.addLast(child) }
        while (queue.isNotEmpty()) {
            val r = queue.removeFirst()
            for ((c, u) in children[r].orEmpty()) {
                queue.addLast(u)
                var f = fail[r]
                while (f != 0 && goto[key(f, c)] == null) f = fail[f]
                val g = goto[key(f, c)]
                fail[u] = if (g != null && g != u) g else 0
                dict[u] = if (out[fail[u]] >= 0) fail[u] else dict[fail[u]]
            }
        }
    }

    private fun key(state: Int, c: Char): Long = (state.toLong() shl 16) or c.code.toLong()

    /** Every whole-word occurrence of every key (overlapping occurrences included), ordered by start. */
    fun findAll(text: String, mask: BooleanArray? = null): List<TitleMatch> {
        if (patterns.isEmpty() || text.isEmpty()) return emptyList()
        val (norm, map) = TextNorm.normalizeWithMap(text)
        val res = ArrayList<TitleMatch>()
        var s = 0
        for (i in norm.indices) {
            val c = norm[i]
            while (s != 0 && goto[key(s, c)] == null) s = fail[s]
            s = goto[key(s, c)] ?: 0
            var node = if (out[s] >= 0) s else dict[s]
            while (node != 0) {
                val p = patterns[out[node]]
                val ns = i - p.length + 1
                val before = ns == 0 || !TextNorm.isWordChar(norm[ns - 1])
                val after = i == norm.lastIndex || !TextNorm.isWordChar(norm[i + 1])
                if (before && after) {
                    val os = map[ns]
                    val oe = map[i] + 1
                    if (mask == null || (os until oe).none { it < mask.size && mask[it] }) res += TitleMatch(os, oe, p)
                }
                node = dict[node]
            }
        }
        res.sortWith(compareBy<TitleMatch> { it.start }.thenByDescending { it.end })
        return res
    }

    /** Leftmost-longest, non-overlapping occurrences: "Trip to Munnar" wins over "Munnar" inside it. */
    fun findNonOverlapping(text: String, mask: BooleanArray? = null): List<TitleMatch> {
        val all = findAll(text, mask)
        val res = ArrayList<TitleMatch>()
        var end = -1
        for (m in all) if (m.start >= end) { res += m; end = m.end }
        return res
    }
}
