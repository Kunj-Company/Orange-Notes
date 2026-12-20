package company.kunj.orangenotes.features.attachments

import company.kunj.orangenotes.features.attachments.drawing.Bounds
import company.kunj.orangenotes.features.attachments.drawing.ColorGrid
import company.kunj.orangenotes.features.attachments.drawing.DrawTool
import company.kunj.orangenotes.features.attachments.drawing.DrawingGeometry
import company.kunj.orangenotes.features.attachments.drawing.StrokeModel
import company.kunj.orangenotes.features.attachments.drawing.UndoStack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DrawingModelTest {
    private var ids = 100L
    private val nextId = { ++ids }
    private fun stroke(id: Long, vararg xy: Float, size: Float = 0f, pressure: Boolean = false): StrokeModel {
        val n = xy.size / 2
        return StrokeModel(id, DrawTool.PEN, 0xFF000000.toInt(), size, FloatArray(n) { xy[2 * it] }, FloatArray(n) { xy[2 * it + 1] },
            if (pressure) FloatArray(n) { it / (n - 1f) } else FloatArray(0), LongArray(n) { it * 10L })
    }

    @Test fun boundsIncludeStrokeWidthAndUnion() {
        assertEquals(Bounds(-2f, -2f, 102f, 52f), DrawingGeometry.bounds(stroke(1, 0f, 0f, 100f, 50f, size = 4f)))
        assertEquals(Bounds(0f, -20f, 300f, 50f), DrawingGeometry.bounds(listOf(stroke(1, 0f, 0f, 100f, 50f), stroke(2, 300f, -20f, 200f, 0f))))
        assertNull(DrawingGeometry.bounds(emptyList()))
    }

    @Test fun renderSizeAddsPaddingAndCaps() {
        assertEquals(Triple(132, 82, 1f), DrawingGeometry.renderSize(Bounds(0f, 0f, 100f, 50f), 16f, 4096))
        val (w, h, s) = DrawingGeometry.renderSize(Bounds(0f, 0f, 8000f, 4000f), 0f, 4000)
        assertEquals(4000, w); assertEquals(2000, h); assertEquals(0.5f, s, 1e-6f)
        assertEquals(Triple(1, 1, 1f), DrawingGeometry.renderSize(Bounds(5f, 5f, 5f, 5f), 0f, 100))
    }

    @Test fun hitTesting() {
        val s = stroke(1, 0f, 0f, 100f, 0f, size = 4f)
        assertTrue(DrawingGeometry.hit(s, 50f, 5f, 4f))        // 5 away, reach 4 + 2
        assertFalse(DrawingGeometry.hit(s, 50f, 9f, 4f))
        assertFalse(DrawingGeometry.hit(s, 120f, 0f, 4f))
        assertTrue(DrawingGeometry.hit(stroke(2, 10f, 10f, size = 6f), 12f, 12f, 1f))   // single dot
        assertEquals(5f, DrawingGeometry.distToSegment(3f, 4f, 0f, 0f, 0f, 0f), 1e-5f)
    }

    @Test fun pixelEraserCutsStrokeAtTheCircle() {
        val s = stroke(1, 0f, 0f, 50f, 0f, 100f, 0f, pressure = true)
        val pieces = DrawingGeometry.erase(s, 50f, 0f, 10f, nextId)!!
        assertEquals(2, pieces.size)
        assertEquals(listOf(0f, 40f), pieces[0].xs.toList()); assertEquals(listOf(60f, 100f), pieces[1].xs.toList())
        // pressure and time interpolated at the cut
        assertEquals(0.4f, pieces[0].pressures[1], 1e-4f); assertEquals(8L, pieces[0].times[1])
        assertEquals(0.6f, pieces[1].pressures[0], 1e-4f); assertEquals(12L, pieces[1].times[0])
        assertTrue(pieces.all { it.id > 100 && it.color == s.color && it.tool == s.tool })
        assertNull(DrawingGeometry.erase(s, 50f, 40f, 10f, nextId))               // far away: untouched
    }

    @Test fun pixelEraserHandlesEndsSparsePointsAndFullErase() {
        val s = stroke(1, 0f, 0f, 100f, 0f)                                         // one long segment, no point inside the circle
        val mid = DrawingGeometry.erase(s, 50f, 0f, 5f, nextId)!!
        assertEquals(listOf(listOf(0f, 45f), listOf(55f, 100f)), mid.map { it.xs.toList() })
        val end = DrawingGeometry.erase(s, 0f, 0f, 20f, nextId)!!
        assertEquals(listOf(listOf(20f, 100f)), end.map { it.xs.toList() })
        assertEquals(emptyList<StrokeModel>(), DrawingGeometry.erase(stroke(2, 0f, 0f, 4f, 0f), 2f, 0f, 30f, nextId))
        assertFalse(mid[0].hasPressure)
    }

    @Test fun lassoSelectsStrokesMostlyInside() {
        val square = floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f)
        assertTrue(DrawingGeometry.pointInPolygon(50f, 50f, square))
        assertFalse(DrawingGeometry.pointInPolygon(150f, 50f, square))
        assertFalse(DrawingGeometry.pointInPolygon(1f, 1f, floatArrayOf(0f, 0f, 5f, 5f)))
        val inside = stroke(1, 10f, 10f, 90f, 90f)
        val outside = stroke(2, 200f, 200f, 300f, 300f)
        val mostlyIn = stroke(3, 20f, 20f, 40f, 40f, 60f, 60f, 120f, 120f)
        val mostlyOut = stroke(4, 90f, 90f, 140f, 140f, 160f, 160f)
        assertEquals(setOf(1L, 3L), DrawingGeometry.lassoSelect(listOf(inside, outside, mostlyIn, mostlyOut), square))
    }

    @Test fun moveAndRecolourCopies() {
        val s = stroke(1, 0f, 0f, 10f, 10f, pressure = true)
        val moved = s.copy(9, dx = 5f, dy = -5f)
        assertEquals(listOf(5f, 15f), moved.xs.toList()); assertEquals(listOf(-5f, 5f), moved.ys.toList())
        assertEquals(9L, moved.id); assertTrue(moved.hasPressure); assertEquals(listOf(0f, 0f), s.xs.toList().take(1) + s.ys.toList().take(1))
        assertEquals(0xFFFF0000.toInt(), s.copy(10, color = 0xFFFF0000.toInt()).color)
    }

    @Test fun rulerMaths() {
        assertEquals(30f to 0f, DrawingGeometry.projectOnLine(30f, 40f, 0f, 0f, 1f, 0f))
        assertEquals(40f, DrawingGeometry.signedDistance(30f, 40f, 0f, 0f, 1f, 0f), 1e-5f)
        assertEquals(-40f, DrawingGeometry.signedDistance(30f, -40f, 0f, 0f, 1f, 0f), 1e-5f)
        assertEquals(0, DrawingGeometry.displayAngle(0f))
        assertEquals(45, DrawingGeometry.displayAngle((Math.PI / 4).toFloat()))
        assertEquals(135, DrawingGeometry.displayAngle((-Math.PI / 4).toFloat()))
        assertEquals(0, DrawingGeometry.displayAngle(Math.PI.toFloat()))
    }

    @Test fun undoRedo() {
        val u = UndoStack(listOf<Int>())
        assertFalse(u.canUndo)
        u.push(listOf(1)); u.push(listOf(1, 2)); u.push(listOf(1, 2, 3))
        assertTrue(u.undo()); assertEquals(listOf(1, 2), u.current)
        assertTrue(u.undo()); assertTrue(u.canRedo)
        assertTrue(u.redo()); assertEquals(listOf(1, 2), u.current)
        u.push(listOf(1, 2, 9)); assertFalse(u.canRedo)
        assertTrue(u.undo()); assertTrue(u.undo()); assertTrue(u.undo()); assertFalse(u.undo())
        assertEquals(emptyList<Int>(), u.current)
        u.reset(listOf(7)); assertFalse(u.canUndo); assertFalse(u.canRedo); assertEquals(listOf(7), u.current)
        val small = UndoStack(0, limit = 3)
        for (i in 1..10) small.push(i)
        var n = 0; while (small.undo()) n++
        assertEquals(3, n); assertEquals(7, small.current)
    }

    @Test fun colourGridAndTools() {
        assertEquals(listOf(0f, 0f, 1f), ColorGrid.hsv(0, 0).toList())             // white
        assertEquals(0f, ColorGrid.hsv(0, ColorGrid.COLUMNS - 1)[2], 1e-6f)         // black
        val cells = (0 until ColorGrid.ROWS).flatMap { r -> (0 until ColorGrid.COLUMNS).map { c -> ColorGrid.hsv(r, c).toList() } }
        assertEquals(120, cells.toSet().size)
        assertTrue(cells.all { it[0] in 0f..360f && it[1] in 0f..1f && it[2] in 0f..1f })
        assertEquals(DrawTool.MARKER, DrawTool.of("marker")); assertEquals(DrawTool.PEN, DrawTool.of("unknown"))
    }
}
