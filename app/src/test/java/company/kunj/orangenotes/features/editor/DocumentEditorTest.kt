package company.kunj.orangenotes.features.editor

import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NOTE_LINK_PREFIX
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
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

class DocumentEditorTest {
    private var now = 0L
    private fun editor(vararg blocks: Block) = DocumentEditor(NoteDocument(blocks.toList())) { now }
    private fun p(text: String, id: String = text.ifEmpty { "empty" }, style: ParagraphStyle = ParagraphStyle.BODY, list: ListKind = ListKind.NONE,
                  indent: Int = 0, checked: Boolean = false, spans: List<Span> = emptyList(), quote: Boolean = false, collapsed: Boolean = false) =
        TextBlock(id, text, spans, style, list, checked, indent, quote, collapsed)
    private fun DocumentEditor.texts() = blocks.map { (it as? TextBlock)?.text ?: "<${it::class.simpleName}>" }
    private fun DocumentEditor.t(i: Int) = blocks[i] as TextBlock
    /** Types [s] one character at a time at the caret of the focused block. */
    private fun DocumentEditor.type(s: String) {
        for (ch in s) {
            val f = focus!!
            val b = textBlock(f.blockId)!!
            val nt = b.text.substring(0, f.min) + ch + b.text.substring(f.max)
            applyTextChange(b.id, nt, f.min + 1)
        }
    }

    // ---------- spans on edit ----------

    @Test fun insertInsideSpanExtends_atEdgesFollowsCharBefore() {
        val e = editor(p("hello world", "a", spans = listOf(Span(0, 5, SpanType.BOLD))))
        e.setSelection("a", 2)
        e.applyTextChange("a", "heXllo world", 3)
        assertEquals(listOf(Span(0, 6, SpanType.BOLD)), e.t(0).spans)
        // at the end of the bold word: the typed char inherits bold (char before caret is bold)
        e.setSelection("a", 6)
        e.applyTextChange("a", "heXlloY world", 7)
        assertEquals(listOf(Span(0, 7, SpanType.BOLD)), e.t(0).spans)
        // at the very start: not bold
        e.setSelection("a", 0)
        e.applyTextChange("a", "ZheXlloY world", 1)
        assertEquals(listOf(Span(1, 8, SpanType.BOLD)), e.t(0).spans)
    }

    @Test fun deleteShrinksAndRemovesSpans() {
        val e = editor(p("abcdef", "a", spans = listOf(Span(1, 3, SpanType.ITALIC), Span(4, 6, SpanType.BOLD))))
        e.setSelection("a", 3)
        e.applyTextChange("a", "adef", 1) // removed "bc"
        assertEquals(listOf(Span(2, 4, SpanType.BOLD)), e.t(0).spans)
    }

    @Test fun replaceSelectionKeepsStyleOfFirstReplacedChar() {
        val e = editor(p("one two", "a", spans = listOf(Span(4, 7, SpanType.BOLD))))
        e.setSelection("a", 4, 7)
        e.applyTextChange("a", "one X", 5)
        assertEquals(listOf(Span(4, 5, SpanType.BOLD)), e.t(0).spans)
    }

    @Test fun linkDoesNotGrowAtItsEnd_butGrowsInside() {
        val e = editor(p("go here now", "a", spans = listOf(Span(3, 7, SpanType.LINK, "https://x.y"))))
        e.setSelection("a", 7)
        e.applyTextChange("a", "go here! now", 8)
        assertEquals(listOf(Span(3, 7, SpanType.LINK, "https://x.y")), e.t(0).spans)
        e.setSelection("a", 5)
        e.applyTextChange("a", "go heZre! now", 6)
        assertEquals(listOf(Span(3, 8, SpanType.LINK, "https://x.y")), e.t(0).spans)
    }

    @Test fun repeatedCharactersDiffUsesCaret() {
        val e = editor(p("aaa", "a", spans = listOf(Span(0, 1, SpanType.BOLD))))
        e.setSelection("a", 3)
        e.applyTextChange("a", "aaaa", 4) // appended at the end, not after the bold char
        assertEquals(listOf(Span(0, 1, SpanType.BOLD)), e.t(0).spans)
    }

    @Test fun pendingStyleAppliesToNextTypedText_andCanSwitchOff() {
        val e = editor(p("ab", "a"))
        e.setSelection("a", 2)
        e.toggleStyle(SpanType.BOLD)
        assertTrue(e.isActive(SpanType.BOLD))
        e.type("cd")
        assertEquals(listOf(Span(2, 4, SpanType.BOLD)), e.t(0).spans)
        assertTrue(e.isActive(SpanType.BOLD))
        e.toggleStyle(SpanType.BOLD)
        assertFalse(e.isActive(SpanType.BOLD))
        e.type("e")
        assertEquals(listOf(Span(2, 4, SpanType.BOLD)), e.t(0).spans)
    }

