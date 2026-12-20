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
import company.kunj.orangenotes.core.model.TableCell
import company.kunj.orangenotes.core.model.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownTest {
    private fun norm(b: Block): Block = when (b) {
        is TextBlock -> b.copy(id = "", spans = b.spans.sortedWith(compareBy({ it.start }, { it.end }, { it.type })))
        is TableBlock -> b.copy(id = "", rows = b.rows.map { r -> r.map { c -> c.copy(spans = c.spans.sortedWith(compareBy({ it.start }, { it.end }, { it.type }))) } })
        is DividerBlock -> b.copy(id = "")
        is AttachmentBlock -> b.copy(id = "")
    }
    private fun norm(d: NoteDocument) = d.blocks.map(::norm)

    private fun roundTrip(doc: NoteDocument): String {
        val md = NoteExport.toMarkdown(doc)
        assertEquals("round trip of:\n$md\n", norm(doc), norm(NoteExport.fromMarkdown(md)))
        // and the Markdown itself is a fixed point
        assertEquals(md, NoteExport.toMarkdown(NoteExport.fromMarkdown(md)))
        return md
    }

    private fun p(text: String, vararg spans: Span) = TextBlock(text = text, spans = spans.toList())
    private fun li(text: String, kind: ListKind = ListKind.BULLET, indent: Int = 0, checked: Boolean = false) = TextBlock(text = text, list = kind, indent = indent, checked = checked)

    @Test fun headingsAndParagraphs() {
        val md = roundTrip(NoteDocument(listOf(
            TextBlock(text = "Trip plan", style = ParagraphStyle.TITLE),
            TextBlock(text = "Day one", style = ParagraphStyle.HEADING),
            TextBlock(text = "Morning", style = ParagraphStyle.SUBHEADING),
            p("Walk to the harbour."),
            p("Then coffee."),
        )))
        assertEquals("# Trip plan\n\n## Day one\n\n### Morning\n\nWalk to the harbour.\n\nThen coffee.", md)
    }

    @Test fun listsWithIndentChecklistsAndNumbers() {
        val md = roundTrip(NoteDocument(listOf(
            li("fruit"), li("apples", indent = 1), li("granny smith", indent = 2), li("veg"),
            p("Steps"),
            li("first", ListKind.NUMBER), li("second", ListKind.NUMBER), li("nested", ListKind.NUMBER, 1), li("third", ListKind.NUMBER),
            p("Todo"),
            li("buy milk", ListKind.CHECK), li("call mum", ListKind.CHECK, checked = true), li("sub task", ListKind.CHECK, 1),
            li("dash one", ListKind.DASH), li("dash two", ListKind.DASH, 2),
        )))
        assertTrue(md, md.contains("- fruit\n    - apples\n        - granny smith\n- veg"))
        assertTrue(md, md.contains("1. first\n2. second\n    1. nested\n3. third"))
        assertTrue(md, md.contains("- [ ] buy milk\n- [x] call mum\n    - [ ] sub task"))
        assertTrue(md, md.contains("+ dash one\n        + dash two"))
    }

    @Test fun inlineStyles() {
        val md = roundTrip(NoteDocument(listOf(
            p("bold italic strike under mark link plain",
                Span(0, 4, SpanType.BOLD), Span(5, 11, SpanType.ITALIC), Span(12, 18, SpanType.STRIKE), Span(19, 24, SpanType.UNDERLINE),
                Span(25, 29, SpanType.HIGHLIGHT, "orange"), Span(30, 34, SpanType.LINK, "https://example.com/a_(b)?q=1")),
            p("pink text", Span(0, 4, SpanType.HIGHLIGHT, "pink")),
            p("note link", Span(0, 9, SpanType.LINK, "orangenotes://note/abc-123")),
        )))
        assertTrue(md, md.startsWith("**bold** *italic* ~~strike~~ <u>under</u> ==mark== [link](https://example.com/a_(b)?q=1) plain"))
        assertTrue(md, md.contains("<mark class=\"pink\">pink</mark> text"))
    }

    @Test fun nestedAndOverlappingSpans() {
        roundTrip(NoteDocument(listOf(
            p("all bold with italic inside", Span(0, 27, SpanType.BOLD), Span(14, 20, SpanType.ITALIC)),
            p("same range", Span(0, 10, SpanType.BOLD), Span(0, 10, SpanType.ITALIC), Span(0, 10, SpanType.STRIKE)),
            p("abcdefgh", Span(0, 5, SpanType.BOLD), Span(3, 8, SpanType.ITALIC)),
            p("adjacent", Span(0, 3, SpanType.BOLD), Span(3, 8, SpanType.ITALIC)),
            p("adjacent", Span(0, 3, SpanType.ITALIC), Span(3, 8, SpanType.BOLD)),
            p("bold link here", Span(0, 9, SpanType.BOLD), Span(5, 14, SpanType.LINK, "https://x.y")),
            p("link with bold", Span(0, 14, SpanType.LINK, "https://x.y/z"), Span(10, 14, SpanType.BOLD)),
        )))
    }

    @Test fun specialCharactersAreEscaped() {
        roundTrip(NoteDocument(listOf(
            p("2 * 3 * 4 = 24 and a_b_c and _x_ and [not a link](nope) and `tick` <u> \\ back"),
            p("# not a heading"), p("- not a list"), p("+ nor this"), p("1. not numbered"), p("> not a quote"), p("---"),
            p("| not | a table |"), p("a == b ~~ c"), p("```"), p("#tag stays a tag"), p("***"), p("___"),
            li("[ ] literal brackets"), li("# hash in list"), li("- dash in list"),
            p("x=", Span(0, 2, SpanType.HIGHLIGHT, "orange")), p("~a~", Span(0, 3, SpanType.STRIKE)),
            p("emoji 🙂 ünïcödé 日本語", Span(6, 8, SpanType.BOLD)),
        )))
    }

    @Test fun quotesCodeDividerAndBlankLines() {
        val md = roundTrip(NoteDocument(listOf(
            TextBlock(text = "To be", quote = true), TextBlock(text = "", quote = true), TextBlock(text = "or not", quote = true, spans = listOf(Span(3, 6, SpanType.BOLD))),
            TextBlock(text = "quoted item", quote = true, list = ListKind.BULLET),
            p(""),
            TextBlock(text = "fun main() {", style = ParagraphStyle.MONOSPACED),
            TextBlock(text = "    println(\"*hi*\")", style = ParagraphStyle.MONOSPACED),
            TextBlock(text = "", style = ParagraphStyle.MONOSPACED),
            TextBlock(text = "}", style = ParagraphStyle.MONOSPACED),
            DividerBlock(),
            p("after"), p(""), p(""), p("two blank lines above"),
            li("item"), p(""), li("item after blank"),
        )))
        assertTrue(md, md.contains("> To be\n>\n> or **not**\n> - quoted item"))
        assertTrue(md, md.contains("```\nfun main() {\n    println(\"*hi*\")\n\n}\n```\n\n---\n\nafter"))
    }

    @Test fun tables() {
        val t = TableBlock(rows = listOf(
            listOf(TableCell("Name"), TableCell("Qty"), TableCell("Note")),
            listOf(TableCell("Apples", listOf(Span(0, 6, SpanType.BOLD))), TableCell("3"), TableCell("a | b")),
            listOf(TableCell(""), TableCell("line one\nline two"), TableCell("")),
        ))
        val md = roundTrip(NoteDocument(listOf(p("before"), t, p("after"))))
        assertTrue(md, md.contains("| Name | Qty | Note |\n| --- | --- | --- |\n| **Apples** | 3 | a \\| b |\n| | line one<br>line two | |"))
    }

    @Test fun softBreakInsideParagraph() {
        roundTrip(NoteDocument(listOf(p("first\nsecond", Span(0, 5, SpanType.BOLD)))))
    }

    @Test fun attachmentsBecomeImagesOrLinks() {
        val doc = NoteDocument(listOf(p("pic"), AttachmentBlock(attachmentId = "a1"), AttachmentBlock(attachmentId = "a2")))
        val md = MarkdownWriter.write(doc) { id -> if (id == "a1") AttachmentRef("Photo [1]", "Attachments/photo%201.jpg", true) else AttachmentRef("Report", "Attachments/report.pdf", false) }
        assertEquals("pic\n\n![Photo \\[1\\]](Attachments/photo%201.jpg)\n\n[Report](Attachments/report.pdf)", md)
        assertEquals("pic\n\n![Attachment](attachments/a1)\n\n![Attachment](attachments/a2)", NoteExport.toMarkdown(doc))
        val back = NoteExport.fromMarkdown(md).blocks
        assertEquals(3, back.size)
        assertEquals(listOf(Span(0, 9, SpanType.LINK, "Attachments/photo%201.jpg")), (back[1] as TextBlock).spans)
        assertEquals("Photo [1]", (back[1] as TextBlock).text)
    }

    @Test fun parsesMarkdownFromTheWild() {
        val doc = NoteExport.fromMarkdown(
            "Title\r\n=====\r\n" + // setext underline is not supported: stays text
                "# Real title #\n\nSome __bold__ and _italic_ text with `code` and snake_case_word, 2 * 3.\n" +
                "* star bullet\n  * two-space nested\n    * deeper\n1) paren number\n\n" +
                "- [X] done\n- [ ] todo\n\n" +
                "> quote **bold**\n\n" +
                "~~~kotlin\nval x = 1\n~~~\n\n" +
                "a | b\n--|--\n1 | 2\n\n" +
                "***\n\n#### deep heading\n<https://kunj.company> and ![](img/cat.png)"
        ).blocks
        val texts = doc.filterIsInstance<TextBlock>()
        val real = texts.first { it.text == "Real title" }
        assertEquals(ParagraphStyle.TITLE, real.style)
        val para = texts.first { it.text.startsWith("Some bold") }
        assertEquals("Some bold and italic text with code and snake_case_word, 2 * 3.", para.text)
        assertEquals(listOf(Span(5, 9, SpanType.BOLD), Span(14, 20, SpanType.ITALIC)), para.spans)
        assertEquals(listOf(0, 1, 2), texts.filter { it.list == ListKind.BULLET }.map { it.indent })
        assertEquals(ListKind.NUMBER, texts.first { it.text == "paren number" }.list)
        assertEquals(listOf(true, false), texts.filter { it.list == ListKind.CHECK }.map { it.checked })
        val quote = texts.first { it.quote }
        assertEquals("quote bold", quote.text); assertEquals(listOf(Span(6, 10, SpanType.BOLD)), quote.spans)
        assertEquals(ParagraphStyle.MONOSPACED, texts.first { it.text == "val x = 1" }.style)
        val table = doc.filterIsInstance<TableBlock>().single()
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")), table.rows.map { r -> r.map { it.text } })
        assertEquals(1, doc.count { it is DividerBlock })
        assertEquals(ParagraphStyle.SUBHEADING, texts.first { it.text == "deep heading" }.style)
        val last = texts.last()
        assertEquals("https://kunj.company and cat.png", last.text)
        assertEquals(listOf(Span(0, 20, SpanType.LINK, "https://kunj.company"), Span(25, 32, SpanType.LINK, "img/cat.png")), last.spans)
    }

    @Test fun emptyAndWhitespaceInput() {
        assertEquals(0, NoteExport.fromMarkdown("").blocks.size)
        assertEquals(0, NoteExport.fromMarkdown("\n\n  \n").blocks.size)
        assertEquals("", NoteExport.toMarkdown(NoteDocument()))
        assertEquals(1, NoteExport.fromMarkdown("hello\n").blocks.size)
    }

    @Test fun plainText() {
        val doc = NoteDocument(listOf(
            TextBlock(text = "Title", style = ParagraphStyle.TITLE), p("body", Span(0, 4, SpanType.BOLD)),
            li("a"), li("b", indent = 1), li("one", ListKind.NUMBER), li("two", ListKind.NUMBER), li("x", ListKind.CHECK, checked = true), li("y", ListKind.CHECK), li("d", ListKind.DASH),
            TableBlock(rows = listOf(listOf(TableCell("h1"), TableCell("h2")), listOf(TableCell("1"), TableCell("2")))),
            DividerBlock(), AttachmentBlock(attachmentId = "zzz"),
        ))
        assertEquals("Title\nbody\n• a\n\t• b\n1. one\n2. two\n☑ x\n☐ y\n– d\nh1\th2\n1\t2\n———", NoteExport.toPlainText(doc))
    }

    @Test fun numberingRestartsPerListAndLevel() {
        val blocks = listOf(
            li("a", ListKind.NUMBER), li("b", ListKind.NUMBER), li("b1", ListKind.NUMBER, 1), li("b2", ListKind.NUMBER, 1), li("c", ListKind.NUMBER),
            li("c1", ListKind.NUMBER, 1), p("break"), li("x", ListKind.NUMBER), li("bullet"), li("y", ListKind.NUMBER),
        )
        assertEquals(listOf(1, 2, 1, 2, 3, 1, 0, 1, 0, 1), ListNumbering.numbers(blocks).toList())
    }
}
