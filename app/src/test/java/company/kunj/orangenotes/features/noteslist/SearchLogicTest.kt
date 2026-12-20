package company.kunj.orangenotes.features.noteslist

import company.kunj.orangenotes.core.data.NoteSummary
import company.kunj.orangenotes.features.noteslist.logic.SearchHighlight
import company.kunj.orangenotes.features.noteslist.logic.SearchLogic
import company.kunj.orangenotes.features.noteslist.logic.SuggestedFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchLogicTest {
    private fun note(id: String, title: String = id, locked: Boolean = false, tags: String = "", kinds: String = "", checked: Int = 0, unchecked: Int = 0) =
        NoteSummary(id, "system-notes", title, "", 0, 0, false, locked, null, tags, kinds, checked, unchecked, false, null)

    @Test fun highlightsWordPrefixesCaseInsensitively() {
        assertEquals(listOf(0..2, 14..16), SearchHighlight.ranges("Eggs and more eggs", "egg"))
        assertEquals(emptyList<IntRange>(), SearchHighlight.ranges("leggings", "egg"))
        assertEquals(listOf(5..8), SearchHighlight.ranges("Buy #milk today", "milk"))
        assertTrue(SearchHighlight.hasMatch("Groceries", "GRO")); assertFalse(SearchHighlight.hasMatch("Groceries", "cer"))
    }

    @Test fun multipleTokensAreMergedAndSorted() {
        assertEquals(listOf(0..3, 9..12), SearchHighlight.ranges("milk and eggs", "eggs milk"))
        assertEquals(listOf(0..3), SearchHighlight.ranges("milk", "mi milk"))
        assertEquals(emptyList<IntRange>(), SearchHighlight.ranges("milk", "   "))
        assertEquals(listOf("a_b", "c"), SearchHighlight.tokens("  a_b!  -c "))
    }

    @Test fun excerptShowsTheMatchingLine() {
        val body = "first line\nremember to buy oat milk before the weekend trip to the hills\nlast"
        assertEquals("remember to buy oat milk before the weekend trip to the hills", SearchHighlight.excerpt(body, "oat"))
        val long = "x".repeat(10) + " " + "word ".repeat(12) + "needle in the haystack"
        val e = SearchHighlight.excerpt(long, "needle")!!
        assertTrue(e.startsWith("…")); assertTrue(e.contains("needle in the haystack")); assertTrue(e.indexOf("needle") <= 32)
        assertNull(SearchHighlight.excerpt(body, "zebra"))
    }

    @Test fun suggestedFiltersMatchNoteProperties() {
        assertTrue(SuggestedFilter.LOCKED.matches(note("a", locked = true))); assertFalse(SuggestedFilter.LOCKED.matches(note("a")))
        assertTrue(SuggestedFilter.CHECKLISTS.matches(note("a", unchecked = 1))); assertTrue(SuggestedFilter.CHECKLISTS.matches(note("a", checked = 2)))
        assertTrue(SuggestedFilter.TAGS.matches(note("a", tags = ",x,"))); assertFalse(SuggestedFilter.TAGS.matches(note("a")))
        assertTrue(SuggestedFilter.DRAWINGS.matches(note("a", kinds = ",IMAGE,DRAWING,"))); assertFalse(SuggestedFilter.DRAWINGS.matches(note("a", kinds = ",IMAGE,")))
        assertTrue(SuggestedFilter.SCANS.matches(note("a", kinds = ",SCAN,")))
        assertTrue(SuggestedFilter.ATTACHMENTS.matches(note("a", kinds = ",FILE,"))); assertFalse(SuggestedFilter.ATTACHMENTS.matches(note("a")))
        assertEquals("Notes with Scanned Documents", SuggestedFilter.SCANS.label)
    }

    @Test fun partitionSplitsTopHitsOnlyForLargerResultSets() {
        val few = listOf(note("1", "Milk run"), note("2", "Other"))
        assertTrue(SearchLogic.partition(few, "milk").topHits.isEmpty()); assertEquals(2, SearchLogic.partition(few, "milk").notes.size)
        val many = listOf(note("1", "Other"), note("2", "Milk run"), note("3", "milkshake"), note("4", "x"), note("5", "Milk"), note("6", "milk again"))
        val r = SearchLogic.partition(many, "milk")
        assertEquals(listOf("2", "3", "5"), r.topHits.map { it.id }); assertEquals(listOf("1", "4", "6"), r.notes.map { it.id }); assertEquals(6, r.count)
        assertTrue(SearchLogic.partition(many, "").topHits.isEmpty())
    }

    @Test fun refineAppliesTokenAndScope() {
        val all = listOf(note("1", locked = true), note("2"), note("3", locked = true))
        assertEquals(listOf("1", "3"), SearchLogic.refine(all, SuggestedFilter.LOCKED, null).map { it.id })
        assertEquals(listOf("3"), SearchLogic.refine(all, SuggestedFilter.LOCKED, setOf("2", "3")).map { it.id })
        assertEquals(listOf("2", "3"), SearchLogic.refine(all, null, setOf("2", "3")).map { it.id })
    }
}