    @Test fun toggleStyleOverSelection_addsThenRemoves_andPartialBecomesFull() {
        val e = editor(p("hello world", "a", spans = listOf(Span(0, 3, SpanType.BOLD))))
        e.setSelection("a", 0, 5)
        e.toggleStyle(SpanType.BOLD)
        assertEquals(listOf(Span(0, 5, SpanType.BOLD)), e.t(0).spans)
        e.toggleStyle(SpanType.BOLD)
        assertTrue(e.t(0).spans.isEmpty())
        e.setSelection("a", 6, 11)
        e.toggleStyle(SpanType.HIGHLIGHT, "mint")
        e.toggleStyle(SpanType.HIGHLIGHT, "pink") // recolours
        assertEquals(listOf(Span(6, 11, SpanType.HIGHLIGHT, "pink")), e.t(0).spans)
        e.setSelection("a", 8, 9)
        e.clearHighlight()
        assertEquals(listOf(Span(6, 8, SpanType.HIGHLIGHT, "pink"), Span(9, 11, SpanType.HIGHLIGHT, "pink")), e.t(0).spans)
    }

    // ---------- enter ----------

    @Test fun enterSplitsBlockAndSpans_titleIsFollowedByBody() {
        val e = editor(p("Hello World", "a", style = ParagraphStyle.TITLE, spans = listOf(Span(3, 8, SpanType.BOLD))))
        e.setSelection("a", 5)
        e.enter()
        assertEquals(listOf("Hello", " World"), e.texts())
        assertEquals(ParagraphStyle.TITLE, e.t(0).style); assertEquals(ParagraphStyle.BODY, e.t(1).style)
        assertEquals(listOf(Span(3, 5, SpanType.BOLD)), e.t(0).spans)
        assertEquals(listOf(Span(0, 3, SpanType.BOLD)), e.t(1).spans)
        assertEquals(Caret(e.t(1).id, 0), e.focus)
        assertEquals("a", e.t(0).id)
    }

    @Test fun enterWithSelectionDeletesIt() {
        val e = editor(p("abcdef", "a"))
        e.setSelection("a", 2, 4)
        e.enter()
        assertEquals(listOf("ab", "ef"), e.texts())
    }

    @Test fun enterAtStartPushesParagraphDownKeepingId() {
        val e = editor(p("Title", "a", style = ParagraphStyle.HEADING), p("x", "b"))
        e.setSelection("a", 0)
        e.enter()
        assertEquals(listOf("", "Title", "x"), e.texts())
        assertEquals("a", e.t(1).id)
        assertEquals(Caret("a", 0), e.focus)
    }

    @Test fun enterContinuesList_emptyItemOutdentsThenExits() {
        val e = editor(p("milk", "a", list = ListKind.CHECK, indent = 1, checked = true))
        e.setSelection("a", 4)
        e.enter()
        val n = e.t(1)
        assertEquals(ListKind.CHECK, n.list); assertEquals(1, n.indent); assertFalse(n.checked)
        e.enter() // empty item: outdent
        assertEquals(2, e.blocks.size); assertEquals(0, e.t(1).indent); assertEquals(ListKind.CHECK, e.t(1).list)
        e.enter() // empty item at level 0: leave the list
        assertEquals(2, e.blocks.size); assertEquals(ListKind.NONE, e.t(1).list)
        e.enter() // plain empty paragraph: new paragraph
        assertEquals(3, e.blocks.size)
    }

    @Test fun enterOnEmptyQuoteLeavesQuote() {
        val e = editor(p("", "a", quote = true))
        e.setSelection("a", 0)
        e.enter()
        assertEquals(1, e.blocks.size); assertFalse(e.t(0).quote)
    }

    // ---------- backspace ----------

    @Test fun backspaceRemovesListThenQuoteThenIndentThenMerges() {
        val e = editor(p("one", "a"), p("two", "b", list = ListKind.BULLET, indent = 1, quote = true, spans = listOf(Span(0, 3, SpanType.BOLD))))
        e.setSelection("b", 0)
        e.backspaceAtStart("b"); assertEquals(ListKind.NONE, e.t(1).list)
        e.backspaceAtStart("b"); assertFalse(e.t(1).quote)
        e.backspaceAtStart("b"); assertEquals(0, e.t(1).indent)
        e.backspaceAtStart("b")
        assertEquals(listOf("onetwo"), e.texts())
        assertEquals(listOf(Span(3, 6, SpanType.BOLD)), e.t(0).spans)
        assertEquals(Caret("a", 3), e.focus)
    }

