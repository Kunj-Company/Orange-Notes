package company.kunj.orangenotes.features.attachments.drawing

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.core.data.AttachmentEntity
import company.kunj.orangenotes.core.data.AttachmentKind
import company.kunj.orangenotes.core.model.AttachmentBlock
import company.kunj.orangenotes.core.model.newId
import company.kunj.orangenotes.core.ui.GlassCapsule
import company.kunj.orangenotes.core.ui.GlassCapsuleItem
import company.kunj.orangenotes.core.ui.GlassIconButton
import company.kunj.orangenotes.core.ui.GlassSurface
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.core.ui.OrangeType
import company.kunj.orangenotes.features.attachments.AttachmentExtra
import company.kunj.orangenotes.features.attachments.AttachmentFiles
import company.kunj.orangenotes.features.attachments.CapsuleButton
import company.kunj.orangenotes.features.attachments.IosAlert
import company.kunj.orangenotes.features.attachments.IosSegmented
import company.kunj.orangenotes.features.attachments.IosSheet
import company.kunj.orangenotes.features.attachments.extra
import company.kunj.orangenotes.features.attachments.menuTint
import company.kunj.orangenotes.nav.Navigator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/** Persists a drawing: PNG render as the attachment file, editable strokes (ink-storage) in extraJson. */
internal object DrawingSaver {
    suspend fun save(noteId: String, attachmentId: String, controller: DrawingController, surface: DrawingSurface) {
        val repo = AppGraph.repo
        val existing = if (attachmentId.isNotEmpty()) repo.getAttachment(attachmentId) else null
        var bmp: Bitmap? = surface.render()
        if (bmp == null) {
            if (existing == null) return                                    // nothing drawn: add nothing
            bmp = Bitmap.createBitmap(240, 120, Bitmap.Config.ARGB_8888)    // emptied drawing keeps a blank render
        }
        val strokes = controller.strokes
        val data = InkBridge.toData(strokes)
        val file: File = existing?.let { repo.attachmentFile(it) } ?: repo.newAttachmentFile("png")
        val render = bmp
        withContext(Dispatchers.IO) {
            val tmp = File(file.parentFile, file.name + ".tmp")
            FileOutputStream(tmp).use { render.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!tmp.renameTo(file)) { tmp.copyTo(file, overwrite = true); tmp.delete() }
        }
        val extraJson = (existing?.extra ?: AttachmentExtra()).copy(drawing = data).encode()
        if (existing != null) {
            repo.saveAttachment(existing.copy(mimeType = "image/png", sizeBytes = file.length(), width = render.width, height = render.height, extraJson = extraJson))
        } else {
            val a = AttachmentEntity(
                newId(), noteId, AttachmentKind.DRAWING, file.name, "Drawing", "image/png", file.length(), render.width, render.height,
                extraJson = extraJson, createdAt = System.currentTimeMillis(),
            )
            repo.saveAttachment(a)
            val doc = repo.getDocument(noteId)
            repo.saveDocument(noteId, doc.copy(blocks = doc.blocks + AttachmentBlock(attachmentId = a.id)))
        }
    }
}

private val SWATCHES = listOf(0xFF000000.toInt(), 0xFF0088FF.toInt(), 0xFF34C759.toInt(), 0xFFFFCC00.toInt(), 0xFFFF383C.toInt())

