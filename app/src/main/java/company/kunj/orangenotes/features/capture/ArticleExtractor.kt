package company.kunj.orangenotes.features.capture

import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.Block
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TextBlock
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URI
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One piece of readable article content. */
sealed interface ArticleBlock {
    val text: String
    data class Heading(val level: Int, override val text: String, val spans: List<Span> = emptyList()) : ArticleBlock
    data class Paragraph(override val text: String, val spans: List<Span> = emptyList()) : ArticleBlock
    data class ListItem(override val text: String, val ordered: Boolean, val depth: Int, val spans: List<Span> = emptyList()) : ArticleBlock
    data class Quote(override val text: String, val spans: List<Span> = emptyList()) : ArticleBlock
    data class Code(override val text: String) : ArticleBlock
}

data class Article(
    val url: String,
    val title: String,
    val siteName: String,
    val byline: String? = null,
    /** Display date, e.g. "21 December 2026", when the page states one. */
    val published: String? = null,
    val leadImage: String? = null,
    val blocks: List<ArticleBlock> = emptyList(),
)

/**
 * On-device "reader view": picks the main content of an HTML page (metadata, a Readability-style paragraph score,
 * boilerplate removal) and turns it into headings, paragraphs, lists, quotes and code with bold/italic/link spans.
 * Pure (jsoup only), so it is unit-tested on saved pages.
 */
object ArticleExtractor {
    private const val MAX_BLOCKS = 1500
    private const val MAX_CHARS = 200_000

    private val unlikely = Regex(
        "(^|[\\s_-])(comments?|share|sharing|social|related|recommended|recirc|promo|sidebar|footer|navbar|nav|menu|subscribe|" +
            "newsletter|cookie|consent|banner|advert|ads?|ad-slot|sponsored|byline|dateline|popup|modal|breadcrumbs?|skip-link|signup|paywall|outbrain|taboola)([\\s_-]|$)",
        RegexOption.IGNORE_CASE,
    )
    private val blockTags = setOf(
        "p", "div", "section", "article", "main", "ul", "ol", "li", "blockquote", "pre", "h1", "h2", "h3", "h4", "h5", "h6",
        "table", "figure", "header", "footer", "hr", "dl", "dd", "dt", "details", "aside", "nav", "form", "center",
    )

    fun extract(html: String, url: String): Article = extract(Jsoup.parse(html, url), url)

    fun extract(doc: Document, url: String): Article {
        val host = runCatching { URI(url).host }.getOrNull().orEmpty().removePrefix("www.")
        fun meta(vararg keys: String): String? {
            for (k in keys) {
                val v = doc.selectFirst("meta[property=$k], meta[name=$k], meta[itemprop=$k]")?.attr("content")?.trim()
                if (!v.isNullOrEmpty()) return v
            }
            return null
        }
        fun metaAbs(vararg keys: String): String? {
            for (k in keys) {
                val v = doc.selectFirst("meta[property=$k], meta[name=$k]")?.absUrl("content")?.trim()
                if (!v.isNullOrEmpty() && v.startsWith("http")) return v
            }
            return null
        }

        val siteName = (meta("og:site_name", "application-name") ?: host).trim().ifEmpty { host }
        val rawTitle = meta("og:title", "twitter:title")
            ?: doc.selectFirst("h1")?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: doc.title().trim()
        val title = stripSiteSuffix(rawTitle, siteName).ifEmpty { host.ifEmpty { "Web Page" } }
        val byline = meta("author", "article:author", "twitter:creator")?.takeIf { !it.startsWith("http") && it.length < 80 }
            ?: doc.selectFirst("[rel=author], [itemprop=author] [itemprop=name], .byline .author, .author-name")?.text()?.trim()?.takeIf { it.isNotEmpty() && it.length < 80 }
        val dateRaw = meta("article:published_time", "datePublished", "date", "pubdate", "publish-date", "dc.date", "DC.date.issued", "parsely-pub-date")
            ?: Regex("\"datePublished\"\\s*:\\s*\"([^\"]+)\"").find(doc.select("script[type=application/ld+json]").joinToString("\n") { it.data() })?.groupValues?.get(1)
            ?: doc.selectFirst("time[datetime]")?.attr("datetime")
        val published = dateRaw?.let(::formatDate)
        var leadImage = metaAbs("og:image", "og:image:url", "twitter:image", "twitter:image:src")

        clean(doc)
        val root = pickRoot(doc)
        if (leadImage == null) {
            leadImage = root.select("img[src]").firstOrNull { img ->
                val w = img.attr("width").toIntOrNull()
                (w == null || w >= 300) && img.absUrl("src").startsWith("http")
            }?.absUrl("src")
        }

        val out = ArrayList<ArticleBlock>()
        walk(root, 0, out)
        // The page's own H1 usually repeats the title.
        val blocks = out.dropWhile { it is ArticleBlock.Heading && same(it.text, title) }
            .let { trimToBudget(it) }
        return Article(url, title, siteName, byline, published, leadImage, blocks)
    }