    @Test fun backspaceIntoEmptyLineKeepsCurrentBlock_andFirstBlockIsNoop() {
        val e = editor(p("", "a", style = ParagraphStyle.TITLE), p("text", "b"))
        e.backspaceAtStart("b")
        assertEquals(listOf("text"), e.texts()); assertEquals("b", e.t(0).id); assertEquals(Caret("b", 0), e.focus)
        val c = e.changeCount
        e.backspaceAtStart("b")
        assertEquals(c, e.changeCount)
    }

    @Test fun backspaceDeletesDividerOrAttachmentBefore_andEntersTable() {
        val e = editor(p("a", "a"), DividerBlock("d"), AttachmentBlock("att", "x"), p("b", "b"))
        e.backspaceAtStart("b"); assertEquals(listOf("a", "<DividerBlock>", "b"), e.texts())
        e.backspaceAtStart("b"); assertEquals(listOf("a", "b"), e.texts())
        val t = editor(TableBlock("t", listOf(listOf(TableCell("x"), TableCell("yz")))), p("", "b"), p("c", "c"))
        t.backspaceAtStart("b")
        assertEquals(2, t.blocks.size)
        assertEquals(Caret("t", 2, 2, 0, 1), t.focus)
    }

    @Test fun deleteAtEndPullsNextParagraph() {
        val e = editor(p("ab", "a"), p("cd", "b"))
        e.deleteAtEnd("a")
        assertEquals(listOf("abcd"), e.texts()); assertEquals(Caret("a", 2), e.focus)
    }

    // ---------- paragraph attributes, auto lists ----------

    @Test fun autoListTriggers() {
        for ((typed, kind) in listOf("- " to ListKind.DASH, "* " to ListKind.BULLET, "1. " to ListKind.NUMBER)) {
            val e = editor(p("", "a"))
            e.setSelection("a", 0)
            e.type(typed)
            assertEquals(kind, e.t(0).list); assertEquals("", e.t(0).text); assertEquals(Caret("a", 0), e.focus)
            e.undo()
            assertEquals(typed, e.t(0).text); assertEquals(ListKind.NONE, e.t(0).list)
        }
        val e = editor(p("x", "a"))
        e.setSelection("a", 1)
        e.type("- ")
        assertEquals(ListKind.NONE, e.t(0).list) // not at line start
        val l = editor(p("", "a", list = ListKind.BULLET))
        l.setSelection("a", 0); l.type("- ")
        assertEquals("- ", l.t(0).text)
    }

    @Test fun applyTextChangeReportsRewrite() {
        val e = editor(p("-", "a"))
        e.setSelection("a", 1)
        assertTrue(e.applyTextChange("a", "- ", 2))
        assertFalse(e.applyTextChange("a", "x", 1))
    }

    @Test fun setListTogglesAndStyleAndQuoteAndIndentClamp() {
        val e = editor(p("x", "a"))
        e.setSelection("a", 0)
        e.setList(ListKind.NUMBER); assertEquals(ListKind.NUMBER, e.t(0).list)
        e.setList(ListKind.CHECK); assertEquals(ListKind.CHECK, e.t(0).list)
        e.setList(ListKind.CHECK); assertEquals(ListKind.NONE, e.t(0).list)
        e.setParagraphStyle(ParagraphStyle.HEADING); assertEquals(ParagraphStyle.HEADING, e.t(0).style)
        e.toggleQuote(); assertTrue(e.t(0).quote)
        repeat(10) { e.indent() }; assertEquals(NoteDocument.MAX_INDENT, e.t(0).indent)
        repeat(10) { e.outdent() }; assertEquals(0, e.t(0).indent)
    }

    // ---------- numbering ----------

    @Test fun numberingWithNestingAndRestarts() {
        val N = ListKind.NUMBER
        val e = editor(
            p("a", list = N), p("b", list = N), p("b1", list = N, indent = 1), p("b2", list = N, indent = 1), p("c", list = N),
            p("c1", list = N, indent = 1), p("bullet", list = ListKind.BULLET), p("d", list = N), p("plain"), p("e", list = N),
        )
        assertEquals(listOf(1, 2, 1, 2, 3, 1, 0, 1, 0, 1), e.renderItems().map { it.ordinal })
    }

    @Test fun numberingContinuesAcrossNestedBullets() {
        val e = editor(p("a", list = ListKind.NUMBER), p("sub", list = ListKind.BULLET, indent = 1), p("b", list = ListKind.NUMBER))
        assertEquals(listOf(1, 0, 2), e.renderItems().map { it.ordinal })
    }

    // ---------- checklists ----------

