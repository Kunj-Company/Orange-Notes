package company.kunj.orangenotes.core.ui

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.preferredFrameRate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavBackStackEntry

/** Direction of the navigation transition in flight; written by the transition lambdas, read by [IosScreenFrame]. */
object NavMotion {
    var isPop by mutableStateOf(false)
        internal set
}

/**
 * iOS navigation-stack motion for NavHost.
 *
 * Push: the new screen slides in from the right with a soft shadow on its leading edge; the old one drifts a third of the
 * way left under a light dim. Pop ("cascade back"): the top screen slides away while shrinking slightly into a rounded card,
 * and the screen beneath rises back from 96% scale out of the dim.
 *
 * Everything runs on critically damped springs rather than fixed-duration tweens: springs are evaluated per frame from
 * elapsed time, so they stay smooth at 60, 90 or 120 Hz and can be interrupted or scrubbed by predictive back without a jump.
 * Dimming is a drawn scrim, not layer alpha, so no offscreen buffer is allocated during the animation.
 */
object IosNavTransitions {
    /** How far the covered screen drifts, as a share of its width. */
    const val PARALLAX = 0.3f
    internal const val DIM = 0.14f
    /** UIKit-like push: settles in ~0.45 s with no overshoot. */
    private const val PUSH_STIFFNESS = 340f
    /** Back is a touch quicker, like iOS. */
    private const val POP_STIFFNESS = 420f
    private val pushSlide: FiniteAnimationSpec<IntOffset> = spring(Spring.DampingRatioNoBouncy, PUSH_STIFFNESS, IntOffset.VisibilityThreshold)
    private val popSlide: FiniteAnimationSpec<IntOffset> = spring(Spring.DampingRatioNoBouncy, POP_STIFFNESS, IntOffset.VisibilityThreshold)
    private val popScale: FiniteAnimationSpec<Float> = spring(Spring.DampingRatioNoBouncy, POP_STIFFNESS, 0.0005f)

    internal fun parallaxOffset(width: Int): Int = -(width * PARALLAX).toInt()
    internal fun stiffness(pop: Boolean) = if (pop) POP_STIFFNESS else PUSH_STIFFNESS

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        NavMotion.isPop = false
        slideInHorizontally(pushSlide) { it }
    }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        NavMotion.isPop = false
        slideOutHorizontally(pushSlide) { parallaxOffset(it) }
    }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
        NavMotion.isPop = true
        slideInHorizontally(popSlide) { parallaxOffset(it) } + scaleIn(popScale, initialScale = 0.96f)
    }
    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
        NavMotion.isPop = true
        slideOutHorizontally(popSlide) { it } + scaleOut(popScale, targetScale = 0.9f)
    }
}

/**
 * Wrap every NavHost destination in this. It adds the parts of the iOS transition that Enter/ExitTransition cannot express:
 * the dim over the covered screen, the leading-edge shadow of the moving screen, rounded corners on a screen being popped,
 * an opaque backdrop, and a high frame-rate hint (honoured on Android 15+) while the transition runs.
 */
@Composable
fun AnimatedContentScope.IosScreenFrame(background: Color = OrangeTheme.colors.groupedBackground, content: @Composable () -> Unit) {
    val t = transition
    val pop = NavMotion.isPop
    val k = IosNavTransitions.stiffness(pop)
    val dim by t.animateFloat({ spring(Spring.DampingRatioNoBouncy, k, 0.001f) }, label = "dim") { s ->
        when (s) {
            EnterExitState.Visible -> 0f
            EnterExitState.PreEnter -> if (pop) IosNavTransitions.DIM else 0f
            EnterExitState.PostExit -> if (pop) 0f else IosNavTransitions.DIM
        }
    }
    val edge by t.animateFloat({ spring(Spring.DampingRatioNoBouncy, k, 0.001f) }, label = "edge") { s ->
        when (s) {
            EnterExitState.Visible -> 0f
            EnterExitState.PreEnter -> if (pop) 0f else 1f
            EnterExitState.PostExit -> if (pop) 1f else 0f
        }
    }
    val corner: Dp by t.animateDp({ spring(Spring.DampingRatioNoBouncy, k, Dp.VisibilityThreshold) }, label = "corner") { s ->
        if (s == EnterExitState.PostExit && pop) 34.dp else 0.dp
    }
    val running = t.currentState != t.targetState || t.isRunning
    Box(
        Modifier.fillMaxSize()
            .then(if (running) Modifier.preferredFrameRate(FrameRateCategory.High) else Modifier)
            .drawWithContent {
                if (edge > 0.01f) {
                    val w = 18.dp.toPx()
                    drawRect(
                        Brush.horizontalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.16f * edge)), startX = -w, endX = 0f),
                        topLeft = Offset(-w, 0f), size = Size(w, size.height),
                    )
                }
                drawContent()
                if (dim > 0.002f) drawRect(Color.Black.copy(alpha = dim))
            }
            .then(if (corner > 0.5.dp) Modifier.clip(RoundedCornerShape(corner)) else Modifier)
            .background(background),
    ) { content() }
}