    // ---------- cleaning & root choice ----------

    private fun clean(doc: Document) {
        doc.select("script, style, noscript, iframe, svg, canvas, form, button, input, select, textarea, nav, footer, aside, template, object, embed, link, meta").remove()
        doc.select("[hidden], [aria-hidden=true], [style*=display:none], [style*=display: none]").remove()
        val bodyLen = doc.body().text().length.coerceAtLeast(1)
        for (el in doc.body().select("*").toList()) {
            if (el.ownerDocument() == null) continue // already removed with an ancestor
            if (el.tagName() in setOf("body", "html", "article", "main")) continue
            val sig = el.className() + " " + el.id() + " " + el.attr("role")
            if (unlikely.containsMatchIn(sig) && el.text().length < bodyLen * 0.4) el.remove()
        }
        doc.select("header").forEach { h -> if (h.select("p").size < 2) h.remove() }
    }

    private fun pickRoot(doc: Document): Element {
        doc.selectFirst("[itemprop=articleBody]")?.let { if (it.text().length >= 200) return it }
        val articles = doc.select("article").filter { it.text().length >= 250 }
        if (articles.size == 1) return articles[0]

        val scores = HashMap<Element, Double>()
        for (p in doc.select("p, pre, td, blockquote")) {
            val text = p.text()
            if (text.length < 25) continue
            val s = 1.0 + text.count { it == ',' } + minOf(text.length / 100.0, 3.0)
            p.parent()?.let { scores[it] = (scores[it] ?: 0.0) + s }
            p.parent()?.parent()?.let { scores[it] = (scores[it] ?: 0.0) + s / 2 }
        }
        val best = scores.entries.map { (el, s) -> el to s * (1 - linkDensity(el)) }.maxByOrNull { it.second }?.first
        return best ?: articles.maxByOrNull { it.text().length } ?: doc.body()
    }

    private fun linkDensity(el: Element): Double {
        val total = el.text().length.coerceAtLeast(1)
        return el.select("a").sumOf { it.text().length }.toDouble() / total
    }

    // ---------- content walk ----------