    @Test fun toggleCheckedManualKeepsOrder() {
        val C = ListKind.CHECK
        val e = editor(p("a", list = C), p("b", list = C), p("c", list = C))
        e.toggleChecked("a")
        assertEquals(listOf("a", "b", "c"), e.texts()); assertTrue(e.t(0).checked)
    }

    @Test fun autoSortMovesCheckedToBottomOfRunAndBackUp() {
        val C = ListKind.CHECK
        val e = editor(p("intro"), p("a", list = C), p("b", list = C), p("c", list = C), p("outro"), p("z", list = C))
        e.autoSortChecked = true
        e.toggleChecked("a")
        assertEquals(listOf("intro", "b", "c", "a", "outro", "z"), e.texts())
        e.toggleChecked("b") // checked items keep their relative order
        assertEquals(listOf("intro", "c", "b", "a", "outro", "z"), e.texts())
        e.toggleChecked("a") // unchecking goes back above the checked ones
        assertEquals(listOf("intro", "c", "a", "b", "outro", "z"), e.texts())
        assertFalse((e.block("a") as TextBlock).checked)
        e.undo()
        assertTrue((e.block("a") as TextBlock).checked)
    }

    @Test fun autoSortKeepsChildrenWithParent() {
        val C = ListKind.CHECK
        val e = editor(p("a", list = C), p("a1", list = C, indent = 1), p("a2", list = C, indent = 1), p("b", list = C))
        e.autoSortChecked = true
        e.toggleChecked("a")
        assertEquals(listOf("b", "a", "a1", "a2"), e.texts())
        e.toggleChecked("a1")
        assertEquals(listOf("b", "a", "a2", "a1"), e.texts())
    }

    @Test fun checklistMenuActions() {
        val C = ListKind.CHECK
        val e = editor(p("a", list = C, checked = true), p("b", list = C), p("c", list = C, checked = true), p("x"))
        e.moveCheckedToBottom("b"); assertEquals(listOf("b", "a", "c", "x"), e.texts())
        e.checkAll("a"); assertTrue(e.blocks.take(3).all { (it as TextBlock).checked })
        e.uncheckAll("a"); assertTrue(e.blocks.take(3).none { (it as TextBlock).checked })
        e.toggleChecked("b"); e.deleteChecked("a")
        assertEquals(listOf("a", "c", "x"), e.texts())
    }

    // ---------- moving ----------

    @Test fun moveListItemWithChildren() {
        val B = ListKind.BULLET
        val e = editor(p("a", list = B), p("b", list = B), p("b1", list = B, indent = 1), p("c", list = B))
        assertTrue(e.moveBlockUp("b")); assertEquals(listOf("b", "b1", "a", "c"), e.texts())
        assertTrue(e.moveBlockDown("b")); assertEquals(listOf("a", "b", "b1", "c"), e.texts())
        assertTrue(e.moveBlockDown("b")); assertEquals(listOf("a", "c", "b", "b1"), e.texts())
        assertFalse(e.moveBlockDown("b"))
        assertTrue(e.moveBlockUp("c")); assertEquals(listOf("c", "a", "b", "b1"), e.texts())
        assertFalse(e.moveBlockUp("c"))
        assertTrue(e.moveBlockUp("b")); assertEquals(listOf("c", "b", "b1", "a"), e.texts())
        assertTrue(e.moveBlock("a", 0)); assertEquals(listOf("a", "c", "b", "b1"), e.texts())
    }

    // ---------- collapse ----------

    @Test fun collapseHidesUntilNextHeadingOfSameOrHigherRank() {
        val e = editor(
            p("T", style = ParagraphStyle.TITLE), p("H1", style = ParagraphStyle.HEADING), p("x"), p("S", style = ParagraphStyle.SUBHEADING), p("y"),
            p("H2", style = ParagraphStyle.HEADING), p("z"),
        )
        e.toggleCollapsed("H1")
        assertEquals(listOf("T", "H1", "H2", "z"), e.renderItems().map { (it.block as TextBlock).text })
        assertEquals(setOf("x", "S", "y"), e.hiddenIds())
        e.toggleCollapsed("H1"); e.toggleCollapsed("S")
        assertEquals(listOf("T", "H1", "x", "S", "H2", "z"), e.renderItems().map { (it.block as TextBlock).text })
        e.toggleCollapsed("x") // not a heading: ignored
        assertFalse((e.block("x") as TextBlock).collapsed)
        e.toggleCollapsed("T")
        assertEquals(listOf("T"), e.renderItems().map { (it.block as TextBlock).text })
        e.revealBlock("y")
        assertFalse("y" in e.hiddenIds())
    }

