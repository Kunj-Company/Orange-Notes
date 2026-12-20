package company.kunj.orangenotes.features.capture

import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TextBlock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ArticleExtractorTest {
    private fun fixture(name: String) = javaClass.classLoader!!.getResource("capture/$name")!!.readText()
    private fun texts(a: Article) = a.blocks.map { it.text }

    @Test fun blogPost_keepsArticle_dropsChrome() {
        Locale.setDefault(Locale.UK)
        val a = ArticleExtractor.extract(fixture("blog.html"), "https://slownotes.example/posts/week")
        assertEquals("How I plan my week", a.title)
        assertEquals("Slow Notes", a.siteName)
        assertEquals("Asha Menon", a.byline)
        assertEquals("3 November 2026", a.published)
        assertEquals("https://slownotes.example/img/week.jpg", a.leadImage)
        val t = texts(a)
        // The H1 (same as the title), nav, sidebar, share buttons, comments and footer are gone.
        assertFalse(t.any { it.contains("Popular posts") || it.contains("Share on") || it.contains("comments") || it.contains("All rights") || it == "How I plan my week" })
        assertTrue(t.first().startsWith("Every Sunday"))
        val first = a.blocks.first() as ArticleBlock.Paragraph
        val bold = first.spans.single { it.type == SpanType.BOLD }
        assertEquals("blank page", first.text.substring(bold.start, bold.end))
        val link = (a.blocks[1] as ArticleBlock.Paragraph).spans.single { it.type == SpanType.LINK }
        assertEquals("https://example.com/inbox", link.arg)
        assertEquals("inbox", a.blocks[1].text.substring(link.start, link.end))
        assertTrue(a.blocks.any { it is ArticleBlock.Heading && it.text == "The three lists" && it.level == 2 })
        val items = a.blocks.filterIsInstance<ArticleBlock.ListItem>()
        assertEquals(listOf("Must do this week", "Nice to have", "Only if there is time", "Later"), items.map { it.text })
        assertEquals(listOf(0, 0, 1, 0), items.map { it.depth })
        assertTrue(a.blocks.any { it is ArticleBlock.Quote && it.text.startsWith("Plans are worthless") })
        assertEquals("mon: ride\ntue: write", a.blocks.filterIsInstance<ArticleBlock.Code>().single().text)
        assertTrue(t.last().startsWith("That is it"))
    }

    @Test fun newsPage_scoresTheStoryAndKeepsLooseText() {
        Locale.setDefault(Locale.UK)
        val a = ArticleExtractor.extract(fixture("news.html"), "https://www.coastdaily.in/kerala/monsoon")
        assertEquals("Monsoon arrives early in Kerala", a.title)
        assertEquals("coastdaily.in", a.siteName)
        assertEquals("28 May 2026", a.published)
        assertNull(a.leadImage)
        val t = texts(a)
        assertEquals(5, t.size)
        assertTrue(t[0].startsWith("The south-west monsoon"))
        assertTrue(t.contains("Officials said relief camps were ready in case of flooding."))
        assertFalse(t.any { it.contains("Trending") || it.contains("Privacy") })
    }

    @Test fun docsPage_orderedListsFigureCaptionAndSubheading() {
        Locale.setDefault(Locale.UK)
        val a = ArticleExtractor.extract(fixture("docs.html"), "https://docs.example/tile")
        assertEquals("Setting up the tile", a.title)
        assertEquals("Orange Docs", a.siteName)
        assertEquals("1 December 2026", a.published)
        assertEquals("https://docs.example/tile.png", a.leadImage)
        val items = a.blocks.filterIsInstance<ArticleBlock.ListItem>()
        assertEquals(3, items.size); assertTrue(items.all { it.ordered })
        assertTrue(a.blocks.any { it is ArticleBlock.Paragraph && it.text == "The tile editor" })
        assertTrue(a.blocks.any { it is ArticleBlock.Heading && it.level == 3 && it.text == "Troubleshooting" })
        assertFalse(a.blocks.any { it.text.contains("Android 14") }) // tables are skipped
    }

    @Test fun toDocument_layout() {
        Locale.setDefault(Locale.UK)
        val a = ArticleExtractor.extract(fixture("blog.html"), "https://slownotes.example/posts/week")
        val doc = ArticleExtractor.toDocument(a, leadImageAttachmentId = "img1", comment = "read later")
        val b = doc.blocks
        assertEquals(ParagraphStyle.TITLE, (b[0] as TextBlock).style)
        assertEquals("How I plan my week", (b[0] as TextBlock).text)
        assertEquals("Slow Notes · Asha Menon · 3 November 2026", (b[1] as TextBlock).text)
        val src = b[2] as TextBlock
        assertEquals("https://slownotes.example/posts/week", src.text); assertEquals(SpanType.LINK, src.spans.single().type)
        assertEquals("read later", (b[3] as TextBlock).text)
        assertEquals("img1", (b[4] as AttachmentBlock).attachmentId)
        assertTrue(b[5] is DividerBlock)
        val lists = b.filterIsInstance<TextBlock>().filter { it.list == ListKind.BULLET }
        assertEquals(listOf(0, 0, 1, 0), lists.map { it.indent })
        assertTrue(b.filterIsInstance<TextBlock>().any { it.quote })
        assertEquals(2, b.filterIsInstance<TextBlock>().count { it.style == ParagraphStyle.MONOSPACED })
    }

    @Test fun helpers() {
        assertEquals("My Post", ArticleExtractor.stripSiteSuffix("My Post | Example Blog", "Example Blog"))
        assertEquals("A - B", ArticleExtractor.stripSiteSuffix("A - B", "Other"))
        assertEquals("2 January 2026", ArticleExtractor.formatDate("2026-01-02", Locale.UK))
        assertNull(ArticleExtractor.formatDate("yesterday", Locale.UK))
        assertEquals("https://a.example/x", WebClipper.clippableUrl("Look at this https://a.example/x."))
        assertNull(WebClipper.clippableUrl("two https://a.example and https://b.example"))
        assertNull(WebClipper.clippableUrl("no link"))
        assertNotNull(ArticleExtractor.extract("<html><body></body></html>", "https://x.example").title)
        val empty = ArticleExtractor.toDocument(ArticleExtractor.extract("<html><body></body></html>", "https://x.example"))
        assertTrue((empty.blocks.last() as TextBlock).text.contains("couldn't find readable text"))
    }
}
