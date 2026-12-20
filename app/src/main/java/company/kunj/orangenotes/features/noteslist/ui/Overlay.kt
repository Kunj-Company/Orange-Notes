package company.kunj.orangenotes.features.noteslist.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow

/**
 * In-window overlay layer for the iOS-style menus, alerts and sheets of this feature. Everything is drawn inside the
 * screen's own window (no Dialog/Popup windows), so anchors, insets and the keyboard behave exactly like the screen itself.
 */
class OverlayHostState {
    internal val entries = mutableStateListOf<OverlayEntry>()
    /** Where the host sits in the window; anchors captured with boundsInWindow are shifted by this. */
    var origin by mutableStateOf(Offset.Zero)
        internal set
}

internal class OverlayEntry(val content: State<@Composable () -> Unit>)

val LocalOverlayHost = compositionLocalOf<OverlayHostState?> { null }

/** Wrap a whole screen in this; overlays requested anywhere inside are drawn above [content], latest on top. */
@Composable
fun OverlayHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val state = remember { OverlayHostState() }
    CompositionLocalProvider(LocalOverlayHost provides state) {
        Box(modifier.fillMaxSize().onGloballyPositioned { state.origin = it.positionInWindow() }) {
            content()
            state.entries.forEach { e -> key(e) { e.content.value() } }
        }
    }
}

/** Draws [content] in the nearest [OverlayHost] for as long as this call stays in the composition. */
@Composable
fun Overlay(content: @Composable () -> Unit) {
    val host = LocalOverlayHost.current
    if (host == null) { content(); return }
    val current = rememberUpdatedState(content)
    val entry = remember { OverlayEntry(current) }
    DisposableEffect(host) {
        host.entries += entry
        onDispose { host.entries -= entry }
    }
}

/**
 * Overlay with a spring-in / fade-out lifecycle. [content] receives the 0..1 presentation progress and stays composed
 * until the exit animation has finished.
 */
@Composable
fun AnimatedOverlay(visible: Boolean, onBack: () -> Unit, content: @Composable (progress: () -> Float) -> Unit) {
    val anim = remember { Animatable(0f) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(visible) {
        if (visible) {
            shown = true
            anim.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow))
        } else if (shown) {
            anim.animateTo(0f, tween(170))
            shown = false
        }
    }
    if (shown) Overlay {
        BackHandler(enabled = visible, onBack = onBack)
        content { anim.value.coerceIn(0f, 1.2f) }
    }
}

/** Dimmed backdrop that swallows touches and dismisses on tap. */
@Composable
fun Scrim(progress: () -> Float, maxAlpha: Float, onTap: () -> Unit) {
    Box(
        Modifier.fillMaxSize()
            .background(Color.Black.copy(alpha = (maxAlpha * progress()).coerceIn(0f, 1f)))
            .pointerInput(Unit) { detectTapGestures { onTap() } }
    )
}

/** Remembers the last non-null value so content can keep rendering while it animates out. */
@Composable
fun <T : Any> rememberLast(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    if (value != null && value !== last) last = value
    return value ?: last
}