    @Test fun collapsingMovesCaretOutOfHiddenSection_andEnterUncollapses() {
        val e = editor(p("H", style = ParagraphStyle.HEADING), p("x"), p("y"))
        e.setSelection("x", 1)
        e.toggleCollapsed("H")
        assertEquals(Caret("H", 1), e.focus)
        e.enter()
        assertFalse(e.t(0).collapsed)
        assertTrue(e.hiddenIds().isEmpty())
    }

    // ---------- insert blocks ----------

    @Test fun insertDividerSplitsParagraph() {
        val e = editor(p("abcd", "a"))
        e.setSelection("a", 2)
        e.insertDivider()
        assertEquals(listOf("ab", "<DividerBlock>", "cd"), e.texts())
        assertEquals(Caret(e.t(2).id, 0), e.focus)
    }

    @Test fun insertAttachmentAtEndAddsParagraphAfter_andOnEmptyLineGoesAbove() {
        val e = editor(p("abc", "a"))
        e.setSelection("a", 3)
        e.insertAttachments(listOf("att1", "att2"))
        assertEquals(listOf("abc", "<AttachmentBlock>", "<AttachmentBlock>", ""), e.texts())
        assertEquals(e.blocks.last().id, e.focus!!.blockId)
        e.insertAttachments(listOf("att3"))
        assertEquals(listOf("abc", "<AttachmentBlock>", "<AttachmentBlock>", "<AttachmentBlock>", ""), e.texts())
        e.setAllAttachmentsLarge(false)
        assertTrue(e.blocks.filterIsInstance<AttachmentBlock>().none { it.large })
        val id = e.blocks[1].id
        e.setAttachmentLarge(id, true); assertTrue((e.block(id) as AttachmentBlock).large)
        e.deleteBlock(id); assertEquals(4, e.blocks.size)
    }

    @Test fun insertTableFocusesFirstCell_andDocumentAlwaysEndsWithParagraph() {
        val e = editor(p("abc", "a"))
        e.setSelection("a", 3)
        val id = e.insertTable()
        assertEquals(Caret(id, 0, 0, 0, 0), e.focus)
        assertTrue(e.blocks.last() is TextBlock)
        assertEquals(2, (e.block(id) as TableBlock).rows.size)
        val only = DocumentEditor(NoteDocument(listOf(DividerBlock("d"))))
        assertTrue(only.blocks.last() is TextBlock)
        assertEquals(1, DocumentEditor(NoteDocument()).blocks.size)
    }

    // ---------- tables ----------

    private fun tableEditor(): DocumentEditor {
        val rows = listOf(listOf(TableCell("a"), TableCell("b")), listOf(TableCell("c"), TableCell("d")))
        return editor(TableBlock("t", rows), p("", "end"))
    }
    private fun DocumentEditor.grid() = (block("t") as TableBlock).rows.map { r -> r.joinToString("|") { it.text } }

    @Test fun tableRowAndColumnOps() {
        val e = tableEditor()
        e.addRow("t", 1); assertEquals(listOf("a|b", "|", "c|d"), e.grid())
        e.addColumn("t", 0); assertEquals(listOf("|a|b", "||", "|c|d"), e.grid())
        e.deleteColumn("t", 0); e.deleteRow("t", 1); assertEquals(listOf("a|b", "c|d"), e.grid())
        e.moveRow("t", 0, 1); assertEquals(listOf("c|d", "a|b"), e.grid())
        e.moveColumn("t", 1, 0); assertEquals(listOf("d|c", "b|a"), e.grid())
        e.undo(); e.undo(); assertEquals(listOf("a|b", "c|d"), e.grid())
        e.deleteRow("t", 0); e.deleteRow("t", 0)
        assertNull(e.block("t"))
    }

    @Test fun cellEditingSpansAndNavigation() {
        val e = tableEditor()
        e.setSelection("t", 1, 1, 0, 0)
        e.toggleStyle(SpanType.BOLD)
        e.applyCellChange("t", 0, 0, "ax", 2)
        assertEquals(TableCell("ax", listOf(Span(1, 2, SpanType.BOLD))), (e.block("t") as TableBlock).rows[0][0])
        e.enter(); assertEquals(Caret("t", 1, 1, 0, 1), e.focus)
        e.enter(); assertEquals(Caret("t", 1, 1, 1, 0), e.focus)
        e.enter(); e.enter()
        assertEquals(3, (e.block("t") as TableBlock).rows.size); assertEquals(Caret("t", 0, 0, 2, 0), e.focus)
        e.previousCell(); assertEquals(Caret("t", 1, 1, 1, 1), e.focus)
        assertTrue(e.applyCellChange("t", 1, 1, "d\ne", 3))
        assertEquals("d e", (e.block("t") as TableBlock).rows[1][1].text)
        e.setCell("t", 0, 1, "new"); assertEquals("new", (e.block("t") as TableBlock).rows[0][1].text)
    }