@Composable
internal fun DrawingScreenImpl(noteId: String, attachmentId: String, nav: Navigator) {
    val c = OrangeTheme.colors
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val controller = remember(noteId, attachmentId) { DrawingController(density) }
    var surface by remember { mutableStateOf<DrawingSurface?>(null) }
    var saving by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    LaunchedEffect(attachmentId) {
        if (attachmentId.isEmpty()) return@LaunchedEffect
        val data = AppGraph.repo.getAttachment(attachmentId)?.extra?.drawing ?: return@LaunchedEffect
        val loaded = runCatching { InkBridge.fromData(data, controller.nextId) }.getOrDefault(emptyList())
        if (loaded.isEmpty() && data.strokes.isNotEmpty()) AttachmentFiles.toast(context, "This drawing's strokes couldn't be loaded")
        controller.load(loaded)
    }

    fun close() { if (controller.dirty) confirmDiscard = true else nav.back() }
    fun done() {
        val s = surface
        if (saving) return
        if (!controller.dirty || s == null) { nav.back(); return }
        saving = true
        scope.launch {
            val ok = runCatching { DrawingSaver.save(noteId, attachmentId, controller, s) }.isSuccess
            saving = false
            if (ok) nav.back() else AttachmentFiles.toast(context, "Couldn't save the drawing")
        }
    }
    BackHandler { close() }

    // the canvas is always paper-white, so use dark status-bar icons while drawing (restored on exit)
    val view = LocalView.current
    DisposableEffect(view) {
        val insets = AttachmentFiles.activity(view.context)?.window?.let { WindowCompat.getInsetsController(it, view) }
        val before = insets?.isAppearanceLightStatusBars
        insets?.isAppearanceLightStatusBars = true
        onDispose { if (before != null) insets.isAppearanceLightStatusBars = before }
    }

    Box(Modifier.fillMaxSize().background(Color.White)) {
        AndroidView(factory = { DrawingSurface(it, controller).also { v -> surface = v } }, modifier = Modifier.fillMaxSize())

        DrawingChrome(controller, saving = saving, onClose = { close() }, onDone = { done() })
    }

    if (confirmDiscard) {
        IosAlert(
            title = "Discard Changes?", message = "Your changes to this drawing will be lost.", confirmLabel = "Discard", cancelLabel = "Keep Drawing", destructive = true,
            onDismiss = { confirmDiscard = false }, onConfirm = { confirmDiscard = false; nav.back() },
        )
    }
}

/** Everything floating over the canvas: Cancel, undo / redo, Done, the selection actions, tool popovers and the tool tray. */
@Composable
internal fun BoxScope.DrawingChrome(controller: DrawingController, saving: Boolean, onClose: () -> Unit, onDone: () -> Unit) {
    val c = OrangeTheme.colors
    var popover by remember { mutableStateOf("") }          // "", "tool", "color"
    var pickerOpen by remember { mutableStateOf(false) }
    controller.onTouchDown = { if (popover.isNotEmpty()) popover = "" }
    fun pickColor(argb: Int) {
        controller.color = argb or 0xFF000000.toInt()
        controller.recolorSelection(argb)
    }
    BackHandler(enabled = popover.isNotEmpty()) { popover = "" }

        Row(Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            GlassIconButton(Icons.Rounded.Close, "Cancel", onClick = onClose)
            Spacer(Modifier.width(10.dp))
            GlassCapsule {
                GlassCapsuleItem(Icons.AutoMirrored.Rounded.Undo, "Undo", onClick = { controller.undo() }, enabled = controller.canUndo)
                GlassCapsuleItem(Icons.AutoMirrored.Rounded.Redo, "Redo", onClick = { controller.redo() }, enabled = controller.canRedo)
            }
            Spacer(Modifier.weight(1f))
            GlassIconButton(Icons.Rounded.Check, "Done", onClick = onDone, filled = true, enabled = !saving)
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp, start = 10.dp, end = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (controller.selection.isNotEmpty()) {
                GlassCapsule(Modifier.padding(bottom = 10.dp)) {
                    GlassCapsuleItem(Icons.Rounded.ContentCopy, "Duplicate", onClick = { controller.duplicateSelection() })
                    GlassCapsuleItem(Icons.Rounded.DeleteOutline, "Delete", onClick = { controller.deleteSelection() }, tint = c.red)
                }
            }
            when (popover) {
                "tool" -> ToolOptions(controller)
                "color" -> GlassSurface(Modifier.padding(bottom = 10.dp), RoundedCornerShape(28.dp), tint = menuTint()) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        SWATCHES.forEach { sw -> ColorDot(Color(sw), selected = (controller.color or 0xFF000000.toInt()) == sw) { pickColor(sw) } }
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(Brush.sweepGradient(listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)))
                                .semantics { contentDescription = "More Colours" }.clickable { pickerOpen = true; popover = "" },
                            contentAlignment = Alignment.Center,
                        ) { Box(Modifier.size(14.dp).clip(CircleShape).background(Color.White)) }
                    }
                }
            }
            Palette(
                controller,
                onTool = { t ->
                    if (controller.tool == t && t != PaletteTool.LASSO) popover = if (popover == "tool") "" else "tool"
                    else { controller.tool = t; popover = ""; if (t != PaletteTool.LASSO) { controller.selection = emptySet(); controller.invalidate() } }
                },
                onColorWell = { popover = if (popover == "color") "" else "color" },
            )
        }
    if (pickerOpen) ColorPickerSheet(controller, onPick = { pickColor(it) }, onDismiss = { pickerOpen = false })
}

