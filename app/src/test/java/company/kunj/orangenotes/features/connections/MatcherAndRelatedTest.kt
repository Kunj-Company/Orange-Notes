package company.kunj.orangenotes.features.connections

import company.kunj.orangenotes.core.data.LinkKind
import company.kunj.orangenotes.core.model.NOTE_LINK_PREFIX
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TableCell
import company.kunj.orangenotes.core.model.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MatcherAndRelatedTest {

    // ---------------------------------------------------------------- matcher

    @Test fun wholeWordsCaseInsensitive() {
        val m = TitleMatcher(listOf("munnar", "trip to munnar", "kochi"))
        val hits = m.findAll("Planning the TRIP to Munnar from Kochi; munnari and xkochi are not hits.")
        assertEquals(listOf("trip to munnar", "munnar", "kochi"), hits.map { it.key })
        val first = hits.first()
        assertEquals("TRIP to Munnar", "Planning the TRIP to Munnar from Kochi; munnari and xkochi are not hits.".substring(first.start, first.end))
    }

    @Test fun overlapsPreferLeftmostLongest() {
        val m = TitleMatcher(listOf("munnar", "trip to munnar", "munnar trek"))
        val text = "trip to munnar trek"
        assertEquals(3, m.findAll(text).size)
        assertEquals(listOf("trip to munnar"), m.findNonOverlapping(text).map { it.key })
        assertEquals(listOf("munnar trek"), m.findNonOverlapping("the munnar trek").map { it.key })
    }

    @Test fun whitespaceRunsAndPunctuationBoundaries() {
        val m = TitleMatcher(listOf("trip to munnar"))
        val text = "(Trip  to\nMunnar)!"
        val h = m.findAll(text).single()
        assertEquals("Trip  to\nMunnar", text.substring(h.start, h.end))
    }

    @Test fun maskSkipsLinkedText() {
        val m = TitleMatcher(listOf("kochi"))
        val text = "kochi and kochi"
        val mask = BooleanArray(text.length).also { for (i in 0 until 5) it[i] = true }
        assertEquals(listOf(10), m.findAll(text, mask).map { it.start })
    }

    @Test fun malayalamAndEmojiDoNotCrashAndRespectMarks() {
        // "മൂന്നാർ" ends with a chillu; a vowel sign right after a match means it is inside a longer word.
        val m = TitleMatcher(listOf("മൂന്നാർ യാത്ര", "കൊച്ചി"))
        val text = "😀 മൂന്നാർ യാത്ര plan; കൊച്ചിയിൽ is not a whole-word hit; കൊച്ചി is."
        val keys = m.findAll(text).map { it.key }
        assertEquals(listOf("മൂന്നാർ യാത്ര", "കൊച്ചി"), keys)
        assertTrue(TextNorm.isWordChar('ി')) // vowel sign is part of the word
        assertEquals(emptyList<TitleMatch>(), TitleMatcher(emptyList()).findAll(text))
        Tokenizer.tokens(text) // no crash
    }

    @Test fun mentionKeyEligibility() {
        assertEquals("trip to munnar", TextNorm.mentionKey("  Trip to Munnar: "))
        assertEquals("munnar", TextNorm.mentionKey("Munnar"))
        for (t in listOf("New Note", "Notes", "Todo", "Untitled", "Ideas", "abc", "", "  ", "This", "Something", "2026-12-21",
            "21/12/2026", "Dec 21, 2026", "Monday, 21 December 2026", "Daily Note 21 Dec", "Today", "12345")) {
            assertNull("'$t' should not be auto-linked", TextNorm.mentionKey(t))
        }
        assertNotNull(TextNorm.mentionKey("Project Phoenix"))
        assertNotNull(TextNorm.mentionKey("മൂന്നാർ യാത്ര"))
        assertNotNull(TextNorm.mentionKey("May Day Rally plan"))
    }

    @Test fun extractorEdges() {
        val idx = TitleIndex()
        idx.put("a", "Trip to Munnar"); idx.put("b", "Kochi Metro"); idx.put("c", "Todo"); idx.put("self", "Weekend Plans in Kerala")
        val doc = NoteDocument(listOf(
            TextBlock(text = "Weekend Plans in Kerala"),
            TextBlock(text = "See trip to munnar and the todo list", spans = listOf(Span(4, 18, SpanType.LINK, NOTE_LINK_PREFIX + "a"))),
            TableBlock(rows = listOf(listOf(TableCell("kochi metro"), TableCell("x")))),
            TextBlock(text = "trip to munnar again"),
        ))
        val edges = LinkExtractor.edges("self", doc, idx).toSet()
        assertEquals(setOf("a" to LinkKind.LINK, "b" to LinkKind.MENTION), edges)
    }

    @Test fun titleIndexRebuildsAfterRename() {
        val idx = TitleIndex()
        idx.put("a", "Kochi Metro")
        assertEquals(1, idx.matcher().findAll("kochi metro").size)
        idx.put("a", "Water Metro")
        assertEquals(0, idx.matcher().findAll("kochi metro").size)
        assertEquals(1, idx.matcher().findAll("the water metro").size)
        idx.remove("a")
        assertEquals(0, idx.matcher().size)
    }

    @Test fun mentionLinkerAndSnippets() {
        val doc = NoteDocument(listOf(TextBlock(text = "Day one"), TextBlock(text = "Booked the homestay for the Munnar trek next week.")))
        val linked = MentionLinker.linkFirst(doc, "munnar trek", "t")!!
        val b = linked.blocks[1] as TextBlock
        val s = b.spans.single()
        assertEquals("Munnar trek", b.text.substring(s.start, s.end))
        assertEquals(NOTE_LINK_PREFIX + "t", s.arg)
        assertNull(MentionLinker.linkFirst(linked, "munnar trek", "t"))
        val snip = Snippets.forLink(linked, "t")!!
        assertEquals("Munnar trek", snip.text.substring(snip.hlStart, snip.hlEnd))
        val long = "word ".repeat(40) + "Kochi Metro" + " tail".repeat(40)
        val sn = Snippets.around(long, 200, 211)
        assertTrue(sn.text.startsWith("…") && sn.text.endsWith("…"))
        assertEquals("Kochi Metro", sn.text.substring(sn.hlStart, sn.hlEnd))
    }

    // ---------------------------------------------------------------- wiki links

    @Test fun wikiLinkParsing() {
        assertEquals(4 to "Mun", WikiLinks.openQuery("see [[Mun", 9))
        assertEquals(4 to "", WikiLinks.openQuery("see [[", 6))
        assertNull(WikiLinks.openQuery("see [[Munnar]] ok", 17))
        assertNull(WikiLinks.openQuery("see [[ x", 8))
        assertNull(WikiLinks.openQuery("see [[A", 7, listOf(Span(4, 7, SpanType.LINK, "https://x"))))
        assertEquals(WikiLinks.Closed(4, 18, "Trip Plan"), WikiLinks.closedBefore("see [[Trip  Plan]] now", 18))
        assertNull(WikiLinks.closedBefore("see [[]]", 8))
        assertNull(WikiLinks.closedBefore("see [[a]b]]", 11))
        assertNull(WikiLinks.closedBefore("just ]]", 7))
        assertEquals("Kochi", WikiLinks.innerTitle("[[ Kochi ]]"))
        assertNull(WikiLinks.innerTitle("[[Kochi]] x"))
        assertEquals("Water Metro", WikiLinks.createCandidate(" Water  Metro ", listOf("Kochi Metro")))
        assertNull(WikiLinks.createCandidate("kochi metro", listOf("Kochi Metro")))
        assertNull(WikiLinks.createCandidate("  ", emptyList()))
    }

    @Test fun editorConvertsWikiLinksAndPickerSwallowsBrackets() {
        val blk = TextBlock(id = "p", text = "see [[Trip Plan]] now")
        val ed = company.kunj.orangenotes.features.editor.DocumentEditor(NoteDocument(listOf(blk)))
        ed.load(NoteDocument(listOf(blk)))
        ed.setSelection("p", 17)
        assertTrue(ed.convertWikiLink("p", 4, 17, "n1"))
        val b = ed.textBlock("p")!!
        assertEquals("see Trip Plan now", b.text)
        assertEquals(Span(4, 13, SpanType.LINK, NOTE_LINK_PREFIX + "n1"), b.spans.single())
        assertEquals(13, ed.focus!!.start)
        assertFalse(ed.convertWikiLink("p", 4, 13, "n1"))

        val blk2 = TextBlock(id = "q", text = "go [[Koc]] x")
        ed.load(NoteDocument(listOf(blk2)))
        ed.setSelection("q", 8)
        assertEquals(3 to "Koc", ed.noteLinkQuery())
        ed.completeNoteLink("n2", "Kochi Metro")
        val q = ed.textBlock("q")!!
        assertEquals("go Kochi Metro x", q.text)
        assertEquals("Kochi Metro", q.text.substring(q.spans.single().start, q.spans.single().end))
    }

    // ---------------------------------------------------------------- tokeniser / related

    @Test fun tokeniserStemsAndDropsStopWords() {
        val toks = Tokenizer.tokens("The trekking trips were planned; we trekked and hiked, hiking 12 km. #travel").map { it.first }
        assertTrue("trek" in toks); assertTrue("trip" in toks); assertTrue("plan" in toks); assertTrue("travel" in toks)
        assertFalse("the" in toks); assertFalse("12" in toks); assertFalse("we" in toks)
        assertEquals(Tokenizer.stem("hiking"), Tokenizer.stem("hike"))
        assertEquals(Tokenizer.stem("travelling"), Tokenizer.stem("travel"))
        assertEquals("കൊച്ചി", Tokenizer.stem("കൊച്ചി"))
    }

    @Test fun relatedRanksSimilarNotesAndExplains() {
        val r = RelatedIndex()
        r.update("munnar", "Trip to Munnar", "Trek to Top Station, tea estate walk, homestay in Munnar. #travel", listOf("travel"), "f1")
        r.update("vagamon", "Vagamon weekend", "Another trek: pine forest, tea estate, homestay booking. #travel", listOf("travel"), "f1")
        r.update("trek", "Trekking gear", "Shoes for the trek, rain jacket, tea flask for Munnar.", emptyList(), "f2")
        r.update("goa", "Goa beaches", "Beach shacks and sunsets. #travel", listOf("travel"), "f2")
        r.update("tax", "Income tax filing", "Form 16, deductions, 80C investments, deadline in July.", emptyList(), "f2")
        r.update("gst", "GST invoice", "Invoice numbering and tax rates for the business.", emptyList(), "f2")
        r.update("recipe", "Fish curry", "Kudampuli, coconut oil, curry leaves, slow cook in a clay pot.", emptyList(), "f3")
        val res = r.related("munnar", 5)
        val ids = res.map { it.id }
        assertEquals("vagamon", ids.first())
        assertTrue("trek" in ids)
        assertTrue("goa" in ids) // shares #travel only
        assertFalse("tax" in ids); assertFalse("recipe" in ids); assertFalse("gst" in ids)
        assertEquals("Shares #travel", res.first().reason)
        val trek = res.first { it.id == "trek" }
        assertTrue(trek.reason, trek.reason.startsWith("Similar words: ") && "munnar" in trek.reason)
        // incremental update: once the gear note talks about taxes only, it drops out
        r.update("trek", "Trekking gear", "Receipts for the tax filing deductions.", emptyList(), "f2")
        assertFalse("trek" in r.related("munnar", 5).map { it.id })
        r.remove("vagamon")
        assertFalse("vagamon" in r.related("munnar", 5).map { it.id })
        // shared link neighbours count
        val nb = mapOf("tax" to setOf("hub"), "gst" to setOf("hub"), "hub" to setOf("tax", "gst"))
        val t = r.related("tax", 5, nb)
        assertTrue(t.first { it.id == "gst" }.sharedNeighbours > 0)
    }

    @Test fun fastEnoughForFiveThousandNotes() {
        val rnd = Random(7)
        val vocab = List(4000) { i -> "w" + Integer.toString(i * 7919 % 99991, 36) + "x" }
        fun sentence(n: Int) = List(n) { vocab[rnd.nextInt(vocab.size)] }.joinToString(" ")
        val idx = TitleIndex()
        val rel = RelatedIndex()
        val texts = HashMap<String, String>()
        for (i in 0 until 5000) {
            val title = sentence(2 + rnd.nextInt(3))
            val body = sentence(150 + rnd.nextInt(150))
            idx.put("n$i", title); rel.update("n$i", title, "$title\n$body", if (i % 10 == 0) listOf("t${i % 7}") else emptyList(), "f${i % 5}")
            texts["n$i"] = body
        }
        val doc = NoteDocument(listOf(TextBlock(text = texts["n42"]!! + " " + texts["n43"]!!)))
        LinkExtractor.edges("n42", doc, idx) // builds the automaton
        val t0 = System.nanoTime()
        repeat(20) { LinkExtractor.edges("n42", doc, idx) }
        val perSave = (System.nanoTime() - t0) / 20 / 1_000_000.0
        assertTrue("mention scan took $perSave ms", perSave < 20.0)
        rel.related("n1") // norms
        val t1 = System.nanoTime()
        repeat(20) { i -> rel.update("n$i", "x", texts["n$i"]!!, emptyList(), "f"); rel.related("n${i + 100}") }
        val perQuery = (System.nanoTime() - t1) / 20 / 1_000_000.0
        assertTrue("related update+query took $perQuery ms", perQuery < 150.0)
    }
}
