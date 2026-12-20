package company.kunj.orangenotes.features.attachments.drawing

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.Base64
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.ink.authoring.InProgressStrokeId
import androidx.ink.authoring.InProgressStrokesFinishedListener
import androidx.ink.authoring.InProgressStrokesView
import androidx.ink.brush.Brush
import androidx.ink.brush.BrushFamily
import androidx.ink.brush.InputToolType
import androidx.ink.brush.StockBrushes
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.storage.decode
import androidx.ink.storage.encode
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.Stroke
import androidx.ink.strokes.StrokeInput
import androidx.ink.strokes.StrokeInputBatch
import company.kunj.orangenotes.features.attachments.DrawingData
import company.kunj.orangenotes.features.attachments.StrokeRecord
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

internal enum class PaletteTool(val ink: DrawTool?, val label: String) {
    PEN(DrawTool.PEN, "Pen"), MONOLINE(DrawTool.MONOLINE, "Monoline"), MARKER(DrawTool.MARKER, "Marker"), PENCIL(DrawTool.PENCIL, "Pencil"),
    ERASER(null, "Eraser"), LASSO(null, "Lasso")
}

/** Conversions between [StrokeModel] and androidx.ink objects (brushes, strokes, ink-storage blobs). */
internal object InkBridge {
    private val families = HashMap<DrawTool, BrushFamily>()

    private fun family(tool: DrawTool): BrushFamily = families.getOrPut(tool) {
        when (tool) {
            DrawTool.PEN, DrawTool.PENCIL -> StockBrushes.pressurePen()
            DrawTool.MONOLINE -> StockBrushes.marker()
            DrawTool.MARKER -> StockBrushes.highlighter()
        }
    }

    fun brush(tool: DrawTool, color: Int, size: Float): Brush = Brush.createWithColorIntArgb(family(tool), color, size.coerceAtLeast(0.5f), 0.1f)

    fun batch(m: StrokeModel): MutableStrokeInputBatch {
        val batch = MutableStrokeInputBatch()
        val type = if (m.stylus) InputToolType.STYLUS else InputToolType.TOUCH
        val hp = m.hasPressure
        var last = -1L
        for (i in 0 until m.count) {
            // ink requires non-decreasing times and no exact duplicates: keep them strictly increasing
            val t = max(m.times[i] - m.times[0], last + 1)
            last = t
            if (hp) batch.add(type = type, x = m.xs[i], y = m.ys[i], elapsedTimeMillis = t, pressure = m.pressures[i].coerceIn(0f, 1f))
            else batch.add(type = type, x = m.xs[i], y = m.ys[i], elapsedTimeMillis = t)
        }
        return batch
    }

    fun stroke(m: StrokeModel): Stroke = Stroke(brush(m.tool, m.color, m.size), batch(m))

    fun model(inputs: StrokeInputBatch, tool: DrawTool, color: Int, size: Float, id: Long): StrokeModel {
        val n = inputs.size
        val xs = FloatArray(n); val ys = FloatArray(n); val ps = FloatArray(n); val ts = LongArray(n)
        var hp = n > 0
        for (i in 0 until n) {
            val p = inputs.get(i)
            xs[i] = p.x; ys[i] = p.y; ts[i] = p.elapsedTimeMillis; ps[i] = p.pressure
            if (p.pressure < 0f) hp = false
        }
        return StrokeModel(id, tool, color, size, xs, ys, if (hp) ps else FloatArray(0), ts, inputs.getToolType() == InputToolType.STYLUS)
    }

    fun model(s: Stroke, tool: DrawTool, id: Long): StrokeModel = model(s.inputs, tool, s.brush.colorIntArgb, s.brush.size, id)

    fun toData(strokes: List<StrokeModel>): DrawingData = DrawingData(
        strokes = strokes.filter { it.count > 0 }.map { m ->
            val bytes = ByteArrayOutputStream().also { batch(m).encode(it) }.toByteArray()
            StrokeRecord(m.tool.id, m.color, m.size, Base64.encodeToString(bytes, Base64.NO_WRAP))
        }
    )

