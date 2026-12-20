package company.kunj.orangenotes.core.ui

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.ui.unit.IntOffset
import androidx.navigation.NavBackStackEntry

/**
 * iOS navigation-stack transitions for NavHost: the pushed screen slides in from the right over the old one, which drifts
 * a third of the way left and dims slightly (parallax); pop is the exact reverse. They are seekable, so predictive back
 * scrubs them like the iOS back-swipe.
 */
object IosNavTransitions {
    private const val DURATION = 420
    /** How far the covered screen drifts, as a share of its width. */
    const val PARALLAX = 0.3f
    private val easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
    private val slide: FiniteAnimationSpec<IntOffset> = tween(DURATION, easing = easing)
    private val fade: FiniteAnimationSpec<Float> = tween(DURATION, easing = easing)

    internal fun parallaxOffset(width: Int): Int = -(width * PARALLAX).toInt()

    val enter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = { slideInHorizontally(slide) { it } }
    val exit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = { slideOutHorizontally(slide) { parallaxOffset(it) } + fadeOut(fade, targetAlpha = 0.6f) }
    val popEnter: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = { slideInHorizontally(slide) { parallaxOffset(it) } + fadeIn(fade, initialAlpha = 0.6f) }
    val popExit: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = { slideOutHorizontally(slide) { it } }
}