    @Test fun convertTableToText() {
        val e = tableEditor()
        assertEquals("a\tb\nc\td", e.tableToPlainText("t"))
        e.convertTableToText("t")
        assertEquals(listOf("a\tb", "c\td", ""), e.texts())
    }

    // ---------- links ----------

    @Test fun addEditRemoveLink() {
        val e = editor(p("see docs now", "a"))
        e.setSelection("a", 4, 8)
        e.addLink("example.com")
        assertEquals(listOf(Span(4, 8, SpanType.LINK, "https://example.com")), e.t(0).spans)
        e.setSelection("a", 6)
        val link = e.linkAtCaret()!!
        e.editLink("a", link, "https://kunj.company", "the manual")
        assertEquals("see the manual now", e.t(0).text)
        assertEquals(listOf(Span(4, 14, SpanType.LINK, "https://kunj.company")), e.t(0).spans)
        e.removeLink("a", 5)
        assertTrue(e.t(0).spans.isEmpty())
        e.setSelection("a", 0)
        e.addLink("https://a.b", "Site ")
        assertEquals("Sitesee the manual now", e.t(0).text)
        assertEquals(Span(0, 4, SpanType.LINK, "https://a.b"), e.t(0).spans.single())
    }

    @Test fun noteLinkViaDoubleChevron() {
        val e = editor(p("", "a"))
        e.setSelection("a", 0)
        e.type("see >>gro")
        assertEquals(4 to "gro", e.noteLinkQuery())
        e.completeNoteLink("note-1", "Groceries")
        assertEquals("see Groceries", e.t(0).text)
        assertEquals(listOf(Span(4, 13, SpanType.LINK, NOTE_LINK_PREFIX + "note-1")), e.t(0).spans)
        assertEquals("note-1", DocumentEditor.noteIdOf(e.t(0).spans[0].arg))
        assertNull(e.noteLinkQuery())
    }

    @Test fun tagQueryAndRanges() {
        val e = editor(p("", "a"))
        e.setSelection("a", 0)
        e.type("buy #gr")
        assertEquals(4 to "gr", e.tagQuery())
        e.completeTag("groceries")
        assertEquals("buy #groceries ", e.t(0).text)
        assertEquals(listOf(4..13), DocumentEditor.tagRanges("buy #groceries now a#b"))
        e.type("a#b")
        assertNull(e.tagQuery())
    }

    @Test fun pastedUrlBecomesLink() {
        val e = editor(p("", "a"))
        e.setSelection("a", 0)
        e.applyTextChange("a", "https://example.com/x", 21)
        assertEquals(listOf(Span(0, 21, SpanType.LINK, "https://example.com/x")), e.t(0).spans)
    }

    // ---------- find / replace ----------

    @Test fun findNextPreviousAndReplace() {
        val e = editor(p("Cat and cat", "a", spans = listOf(Span(8, 11, SpanType.BOLD))), TableBlock("t", listOf(listOf(TableCell("a cat")))), p("dog", "c"))
        e.setFind("cat")
        assertEquals(3, e.find.matches.size); assertEquals(0, e.find.current)
        assertEquals(FindMatch("a", 8, 11), e.findNext())
        assertEquals(FindMatch("t", 2, 5, 0, 0), e.findNext())
        assertEquals(FindMatch("a", 0, 3), e.findNext())
        assertEquals(FindMatch("t", 2, 5, 0, 0), e.findPrevious())
        e.setFind("cat", matchCase = true); assertEquals(2, e.find.matches.size)
        e.setFind("cat", matchCase = false)
        e.findNext() // current was the table match -> wraps to "a" 0..3
        assertEquals(FindMatch("a", 0, 3), e.find.currentMatch)
        e.replaceCurrent("Lion")
        assertEquals("Lion and cat", e.t(0).text)
        assertEquals(listOf(Span(9, 12, SpanType.BOLD)), e.t(0).spans)
        assertEquals(FindMatch("a", 9, 12), e.find.currentMatch)
        assertEquals(2, e.replaceAll("bird"))
        assertEquals("Lion and bird", e.t(0).text)
        assertEquals(listOf(Span(9, 13, SpanType.BOLD)), e.t(0).spans)
        assertEquals("a bird", (e.block("t") as TableBlock).rows[0][0].text)
        assertTrue(e.find.matches.isEmpty())
        e.undo(); assertEquals("Lion and cat", e.t(0).text)
        e.clearFind(); assertFalse(e.find.active)
    }