    fun fromData(data: DrawingData, nextId: () -> Long): List<StrokeModel> = data.strokes.mapNotNull { r ->
        runCatching {
            val inputs = StrokeInputBatch.decode(ByteArrayInputStream(Base64.decode(r.inputs, Base64.NO_WRAP)))
            model(inputs, DrawTool.of(r.tool), r.color, r.size, nextId()).takeIf { it.count > 0 }
        }.getOrNull()
    }
}

/** Screen-independent drawing state: strokes with undo, the selected tool and its settings. Observed by the palette UI. */
internal class DrawingController(val density: Float) {
    private val stack = UndoStack<List<StrokeModel>>(emptyList())
    var strokes by mutableStateOf<List<StrokeModel>>(emptyList())
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var tool by mutableStateOf(PaletteTool.PEN)
    /** Opaque base colour; the tool's opacity is applied on top. */
    var color by mutableStateOf(Color.BLACK)
    val widthIndex = mutableStateMapOf(PaletteTool.PEN to 1, PaletteTool.MONOLINE to 1, PaletteTool.MARKER to 2, PaletteTool.PENCIL to 1)
    val opacity = mutableStateMapOf(PaletteTool.PEN to 1f, PaletteTool.MONOLINE to 1f, PaletteTool.MARKER to 0.4f, PaletteTool.PENCIL to 0.8f)
    var objectEraser by mutableStateOf(false)
    var eraserIndex by mutableStateOf(1)
    var rulerOn by mutableStateOf(false)
    var selection by mutableStateOf<Set<Long>>(emptySet())
    var dirty by mutableStateOf(false)
        private set
    var invalidate: () -> Unit = {}
    /** Called when a finger / pen lands on the canvas (the palette closes its popovers). */
    var onTouchDown: () -> Unit = {}
    private var ids = 0L
    val nextId: () -> Long = { ++ids }

    companion object {
        /** Five stroke widths per tool, in dp at 100 % zoom. */
        val WIDTHS = mapOf(
            PaletteTool.PEN to floatArrayOf(2f, 3.5f, 5.5f, 8f, 12f),
            PaletteTool.MONOLINE to floatArrayOf(1.2f, 2.2f, 3.5f, 5.5f, 8f),
            PaletteTool.MARKER to floatArrayOf(8f, 13f, 19f, 27f, 36f),
            PaletteTool.PENCIL to floatArrayOf(1.2f, 2f, 3f, 4.5f, 6.5f),
        )
        val ERASER_SIZES = floatArrayOf(8f, 16f, 28f)
        const val MAX_RENDER_SIDE = 4096
        const val RENDER_PADDING_DP = 16f
    }

    fun sizeFor(t: PaletteTool): Float = (WIDTHS[t]?.get((widthIndex[t] ?: 1).coerceIn(0, 4)) ?: 3f) * density
    fun colorFor(t: PaletteTool): Int {
        val a = ((opacity[t] ?: 1f).coerceIn(0.05f, 1f) * 255).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }
    /** Eraser radius in view pixels. */
    fun eraserRadius(): Float = ERASER_SIZES[eraserIndex.coerceIn(0, 2)] * density

    private fun sync() { strokes = stack.current; canUndo = stack.canUndo; canRedo = stack.canRedo; invalidate() }

    /** Initial content (not undoable, not dirty). */
    fun load(list: List<StrokeModel>) { stack.reset(list); sync() }

    fun commit(next: List<StrokeModel>) { stack.push(next); dirty = true; sync() }
    /** Shows an in-flight edit (erasing in progress) without touching history. */
    fun preview(next: List<StrokeModel>) { strokes = next; invalidate() }
    fun cancelPreview() { strokes = stack.current; invalidate() }

    fun undo() { if (!canUndo) return; selection = emptySet(); stack.undo(); dirty = true; sync() }
    fun redo() { if (!canRedo) return; selection = emptySet(); stack.redo(); dirty = true; sync() }

