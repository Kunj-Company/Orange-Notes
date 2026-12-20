package company.kunj.orangenotes.features.attachments

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import company.kunj.orangenotes.core.ui.OrangeTheme
import company.kunj.orangenotes.features.attachments.drawing.DrawTool
import company.kunj.orangenotes.features.attachments.drawing.DrawingChrome
import company.kunj.orangenotes.features.attachments.drawing.DrawingController
import company.kunj.orangenotes.features.attachments.drawing.PaletteTool
import company.kunj.orangenotes.features.attachments.drawing.StrokeModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The drawing palette and controller without the ink canvas (ink needs its native library, which the JVM cannot load). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DrawingChromeTest {
    @get:Rule val rule = createComposeRule()

    private fun stroke(c: DrawingController, x: Float) =
        StrokeModel(c.nextId(), DrawTool.PEN, 0xFF000000.toInt(), 4f, floatArrayOf(x, x + 50f), floatArrayOf(0f, 50f), FloatArray(0), longArrayOf(0, 10))

    @Test fun controllerHistorySelectionAndSettings() {
        val c = DrawingController(2f)
        var redraws = 0
        c.invalidate = { redraws++ }
        val base = listOf(stroke(c, 0f))
        c.load(base)
        assertFalse(c.dirty); assertFalse(c.canUndo); assertEquals(1, c.strokes.size)
        val second = stroke(c, 100f)
        c.commit(base + second)
        assertTrue(c.dirty); assertTrue(c.canUndo); assertTrue(redraws >= 2)
        c.selection = setOf(second.id)
        c.duplicateSelection()
        assertEquals(3, c.strokes.size)
        val copy = c.strokes.last()
        assertEquals(setOf(copy.id), c.selection); assertEquals(136f, copy.xs[0], 1e-4f)      // 18 dp * density 2
        c.recolorSelection(0x00FF0000)
        assertEquals(0xFFFF0000.toInt(), c.strokes.last().color)
        c.moveSelection(10f, -10f)
        assertEquals(146f, c.strokes.last().xs[0], 1e-4f); assertEquals(1, c.selection.size)
        c.deleteSelection()
        assertEquals(2, c.strokes.size); assertTrue(c.selection.isEmpty())
        repeat(4) { c.undo() }
        assertEquals(2, c.strokes.size); assertTrue(c.canUndo)
        c.undo(); assertEquals(base, c.strokes); assertFalse(c.canUndo); assertTrue(c.canRedo)
        c.redo(); assertEquals(2, c.strokes.size)
        // live erase preview does not touch history until committed
        c.preview(emptyList()); assertEquals(0, c.strokes.size); c.cancelPreview(); assertEquals(2, c.strokes.size)
        // tool settings
        assertEquals(3.5f * 2f, c.sizeFor(PaletteTool.PEN), 1e-4f)
        c.widthIndex[PaletteTool.PEN] = 4; assertEquals(24f, c.sizeFor(PaletteTool.PEN), 1e-4f)
        c.color = 0xFF112233.toInt(); c.opacity[PaletteTool.MARKER] = 0.5f
        assertEquals(0x7F112233, c.colorFor(PaletteTool.MARKER)); assertEquals(0xFF112233.toInt(), c.colorFor(PaletteTool.PEN))
        assertEquals(32f, c.eraserRadius(), 1e-4f)
    }

    @Test fun paletteSelectsToolsOpensPopoversAndPicksColours() {
        val c = DrawingController(2f)
        var closed = 0; var done = 0
        rule.setContent { OrangeTheme { Box(Modifier.fillMaxSize()) { DrawingChrome(c, saving = false, onClose = { closed++ }, onDone = { done++ }) } } }
        rule.onNodeWithContentDescription("Pen").assertIsDisplayed().assertIsSelected()
        listOf("Monoline", "Marker", "Pencil", "Eraser", "Lasso", "Ruler", "Colours", "Undo", "Redo").forEach { rule.onNodeWithContentDescription(it).assertIsDisplayed() }
        rule.onNodeWithContentDescription("Marker").performClick()
        assertEquals(PaletteTool.MARKER, c.tool)
        rule.onNodeWithContentDescription("Marker").performClick()          // tap the selected tool again: width + opacity
        rule.onNodeWithText("Opacity").assertIsDisplayed()
        rule.onNodeWithText("40%").assertIsDisplayed()
        rule.onNodeWithContentDescription("Eraser").performClick()
        rule.onNodeWithContentDescription("Eraser").performClick()
        rule.onNodeWithText("Pixel Eraser").assertIsDisplayed()
        rule.onNodeWithText("Object Eraser").performClick()
        assertTrue(c.objectEraser)
        rule.onNodeWithContentDescription("Ruler").performClick()
        assertTrue(c.rulerOn)
        // colour well -> swatches -> full picker
        rule.onNodeWithContentDescription("Colours").performClick()
        assertEquals(0, rule.onAllNodesWithText("Object Eraser").fetchSemanticsNodes().size)
        rule.onNodeWithContentDescription("More Colours").performClick()
        rule.onNodeWithText("Grid").assertIsDisplayed()
        rule.onNodeWithText("Sliders").performClick()
        rule.onNodeWithText("Red").assertIsDisplayed()
        rule.onNodeWithText("Done").performClick()
        // selection actions appear for a lasso selection
        val s = stroke(c, 0f)
        rule.runOnIdle { c.commit(listOf(s)); c.selection = setOf(s.id) }
        rule.onNodeWithContentDescription("Delete").performClick()
        rule.runOnIdle { assertTrue(c.strokes.isEmpty()) }
        rule.onNodeWithContentDescription("Undo").performClick()
        rule.runOnIdle { assertEquals(1, c.strokes.size) }
        rule.onNodeWithContentDescription("Cancel").performClick()
        rule.onNodeWithContentDescription("Done").performClick()
        assertEquals(1, closed); assertEquals(1, done)
    }
}
