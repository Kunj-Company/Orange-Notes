package company.kunj.orangenotes.features.integration

import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareMapperTest {
    @Test fun fromPartsNormalisesTextAndDropsRedundantSubject() {
        val c = ShareMapper.fromParts("\r\nKunj — tools\r\nhttps://kunj.company\n\n", "Kunj — tools", null, emptyList())
        assertEquals("Kunj — tools\nhttps://kunj.company", c.text)
        assertEquals("", c.subject) // already part of the text
        assertEquals("Page title", ShareMapper.fromParts("https://example.com", " Page title ", null, emptyList()).subject)
        assertTrue(ShareMapper.fromParts(null, null, null, emptyList()).isEmpty)
    }

    @Test fun processTextWinsOverExtraText() {
        assertEquals("selected words", ShareMapper.fromParts("other", null, "selected words", emptyList()).text)
    }

    @Test fun duplicateAndBlankStreamsAreDropped() {
        val items = listOf(SharedItem("content://a/1", "image/png"), SharedItem("content://a/1", "image/png"), SharedItem(" "), SharedItem("content://a/2"))
        assertEquals(listOf("content://a/1", "content://a/2"), ShareMapper.fromParts(null, null, null, items).items.map { it.uri })
    }

    @Test fun linkSpansCoverUrlsWithoutTrailingPunctuation() {
        val text = "See https://example.com/a?b=1, then (www.kunj.company/apps). Done."
        val spans = ShareMapper.linkSpans(text)
        assertEquals(2, spans.size)
        assertTrue(spans.all { it.type == SpanType.LINK })
        assertEquals("https://example.com/a?b=1", text.substring(spans[0].start, spans[0].end))
        assertEquals("https://example.com/a?b=1", spans[0].arg)
        assertEquals("www.kunj.company/apps", text.substring(spans[1].start, spans[1].end))
        assertEquals("https://www.kunj.company/apps", spans[1].arg)
    }

    @Test fun linkSpansKeepBalancedBracketsAndIgnoreNonLinks() {
        val wiki = "https://en.wikipedia.org/wiki/Orange_(fruit)"
        assertEquals(wiki, ShareMapper.linkSpans("Read $wiki.").single().arg)
        assertTrue(ShareMapper.linkSpans("no links here, not even www. or http://").isEmpty())
        assertTrue(ShareMapper.linkSpans("").isEmpty())
    }

    @Test fun newNoteFromSharedLink() {
        val content = SharedContent(text = "https://kunj.company", subject = "Kunj")
        val blocks = ShareMapper.buildBlocks(content, comment = "", attachmentIds = emptyList(), newNote = true, firstStyle = ParagraphStyle.TITLE)
        assertEquals(2, blocks.size)
        val title = blocks[0] as TextBlock; val link = blocks[1] as TextBlock
        assertEquals("Kunj", title.text); assertEquals(ParagraphStyle.TITLE, title.style); assertTrue(title.spans.isEmpty())
        assertEquals("https://kunj.company", link.text); assertEquals(ParagraphStyle.BODY, link.style)
        assertEquals(SpanType.LINK, link.spans.single().type); assertEquals(0, link.spans.single().start); assertEquals(20, link.spans.single().end)
    }

    @Test fun commentComesFirstAndBecomesTheTitle() {
        val blocks = ShareMapper.buildBlocks(SharedContent(text = "line one\nline two"), "My thoughts\nmore", listOf("att-1", "att-2"), newNote = true, firstStyle = ParagraphStyle.HEADING)
        assertEquals(listOf("My thoughts", "more", "line one", "line two"), blocks.filterIsInstance<TextBlock>().map { it.text })
        assertEquals(listOf(ParagraphStyle.HEADING, ParagraphStyle.BODY, ParagraphStyle.BODY, ParagraphStyle.BODY), blocks.filterIsInstance<TextBlock>().map { it.style })
        // Attachments follow the text, in order.
        assertEquals(listOf("att-1", "att-2"), blocks.takeLast(2).map { (it as AttachmentBlock).attachmentId })
    }

    @Test fun imageOnlyShareStillGetsATitleParagraph() {
        val blocks = ShareMapper.buildBlocks(SharedContent(items = listOf(SharedItem("content://x", "image/jpeg"))), "", listOf("att"), newNote = true)
        assertEquals(2, blocks.size)
        assertEquals("", (blocks[0] as TextBlock).text); assertEquals(ParagraphStyle.TITLE, (blocks[0] as TextBlock).style)
        assertEquals("att", (blocks[1] as AttachmentBlock).attachmentId)
    }

    @Test fun appendedContentIsBodyTextAfterTheExistingNote() {
        val existing = NoteDocument(listOf(TextBlock(text = "Reading list"), TextBlock(text = "item"), TextBlock(text = ""), TextBlock(text = "  ")))
        val blocks = ShareMapper.buildBlocks(SharedContent(text = "www.example.org"), "", listOf("a"), newNote = false)
        assertTrue(blocks.filterIsInstance<TextBlock>().all { it.style == ParagraphStyle.BODY })
        val merged = ShareMapper.append(existing, blocks)
        assertEquals(listOf("Reading list", "item", "www.example.org"), merged.blocks.filterIsInstance<TextBlock>().map { it.text })
        assertTrue(merged.blocks.last() is AttachmentBlock)
        // Existing block ids are untouched.
        assertEquals(existing.blocks[0].id, merged.blocks[0].id)
        // Nothing to add = unchanged document.
        assertEquals(existing, ShareMapper.append(existing, emptyList()))
        // A note that is only an empty paragraph keeps it as the title line.
        val empty = NoteDocument(listOf(TextBlock(text = "")))
        assertEquals(2, ShareMapper.append(empty, blocks.take(1)).blocks.size)
    }

    @Test fun attachmentKinds() {
        assertEquals(AttachmentKind.IMAGE, ShareMapper.kindFor("image/heic"))
        assertEquals(AttachmentKind.VIDEO, ShareMapper.kindFor("video/mp4"))
        assertEquals(AttachmentKind.AUDIO, ShareMapper.kindFor("audio/mpeg"))
        assertEquals(AttachmentKind.FILE, ShareMapper.kindFor("application/pdf", "report.pdf"))
        // No usable MIME type: fall back to the file extension.
        assertEquals(AttachmentKind.IMAGE, ShareMapper.kindFor("", "IMG_0001.JPG"))
        assertEquals(AttachmentKind.AUDIO, ShareMapper.kindFor("application/octet-stream", "memo.m4a"))
        assertEquals(AttachmentKind.FILE, ShareMapper.kindFor("", ""))
    }

    @Test fun summaryLine() {
        assertEquals("Kunj · https://kunj.company", ShareMapper.summary(SharedContent("https://kunj.company\nmore", "Kunj")))
        assertEquals("3 Photos", ShareMapper.summary(SharedContent(items = List(3) { SharedItem("content://p/$it", "image/png") })))
        assertEquals("2 Items", ShareMapper.summary(SharedContent(items = listOf(SharedItem("content://a", "image/png"), SharedItem("content://b", "application/pdf")))))
        assertEquals("report.pdf", ShareMapper.summary(SharedContent(items = listOf(SharedItem("content://a", "application/pdf", "report.pdf")))))
        assertEquals("1 Photo", ShareMapper.summary(SharedContent(items = listOf(SharedItem("content://a", "image/png")))))
        assertFalse(ShareMapper.summary(SharedContent()).isBlank())
    }
}
