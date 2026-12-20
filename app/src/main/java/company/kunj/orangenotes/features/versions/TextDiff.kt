package company.kunj.orangenotes.features.versions

import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.DocumentText
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TextBlock

/** Myers O(ND) diff plus the word-level helpers the version preview uses. Pure Kotlin. */
object TextDiff {
    enum class Op { EQUAL, INSERT, DELETE }

    /** One edit-script step: [a] index into the old list (EQUAL/DELETE), [b] into the new list (EQUAL/INSERT); -1 when unused. */
    data class Step(val op: Op, val a: Int, val b: Int)

    /** Shortest edit script turning [a] into [b] (Myers 1986). Deletes come before inserts at each change. */
    fun <T> diff(a: List<T>, b: List<T>, eq: (T, T) -> Boolean = { x, y -> x == y }): List<Step> {
        // Strip common prefix / suffix: cheap and keeps the O(ND) core small for typical edits.
        var pre = 0
        while (pre < a.size && pre < b.size && eq(a[pre], b[pre])) pre++
        var suf = 0
        while (suf < a.size - pre && suf < b.size - pre && eq(a[a.size - 1 - suf], b[b.size - 1 - suf])) suf++
        val out = ArrayList<Step>(a.size + b.size)
        for (i in 0 until pre) out += Step(Op.EQUAL, i, i)
        out += core(a.subList(pre, a.size - suf), b.subList(pre, b.size - suf), eq).map {
            Step(it.op, if (it.a >= 0) it.a + pre else -1, if (it.b >= 0) it.b + pre else -1)
        }
        for (k in suf downTo 1) out += Step(Op.EQUAL, a.size - k, b.size - k)
        return out
    }

    private fun <T> core(a: List<T>, b: List<T>, eq: (T, T) -> Boolean): List<Step> {
        val n = a.size; val m = b.size
        if (n == 0) return List(m) { Step(Op.INSERT, -1, it) }
        if (m == 0) return List(n) { Step(Op.DELETE, it, -1) }
        val max = n + m
        val off = max
        val v = IntArray(2 * max + 2)
        val trace = ArrayList<IntArray>()
        var found = -1
        loop@ for (d in 0..max) {
            trace += v.copyOf()
            var k = -d
            while (k <= d) {
                var x = if (k == -d || (k != d && v[off + k - 1] < v[off + k + 1])) v[off + k + 1] else v[off + k - 1] + 1
                var y = x - k
                while (x < n && y < m && eq(a[x], b[y])) { x++; y++ }
                v[off + k] = x
                if (x >= n && y >= m) { found = d; break@loop }
                k += 2
            }
        }
        // Backtrack.
        val rev = ArrayList<Step>()
        var x = n; var y = m
        for (d in found downTo 1) {
            val vd = trace[d]
            val k = x - y
            val prevK = if (k == -d || (k != d && vd[off + k - 1] < vd[off + k + 1])) k + 1 else k - 1
            val prevX = vd[off + prevK]
            val prevY = prevX - prevK
            while (x > prevX && y > prevY) { x--; y--; rev += Step(Op.EQUAL, x, y) }
            if (x == prevX) { y--; rev += Step(Op.INSERT, -1, y) } else { x--; rev += Step(Op.DELETE, x, -1) }
        }
        while (x > 0 && y > 0) { x--; y--; rev += Step(Op.EQUAL, x, y) }
        rev.reverse()
        return rev
    }

    private val tokenRegex = Regex("""\s+|[\p{L}\p{N}_'’]+|.""", RegexOption.DOT_MATCHES_ALL)

    /** Words, runs of whitespace and single punctuation marks; concatenating the tokens gives back [text]. */
    fun tokenize(text: String): List<String> = tokenRegex.findAll(text).map { it.value }.toList()

    fun isWord(token: String): Boolean = token.any { it.isLetterOrDigit() }

    data class Segment(val op: Op, val text: String)

    /** Word-level diff of two strings, merged into runs. Whitespace between two changed words joins the change. */
    fun words(old: String, new: String): List<Segment> {
        val a = tokenize(old); val b = tokenize(new)
        val steps = if (a.size.toLong() * b.size <= WEIGHTED_LIMIT) weightedDiff(a, b) else diff(a, b)
        val raw = steps.map { s -> Segment(s.op, if (s.op == Op.INSERT) b[s.b] else a[s.a]) }
        // Absorb lone equal whitespace sandwiched between changes, so "a b" -> "c d" reads as one change, not four.
        val smoothed = ArrayList<Segment>(raw.size)
        var i = 0
        while (i < raw.size) {
            val s = raw[i]
            val prevChanged = smoothed.lastOrNull()?.op?.let { it != Op.EQUAL } == true
            val nextChanged = raw.getOrNull(i + 1)?.op?.let { it != Op.EQUAL } == true
            if (s.op == Op.EQUAL && s.text.isBlank() && prevChanged && nextChanged) {
                smoothed += Segment(Op.DELETE, s.text); smoothed += Segment(Op.INSERT, s.text)
            } else smoothed += s
            i++
        }
        return merge(regroup(smoothed))
    }

    private const val WEIGHTED_LIMIT = 250_000L

