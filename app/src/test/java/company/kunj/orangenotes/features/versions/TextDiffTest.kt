package company.kunj.orangenotes.features.versions

import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.versions.TextDiff.BlockDiff
import company.kunj.orangenotes.features.versions.TextDiff.Op
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TextDiffTest {
    private fun lcs(a: List<Char>, b: List<Char>): Int {
        val dp = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed())
            dp[i][j] = if (a[i] == b[j]) dp[i + 1][j + 1] + 1 else maxOf(dp[i + 1][j], dp[i][j + 1])
        return dp[0][0]
    }

    @Test fun scriptRebuildsBothSidesAndIsMinimal() {
        val rnd = Random(42)
        repeat(400) {
            val a = List(rnd.nextInt(0, 30)) { "abcd"[rnd.nextInt(4)] }
            val b = List(rnd.nextInt(0, 30)) { "abcd"[rnd.nextInt(4)] }
            val steps = TextDiff.diff(a, b)
            assertEquals(a, steps.filter { it.op != Op.INSERT }.map { a[it.a] })
            assertEquals(b, steps.filter { it.op != Op.DELETE }.map { b[it.b] })
            steps.filter { it.op == Op.EQUAL }.forEach { assertEquals(a[it.a], b[it.b]) }
            assertEquals(lcs(a, b), steps.count { it.op == Op.EQUAL })
        }
    }

    @Test fun wordSegments() {
        val s = TextDiff.words("The quick brown fox", "The slow brown fox jumps")
        assertEquals(
            listOf(
                TextDiff.Segment(Op.EQUAL, "The "), TextDiff.Segment(Op.DELETE, "quick"), TextDiff.Segment(Op.INSERT, "slow"),
                TextDiff.Segment(Op.EQUAL, " brown fox"), TextDiff.Segment(Op.INSERT, " jumps"),
            ),
            s,
        )
        // Old text = EQUAL + DELETE, new text = EQUAL + INSERT.
        val t = TextDiff.words("milk, eggs and bread", "milk and fresh bread!")
        assertEquals("milk, eggs and bread", t.filter { it.op != Op.INSERT }.joinToString("") { it.text })
        assertEquals("milk and fresh bread!", t.filter { it.op != Op.DELETE }.joinToString("") { it.text })
    }

    @Test fun keepsLongerWordsInPlace() {
        val s = TextDiff.words("Camera and charger", "Camera, charger and spare batteries")
        assertTrue(s.any { it.op == Op.EQUAL && it.text.contains("charger") })
        assertTrue(s.any { it.op == Op.DELETE && it.text.trim() == "and" })
        val rnd = Random(7)
        val vocab = listOf("a", "bb", "ccc", " ", ",", "dddd")
        repeat(200) {
            val a = List(rnd.nextInt(0, 25)) { vocab[rnd.nextInt(vocab.size)] }
            val b = List(rnd.nextInt(0, 25)) { vocab[rnd.nextInt(vocab.size)] }
            val steps = TextDiff.weightedDiff(a, b)
            assertEquals(a, steps.filter { it.op != Op.INSERT }.map { a[it.a] })
            assertEquals(b, steps.filter { it.op != Op.DELETE }.map { b[it.b] })
        }
    }

    @Test fun wordDeltaCountsWordsOnly() {
        assertEquals(TextDiff.WordDelta(2, 1), TextDiff.wordDelta("one two three", "one four three, five!"))
        assertTrue(TextDiff.wordDelta("same  text", "same text").isEmpty)
    }

    @Test fun documentDiffAlignsBlocks() {
        val old = NoteDocument(listOf(TextBlock("t", "Title"), TextBlock("a", "keep me"), TextBlock("b", "drop me"), TextBlock("c", "edit me")))
        val new = NoteDocument(listOf(TextBlock("t", "Title"), TextBlock("a", "keep me"), TextBlock("c", "edited me now"), DividerBlock("d"), TextBlock("e", "new line")))
        val d = TextDiff.documents(old, new)
        assertEquals(listOf(BlockDiff.Same::class, BlockDiff.Same::class, BlockDiff.Removed::class, BlockDiff.Changed::class, BlockDiff.Added::class, BlockDiff.Added::class), d.map { it::class })
        val changed = d[3] as BlockDiff.Changed
        assertTrue(changed.segments.any { it.op == Op.INSERT && it.text.contains("now") })
        // Blocks with new ids but identical text still line up.
        val renamed = NoteDocument(listOf(TextBlock("x", "Title"), TextBlock("y", "keep me")))
        assertTrue(TextDiff.documents(renamed, NoteDocument(listOf(TextBlock("t", "Title"), TextBlock("a", "keep me")))).all { it is BlockDiff.Same })
    }
}