    fun deleteSelection() { if (selection.isEmpty()) return; val sel = selection; selection = emptySet(); commit(stack.current.filter { it.id !in sel }) }
    fun duplicateSelection() {
        if (selection.isEmpty()) return
        val copies = stack.current.filter { it.id in selection }.map { it.copy(nextId(), dx = 18f * density, dy = 18f * density) }
        commit(stack.current + copies); selection = copies.map { it.id }.toSet(); invalidate()
    }
    fun recolorSelection(rgb: Int) {
        if (selection.isEmpty()) return
        val map = HashMap<Long, Long>()
        val next = stack.current.map { s -> if (s.id in selection) s.copy(nextId().also { map[s.id] = it }, color = (rgb and 0x00FFFFFF) or (s.color and 0xFF000000.toInt())) else s }
        commit(next); selection = selection.mapNotNull { map[it] }.toSet(); invalidate()
    }
    fun moveSelection(dx: Float, dy: Float) {
        if (selection.isEmpty() || (dx == 0f && dy == 0f)) return
        val map = HashMap<Long, Long>()
        val next = stack.current.map { s -> if (s.id in selection) s.copy(nextId().also { map[s.id] = it }, dx = dx, dy = dy) else s }
        commit(next); selection = selection.mapNotNull { map[it] }.toSet(); invalidate()
    }
}

