package company.kunj.orangenotes.features.attachments.drawing

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Inking tools of the palette (eraser / lasso / ruler are modes, not stroke kinds). */
enum class DrawTool(val id: String) {
    PEN("pen"), MONOLINE("monoline"), MARKER("marker"), PENCIL("pencil");

    companion object { fun of(id: String): DrawTool = entries.firstOrNull { it.id == id } ?: PEN }
}

/**
 * One finished stroke in canvas ("world") coordinates. This plain-Kotlin form is what erasing, lasso and undo work on;
 * ink Stroke objects for rendering and the ink-storage blobs for saving are derived from it.
 */
class StrokeModel(
    val id: Long,
    val tool: DrawTool,
    /** ARGB including the tool opacity. */
    val color: Int,
    val size: Float,
    val xs: FloatArray,
    val ys: FloatArray,
    /** 0..1 per point, or empty when the input device reported no pressure. */
    val pressures: FloatArray,
    val times: LongArray,
    val stylus: Boolean = false,
) {
    val count: Int get() = xs.size
    val hasPressure: Boolean get() = pressures.size == xs.size && xs.isNotEmpty()

    fun copy(id: Long, color: Int = this.color, dx: Float = 0f, dy: Float = 0f): StrokeModel = StrokeModel(
        id, tool, color, size,
        if (dx == 0f) xs else FloatArray(count) { xs[it] + dx }, if (dy == 0f) ys else FloatArray(count) { ys[it] + dy },
        pressures, times, stylus,
    )
}

data class Bounds(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    fun contains(x: Float, y: Float, slop: Float = 0f) = x >= left - slop && x <= right + slop && y >= top - slop && y <= bottom + slop
    fun inset(by: Float) = Bounds(left - by, top - by, right + by, bottom + by)
}

/** Pure geometry behind the drawing tools (unit-tested). */
object DrawingGeometry {
    fun bounds(s: StrokeModel): Bounds? {
        if (s.count == 0) return null
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (i in 0 until s.count) { l = min(l, s.xs[i]); r = max(r, s.xs[i]); t = min(t, s.ys[i]); b = max(b, s.ys[i]) }
        val h = s.size / 2f
        return Bounds(l - h, t - h, r + h, b + h)
    }

    fun bounds(strokes: Collection<StrokeModel>): Bounds? {
        var out: Bounds? = null
        for (s in strokes) {
            val b = bounds(s) ?: continue
            out = out?.let { Bounds(min(it.left, b.left), min(it.top, b.top), max(it.right, b.right), max(it.bottom, b.bottom)) } ?: b
        }
        return out
    }

    /** Pixel size of the saved render: content bounds plus padding, scaled down to stay within [maxSide]. Returns (w, h, scale). */
    fun renderSize(b: Bounds, pad: Float, maxSide: Int): Triple<Int, Int, Float> {
        val w = b.width + 2 * pad; val h = b.height + 2 * pad
        val scale = min(1f, maxSide / max(w, h))
        return Triple(max(1, ceil(w * scale).toInt()), max(1, ceil(h * scale).toInt()), scale)
    }