@Composable
private fun ColorDot(color: Color, selected: Boolean, size: Dp = 34.dp, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Box(Modifier.size(size).border(if (selected) 2.5.dp else 0.dp, if (selected) c.accent else Color.Transparent, CircleShape).padding(if (selected) 4.5.dp else 0.dp)
        .clip(CircleShape).background(color).border(0.7.dp, c.separator, CircleShape).clickable(onClick = onClick))
}

/** The floating glass tool tray: pen, monoline, marker, pencil, eraser, lasso | ruler | colour well. */
@Composable
private fun Palette(controller: DrawingController, onTool: (PaletteTool) -> Unit, onColorWell: () -> Unit) {
    val c = OrangeTheme.colors
    GlassSurface(Modifier.height(66.dp), RoundedCornerShape(33.dp)) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PaletteTool.entries.forEach { t ->
                val selected = controller.tool == t
                val rise by animateDpAsState(if (selected) 6.dp else 20.dp, label = "tool-rise")
                val tint = Color(if (t.ink != null) controller.colorFor(t) or 0xFF000000.toInt() else 0xFF8E8E93.toInt())
                Box(
                    Modifier.width(36.dp).height(66.dp).clip(RoundedCornerShape(8.dp))
                        .semantics { contentDescription = t.label; this.selected = selected; role = Role.Button }
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onTool(t) }
                ) {
                    Canvas(Modifier.fillMaxSize()) { drawTool(t, tint, rise.toPx(), c.isDark) }
                }
            }
            Box(Modifier.padding(horizontal = 6.dp).width(0.7.dp).height(34.dp).background(c.separator))
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(if (controller.rulerOn) c.accent.copy(alpha = 0.18f) else Color.Transparent).clickable { controller.rulerOn = !controller.rulerOn; controller.invalidate() },
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Straighten, "Ruler", tint = if (controller.rulerOn) c.accent else c.label, modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(34.dp).border(2.dp, c.gray3, CircleShape).padding(4.dp).clip(CircleShape).background(Color(controller.color or 0xFF000000.toInt())).semantics { contentDescription = "Colours" }.clickable(onClick = onColorWell))
        }
    }
}

