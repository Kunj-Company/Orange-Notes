package company.kunj.orangenotes.features.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.DividerBlock
import company.kunj.orangenotes.core.model.ListKind
import company.kunj.orangenotes.core.model.NoteDocument
import company.kunj.orangenotes.core.model.ParagraphStyle
import company.kunj.orangenotes.core.model.Span
import company.kunj.orangenotes.core.model.SpanType
import company.kunj.orangenotes.core.model.TableBlock
import company.kunj.orangenotes.core.model.TextBlock
import company.kunj.orangenotes.features.attachments.AttachmentBitmaps
import company.kunj.orangenotes.features.attachments.AttachmentFormat
import java.io.OutputStream

/** Everything needed to draw a note, loaded up front so layout itself is synchronous (print callbacks). */
internal class PdfSource(val title: String, val doc: NoteDocument, val attachments: Map<String, AttachmentEntity>, val bitmaps: Map<String, Bitmap>) {
    companion object {
        suspend fun load(noteId: String): PdfSource {
            val repo = AppGraph.repo
            val doc = repo.getDocument(noteId)
            val title = repo.getSummary(noteId)?.title.orEmpty().ifBlank { "New Note" }
            val atts = HashMap<String, AttachmentEntity>()
            val bitmaps = HashMap<String, Bitmap>()
            for (b in doc.blocks) if (b is AttachmentBlock) {
                val a = repo.getAttachment(b.attachmentId) ?: continue
                atts[a.id] = a
                if (b.large) AttachmentBitmaps.load(a, 1400)?.let { bitmaps[a.id] = it }
            }
            return PdfSource(title, doc, atts, bitmaps)
        }
    }
}

