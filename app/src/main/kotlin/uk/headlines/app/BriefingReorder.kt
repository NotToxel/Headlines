package uk.headlines.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex

@Composable
internal fun rememberBriefingReorder(
    list: LazyListState,
    order: List<String>,
    move: (String, String) -> Boolean,
): BriefingReorder {
    val latestOrder by rememberUpdatedState(order)
    val latestMove by rememberUpdatedState(move)
    val haptics = LocalHapticFeedback.current
    val edge = with(LocalDensity.current) { 64.dp.toPx() }
    val state = remember(list, haptics) {
        BriefingReorder(list, haptics, { latestOrder }, { from, to -> latestMove(from, to) })
    }
    LaunchedEffect(state.dragged, edge) {
        if (state.dragged == null) return@LaunchedEffect
        var previous = withFrameNanos { it }
        while (state.dragged != null) {
            val now = withFrameNanos { it }
            state.scroll(edge, ((now - previous) / 1_000_000_000f).coerceAtMost(0.04f))
            previous = now
        }
    }
    LaunchedEffect(state.settlingId) {
        if (state.settlingId != null) state.settle()
    }
    return state
}

internal class BriefingReorder(
    private val list: LazyListState,
    private val haptics: HapticFeedback,
    private val order: () -> List<String>,
    private val move: (String, String) -> Boolean,
) {
    var dragged by mutableStateOf<String?>(null)
        private set
    var settlingId by mutableStateOf<String?>(null)
        private set
    private var centre by mutableFloatStateOf(0f)
    private var settleFrom = 0f
    private val settleOffset = Animatable(0f)
    private var expectedIndex = 0

    fun start(id: String) {
        val item = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id } ?: return
        dragged = id
        settlingId = null
        centre = item.offset + item.size / 2f
        expectedIndex = item.index
        haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
    }

    fun drag(delta: Float) {
        centre += delta
        checkSwap()
    }

    fun scroll(edge: Float, seconds: Float) {
        val layout = list.layoutInfo
        val strength = when {
            centre < layout.viewportStartOffset + edge -> (centre - layout.viewportStartOffset - edge) / edge
            centre > layout.viewportEndOffset - edge -> (centre - layout.viewportEndOffset + edge) / edge
            else -> 0f
        }.coerceIn(-1f, 1f)
        if (strength != 0f) list.dispatchRawDelta(strength * edge * 12 * seconds)
        checkSwap()
    }

    private fun checkSwap() {
        val source = dragged ?: return
        val visible = list.layoutInfo.visibleItemsInfo
        val item = visible.firstOrNull { it.key == source && it.index == expectedIndex } ?: return
        val ordered = order()
        val target = visible.firstOrNull {
            it.key in ordered && centre >= it.offset && centre < it.offset + it.size &&
                ((it.index > item.index && centre >= it.offset + it.size / 2f) ||
                    (it.index < item.index && centre <= it.offset + it.size / 2f))
        } ?: return
        if (move(source, target.key as String)) {
            expectedIndex = target.index
            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }

    fun finish(id: String) {
        if (dragged != id) return
        settleFrom = offset(id)
        settlingId = id
        dragged = null
    }

    suspend fun settle() {
        settleOffset.snapTo(settleFrom)
        settleOffset.animateTo(0f, spring(dampingRatio = 0.86f, stiffness = 550f))
        settlingId = null
    }

    private fun offset(id: String): Float =
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.let { centre - it.offset - it.size / 2f } ?: 0f

    fun Modifier.dragFeedback(id: String, shape: Shape): Modifier {
        val active = dragged == id
        if (!active && settlingId != id) return this
        return zIndex(1f).graphicsLayer {
            translationY = if (active) offset(id) else settleOffset.value
            shadowElevation = if (active) 5.dp.toPx() else 0f
            this.shape = shape
        }
    }
}

@Composable
internal fun ReorderHandle(
    title: String,
    id: String,
    order: List<String>,
    reorder: BriefingReorder,
    move: (String, String) -> Boolean,
) {
    val index = order.indexOf(id)
    val label = stringResource(R.string.source_reorder_title, title)
    val up = stringResource(R.string.source_move_up)
    val down = stringResource(R.string.source_move_down)
    var pressed by remember(id) { mutableStateOf(false) }
    val active = pressed || reorder.dragged == id
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.size(48.dp)
            .then(if (active) Modifier.background(colors.primary, CircleShape) else Modifier)
            .semantics {
                contentDescription = label
                customActions = buildList {
                    order.getOrNull(index - 1)?.let { add(CustomAccessibilityAction(up) { move(id, it) }) }
                    order.getOrNull(index + 1)?.let { add(CustomAccessibilityAction(down) { move(id, it) }) }
                }
            }
            .pointerInput(id, reorder) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    pressed = true
                    try {
                        val start = awaitVerticalTouchSlopOrCancellation(down.id) { change, overSlop ->
                            change.consume()
                            reorder.start(id)
                            if (reorder.dragged == id) reorder.drag(overSlop)
                        }
                        if (start != null && reorder.dragged == id) verticalDrag(start.id) { change ->
                            reorder.drag(change.positionChange().y)
                            change.consume()
                        }
                    } finally {
                        pressed = false
                        reorder.finish(id)
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(R.drawable.ic_reorder), null,
            tint = if (active) colors.onPrimary else colors.onSurfaceVariant)
    }
}