/** Draws one tool standing in the tray like on iOS: nib at the top, body running off the bottom edge; the selected tool rises. */
private fun DrawScope.drawTool(tool: PaletteTool, tint: Color, top: Float, dark: Boolean) {
    val d = density
    val cx = size.width / 2
    val bodyW = 20f * d
    val body = if (dark) Color(0xFFD9D9DE) else Color(0xFFF7F7F9)
    val edge = Color(0x33000000)
    val metal = Color(0xFF9A9AA0)
    fun bodyFrom(y: Float, width: Float = bodyW, color: Color = body) {
        drawRoundRect(color, Offset(cx - width / 2, y), Size(width, size.height - y + 10 * d), CornerRadius(3 * d))
        drawRoundRect(edge, Offset(cx - width / 2, y), Size(width, size.height - y + 10 * d), CornerRadius(3 * d), style = Stroke(0.6f * d))
    }
    when (tool) {
        PaletteTool.PEN -> {
            val tip = Path().apply { moveTo(cx, top); lineTo(cx + bodyW / 2, top + 20 * d); lineTo(cx - bodyW / 2, top + 20 * d); close() }
            drawPath(tip, Color(0xFF3A3A3C))
            val point = Path().apply { moveTo(cx, top); lineTo(cx + bodyW * 0.16f, top + 6.5f * d); lineTo(cx - bodyW * 0.16f, top + 6.5f * d); close() }
            drawPath(point, tint)
            bodyFrom(top + 20 * d)
            drawRect(tint, Offset(cx - bodyW / 2, top + 25 * d), Size(bodyW, 4.5f * d))
        }
        PaletteTool.MONOLINE -> {
            drawRoundRect(tint, Offset(cx - 1.6f * d, top), Size(3.2f * d, 9 * d), CornerRadius(1.6f * d))
            val cone = Path().apply { moveTo(cx - 2.5f * d, top + 8 * d); lineTo(cx + 2.5f * d, top + 8 * d); lineTo(cx + bodyW / 2, top + 20 * d); lineTo(cx - bodyW / 2, top + 20 * d); close() }
            drawPath(cone, metal)
            bodyFrom(top + 20 * d)
            drawRect(tint, Offset(cx - bodyW / 2, top + 25 * d), Size(bodyW, 4.5f * d))
        }
        PaletteTool.MARKER -> {
            val w = 15f * d
            val nib = Path().apply { moveTo(cx - w / 2, top + 7 * d); lineTo(cx + w / 2, top); lineTo(cx + w / 2, top + 14 * d); lineTo(cx - w / 2, top + 14 * d); close() }
            drawPath(nib, tint.copy(alpha = 0.85f))
            drawRect(Color(0xFF3A3A3C), Offset(cx - bodyW / 2 + 2 * d, top + 14 * d), Size(bodyW - 4 * d, 6 * d))
            bodyFrom(top + 20 * d)
            drawRect(tint, Offset(cx - bodyW / 2, top + 25 * d), Size(bodyW, 4.5f * d))
        }
        PaletteTool.PENCIL -> {
            val w = 18f * d
            val wood = Path().apply { moveTo(cx, top); lineTo(cx + w / 2, top + 20 * d); lineTo(cx - w / 2, top + 20 * d); close() }
            drawPath(wood, Color(0xFFE9C9A1))
            val lead = Path().apply { moveTo(cx, top); lineTo(cx + w * 0.17f, top + 7 * d); lineTo(cx - w * 0.17f, top + 7 * d); close() }
            drawPath(lead, tint)
            bodyFrom(top + 20 * d, w, tint)
            drawRect(Color(0x26000000), Offset(cx - w / 6, top + 20 * d), Size(w / 3, size.height))
        }
        PaletteTool.ERASER -> {
            drawRoundRect(Color(0xFFF4A3AD), Offset(cx - bodyW / 2, top + 2 * d), Size(bodyW, 20 * d), CornerRadius(6 * d))
            drawRect(metal, Offset(cx - bodyW / 2, top + 16 * d), Size(bodyW, 5 * d))
            bodyFrom(top + 21 * d)
        }
        PaletteTool.LASSO -> {
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.2f * d, 2.6f * d))
            drawOval(Color(0xFF636366), Offset(cx - 9 * d, top + 1 * d), Size(18 * d, 13 * d), style = Stroke(1.6f * d, pathEffect = dash))
            val cone = Path().apply { moveTo(cx - 2.5f * d, top + 14 * d); lineTo(cx + 2.5f * d, top + 14 * d); lineTo(cx + bodyW / 2, top + 22 * d); lineTo(cx - bodyW / 2, top + 22 * d); close() }
            drawPath(cone, metal)
            bodyFrom(top + 22 * d)
        }
    }
}

/** Popover for the selected tool: five stroke widths + opacity, or the eraser's mode and size. */
@Composable
private fun ToolOptions(controller: DrawingController) {
    val c = OrangeTheme.colors
    val tool = controller.tool
    if (tool == PaletteTool.LASSO) return
    GlassSurface(Modifier.padding(bottom = 10.dp).width(300.dp), RoundedCornerShape(28.dp), tint = menuTint()) {
        Column(Modifier.padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (tool == PaletteTool.ERASER) {
                IosSegmented(listOf("Pixel Eraser", "Object Eraser"), if (controller.objectEraser) 1 else 0, Modifier.fillMaxWidth()) { controller.objectEraser = it == 1 }
                Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                    DrawingController.ERASER_SIZES.forEachIndexed { i, s ->
                        WidthDot((s * 1.1f).dp, selected = controller.eraserIndex == i, hollow = true) { controller.eraserIndex = i }
                    }
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val widths = DrawingController.WIDTHS[tool] ?: floatArrayOf()
                    widths.forEachIndexed { i, _ ->
                        WidthDot((5 + i * 4.5f).dp, selected = (controller.widthIndex[tool] ?: 1) == i) { controller.widthIndex[tool] = i }
                    }
                }
                val value = controller.opacity[tool] ?: 1f
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Opacity", style = OrangeType.footnote, color = c.secondaryLabel)
                    OrangeSlider(value, 0.05f..1f, Modifier.weight(1f).padding(horizontal = 10.dp)) { controller.opacity[tool] = it }
                    Text("${(value * 100).toInt()}%", style = OrangeType.footnote, color = c.label, modifier = Modifier.width(40.dp))
                }
            }
        }
    }
}

