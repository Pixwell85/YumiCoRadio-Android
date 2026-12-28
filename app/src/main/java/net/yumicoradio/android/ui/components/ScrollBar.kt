// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.yumicoradio.android.ui.theme.Win98
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val BAR = 16.dp
/** Kept free of content beside the bar; it answers to the finger too. */
private val GAP = 4.dp
private val ARROW_STEP = 48.dp
private const val STEP_FRAMES = 8

/** What a bar shows, in pixels. */
internal data class ScrollExtent(val offset: Float, val viewport: Float, val content: Float) {
    val range: Float get() = max(0f, content - viewport)

    /** Top and height of the thumb in a track of this length. */
    fun thumb(track: Float, minimum: Float): Pair<Float, Float> {
        val height = (track * viewport / max(content, 1f)).coerceIn(min(minimum, track), track)
        val at = if (range > 0f) (offset / range).coerceIn(0f, 1f) else 0f
        return (track - height) * at to height
    }
}

/** Heights of a list's rows. Those not seen yet count as the average of the others. */
internal class RowHeights {
    private val seen = HashMap<Int, Int>()
    private var total = 0

    fun extent(rows: Int, first: Int, firstOffset: Int, viewport: Int, visible: List<Pair<Int, Int>>): ScrollExtent {
        if (rows < total) seen.clear() // another conversation or another page
        total = rows
        for ((row, height) in visible) seen[row] = height
        val average = if (seen.isEmpty()) 0f else seen.values.sum().toFloat() / seen.size
        var before = 0f
        var content = 0f
        for (row in 0 until rows) {
            if (row == first) before = content
            content += seen[row]?.toFloat() ?: average
        }
        return ScrollExtent(before + firstOffset, viewport.toFloat(), content)
    }
}

private class Scroller(val state: ScrollableState, val touches: InteractionSource, private val measure: () -> ScrollExtent) {
    /** The ends are certain even where the heights are a guess. */
    fun extent(): ScrollExtent = measure().let {
        when {
            !state.canScrollForward -> it.copy(offset = it.range)
            !state.canScrollBackward -> it.copy(offset = 0f)
            else -> it
        }
    }

    val overflows by derivedStateOf {
        // A ScrollState claims an endless range until its first measure.
        (state as? ScrollState)?.let { it.maxValue in 1 until Int.MAX_VALUE } ?: (state.canScrollForward || state.canScrollBackward)
    }

    /** The button held down: -1 up, 1 down, 0 none. */
    var pressed by mutableIntStateOf(0)
}

/** Vertical scrolling with the site's Windows 9x scroll bar. */
@Composable
fun Modifier.win98Scroll(state: ScrollState = rememberScrollState()): Modifier {
    val scroller = remember(state) {
        Scroller(state, state.interactionSource) {
            ScrollExtent(state.value.toFloat(), state.viewportSize.toFloat(), (state.viewportSize + state.maxValue).toFloat())
        }
    }
    return scrollBar(scroller).verticalScroll(state)
}

/** The same bar for a list, which scrolls by itself. */
@Composable
fun Modifier.win98ScrollBar(state: LazyListState): Modifier {
    val scroller = remember(state) {
        val heights = RowHeights()
        Scroller(state, state.interactionSource) {
            val info = state.layoutInfo
            heights.extent(
                info.totalItemsCount, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset, info.viewportSize.height,
                info.visibleItemsInfo.map { it.index to it.size + info.mainAxisItemSpacing },
            )
        }
    }
    return scrollBar(scroller)
}

@Composable
fun Modifier.win98ScrollBar(state: LazyGridState): Modifier {
    val scroller = remember(state) {
        Scroller(state, state.interactionSource) {
            val info = state.layoutInfo
            val columns = (info.visibleItemsInfo.maxOfOrNull { it.column } ?: 0) + 1
            val row = (info.visibleItemsInfo.maxOfOrNull { it.size.height } ?: 0) + info.mainAxisItemSpacing
            ScrollExtent(
                (state.firstVisibleItemIndex / columns * row + state.firstVisibleItemScrollOffset).toFloat(),
                info.viewportSize.height.toFloat(), ceil(info.totalItemsCount / columns.toFloat()) * row,
            )
        }
    }
    return scrollBar(scroller)
}

