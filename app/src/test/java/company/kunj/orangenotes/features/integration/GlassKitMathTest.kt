package company.kunj.orangenotes.features.integration

import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import company.kunj.orangenotes.core.ui.GlassMenuPositionProvider
import company.kunj.orangenotes.core.ui.GlassSheetDetent
import company.kunj.orangenotes.core.ui.IosNavTransitions
import company.kunj.orangenotes.core.ui.fractionOrNull
import company.kunj.orangenotes.core.ui.settleSheetDetent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure layout maths behind GlassMenu / GlassSheet / navigation transitions (the visuals need a device). */
class GlassKitMathTest {
    private val window = IntSize(1080, 2400)
    private val menu = IntSize(600, 800)
    private var origin = TransformOrigin.Center
    private val provider = GlassMenuPositionProvider(gap = 20, marginH = 40, marginTop = 100, marginBottom = 100) { origin = it }
    private fun place(anchor: IntRect, size: IntSize = menu) = provider.calculatePosition(anchor, window, LayoutDirection.Ltr, size)

    @Test fun menuOpensBelowATopRightButtonAndGrowsFromIt() {
        val pos = place(IntRect(940, 120, 1040, 220))
        assertEquals(IntOffset(1040 - 600, 240), pos) // right edges aligned, just under the button
        assertEquals(0f, origin.pivotFractionY, 0f)
        assertTrue(origin.pivotFractionX > 0.85f)     // grows out of the button, near the panel's right edge
    }

    @Test fun menuFlipsAboveABottomLeftButton() {
        val pos = place(IntRect(40, 2200, 140, 2300))
        assertEquals(IntOffset(40, 2200 - 20 - 800), pos)
        assertEquals(1f, origin.pivotFractionY, 0f)
        assertTrue(origin.pivotFractionX < 0.15f)
    }

    @Test fun menuStaysInsideTheMargins() {
        // Anchor hugging the right edge: panel is pulled in to the margin.
        assertEquals(1080 - 600 - 40, place(IntRect(1060, 500, 1080, 560)).x)
        // Panel taller than either side: it is clamped to the screen rather than cut off.
        val tall = IntSize(600, 2300)
        val y = place(IntRect(500, 300, 600, 400), tall).y
        assertTrue(y >= 100 && y <= 400)
    }

    @Test fun shadowPaddingIsTransparentToPlacement() {
        val padded = GlassMenuPositionProvider(gap = 20, marginH = 40, marginTop = 100, marginBottom = 100, pad = 30) { origin = it }
        val pos = padded.calculatePosition(IntRect(940, 120, 1040, 220), window, LayoutDirection.Ltr, IntSize(660, 860))
        assertEquals(IntOffset(1040 - 600 - 30, 240 - 30), pos)
    }

    @Test fun sheetSettlesOnTheNearestDetentOrDismisses() {
        val detents = listOf(0.5f, 1f)
        assertEquals(0.5f, settleSheetDetent(detents, 0.6f, 0f))
        assertEquals(1f, settleSheetDetent(detents, 0.8f, 0f))
        assertEquals(1f, settleSheetDetent(detents, 0.55f, 3f))    // flung upwards
        assertEquals(0.5f, settleSheetDetent(detents, 0.9f, -3f))  // flung downwards
        assertNull(settleSheetDetent(detents, 0.25f, 0f))          // dragged well below the lowest detent
        assertNull(settleSheetDetent(detents, 0.5f, -3f))          // flung down from the lowest detent
        assertEquals(1f, settleSheetDetent(listOf(1f), 0.9f, 0f))
        assertNull(settleSheetDetent(emptyList(), 1f, 0f))
    }

    @Test fun detentFractions() {
        assertNull(GlassSheetDetent.Content.fractionOrNull())
        assertEquals(0.5f, GlassSheetDetent.Medium.fractionOrNull())
        assertEquals(1f, GlassSheetDetent.Large.fractionOrNull())
        assertEquals(1f, GlassSheetDetent.Fraction(7f).fractionOrNull())
        assertEquals(0.3f, GlassSheetDetent.Fraction(0.3f).fractionOrNull())
    }

    @Test fun coveredScreenDriftsAThirdOfItsWidth() {
        assertEquals(-324, IosNavTransitions.parallaxOffset(1080))
        assertEquals(0, IosNavTransitions.parallaxOffset(0))
    }
}
