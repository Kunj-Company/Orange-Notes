package company.kunj.orangenotes.features.noteslist.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class SwipeAction(val icon: ImageVector, val label: String, val color: Color, val onClick: () -> Unit)

/** Shared by all rows of a list so only one row is open at a time. */
@Stable
class SwipeCoordinator {
    var openKey by mutableStateOf<Any?>(null)
    fun closeAll() { openKey = null }
}

@Composable fun rememberSwipeCoordinator(): SwipeCoordinator = remember { SwipeCoordinator() }

/**
 * iOS swipe actions. [leading] is revealed by swiping right, [trailing] by swiping left; both are listed in visual
 * (left to right) order, so the full-swipe action is leading.first() / trailing.last(). The buttons are the circular
 * iOS 26 style. A drag past [FULL_SWIPE_FRACTION] of the row arms the full-swipe action (with a haptic tick).
 */
@Composable
fun SwipeRow(
    rowKey: Any,
    coordinator: SwipeCoordinator,
    background: Color,
    modifier: Modifier = Modifier,
    leading: List<SwipeAction> = emptyList(),
    trailing: List<SwipeAction> = emptyList(),
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var x by remember { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    var armed by remember { mutableStateOf(false) }
    var settle by remember { mutableStateOf<Job?>(null) }
    val slot = with(density) { SLOT.toPx() }
    val edge = with(density) { 10.dp.toPx() }
    val lead by rememberUpdatedState(leading)
    val trail by rememberUpdatedState(trailing)
    val leadOpen = if (leading.isEmpty()) 0f else leading.size * slot + edge
    val trailOpen = if (trailing.isEmpty()) 0f else trailing.size * slot + edge

    suspend fun settleTo(target: Float) {
        animate(x, target, animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)) { v, _ -> x = v }
    }

    fun close() { settle?.cancel(); settle = scope.launch { settleTo(0f) }; if (coordinator.openKey == rowKey) coordinator.openKey = null }

    LaunchedEffect(coordinator.openKey) { if (coordinator.openKey != rowKey && x != 0f) settleTo(0f) }
    LaunchedEffect(enabled) { if (!enabled && x != 0f) settleTo(0f) }

    val drag = rememberDraggableState { delta ->
        val min = if (trail.isEmpty()) 0f else -width.toFloat()
        val max = if (lead.isEmpty()) 0f else width.toFloat()
        // Rubber-band once past the resting open position.
        val open = if (x + delta > 0) leadOpen else trailOpen
        val resisted = if (abs(x) > open && abs(x + delta) > abs(x)) delta * 0.75f else delta
        x = (x + resisted).coerceIn(min, max)
        val nowArmed = width > 0 && abs(x) > width * FULL_SWIPE_FRACTION
        if (nowArmed != armed) { armed = nowArmed; haptics.performHapticFeedback(HapticFeedbackType.LongPress) }
        if (x != 0f) coordinator.openKey = rowKey
    }

    Box(modifier.fillMaxWidth().onSizeChanged { width = it.width }.background(background)) {
        if (x > 0f && leading.isNotEmpty()) {
            ActionButtons(leading, Modifier.align(Alignment.CenterStart).padding(start = 5.dp), (x / leadOpen).coerceIn(0f, 1f), armed, armedIndex = 0) { close(); it.onClick() }
        }
        if (x < 0f && trailing.isNotEmpty()) {
            ActionButtons(trailing, Modifier.align(Alignment.CenterEnd).padding(end = 5.dp), (-x / trailOpen).coerceIn(0f, 1f), armed, armedIndex = trailing.lastIndex) { close(); it.onClick() }
        }
        Box(
            Modifier
                .offset { IntOffset(x.roundToInt(), 0) }
                .background(background)
                .draggable(
                    drag, Orientation.Horizontal, enabled = enabled && (leading.isNotEmpty() || trailing.isNotEmpty()),
                    onDragStarted = { settle?.cancel() },
                    onDragStopped = { velocity ->
                        val wasArmed = armed
                        armed = false
                        when {
                            wasArmed -> {
                                val action = if (x > 0) lead.firstOrNull() else trail.lastOrNull()
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                coordinator.openKey = null
                                settle = scope.launch { settleTo(0f) }
                                action?.onClick?.invoke()
                            }
                            x > 0 && (x > leadOpen / 2 || velocity > 900f) -> settle = scope.launch { settleTo(leadOpen) }
                            x < 0 && (-x > trailOpen / 2 || velocity < -900f) -> settle = scope.launch { settleTo(-trailOpen) }
                            else -> { coordinator.openKey = null; settle = scope.launch { settleTo(0f) } }
                        }
                    },
                )
        ) {
            content()
            // While open, a tap on the row closes it instead of activating the row.
            if (x != 0f) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { close() } })
        }
    }
}

private val SLOT = 58.dp
private const val FULL_SWIPE_FRACTION = 0.62f

@Composable
private fun ActionButtons(actions: List<SwipeAction>, modifier: Modifier, reveal: Float, armed: Boolean, armedIndex: Int, onClick: (SwipeAction) -> Unit) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        actions.forEachIndexed { i, a ->
            val grow by animateFloatAsState(if (armed && i == armedIndex) 1.18f else 1f, spring(dampingRatio = 0.6f), label = "armed")
            val dim by animateFloatAsState(if (armed && i != armedIndex) 0f else 1f, label = "dim")
            Box(Modifier.width(SLOT), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .graphicsLayer { val s = (0.5f + 0.5f * reveal) * grow; scaleX = s; scaleY = s; alpha = reveal * dim }
                        .size(46.dp).clip(CircleShape).background(a.color)
                        .clickable(remember { MutableInteractionSource() }, indication = null) { onClick(a) },
                    contentAlignment = Alignment.Center,
                ) { Icon(a.icon, a.label, tint = Color.White, modifier = Modifier.size(22.dp)) }
            }
        }
    }
}