    @Test fun findRevealsCollapsedSection() {
        val e = editor(p("H", style = ParagraphStyle.HEADING, collapsed = true), p("needle", "n"))
        e.setFind("needle")
        assertTrue("n" in e.hiddenIds())
        e.findNext()
        assertFalse("n" in e.hiddenIds())
    }

    // ---------- undo / redo ----------

    @Test fun typingCoalescesByWord() {
        val e = editor(p("", "a"))
        e.setSelection("a", 0)
        e.type("hello world")
        e.undo(); assertEquals("hello ", e.t(0).text)
        e.undo(); assertEquals("", e.t(0).text)
        assertFalse(e.canUndo)
        e.redo(); e.redo(); assertEquals("hello world", e.t(0).text)
        assertFalse(e.canRedo)
    }

    @Test fun pauseBreaksCoalescing_andNewEditClearsRedo() {
        val e = editor(p("", "a"))
        e.setSelection("a", 0)
        e.type("ab"); now += 10_000; e.type("cd")
        e.undo(); assertEquals("ab", e.t(0).text)
        e.type("x")
        assertFalse(e.canRedo)
    }

    @Test fun undoRestoresStructureAndCaret() {
        val e = editor(p("abcd", "a"))
        e.setSelection("a", 2)
        e.enter()
        e.undo()
        assertEquals(listOf("abcd"), e.texts()); assertEquals(Caret("a", 2), e.focus)
        e.redo()
        assertEquals(listOf("ab", "cd"), e.texts())
        val epoch = e.selectionEpoch
        e.undo()
        assertTrue(e.selectionEpoch > epoch)
    }

    // ---------- paste ----------

    @Test fun pasteMultiLineSplitsIntoBlocksInheritingList() {
        val e = editor(p("ab", "a", list = ListKind.BULLET))
        e.setSelection("a", 1)
        e.paste("X\r\nY\nZ")
        assertEquals(listOf("aX", "Y", "Zb"), e.texts())
        assertTrue(e.blocks.all { (it as TextBlock).list == ListKind.BULLET })
        assertEquals(Caret(e.t(2).id, 1), e.focus)
        e.undo(); assertEquals(listOf("ab"), e.texts())
    }

    @Test fun pasteSingleLineInline_andIntoCell() {
        val e = editor(p("ab", "a"))
        e.setSelection("a", 1)
        e.paste("XY")
        assertEquals("aXYb", e.t(0).text); assertEquals(Caret("a", 3), e.focus)
        val t = tableEditor()
        t.setSelection("t", 1, 1, 0, 0)
        t.paste("x\ny")
        assertEquals("ax y", (t.block("t") as TableBlock).rows[0][0].text)
    }

    @Test fun markdownPasteUsesImporter_andFallsBackToPlain() {
        val e = editor(p("", "a"))
        e.setSelection("a", 0)
        e.markdownImporter = { NoteDocument(listOf(TextBlock("h", "Head", style = ParagraphStyle.HEADING), TextBlock("i", "item", list = ListKind.BULLET))) }
        e.paste("# Head\n- item")
        assertEquals(listOf("Head", "item"), e.texts())
        assertEquals(Caret(e.t(1).id, 4), e.focus)
        assertEquals(ParagraphStyle.HEADING, e.t(0).style); assertEquals(ListKind.BULLET, e.t(1).list)
        assertTrue(e.blocks.none { it.id == "h" }) // fresh ids
        val f = editor(p("", "a"))
        f.setSelection("a", 0)
        f.markdownImporter = { NoteDocument() } // stub importer returns nothing
        f.paste("# Head\n- item")
        assertEquals(listOf("# Head", "- item"), f.texts())
        assertTrue(DocumentEditor.looksLikeMarkdown("some **bold** text"))
        assertFalse(DocumentEditor.looksLikeMarkdown("plain text\nsecond line"))
    }

    @Test fun pasteBlocksInMiddleSplits() {
        val e = editor(p("abcd", "a"))
        e.setSelection("a", 2)
        e.pasteBlocks(listOf(TextBlock(text = "L", list = ListKind.DASH)))
        assertEquals(listOf("ab", "L", "cd"), e.texts())
        e.setSelection(e.t(1).id, 1)
        e.pasteBlocks(listOf(TextBlock(text = "bold", spans = listOf(Span(0, 4, SpanType.BOLD)))))
        assertEquals("Lbold", e.t(1).text); assertEquals(listOf(Span(1, 5, SpanType.BOLD)), e.t(1).spans)
    }

    // ---------- external merge ----------