    private fun walk(el: Element, listDepth: Int, out: MutableList<ArticleBlock>) {
        if (out.size >= MAX_BLOCKS) return
        val tag = el.tagName()
        when {
            tag == "p" -> inline(el).let { (t, s) -> if (t.isNotEmpty()) out += ArticleBlock.Paragraph(t, s) }
            tag.length == 2 && tag[0] == 'h' && tag[1] in '1'..'6' ->
                inline(el).let { (t, s) -> if (t.isNotEmpty()) out += ArticleBlock.Heading(tag[1] - '0', t, s) }
            tag == "ul" || tag == "ol" -> for (li in el.children()) {
                if (li.tagName() != "li") { walk(li, listDepth, out); continue }
                val (t, s) = inline(li, skipNestedLists = true)
                if (t.isNotEmpty()) out += ArticleBlock.ListItem(t, tag == "ol", listDepth, s)
                li.children().filter { it.tagName() == "ul" || it.tagName() == "ol" }.forEach { walk(it, listDepth + 1, out) }
            }
            tag == "blockquote" -> {
                val paras = el.children().filter { it.tagName() == "p" }
                if (paras.isEmpty()) inline(el).let { (t, s) -> if (t.isNotEmpty()) out += ArticleBlock.Quote(t, s) }
                else paras.forEach { p -> inline(p).let { (t, s) -> if (t.isNotEmpty()) out += ArticleBlock.Quote(t, s) } }
            }
            tag == "pre" -> el.wholeText().trimEnd().takeIf { it.isNotBlank() }?.let { out += ArticleBlock.Code(it.trimStart('\n')) }
            tag in setOf("figure", "img", "picture", "video", "audio", "table", "hr", "br") -> {
                el.selectFirst("figcaption")?.text()?.trim()?.takeIf { it.isNotEmpty() && tag == "figure" }?.let { out += ArticleBlock.Paragraph(it, listOf(Span(0, it.length, SpanType.ITALIC))) }
            }
            hasBlockChildren(el) -> {
                // Mixed content: loose text runs between block children become their own paragraphs.
                val run = ArrayList<Node>()
                fun flush() {
                    if (run.isEmpty()) return
                    val (t, s) = inlineNodes(run)
                    if (t.isNotEmpty()) out += ArticleBlock.Paragraph(t, s)
                    run.clear()
                }
                for (n in el.childNodes()) {
                    if (n is Element && (n.tagName() in blockTags || hasBlockChildren(n))) { flush(); walk(n, listDepth, out) } else run += n
                }
                flush()
            }
            else -> inline(el).let { (t, s) -> if (t.isNotEmpty()) out += ArticleBlock.Paragraph(t, s) }
        }
    }

    private fun hasBlockChildren(el: Element): Boolean = el.children().any { it.tagName() in blockTags }

    private fun inline(el: Element, skipNestedLists: Boolean = false): Pair<String, List<Span>> =
        inlineNodes(el.childNodes(), skipNestedLists)

    /** Flattens inline nodes to text with bold / italic / link spans; whitespace collapsed like a browser. */
    private fun inlineNodes(nodes: List<Node>, skipNestedLists: Boolean = false): Pair<String, List<Span>> {
        val sb = StringBuilder()
        val spans = ArrayList<Span>()
        fun append(text: String) {
            for (ch in text) {
                val ws = ch.isWhitespace() || ch == '\u00A0'
                if (ws) { if (sb.isNotEmpty() && sb.last() != ' ') sb.append(' ') } else sb.append(ch)
            }
        }
        fun visit(n: Node) {
            when (n) {
                is TextNode -> append(n.wholeText)
                is Element -> {
                    val tag = n.tagName()
                    if (skipNestedLists && (tag == "ul" || tag == "ol")) return
                    if (tag == "br") { append(" "); return }
                    if (tag in setOf("img", "svg", "picture", "video", "audio", "figure", "sup")) return
                    val start = sb.length
                    n.childNodes().forEach(::visit)
                    val type = when (tag) {
                        "b", "strong" -> SpanType.BOLD
                        "i", "em", "cite" -> SpanType.ITALIC
                        "u", "ins" -> SpanType.UNDERLINE
                        "s", "del", "strike" -> SpanType.STRIKE
                        "mark" -> SpanType.HIGHLIGHT
                        "a" -> SpanType.LINK
                        else -> null
                    }
                    if (type != null) {
                        // Do not let a span swallow the separating space after it.
                        var end = sb.length
                        var s = start
                        while (end > s && sb[end - 1] == ' ') end--
                        while (s < end && sb[s] == ' ') s++
                        if (end > s) when (type) {
                            SpanType.LINK -> n.absUrl("href").takeIf { it.startsWith("http://") || it.startsWith("https://") }?.let { spans += Span(s, end, type, it) }
                            SpanType.HIGHLIGHT -> spans += Span(s, end, type, "orange")
                            else -> spans += Span(s, end, type)
                        }
                    }
                }
            }
        }
        nodes.forEach(::visit)
        // Trim, shifting spans to match.
        val lead = sb.indexOfFirst { it != ' ' }.let { if (it < 0) sb.length else it }
        val text = sb.toString().trim()
        val fixed = spans.mapNotNull { s ->
            val ns = (s.start - lead).coerceIn(0, text.length); val ne = (s.end - lead).coerceIn(0, text.length)
            if (ne > ns) s.copy(start = ns, end = ne) else null
        }
        return text to fixed
    }