    fun distToSegment(px: Float, py: Float, ax: Float, ay: Float, bx: Float, by: Float): Float {
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 <= 1e-9f) return hypot(px - ax, py - ay)
        val t = (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0f, 1f)
        return hypot(px - (ax + t * dx), py - (ay + t * dy))
    }

    /** True when the circle (x, y, r) touches the stroke's ink. */
    fun hit(s: StrokeModel, x: Float, y: Float, r: Float): Boolean {
        val reach = r + s.size / 2f
        val b = bounds(s) ?: return false
        if (!b.contains(x, y, r)) return false
        if (s.count == 1) return hypot(x - s.xs[0], y - s.ys[0]) <= reach
        for (i in 0 until s.count - 1) if (distToSegment(x, y, s.xs[i], s.ys[i], s.xs[i + 1], s.ys[i + 1]) <= reach) return true
        return false
    }

    /**
     * Pixel eraser: removes the part of [s] inside the circle and returns the remaining pieces (cut exactly at the circle,
     * with pressure and time interpolated), or null when the stroke is untouched.
     */
    fun erase(s: StrokeModel, cx: Float, cy: Float, r: Float, nextId: () -> Long): List<StrokeModel>? {
        if (!hit(s, cx, cy, r)) return null
        val n = s.count
        val hp = s.hasPressure
        val runs = ArrayList<ArrayList<FloatArray>>()   // each point: x, y, pressure, time
        var cur = ArrayList<FloatArray>()
        fun point(i: Int) = floatArrayOf(s.xs[i], s.ys[i], if (hp) s.pressures[i] else -1f, (s.times[i] - s.times[0]).toFloat())
        fun lerp(i: Int, t: Float): FloatArray {
            val a = point(i); val b = point(i + 1)
            return FloatArray(4) { a[it] + (b[it] - a[it]) * t }
        }
        fun close() { if (cur.isNotEmpty()) { runs += cur; cur = ArrayList() } }
        var touched = false
        for (i in 0 until n) {
            val inside = hypot(s.xs[i] - cx, s.ys[i] - cy) <= r
            if (inside) touched = true else cur += point(i)
            if (i + 1 < n) {
                var outside = !inside
                for (t in circleCrossings(s.xs[i], s.ys[i], s.xs[i + 1], s.ys[i + 1], cx, cy, r)) {
                    touched = true
                    val p = lerp(i, t)
                    if (outside) { cur += p; close() } else { cur = arrayListOf(p) }
                    outside = !outside
                }
            }
        }
        close()
        if (!touched) return null
        return runs.filter { it.size >= 2 }.map { run ->
            StrokeModel(
                nextId(), s.tool, s.color, s.size,
                FloatArray(run.size) { run[it][0] }, FloatArray(run.size) { run[it][1] },
                if (hp) FloatArray(run.size) { run[it][2].coerceIn(0f, 1f) } else FloatArray(0),
                LongArray(run.size) { run[it][3].toLong() }, s.stylus,
            )
        }
    }

    /** Parameters t in (0, 1), ascending, where segment a->b crosses the circle. */
    fun circleCrossings(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, r: Float): List<Float> {
        val dx = bx - ax; val dy = by - ay
        val fx = ax - cx; val fy = ay - cy
        val a = dx * dx + dy * dy
        if (a <= 1e-9f) return emptyList()
        val b = 2 * (fx * dx + fy * dy)
        val c = fx * fx + fy * fy - r * r
        val disc = b * b - 4 * a * c
        if (disc <= 1e-6f) return emptyList()
        val sq = sqrt(disc)
        return listOf((-b - sq) / (2 * a), (-b + sq) / (2 * a)).filter { it > 0f && it < 1f }
    }

    /** Even-odd test; [poly] is x0, y0, x1, y1, ... (implicitly closed). */
    fun pointInPolygon(px: Float, py: Float, poly: FloatArray): Boolean {
        val n = poly.size / 2
        if (n < 3) return false
        var inside = false
        var j = n - 1
        for (i in 0 until n) {
            val xi = poly[2 * i]; val yi = poly[2 * i + 1]; val xj = poly[2 * j]; val yj = poly[2 * j + 1]
            if ((yi > py) != (yj > py) && px < (xj - xi) * (py - yi) / (yj - yi) + xi) inside = !inside
            j = i
        }
        return inside
    }

    /** Lasso: a stroke is selected when most of its points lie inside the loop. */
    fun lassoSelect(strokes: List<StrokeModel>, poly: FloatArray): Set<Long> {
        val out = LinkedHashSet<Long>()
        for (s in strokes) {
            if (s.count == 0) continue
            var inside = 0
            for (i in 0 until s.count) if (pointInPolygon(s.xs[i], s.ys[i], poly)) inside++
            if (inside * 2 > s.count) out += s.id
        }
        return out
    }

    /** Orthogonal projection of p onto the line through (ax, ay) with unit direction (ux, uy). */
    fun projectOnLine(px: Float, py: Float, ax: Float, ay: Float, ux: Float, uy: Float): Pair<Float, Float> {
        val t = (px - ax) * ux + (py - ay) * uy
        return (ax + ux * t) to (ay + uy * t)
    }

    /** Signed distance from p to that line (positive on the side of the normal (-uy, ux)). */
    fun signedDistance(px: Float, py: Float, ax: Float, ay: Float, ux: Float, uy: Float): Float = -(px - ax) * uy + (py - ay) * ux

    /** Ruler angle readout, 0..180 degrees, snapped to whole degrees. */
    fun displayAngle(radians: Float): Int {
        var d = Math.toDegrees(radians.toDouble())
        d -= floor(d / 180.0) * 180.0
        val r = Math.round(d).toInt()
        return if (r == 180) 0 else abs(r)
    }
}

/** Linear undo / redo over immutable stroke lists. */
class UndoStack<T>(initial: T, private val limit: Int = 200) {
    private val past = ArrayList<T>()
    private val future = ArrayList<T>()
    var current: T = initial
        private set
    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Replaces the content and forgets all history. */
    fun reset(value: T) { past.clear(); future.clear(); current = value }

    fun push(next: T) {
        past += current
        if (past.size > limit) past.removeAt(0)
        future.clear()
        current = next
    }

    fun undo(): Boolean {
        if (past.isEmpty()) return false
        future += current; current = past.removeAt(past.size - 1); return true
    }

    fun redo(): Boolean {
        if (future.isEmpty()) return false
        past += current; current = future.removeAt(future.size - 1); return true
    }
}

/** The 12 x 10 colour grid of the iOS picker: a grey ramp, then 12 hues from dark shades through pure to light tints. Values are HSV triples. */
object ColorGrid {
    const val COLUMNS = 12
    const val ROWS = 10

    /** (hue 0..360, saturation, value) for the cell. */
    fun hsv(row: Int, col: Int): FloatArray {
        if (row == 0) return floatArrayOf(0f, 0f, 1f - col / (COLUMNS - 1f))
        val hue = (195f + col * 30f) % 360f
        return when (row) {
            1 -> floatArrayOf(hue, 1f, 0.30f)
            2 -> floatArrayOf(hue, 1f, 0.48f)
            3 -> floatArrayOf(hue, 1f, 0.66f)
            4 -> floatArrayOf(hue, 1f, 0.84f)
            5 -> floatArrayOf(hue, 1f, 1f)
            6 -> floatArrayOf(hue, 0.78f, 1f)
            7 -> floatArrayOf(hue, 0.58f, 1f)
            8 -> floatArrayOf(hue, 0.38f, 1f)
            else -> floatArrayOf(hue, 0.2f, 1f)
        }
    }
}