/** Lays a note out on fixed-size pages (points) and draws it; shared by PDF export and printing. */
internal class NotePdfRenderer(
    private val source: PdfSource,
    private val pageWidth: Int = PdfLayout.A4_WIDTH,
    private val pageHeight: Int = PdfLayout.A4_HEIGHT,
    private val margin: Float = PdfLayout.MARGIN,
) {
    private interface Item {
        val measured: PdfLayout.Measured
        fun draw(c: Canvas, x: Float, y: Float, from: Float, to: Float)
    }

    private val contentWidth = pageWidth - 2 * margin
    private val contentHeight = pageHeight - 2 * margin
    private val accent = 0xFFFF8D28.toInt()
    private val gray = 0xFF8E8E93.toInt()
    private val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC7C7CC.toInt(); style = Paint.Style.STROKE; strokeWidth = 0.6f }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF2F2F7.toInt(); style = Paint.Style.FILL }
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private val items: List<Item> = build()
    private val placements = PdfLayout.paginate(items.map { it.measured }, contentHeight)
    val pageCount: Int = PdfLayout.pageCount(placements)

    fun drawPage(canvas: Canvas, page: Int) {
        canvas.drawColor(Color.WHITE)
        for (p in placements) if (p.page == page) items[p.item].draw(canvas, margin, margin + p.y, p.from, p.to)
    }

    fun write(out: OutputStream) {
        val pdf = PdfDocument()
        try {
            for (page in 0 until pageCount) {
                val p = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, page + 1).create())
                drawPage(p.canvas, page)
                pdf.finishPage(p)
            }
            pdf.writeTo(out)
        } finally { pdf.close() }
    }

    private fun paint(style: ParagraphStyle): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        when (style) {
            ParagraphStyle.TITLE -> { textSize = 24f; typeface = Typeface.DEFAULT_BOLD }
            ParagraphStyle.HEADING -> { textSize = 18f; typeface = Typeface.DEFAULT_BOLD }
            ParagraphStyle.SUBHEADING -> { textSize = 15f; typeface = Typeface.DEFAULT_BOLD }
            ParagraphStyle.BODY -> textSize = 11.5f
            ParagraphStyle.MONOSPACED -> { textSize = 10.5f; typeface = Typeface.MONOSPACE }
        }
    }

    private fun highlightColor(name: String?): Int = when (name) {
        "purple" -> 0x55CB30E0; "pink" -> 0x55FF2D55; "mint" -> 0x5500C8B3; "blue" -> 0x550088FF; else -> 0x55FF8D28
    }

    private fun styled(text: String, spans: List<Span>): CharSequence {
        val s = SpannableString(text)
        for (sp in spans) {
            val a = sp.start.coerceIn(0, text.length); val e = sp.end.coerceIn(0, text.length)
            if (e <= a) continue
            val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            when (sp.type) {
                SpanType.BOLD -> s.setSpan(StyleSpan(Typeface.BOLD), a, e, flags)
                SpanType.ITALIC -> s.setSpan(StyleSpan(Typeface.ITALIC), a, e, flags)
                SpanType.UNDERLINE -> s.setSpan(UnderlineSpan(), a, e, flags)
                SpanType.STRIKE -> s.setSpan(StrikethroughSpan(), a, e, flags)
                SpanType.HIGHLIGHT -> s.setSpan(BackgroundColorSpan(highlightColor(sp.arg)), a, e, flags)
                SpanType.LINK -> { s.setSpan(ForegroundColorSpan(accent), a, e, flags); s.setSpan(UnderlineSpan(), a, e, flags) }
            }
        }
        return s
    }

    private fun layout(text: CharSequence, paint: TextPaint, width: Float): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(20))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0f, 1.22f).setIncludePad(false).build()

    private fun breaksOf(l: StaticLayout): List<Float> = (0 until l.lineCount - 1).map { l.getLineBottom(it).toFloat() }

    private fun build(): List<Item> {
        val blocks = source.doc.blocks
        val numbers = ListNumbering.numbers(blocks)
        val out = ArrayList<Item>()
        blocks.forEachIndexed { i, b ->
            when (b) {
                is TextBlock -> out += textItem(b, numbers[i], (blocks.getOrNull(i - 1) as? TextBlock))
                is TableBlock -> tableItem(b)?.let { out += it }
                is DividerBlock -> out += dividerItem()
                is AttachmentBlock -> {
                    val a = source.attachments[b.attachmentId]
                    val bmp = source.bitmaps[b.attachmentId]
                    if (a != null) out += if (bmp != null && b.large) imageItem(bmp) else cardItem(a)
                }
            }
        }
        return out
    }

    private fun textItem(b: TextBlock, number: Int, prev: TextBlock?): Item {
        val p = paint(b.style)
        if (b.quote) p.color = 0xFF55555A.toInt()
        val isList = b.list != ListKind.NONE
        val quoteInset = if (b.quote) 12f else 0f
        val markerWidth = if (isList) 18f else 0f
        val textX = quoteInset + (if (isList) 16f * b.indent.coerceIn(0, NoteDocument.MAX_INDENT) else 0f) + markerWidth
        val mono = b.style == ParagraphStyle.MONOSPACED
        val pad = if (mono) 6f else 0f
        val l = layout(styled(b.text, b.spans), p, contentWidth - textX - 2 * pad)
        val heading = b.style == ParagraphStyle.TITLE || b.style == ParagraphStyle.HEADING || b.style == ParagraphStyle.SUBHEADING
        val monoRun = mono && prev?.style == ParagraphStyle.MONOSPACED
        val space = when {
            monoRun -> 0f
            b.style == ParagraphStyle.HEADING -> 14f
            b.style == ParagraphStyle.SUBHEADING -> 11f
            isList && prev?.list != ListKind.NONE && prev != null -> 3f
            b.quote && prev?.quote == true -> 0f
            else -> 6f
        }
        val height = l.height.toFloat() + if (mono) 4f else 0f
        return object : Item {
            override val measured = PdfLayout.Measured(height, breaksOf(l), space, keepWithNext = heading)
            override fun draw(c: Canvas, x: Float, y: Float, from: Float, to: Float) {
                c.save()
                c.clipRect(0f, y, pageWidth.toFloat(), y + (to - from))
                if (mono) c.drawRect(x + quoteInset, y, x + contentWidth, y + (to - from), fill)
                if (b.quote) c.drawRect(x, y, x + 2.5f, y + (to - from), Paint(fill).apply { color = 0xFFC7C7CC.toInt() })
                c.translate(x + textX + pad, y - from + if (mono) 2f else 0f)
                l.draw(c)
                if (isList) drawMarker(c, b, number, p, l, markerWidth)
                c.restore()
            }
        }
    }

    /** Canvas origin = top-left of the text layout; the marker sits in the [markerWidth] gutter to its left. */
    private fun drawMarker(c: Canvas, b: TextBlock, number: Int, p: TextPaint, l: StaticLayout, markerWidth: Float) {
        val baseline = l.getLineBaseline(0).toFloat()
        val mp = TextPaint(p).apply { typeface = Typeface.DEFAULT; color = Color.BLACK }
        when (b.list) {
            ListKind.BULLET -> c.drawText(when (b.indent % 3) { 0 -> "•"; 1 -> "◦"; else -> "▪" }, -markerWidth + 4f, baseline, mp)
            ListKind.DASH -> c.drawText("–", -markerWidth + 4f, baseline, mp)
            ListKind.NUMBER -> { mp.textAlign = Paint.Align.RIGHT; c.drawText("$number.", -4f, baseline, mp) }
            ListKind.CHECK -> {
                val r = 4.8f
                val cx = -markerWidth + r + 2f
                val cy = (l.getLineTop(0) + l.getLineBottom(0)) / 2f - 0.5f
                if (b.checked) {
                    c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accent })
                    val tick = Path().apply { moveTo(cx - 2.2f, cy + 0.2f); lineTo(cx - 0.6f, cy + 1.9f); lineTo(cx + 2.4f, cy - 1.8f) }
                    c.drawPath(tick, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.1f; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND })
                } else c.drawCircle(cx, cy, r, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gray; style = Paint.Style.STROKE; strokeWidth = 0.9f })
            }
            ListKind.NONE -> {}
        }
    }

    private fun tableItem(t: TableBlock): Item? {
        val cols = t.rows.maxOfOrNull { it.size } ?: 0
        if (cols == 0) return null
        val widths = PdfLayout.columnWidths(cols, contentWidth)
        val pad = 5f
        val p = paint(ParagraphStyle.BODY).apply { textSize = 10.5f }
        val layouts = t.rows.map { row -> List(cols) { c -> row.getOrNull(c)?.let { layout(styled(it.text, it.spans), p, widths[c] - 2 * pad) } } }
        val rowHeights = layouts.map { r -> (r.maxOfOrNull { it?.height ?: 0 } ?: 0) + 2 * pad }
        val bottoms = ArrayList<Float>()
        var acc = 0f
        for (h in rowHeights) { acc += h; bottoms += acc }
        return object : Item {
            override val measured = PdfLayout.Measured(acc, bottoms.dropLast(1), spaceBefore = 8f)
            override fun draw(c: Canvas, x: Float, y: Float, from: Float, to: Float) {
                c.save()
                c.clipRect(x - 1f, y - 0.5f, x + contentWidth + 1f, y + (to - from) + 0.5f)
                c.translate(x, y - from)
                var top = 0f
                layouts.forEachIndexed { r, row ->
                    val bottom = bottoms[r]
                    if (bottom > from && top < to) {
                        var cx = 0f
                        row.forEachIndexed { col, l ->
                            c.drawRect(cx, top, cx + widths[col], bottom, hairline)
                            if (l != null) { c.save(); c.translate(cx + pad, top + pad); l.draw(c); c.restore() }
                            cx += widths[col]
                        }
                    }
                    top = bottom
                }
                c.restore()
            }
        }
    }

    private fun dividerItem(): Item = object : Item {
        override val measured = PdfLayout.Measured(13f)
        override fun draw(c: Canvas, x: Float, y: Float, from: Float, to: Float) { c.drawLine(x, y + 6.5f, x + contentWidth, y + 6.5f, hairline) }
    }

    private fun imageItem(bmp: Bitmap): Item {
        val (w, h) = PdfLayout.fit(bmp.width.toFloat(), bmp.height.toFloat(), contentWidth, contentHeight * 0.8f)
        return object : Item {
            override val measured = PdfLayout.Measured(h, spaceBefore = 8f)
            override fun draw(c: Canvas, x: Float, y: Float, from: Float, to: Float) {
                val r = RectF(x, y, x + w, y + h)
                c.save()
                c.clipPath(Path().apply { addRoundRect(r, 6f, 6f, Path.Direction.CW) })
                c.drawBitmap(bmp, null, r, bitmapPaint)
                c.restore()
            }
        }
    }

    private fun cardItem(a: AttachmentEntity): Item {
        val name = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 11f; typeface = Typeface.DEFAULT_BOLD }
        val sub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = gray; textSize = 9f }
        val title = android.text.TextUtils.ellipsize(AttachmentFormat.title(a), name, contentWidth - 28f, android.text.TextUtils.TruncateAt.MIDDLE).toString()
        return object : Item {
            override val measured = PdfLayout.Measured(40f, spaceBefore = 8f)
            override fun draw(c: Canvas, x: Float, y: Float, from: Float, to: Float) {
                c.drawRoundRect(RectF(x, y, x + contentWidth, y + 40f), 8f, 8f, fill)
                c.drawText(title, x + 14f, y + 17f, name)
                c.drawText(AttachmentFormat.subtitle(a), x + 14f, y + 31f, sub)
            }
        }
    }
}