    // ---------- helpers ----------

    private fun trimToBudget(blocks: List<ArticleBlock>): List<ArticleBlock> {
        var used = 0
        val out = ArrayList<ArticleBlock>()
        for (b in blocks) {
            used += b.text.length
            if (used > MAX_CHARS || out.size >= MAX_BLOCKS) break
            out += b
        }
        return out
    }

    private fun same(a: String, b: String) = a.trim().equals(b.trim(), ignoreCase = true)

    /** "My Post | Example Blog" -> "My Post" when the suffix is the site's name. */
    fun stripSiteSuffix(title: String, siteName: String): String {
        val t = title.trim()
        for (sep in listOf(" | ", " - ", " — ", " – ", " · ", " :: ")) {
            val i = t.lastIndexOf(sep)
            if (i > 0) {
                val tail = t.substring(i + sep.length).trim()
                val a = norm(tail); val b = norm(siteName.substringBeforeLast('.'))
                if (a.isNotEmpty() && b.isNotEmpty() && (a == b || a.contains(b) || b.contains(a))) return t.substring(0, i).trim()
            }
        }
        return t
    }

    private fun norm(s: String) = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    /** ISO-ish date strings -> "21 December 2026"; null when unparseable. */
    fun formatDate(raw: String, locale: Locale = Locale.getDefault()): String? {
        val s = raw.trim()
        val date: LocalDate = runCatching { OffsetDateTime.parse(s).toLocalDate() }.getOrNull()
            ?: runCatching { ZonedDateTime.parse(s).toLocalDate() }.getOrNull()
            ?: runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
            ?: return null
        return DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(date)
    }

    // ---------- to a note ----------

    /** The clipped note: title, "Site · Author · Date", the source link, an optional comment, the lead image, a divider, the article. */
    fun toDocument(article: Article, leadImageAttachmentId: String? = null, comment: String = ""): NoteDocument {
        val blocks = ArrayList<Block>()
        blocks += TextBlock(text = article.title, style = ParagraphStyle.TITLE)
        val metaLine = listOfNotNull(article.siteName.takeIf { it.isNotBlank() }, article.byline, article.published).joinToString(" · ")
        if (metaLine.isNotEmpty()) blocks += TextBlock(text = metaLine, spans = listOf(Span(0, metaLine.length, SpanType.ITALIC)))
        blocks += TextBlock(text = article.url, spans = listOf(Span(0, article.url.length, SpanType.LINK, article.url)))
        if (comment.isNotBlank()) blocks += TextBlock(text = comment.trim())
        if (leadImageAttachmentId != null) blocks += AttachmentBlock(attachmentId = leadImageAttachmentId)
        blocks += DividerBlock()
        for (b in article.blocks) when (b) {
            is ArticleBlock.Heading -> blocks += TextBlock(text = b.text, spans = b.spans.filter { it.type == SpanType.LINK }, style = if (b.level <= 2) ParagraphStyle.HEADING else ParagraphStyle.SUBHEADING)
            is ArticleBlock.Paragraph -> blocks += TextBlock(text = b.text, spans = b.spans)
            is ArticleBlock.ListItem -> blocks += TextBlock(text = b.text, spans = b.spans, list = if (b.ordered) ListKind.NUMBER else ListKind.BULLET, indent = b.depth.coerceIn(0, NoteDocument.MAX_INDENT))
            is ArticleBlock.Quote -> blocks += TextBlock(text = b.text, spans = b.spans, quote = true)
            is ArticleBlock.Code -> b.text.lines().forEach { line -> blocks += TextBlock(text = line, style = ParagraphStyle.MONOSPACED) }
        }
        if (article.blocks.isEmpty()) blocks += TextBlock(text = "Orange Notes couldn't find readable text on this page. Open the link above to read it.")
        return NoteDocument(blocks)
    }
}