    @Test fun mergeExternalAdoptsUnknownBlocksOnly() {
        val e = editor(p("a", "a"), p("gone", "gone"), p("", "end"))
        e.deleteBlock("gone")
        val stored = NoteDocument(listOf(p("a", "a"), p("gone", "gone"), p("", "end"), AttachmentBlock("draw", "att-9")))
        assertTrue(e.mergeExternal(stored))
        assertEquals(listOf("a", "", "<AttachmentBlock>", ""), e.texts())
        assertFalse(e.canUndo)
        assertFalse(e.mergeExternal(stored))
        val mid = editor(p("a", "a"), p("b", "b"))
        mid.mergeExternal(NoteDocument(listOf(p("a", "a"), DividerBlock("new"), p("b", "b"))))
        assertEquals(listOf("a", "<DividerBlock>", "b"), mid.texts())
    }

    // ---------- math ----------

    @Test fun mathResultsWithVariables() {
        val e = editor(p("dinner = 42", "v1"), p("tip = dinner * 15%", "v2"), p("dinner + tip =", "r"), p("2 + 3 * (4 - 1) =", "s"), p("nonsense words =", "bad"), p("no equals", "n"))
        assertEquals(mapOf("r" to "48.3", "s" to "11"), e.mathResults())
        assertEquals("48.3", e.renderItems().first { it.block.id == "r" }.mathResult)
        e.mathEnabled = false
        assertTrue(e.mathResults().isEmpty())
        assertNull(e.renderItems().first { it.block.id == "r" }.mathResult)
    }

    @Test fun mathEvaluator() {
        fun ev(s: String) = MathEval.evaluate(s)?.let(MathEval::format)
        assertEquals("7", ev("1 + 2 * 3"))
        assertEquals("9", ev("(1 + 2) × 3"))
        assertEquals("2.5", ev("10 ÷ 4"))
        assertEquals("-8", ev("-2^3"))
        assertEquals("110", ev("100 + 10%"))
        assertEquals("0.333333", ev("1/3"))
        assertEquals("1200", ev("1,000 + 200"))
        assertEquals("5", ev("sqrt(16) + 1"))
        assertEquals("6", ev("2(3)"))
        assertEquals("3", ev("max(1, 3, 2)"))
        assertEquals("120", ev("5!"))
        assertEquals("1500", ev("$1,500"))
        assertNull(ev("1 / 0")); assertNull(ev("2 +")); assertNull(ev("foo")); assertNull(ev("")); assertNull(ev("((1)"))
        assertEquals("12", MathEval.evaluate("a * 4", mapOf("a" to 3.0))?.let(MathEval::format))
    }

    // ---------- span ops ----------

    @Test fun spanOps() {
        val s = listOf(Span(0, 3, SpanType.BOLD), Span(3, 6, SpanType.BOLD), Span(2, 4, SpanType.ITALIC))
        assertEquals(listOf(Span(0, 6, SpanType.BOLD), Span(2, 4, SpanType.ITALIC)), SpanOps.normalize(s, 10))
        assertEquals(listOf(Span(0, 4, SpanType.BOLD)), SpanOps.normalize(listOf(Span(-2, 9, SpanType.BOLD)), 4))
        assertEquals(listOf(Span(0, 1, SpanType.BOLD), Span(2, 3, SpanType.BOLD)), SpanOps.clear(listOf(Span(0, 3, SpanType.BOLD)), SpanType.BOLD, 1, 2))
        assertEquals(listOf(Span(0, 2, SpanType.BOLD)), SpanOps.slice(listOf(Span(1, 5, SpanType.BOLD)), 3, 9))
        assertTrue(SpanOps.covers(s, StyleKey(SpanType.BOLD), 1, 6)); assertFalse(SpanOps.covers(s, StyleKey(SpanType.BOLD), 1, 7))
        assertEquals(setOf(StyleKey(SpanType.BOLD)), SpanOps.stylesAtCaret(listOf(Span(0, 3, SpanType.BOLD), Span(3, 5, SpanType.ITALIC)), 3))
        assertNotNull(SpanOps.spanAt(s, SpanType.ITALIC, 3)); assertNull(SpanOps.spanAt(s, SpanType.ITALIC, 4))
    }

    @Test fun selectionChangesDoNotBumpEpochOrChangeCount() {
        val e = editor(p("abc", "a"))
        val ep = e.selectionEpoch; val cc = e.changeCount
        e.setSelection("a", 1, 2)
        assertEquals(ep, e.selectionEpoch); assertEquals(cc, e.changeCount)
        e.applyTextChange("a", "abcd", 4)
        assertEquals(ep, e.selectionEpoch); assertEquals(cc + 1, e.changeCount)
        e.focusBlock("a", 1)
        assertEquals(ep + 1, e.selectionEpoch)
    }
}