@Composable
private fun WidthDot(diameter: Dp, selected: Boolean, hollow: Boolean = false, onClick: () -> Unit) {
    val c = OrangeTheme.colors
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(if (selected) c.accent.copy(alpha = 0.18f) else Color.Transparent)
            .border(if (selected) 1.5.dp else 0.dp, if (selected) c.accent else Color.Transparent, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (hollow) Box(Modifier.size(diameter).border(1.5.dp, c.label, CircleShape)) else Box(Modifier.size(diameter).clip(CircleShape).background(c.label))
    }
}

@Composable
private fun OrangeSlider(value: Float, range: ClosedFloatingPointRange<Float>, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    val c = OrangeTheme.colors
    Slider(
        value = value, onValueChange = onChange, valueRange = range, modifier = modifier,
        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = c.accent, inactiveTrackColor = c.fill),
    )
}

/** The "full" colour picker: Grid and Sliders tabs plus the current tool's opacity. */
@Composable
private fun ColorPickerSheet(controller: DrawingController, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val c = OrangeTheme.colors
    var tab by remember { mutableIntStateOf(0) }
    val current = controller.color or 0xFF000000.toInt()
    IosSheet(onDismiss = onDismiss) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Colours", style = OrangeType.title3, color = c.label, modifier = Modifier.weight(1f))
            Box(Modifier.size(30.dp).clip(CircleShape).background(Color(current)).border(0.7.dp, c.separator, CircleShape))
            Spacer(Modifier.width(10.dp))
            GlassIconButton(Icons.Rounded.Close, "Close", onClick = onDismiss, size = 36.dp)
        }
        IosSegmented(listOf("Grid", "Sliders"), tab, Modifier.padding(horizontal = 18.dp, vertical = 12.dp).fillMaxWidth()) { tab = it }
        if (tab == 0) {
            Column(Modifier.padding(horizontal = 18.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))) {
                for (row in 0 until ColorGrid.ROWS) Row(Modifier.fillMaxWidth()) {
                    for (col in 0 until ColorGrid.COLUMNS) {
                        val argb = android.graphics.Color.HSVToColor(ColorGrid.hsv(row, col))
                        Box(
                            Modifier.weight(1f).aspectRatio(1f).background(Color(argb))
                                .border(if (argb == current) 2.5.dp else 0.dp, if (argb == current) Color.White else Color.Transparent)
                                .clickable(remember { MutableInteractionSource() }, indication = null) { onPick(argb) },
                        )
                    }
                }
            }
        } else {
            Column(Modifier.padding(horizontal = 22.dp)) {
                listOf("Red" to 16, "Green" to 8, "Blue" to 0).forEach { (label, shift) ->
                    val channel = (current shr shift) and 0xFF
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(label, style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.width(48.dp))
                        OrangeSlider(channel.toFloat(), 0f..255f, Modifier.weight(1f)) { v ->
                            onPick((current and (0xFF shl shift).inv()) or (v.toInt().coerceIn(0, 255) shl shift))
                        }
                        Text("$channel", style = OrangeType.footnote, color = c.label, modifier = Modifier.padding(start = 8.dp).width(34.dp))
                    }
                }
            }
        }
        val tool = controller.tool
        if (tool.ink != null) {
            val value = controller.opacity[tool] ?: 1f
            Row(Modifier.padding(horizontal = 22.dp).padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Opacity", style = OrangeType.footnote, color = c.secondaryLabel, modifier = Modifier.width(60.dp))
                OrangeSlider(value, 0.05f..1f, Modifier.weight(1f)) { controller.opacity[tool] = it }
                Text("${(value * 100).toInt()}%", style = OrangeType.footnote, color = c.label, modifier = Modifier.padding(start = 8.dp).width(40.dp))
            }
        }
        Row(Modifier.padding(horizontal = 22.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SWATCHES.forEach { sw -> ColorDot(Color(sw), selected = current == sw, size = 30.dp) { onPick(sw) } }
        }
        CapsuleButton("Done", c.accent, c.onAccent, Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp).fillMaxWidth(), onDismiss)
    }
}