/**
 * The canvas: an [InProgressStrokesView] for low-latency wet ink on top of a view that draws finished strokes with
 * [CanvasStrokeRenderer]. Handles finger + stylus drawing with pressure, pixel / object erasing, lasso select + move,
 * the ruler, and two-finger pinch-zoom / pan.
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
internal class DrawingSurface(context: Context, private val controller: DrawingController) : FrameLayout(context), InProgressStrokesFinishedListener {
    private val renderer = CanvasStrokeRenderer.create()
    /** Bitmap canvases are software-rendered, where mesh drawing is unavailable: export with path rendering. */
    private val exportRenderer by lazy { CanvasStrokeRenderer.create(forcePathRendering = true) }
    private val cache = HashMap<Long, Stroke>()
    private val viewMatrix = Matrix()          // world -> view
    private val inverse = Matrix()             // view -> world
    private val identity = Matrix()
    private val scratch = Matrix()
    private val dry = DryView(context)
    private val wet = InProgressStrokesView(context)
    private val density = resources.displayMetrics.density

    private enum class Mode { NONE, DRAW, SNAP, ERASE, LASSO, MOVE, TRANSFORM, RULER_DRAG, RULER_ROTATE }
    private var mode = Mode.NONE
    private var pointerId = -1
    private var strokeId: InProgressStrokeId? = null
    private val pendingTools = HashMap<InProgressStrokeId, DrawTool>()
    private var eraseBase: List<StrokeModel> = emptyList()
    private var eraseWork: List<StrokeModel> = emptyList()
    private var eraserAt: FloatArray? = null
    private val lasso = ArrayList<Float>()      // view coords
    private var moveDx = 0f
    private var moveDy = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downX = 0f
    private var downY = 0f
    private var prevFocusX = 0f
    private var prevFocusY = 0f
    private var prevSpan = 0f
    private var prevAngle = 0f
    // ruler, in view coordinates
    private var rulerCx = Float.NaN
    private var rulerCy = 0f
    private var rulerAngle = 0f
    private val rulerHalf get() = 34f * density
    // snapped stroke state
    private var snapAx = 0f; private var snapAy = 0f; private var snapUx = 1f; private var snapUy = 0f
    private var snapLastX = 0f; private var snapLastY = 0f; private var snapLastT = 0L
    private var snapType = InputToolType.TOUCH

    init {
        setWillNotDraw(true)
        addView(dry, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(wet, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        wet.addFinishedStrokesListener(this)
        controller.invalidate = { dry.invalidate() }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        controller.invalidate = {}
    }

    fun refresh() = dry.invalidate()

    private fun updateInverse() { viewMatrix.invert(inverse) }
    private fun scale(): Float { val v = FloatArray(9); viewMatrix.getValues(v); return hypot(v[Matrix.MSCALE_X], v[Matrix.MSKEW_Y]) }
    private fun toWorld(x: Float, y: Float): FloatArray = floatArrayOf(x, y).also { inverse.mapPoints(it) }

    private fun inkStroke(m: StrokeModel): Stroke = cache.getOrPut(m.id) { InkBridge.stroke(m) }

    // ---------- wet -> dry hand-off ----------

    override fun onStrokesFinished(strokes: Map<InProgressStrokeId, Stroke>) {
        val added = ArrayList<StrokeModel>()
        for ((id, stroke) in strokes) {
            val tool = pendingTools.remove(id) ?: DrawTool.PEN
            val m = InkBridge.model(stroke, tool, controller.nextId())
            if (m.count == 0) continue
            cache[m.id] = stroke
            added += m
        }
        if (added.isNotEmpty()) controller.commit(controller.strokes + added)
        wet.removeFinishedStrokes(strokes.keys)
        if (cache.size > controller.strokes.size + 300) { val live = controller.strokes.map { it.id }.toSet(); cache.keys.retainAll(live) }
        dry.invalidate()
    }

    // ---------- input ----------

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = true

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { requestUnbufferedDispatch(event); parent?.requestDisallowInterceptTouchEvent(true); onDown(event) }
            MotionEvent.ACTION_POINTER_DOWN -> onSecondPointer(event)
            MotionEvent.ACTION_MOVE -> onMove(event)
            MotionEvent.ACTION_POINTER_UP -> if (mode == Mode.TRANSFORM || mode == Mode.RULER_ROTATE) { mode = Mode.NONE }
            MotionEvent.ACTION_UP -> onUp(event, cancelled = false)
            MotionEvent.ACTION_CANCEL -> onUp(event, cancelled = true)
        }
        return true
    }

    private fun insideRuler(x: Float, y: Float): Boolean {
        if (!controller.rulerOn) return false
        ensureRuler()
        return abs(DrawingGeometry.signedDistance(x, y, rulerCx, rulerCy, cos(rulerAngle), sin(rulerAngle))) <= rulerHalf
    }

    private fun ensureRuler() {
        if (rulerCx.isNaN()) { rulerCx = width / 2f; rulerCy = height * 0.42f; rulerAngle = 0f }
    }

    private fun onDown(e: MotionEvent) {
        controller.onTouchDown()
        updateInverse()
        pointerId = e.getPointerId(0)
        downX = e.x; downY = e.y; lastX = e.x; lastY = e.y
        val stylus = e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS || e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER
        val tool = if (e.getToolType(0) == MotionEvent.TOOL_TYPE_ERASER) PaletteTool.ERASER else controller.tool
        if (insideRuler(e.x, e.y) && !stylus) { mode = Mode.RULER_DRAG; return }
        when (tool) {
            PaletteTool.ERASER -> {
                controller.selection = emptySet()
                mode = Mode.ERASE; eraseBase = controller.strokes; eraseWork = eraseBase
                eraseAt(e.x, e.y)
            }
            PaletteTool.LASSO -> {
                val w = toWorld(e.x, e.y)
                val selected = controller.strokes.filter { it.id in controller.selection }
                val b = DrawingGeometry.bounds(selected)
                if (b != null && b.contains(w[0], w[1], 12f * density / scale())) { mode = Mode.MOVE; moveDx = 0f; moveDy = 0f }
                else { controller.selection = emptySet(); mode = Mode.LASSO; lasso.clear(); lasso += e.x; lasso += e.y }
                dry.invalidate()
            }
            else -> {
                controller.selection = emptySet()
                val ink = tool.ink ?: DrawTool.PEN
                val brush = InkBridge.brush(ink, controller.colorFor(tool), controller.sizeFor(tool))
                val edge = if (controller.rulerOn) nearestRulerEdge(e.x, e.y) else null
                if (edge != null) {
                    // straight line along the ruler: feed projected inputs in world coordinates
                    mode = Mode.SNAP
                    val a = toWorld(edge[0], edge[1]); val b2 = toWorld(edge[0] + edge[2] * 100f, edge[1] + edge[3] * 100f)
                    val len = hypot(b2[0] - a[0], b2[1] - a[1]).coerceAtLeast(1e-3f)
                    snapAx = a[0]; snapAy = a[1]; snapUx = (b2[0] - a[0]) / len; snapUy = (b2[1] - a[1]) / len
                    val w = toWorld(e.x, e.y)
                    val p = DrawingGeometry.projectOnLine(w[0], w[1], snapAx, snapAy, snapUx, snapUy)
                    snapType = if (stylus) InputToolType.STYLUS else InputToolType.TOUCH
                    snapLastX = p.first; snapLastY = p.second; snapLastT = 0
                    strokeId = wet.startStroke(StrokeInput.create(p.first, p.second, 0L, snapType), brush, Matrix(viewMatrix)).also { pendingTools[it] = ink }
                } else {
                    mode = Mode.DRAW
                    strokeId = wet.startStroke(e, pointerId, brush, Matrix(inverse), identity).also { pendingTools[it] = ink }
                }
            }
        }
    }

    /** Returns (px, py, ux, uy) of the ruler edge near the point, in view coordinates, or null. */
    private fun nearestRulerEdge(x: Float, y: Float): FloatArray? {
        ensureRuler()
        val ux = cos(rulerAngle); val uy = sin(rulerAngle)
        val d = DrawingGeometry.signedDistance(x, y, rulerCx, rulerCy, ux, uy)
        val outside = abs(d) - rulerHalf
        if (outside < 0f || outside > 30f * density) return null
        val side = if (d >= 0) 1f else -1f
        return floatArrayOf(rulerCx - uy * rulerHalf * side, rulerCy + ux * rulerHalf * side, ux, uy)
    }

    private fun onSecondPointer(e: MotionEvent) {
        if (e.getToolType(0) == MotionEvent.TOOL_TYPE_STYLUS && mode == Mode.DRAW) return   // palm while writing: keep the stroke
        val wasRuler = mode == Mode.RULER_DRAG || (controller.rulerOn && insideRuler(e.getX(0), e.getY(0)) && insideRuler(e.getX(1), e.getY(1)))
        abortGesture(e)
        mode = if (wasRuler) Mode.RULER_ROTATE else Mode.TRANSFORM
        prevFocusX = (e.getX(0) + e.getX(1)) / 2; prevFocusY = (e.getY(0) + e.getY(1)) / 2
        prevSpan = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))
        prevAngle = atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0))
    }

    private fun abortGesture(e: MotionEvent?) {
        when (mode) {
            Mode.DRAW, Mode.SNAP -> strokeId?.let { id -> pendingTools.remove(id); runCatching { wet.cancelStroke(id, e) } }
            Mode.ERASE -> { controller.cancelPreview(); eraserAt = null }
            Mode.LASSO -> lasso.clear()
            Mode.MOVE -> { moveDx = 0f; moveDy = 0f }
            else -> {}
        }
        strokeId = null
        dry.invalidate()
    }

    private fun onMove(e: MotionEvent) {
        when (mode) {
            Mode.DRAW -> strokeId?.let { id -> val idx = e.findPointerIndex(pointerId); if (idx >= 0) wet.addToStroke(e, pointerId, id) }
            Mode.SNAP -> strokeId?.let { id ->
                val idx = e.findPointerIndex(pointerId)
                if (idx >= 0) {
                    val w = toWorld(e.getX(idx), e.getY(idx))
                    val p = DrawingGeometry.projectOnLine(w[0], w[1], snapAx, snapAy, snapUx, snapUy)
                    val t = max(e.eventTime - e.downTime, snapLastT + 1)
                    if (hypot(p.first - snapLastX, p.second - snapLastY) > 0.5f) {
                        wet.addToStroke(MutableStrokeInputBatch().add(snapType, p.first, p.second, t), id)
                        snapLastX = p.first; snapLastY = p.second; snapLastT = t
                    }
                }
            }
            Mode.ERASE -> {
                for (h in 0 until e.historySize) eraseAt(e.getHistoricalX(0, h), e.getHistoricalY(0, h))
                eraseAt(e.x, e.y)
            }
            Mode.LASSO -> { lasso += e.x; lasso += e.y; dry.invalidate() }
            Mode.MOVE -> {
                val s = scale()
                moveDx = (e.x - downX) / s; moveDy = (e.y - downY) / s
                // account for canvas rotation-free transform: view delta -> world delta is a pure scale
                dry.invalidate()
            }
            Mode.RULER_DRAG -> { rulerCx += e.x - lastX; rulerCy += e.y - lastY; lastX = e.x; lastY = e.y; dry.invalidate() }
            Mode.TRANSFORM, Mode.RULER_ROTATE -> if (e.pointerCount >= 2) {
                val fx = (e.getX(0) + e.getX(1)) / 2; val fy = (e.getY(0) + e.getY(1)) / 2
                val span = hypot(e.getX(1) - e.getX(0), e.getY(1) - e.getY(0))
                val angle = atan2(e.getY(1) - e.getY(0), e.getX(1) - e.getX(0))
                if (mode == Mode.TRANSFORM) {
                    viewMatrix.postTranslate(fx - prevFocusX, fy - prevFocusY)
                    if (prevSpan > 10f && span > 10f) {
                        val current = scale()
                        val factor = (span / prevSpan).coerceIn(0.4f / current, 12f / current)
                        viewMatrix.postScale(factor, factor, fx, fy)
                    }
                    updateInverse()
                } else {
                    rulerCx += fx - prevFocusX; rulerCy += fy - prevFocusY
                    rulerAngle += angle - prevAngle
                }
                prevFocusX = fx; prevFocusY = fy; prevSpan = span; prevAngle = angle
                dry.invalidate()
            }
            Mode.NONE -> {}
        }
    }

    private fun onUp(e: MotionEvent, cancelled: Boolean) {
        if (cancelled) { abortGesture(e); mode = Mode.NONE; return }
        when (mode) {
            Mode.DRAW -> strokeId?.let { wet.finishStroke(e, pointerId, it) }
            Mode.SNAP -> strokeId?.let { id ->
                wet.finishStroke(StrokeInput.create(snapLastX + snapUx * 0.01f, snapLastY + snapUy * 0.01f, snapLastT + 1, snapType), id)
            }
            Mode.ERASE -> {
                eraserAt = null
                if (eraseWork !== eraseBase) { controller.cancelPreview(); controller.commit(eraseWork) } else dry.invalidate()
            }
            Mode.LASSO -> {
                if (lasso.size >= 8 && hypot(e.x - downX, e.y - downY) + lasso.size > 12) {
                    val poly = lasso.toFloatArray()
                    inverse.mapPoints(poly)
                    controller.selection = DrawingGeometry.lassoSelect(controller.strokes, poly)
                }
                if (controller.selection.isEmpty()) {
                    // a tap (or an empty loop) picks the stroke under the finger, if any
                    val w = toWorld(e.x, e.y)
                    controller.strokes.lastOrNull { DrawingGeometry.hit(it, w[0], w[1], 10f * density / scale()) }?.let { controller.selection = setOf(it.id) }
                }
                lasso.clear(); dry.invalidate()
            }
            Mode.MOVE -> { val dx = moveDx; val dy = moveDy; moveDx = 0f; moveDy = 0f; controller.moveSelection(dx, dy); dry.invalidate() }
            else -> {}
        }
        strokeId = null
        mode = Mode.NONE
    }

    private fun eraseAt(vx: Float, vy: Float) {
        eraserAt = floatArrayOf(vx, vy)
        val w = toWorld(vx, vy)
        val r = controller.eraserRadius() / scale()
        val next = if (controller.objectEraser) {
            if (eraseWork.any { DrawingGeometry.hit(it, w[0], w[1], r) }) eraseWork.filter { !DrawingGeometry.hit(it, w[0], w[1], r) } else eraseWork
        } else {
            var changed = false
            val out = ArrayList<StrokeModel>(eraseWork.size + 2)
            for (s in eraseWork) { val pieces = DrawingGeometry.erase(s, w[0], w[1], r, controller.nextId); if (pieces == null) out += s else { changed = true; out += pieces } }
            if (changed) out else eraseWork
        }
        if (next !== eraseWork) { eraseWork = next; controller.preview(next) } else dry.invalidate()
    }

    // ---------- rendering ----------

    /** Transparent PNG-ready render of all strokes, cropped to the ink with padding. Returns null when the canvas is empty. */
    fun render(): Bitmap? {
        val strokes = controller.strokes
        val b = DrawingGeometry.bounds(strokes) ?: return null
        val pad = DrawingController.RENDER_PADDING_DP * density
        val (w, h, s) = DrawingGeometry.renderSize(b, pad, DrawingController.MAX_RENDER_SIDE)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val m = Matrix().apply { setScale(s, s); preTranslate(-b.left + pad, -b.top + pad) }
        canvas.concat(m)
        for (st in strokes) exportRenderer.draw(canvas, inkStroke(st), m)
        return bmp
    }

    private inner class DryView(context: Context) : View(context) {
        private val accent = 0xFFFF8D28.toInt()
        private val dashed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.6f * resources.displayMetrics.density; color = accent
            pathEffect = DashPathEffect(floatArrayOf(7f * resources.displayMetrics.density, 5f * resources.displayMetrics.density), 0f)
        }
        private val eraserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * resources.displayMetrics.density; color = 0x99000000.toInt() }
        private val eraserFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0x33FFFFFF }
        private val rulerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = 0xB8E9E9EE.toInt() }
        private val rulerLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = resources.displayMetrics.density; color = 0xFF8E8E93.toInt() }
        private val rulerText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3C3C43.toInt(); textSize = 13f * resources.displayMetrics.density; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(Color.WHITE)
            val selection = controller.selection
            val moving = mode == Mode.MOVE && (moveDx != 0f || moveDy != 0f)
            canvas.save()
            canvas.concat(viewMatrix)
            for (s in controller.strokes) {
                val stroke = runCatching { inkStroke(s) }.getOrNull() ?: continue
                if (moving && s.id in selection) {
                    scratch.set(viewMatrix); scratch.preTranslate(moveDx, moveDy)
                    canvas.save(); canvas.translate(moveDx, moveDy); renderer.draw(canvas, stroke, scratch); canvas.restore()
                } else renderer.draw(canvas, stroke, viewMatrix)
            }
            canvas.restore()

            if (selection.isNotEmpty()) {
                DrawingGeometry.bounds(controller.strokes.filter { it.id in selection })?.let { b ->
                    val r = RectF(b.left + if (moving) moveDx else 0f, b.top + if (moving) moveDy else 0f, b.right + if (moving) moveDx else 0f, b.bottom + if (moving) moveDy else 0f)
                    viewMatrix.mapRect(r)
                    r.inset(-6f * density, -6f * density)
                    canvas.drawRoundRect(r, 8f * density, 8f * density, dashed)
                }
            }
            if (mode == Mode.LASSO && lasso.size >= 4) {
                path.reset(); path.moveTo(lasso[0], lasso[1])
                var i = 2
                while (i < lasso.size) { path.lineTo(lasso[i], lasso[i + 1]); i += 2 }
                canvas.drawPath(path, dashed)
            }
            eraserAt?.let { p -> val r = controller.eraserRadius(); canvas.drawCircle(p[0], p[1], r, eraserFill); canvas.drawCircle(p[0], p[1], r, eraserPaint) }
            if (controller.rulerOn) drawRuler(canvas)
        }

        private fun drawRuler(canvas: Canvas) {
            ensureRuler()
            val d = resources.displayMetrics.density
            val half = rulerHalf
            val reach = (width + height).toFloat()
            canvas.save()
            canvas.translate(rulerCx, rulerCy)
            canvas.rotate(Math.toDegrees(rulerAngle.toDouble()).toFloat())
            canvas.drawRect(-reach, -half, reach, half, rulerFill)
            canvas.drawLine(-reach, -half, reach, -half, rulerLine)
            canvas.drawLine(-reach, half, reach, half, rulerLine)
            val step = 8f * d
            var k = -(reach / step).toInt()
            while (k * step < reach) {
                val x = k * step
                val len = if (k % 10 == 0) 14f * d else if (k % 5 == 0) 10f * d else 6f * d
                canvas.drawLine(x, -half, x, -half + len, rulerLine)
                canvas.drawLine(x, half, x, half - len, rulerLine)
                k++
            }
            canvas.drawText("${DrawingGeometry.displayAngle(rulerAngle)}°", 0f, rulerText.textSize * 0.36f, rulerText)
            canvas.restore()
        }
    }
}
