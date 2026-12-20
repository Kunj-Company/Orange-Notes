package company.kunj.orangenotes.core.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry

/** Direction of the navigation transition in flight; written by the transition lambdas, read by [IosScreenFrame]. */
object NavMotion {
    var isPop by mutableStateOf(false)
        internal set
}

/**
 * The iOS navigation-stack motion, as close to UIKit as Compose allows.
 *
 * Push: the new page slides in from the right edge with a soft shadow on its leading edge, while the old page drifts a
 * third of the way left under a light dim. Back is the exact reverse: the top page slides off to the right and the page
 * beneath slides back in from the left as its dim lifts — with the back gesture, both follow your finger.
 *
 * Why it is built this way:
 * - Fixed-duration curves (not springs): a predictive-back gesture scrubs the transition by fraction, which only maps
 *   cleanly onto a fixed duration, and there is no slow settling tail that keeps both screens alive and untouchable.
 *   Time-based curves are sampled per frame, so they are just as smooth at 60, 90 or 120 Hz.
 * - No scaling and no animated rounded corners: they make the whole screen re-rasterise every frame and showed the
 *   window background around the shrunken page.
 * - The dim and the edge shadow are separate overlays read in the draw phase, and the page content sits in its own
 *   layer, so animating them never redraws the page itself.
 */
object IosNavTransitions {
    /** How far the covered page drifts, as a share of its width (UIKit uses about 30%). */
    const val PARALLAX = 0.3f
    const val PUSH_MS = 420
    const val POP_MS = 360

    /** UIKit's navigation curve: quick start, long soft landing, no overshoot. */
    val PushEasing: Easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    /** Back: a gentler ease-out, so a finger-driven back gesture still feels attached to the finger. */
    val PopEasing: Easing = CubicBezierEasing(0.25f, 0.46f, 0.2f, 1f)

    internal fun <T> spec(pop: Boolean): FiniteAnimationSpec<T> =
        if (pop) tween(POP_MS, easing = PopEasing) else tween(PUSH_MS, easing = PushEasing)

    internal fun parallaxOffset(width: Int): Int = -(width * PARALLAX).toInt()

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        NavMotion.isPop = false
        slideInHorizontally(spec<IntOffset>(false)) { it }
    }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        NavMotion.isPop = false
        slideOutHorizontally(spec<IntOffset>(false)) { parallaxOffset(it) }
    }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        NavMotion.isPop = true
        slideInHorizontally(spec<IntOffset>(true)) { parallaxOffset(it) }
    }
    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        NavMotion.isPop = true
        slideOutHorizontally(spec<IntOffset>(true)) { it }
    }
}

/**
 * Wrap every NavHost destination in this. It adds what Enter/ExitTransition cannot express — the dim over the covered page
 * and the shadow along the moving page's leading edge — gives the page an opaque background and its own layer, gives each
 * page its OWN Liquid Glass backdrop (so a page's glass never blurs the other page sliding past), and asks for the display's
 * highest refresh rate while the transition runs (honoured on Android 15+).
 */
@Composable
fun AnimatedContentScope.IosScreenFrame(background: Color = OrangeTheme.colors.groupedBackground, content: @Composable () -> Unit) {
    val t = transition
    val pop = NavMotion.isPop
    val dimMax = if (OrangeTheme.colors.isDark) 0.38f else 0.12f
    // States are read only inside draw lambdas below, so animating them redraws two overlays and nothing else.
    val dim = t.animateFloat({ IosNavTransitions.spec(NavMotion.isPop) }, label = "dim") { s ->
        when (s) {
            EnterExitState.Visible -> 0f
            EnterExitState.PreEnter -> if (pop) dimMax else 0f
            EnterExitState.PostExit -> if (pop) 0f else dimMax
        }
    }
    val edge = t.animateFloat({ IosNavTransitions.spec(NavMotion.isPop) }, label = "edge") { s ->
        when (s) {
            EnterExitState.Visible -> 0f
            EnterExitState.PreEnter -> if (pop) 0f else 1f
            EnterExitState.PostExit -> if (pop) 1f else 0f
        }
    }
    val running = t.currentState != t.targetState || t.isRunning
    Box(Modifier.fillMaxSize().then(if (running) Modifier.preferredFrameRate(FrameRateCategory.High) else Modifier)) {
        // Shadow cast to the left of this page onto the page underneath (drawn outside our bounds on purpose).
        Box(
            Modifier.fillMaxSize().drawBehind {
                val e = edge.value
                if (e > 0.01f) {
                    val w = 22.dp.toPx()
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f * e)), startX = -w, endX = 0f),
                        topLeft = Offset(-w, 0f), size = Size(w, size.height),
                    )
                }
            },
        )
        Box(Modifier.fillMaxSize().graphicsLayer().background(background)) {
            GlassBackdropHost { content() }
        }
        // Dim scrim over the covered page. Draw-only: it never takes touches.
        Box(
            Modifier.fillMaxSize().drawBehind {
                val d = dim.value
                if (d > 0.002f) drawRect(Color.Black.copy(alpha = d))
            },
        )
    }
}