/** Shown only while the content overflows, in a gutter of its own so that nothing passes under it. */
private fun Modifier.scrollBar(scroller: Scroller): Modifier = this
    .drawWithCache {
        val checkers = checkers(max(1, 1.dp.toPx().roundToInt()), Win98.Face, if (Win98.IsDark) Win98.FaceLit else Win98.Highlight)
        onDrawWithContent {
            drawContent()
            if (scroller.overflows) drawScrollBar(scroller.extent(), scroller.pressed, checkers)
        }
    }
    .pointerInput(scroller) {
        val bar = BAR.toPx()
        val gutter = (BAR + GAP).toPx()
        val step = ARROW_STEP.toPx()
        coroutineScope {
            awaitEachGesture {
                val down = awaitFirstDown()
                if (!scroller.overflows || down.position.x < size.width - gutter) return@awaitEachGesture
                down.consume()
                val button = min(bar, size.height / 2f)
                val track = size.height - 2 * button
                val (top, height) = scroller.extent().thumb(track, bar)
                val y = down.position.y - button
                val finger = Channel<Float>(Channel.CONFLATED)
                var held = true

                // One scroll for the whole gesture: the chat decides whether to follow when it ends.
                launch {
                    val touch = DragInteraction.Start()
                    val touches = scroller.touches as? MutableInteractionSource
                    touches?.emit(touch)
                    try {
                        scroller.state.scroll(MutatePriority.UserInput) {
                            when {
                                y < 0 || y >= track -> {
                                    val way = if (y < 0) -1 else 1
                                    scroller.pressed = way
                                    glide(way * step)
                                    if (held) delay(200)
                                    while (held) { withFrameNanos { }; scrollBy(way * step / STEP_FRAMES) }
                                }
                                y in top..top + height -> for (at in finger) follow(scroller, (at - button - (y - top)), track, bar)
                                else -> glide(scroller.extent().viewport * if (y < top) -0.9f else 0.9f)
                            }
                        }
                    } finally {
                        scroller.pressed = 0
                        touches?.tryEmit(DragInteraction.Stop(touch))
                    }
                }
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        change.consume()
                        if (!change.pressed) break
                        finger.trySend(change.position.y)
                    }
                } finally {
                    held = false
                    finger.close()
                }
            }
        }
    }
    .layout { measurable, constraints ->
        val gutter = if (scroller.overflows) (BAR + GAP).roundToPx() else 0
        val content = measurable.measure(constraints.offset(horizontal = -gutter))
        layout(constraints.constrainWidth(content.width + gutter), content.height) { content.place(0, 0) }
    }

private suspend fun ScrollScope.glide(distance: Float) = repeat(STEP_FRAMES) {
    withFrameNanos { }
    scrollBy(distance / STEP_FRAMES)
}

/** Brings the content where a thumb whose top is at [top] says it should be. */
private fun ScrollScope.follow(scroller: Scroller, top: Float, track: Float, minimum: Float) {
    val extent = scroller.extent()
    val free = track - extent.thumb(track, minimum).second
    if (free <= 0f) return
    val at = (top / free).coerceIn(0f, 1f)
    scrollBy(at * extent.range - extent.offset)
    // Guessed heights may fall short of the real end.
    if (at == 1f) while (scroller.state.canScrollForward && scrollBy(extent.viewport) > 0f) Unit
}

/** The site's track: a checkerboard of the face and the highlight. */
private fun checkers(cell: Int, face: Color, lit: Color): ShaderBrush {
    val tile = ImageBitmap(2 * cell, 2 * cell)
    val canvas = Canvas(tile)
    val side = cell.toFloat()
    canvas.drawRect(0f, 0f, 2 * side, 2 * side, Paint().apply { color = face })
    val paint = Paint().apply { color = lit }
    canvas.drawRect(side, 0f, 2 * side, side, paint)
    canvas.drawRect(0f, side, side, 2 * side, paint)
    return ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
}

private fun DrawScope.drawScrollBar(extent: ScrollExtent, pressed: Int, checkers: ShaderBrush) {
    val bar = BAR.toPx()
    val left = size.width - bar
    val button = min(bar, size.height / 2f)
    val track = size.height - 2 * button
    drawRect(checkers, Offset(left, button), Size(bar, track))
    val (top, height) = extent.thumb(track, bar)
    key(left, button + top, height)
    key(left, 0f, button, pressed == -1)
    key(left, size.height - button, button, pressed == 1)
    arrow(left + bar / 2, button / 2, -1, extent.offset > 0f)
    arrow(left + bar / 2, size.height - button / 2, 1, extent.offset < extent.range)
}

private fun DrawScope.key(left: Float, top: Float, height: Float, down: Boolean = false) =
    inset(left, top, 0f, size.height - top - height) {
        drawRect(Win98.Face)
        if (down) bevel(Win98.DarkEdge, Win98.Highlight, Win98.Shadow, Win98.FaceLit)
        else bevel(Win98.Highlight, Win98.DarkEdge, Win98.FaceLit, Win98.Shadow)
    }

/** Four rows of dots, as in Windows. */
private fun DrawScope.arrow(centre: Float, middle: Float, way: Int, active: Boolean) {
    val dot = 1.dp.toPx()
    val color: Color = if (active) Win98.Ink else Win98.DisabledInk
    for (row in 0..3) {
        val width = (1 + 2 * row) * dot
        val y = middle - way * (row - 1.5f) * dot - dot / 2
        drawRect(color, Offset(centre - width / 2, y), Size(width, dot))
    }
}