    /**
     * Token diff that keeps the longest *text* in common rather than the most tokens, so a long word is kept in place of
     * a short one ("Camera and charger" -> "Camera, charger and ..." keeps "charger", not "and"). O(n·m), paragraphs only.
     */
    internal fun weightedDiff(a: List<String>, b: List<String>): List<Step> {
        fun w(t: String) = if (t.isBlank()) 1 else t.length * 10
        val n = a.size; val m = b.size
        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in n - 1 downTo 0) for (j in m - 1 downTo 0) {
            val skip = maxOf(dp[i + 1][j], dp[i][j + 1])
            dp[i][j] = if (a[i] == b[j]) maxOf(skip, w(a[i]) + dp[i + 1][j + 1]) else skip
        }
        val out = ArrayList<Step>(n + m)
        var i = 0; var j = 0
        while (i < n || j < m) {
            when {
                i < n && j < m && a[i] == b[j] && dp[i][j] == w(a[i]) + dp[i + 1][j + 1] -> { out += Step(Op.EQUAL, i, j); i++; j++ }
                j >= m || (i < n && dp[i + 1][j] >= dp[i][j + 1]) -> { out += Step(Op.DELETE, i, -1); i++ }
                else -> { out += Step(Op.INSERT, -1, j); j++ }
            }
        }
        return out
    }

    /** Within each run of changes, emit all deletions before all insertions (reads like "old → new"). */
    private fun regroup(list: List<Segment>): List<Segment> {
        val out = ArrayList<Segment>(list.size)
        val dels = StringBuilder(); val ins = StringBuilder()
        fun flush() {
            if (dels.isNotEmpty()) out += Segment(Op.DELETE, dels.toString())
            if (ins.isNotEmpty()) out += Segment(Op.INSERT, ins.toString())
            dels.clear(); ins.clear()
        }
        for (s in list) when (s.op) {
            Op.EQUAL -> { flush(); out += s }
            Op.DELETE -> dels.append(s.text)
            Op.INSERT -> ins.append(s.text)
        }
        flush()
        return out
    }

    private fun merge(list: List<Segment>): List<Segment> {
        val out = ArrayList<Segment>(list.size)
        for (s in list) {
            if (s.text.isEmpty()) continue
            val last = out.lastOrNull()
            if (last != null && last.op == s.op) out[out.size - 1] = Segment(s.op, last.text + s.text) else out += s
        }
        return out
    }

    data class WordDelta(val added: Int, val removed: Int) {
        val isEmpty get() = added == 0 && removed == 0
    }

    /** Words added / removed going from [old] to [new]. */
    fun wordDelta(old: String, new: String): WordDelta {
        val a = tokenize(old).filter(::isWord); val b = tokenize(new).filter(::isWord)
        var add = 0; var rem = 0
        for (s in diff(a, b)) when (s.op) { Op.INSERT -> add++; Op.DELETE -> rem++; Op.EQUAL -> {} }
        return WordDelta(add, rem)
    }

    fun plainText(doc: NoteDocument): String = DocumentText.derive(doc).plainText

    // ---------------------------------------------------------------------------------------------
    // Document diff: blocks aligned first (by id, or by identical text), then words inside changed paragraphs.
    // ---------------------------------------------------------------------------------------------

    sealed interface BlockDiff {
        /** Unchanged block. */
        data class Same(val block: Block) : BlockDiff
        /** Block only in the new document. */
        data class Added(val block: Block) : BlockDiff
        /** Block only in the old document. */
        data class Removed(val block: Block) : BlockDiff
        /** Same paragraph, edited: [segments] are the word diff old -> new; [block] is the new block (for its style). */
        data class Changed(val block: Block, val old: Block, val segments: List<Segment>) : BlockDiff
    }

    fun blockText(b: Block): String = when (b) {
        is TextBlock -> b.text
        is TableBlock -> b.rows.joinToString("\n") { r -> r.joinToString(" | ") { it.text } }
        is AttachmentBlock -> "\u0000att:" + b.attachmentId
        is DividerBlock -> "\u0000hr"
    }

    fun documents(old: NoteDocument, new: NoteDocument): List<BlockDiff> {
        val a = old.blocks; val b = new.blocks
        val steps = diff(a, b) { x, y -> x.id == y.id || (x::class == y::class && blockText(x) == blockText(y)) }
        val out = ArrayList<BlockDiff>(steps.size)
        for (s in steps) when (s.op) {
            Op.INSERT -> out += BlockDiff.Added(b[s.b])
            Op.DELETE -> out += BlockDiff.Removed(a[s.a])
            Op.EQUAL -> {
                val x = a[s.a]; val y = b[s.b]
                out += if (blockText(x) == blockText(y) && sameShape(x, y)) BlockDiff.Same(y)
                else if (x is TextBlock && y is TextBlock) BlockDiff.Changed(y, x, words(x.text, y.text))
                else if (blockText(x) == blockText(y)) BlockDiff.Same(y)
                else BlockDiff.Changed(y, x, words(blockText(x), blockText(y)))
            }
        }
        return out
    }

    private fun sameShape(x: Block, y: Block): Boolean = when {
        x is TextBlock && y is TextBlock -> x.list == y.list && x.checked == y.checked && x.style == y.style
        else -> true
    }
}
