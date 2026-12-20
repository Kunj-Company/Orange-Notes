package company.kunj.orangenotes.features.export

/** Pure pagination maths for the PDF / print renderer (unit-tested; no Android types). */
internal object PdfLayout {
    const val A4_WIDTH = 595
    const val A4_HEIGHT = 842
    const val MARGIN = 48f

    /**
     * One laid-out block. [breaks] are the offsets (ascending, inside 0..height) where it may be cut across pages:
     * line bottoms for text, row bottoms for tables. Empty = keep in one piece (images).
     */
    data class Measured(val height: Float, val breaks: List<Float> = emptyList(), val spaceBefore: Float = 0f, val keepWithNext: Boolean = false)

    /** Slice [from, to) of item [item] drawn on [page] with its top at [y] (relative to the content area). */
    data class Placement(val item: Int, val page: Int, val y: Float, val from: Float, val to: Float)

    /** Room that must remain under a heading for it to stay on the page. */
    const val MIN_AFTER_HEADING = 36f

    fun paginate(items: List<Measured>, pageHeight: Float): List<Placement> {
        require(pageHeight > 0f)
        val out = ArrayList<Placement>()
        var page = 0
        var y = 0f
        fun newPage() { page++; y = 0f }
        items.forEachIndexed { index, item ->
            if (item.height <= 0f) return@forEachIndexed
            if (y > 0f) y += item.spaceBefore
            if (y > 0f && item.keepWithNext && pageHeight - y - item.height < MIN_AFTER_HEADING) newPage()
            var from = 0f
            while (true) {
                val remaining = pageHeight - y
                val rest = item.height - from
                if (rest <= remaining + 0.01f) { out += Placement(index, page, y, from, item.height); y += rest; break }
                val cut = item.breaks.lastOrNull { it > from + 0.01f && it - from <= remaining + 0.01f }
                if (cut != null) {
                    out += Placement(index, page, y, from, cut); from = cut; newPage()
                } else if (y > 0f) {
                    newPage()
                } else {
                    // taller than a whole page and no usable break: hard cut
                    val to = from + pageHeight
                    out += Placement(index, page, 0f, from, to); from = to; newPage()
                }
            }
        }
        return out
    }

    fun pageCount(placements: List<Placement>): Int = (placements.maxOfOrNull { it.page } ?: 0) + 1

    /** Scales (w, h) down (never up beyond [maxUpscale]) to fit a box, keeping the aspect ratio. */
    fun fit(w: Float, h: Float, maxW: Float, maxH: Float, maxUpscale: Float = 1f): Pair<Float, Float> {
        if (w <= 0f || h <= 0f) return 0f to 0f
        val s = minOf(maxW / w, maxH / h, maxUpscale)
        return w * s to h * s
    }

    /** Equal column widths, like Notes tables. */
    fun columnWidths(columns: Int, totalWidth: Float): FloatArray = FloatArray(columns.coerceAtLeast(0)) { totalWidth / columns }
}
