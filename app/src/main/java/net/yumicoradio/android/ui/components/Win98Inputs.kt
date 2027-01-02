// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98
import kotlin.math.roundToInt

private val ROW = 32.dp

/** The guidelines ask for three to eight rows before the list scrolls. */
private const val VISIBLE_ROWS = 8

/** A Win9x drop-down list: the current value in a sunken well, and a button that opens the list. */
@Composable
fun Win98DropDown(label: String, options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    Box(modifier.onSizeChanged { width = it.width }) {
        Row(
            Modifier.fillMaxWidth().height(ROW).background(Win98.Sunken).sunkenDeep().padding(2.dp)
                .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.DropdownList) { open = true }
                .semantics(mergeDescendants = true) { contentDescription = label; stateDescription = options[selected] },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                options[selected], Modifier.weight(1f).padding(horizontal = 6.dp),
                fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Box(
                Modifier.fillMaxHeight().width(24.dp).background(Win98.Face)
                    .then(if (open) Modifier.sunkenDeep() else Modifier.raised())
                    .drawBehind {
                        val w = 7.dp.toPx()
                        val h = 4.dp.toPx()
                        translate((size.width - w) / 2, (size.height - h) / 2) {
                            drawPath(Path().apply { lineTo(w, 0f); lineTo(w / 2, h); close() }, Win98.Ink)
                        }
                    },
            )
        }
        if (open) Popup(
            popupPositionProvider = object : PopupPositionProvider {
                override fun calculatePosition(
                    anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
                ) = IntOffset(
                    anchorBounds.left,
                    if (anchorBounds.bottom + popupContentSize.height <= windowSize.height) anchorBounds.bottom
                    else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0),
                )
            },
            onDismissRequest = { open = false },
            properties = PopupProperties(focusable = true),
        ) {
            val row = with(density) { ROW.roundToPx() }
            // Opens on the current value.
            val scroll = rememberScrollState((selected - VISIBLE_ROWS / 2).coerceAtLeast(0) * row)
            Box(Modifier.width(with(density) { width.toDp() }).background(Win98.Sunken).border(1.dp, Win98.Ink).padding(1.dp)) {
                Column(Modifier.heightIn(max = ROW * VISIBLE_ROWS).win98Scroll(scroll)) {
                    options.forEachIndexed { i, option ->
                        Box(
                            Modifier.fillMaxWidth().height(ROW)
                                .background(if (i == selected) Win98.DialogBlue else Color.Transparent)
                                .tappable { open = false; onSelect(i) }
                                .semantics { this.selected = i == selected }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Text(
                                option, fontFamily = W95FA, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (i == selected) Color.White else Win98.Ink,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A Win9x slider: a groove, tick marks under it, and an indicator to drag. [steps] is the number of moves end to end. */
@Composable
fun Win98Slider(
    label: String,
    fraction: Float,
    steps: Int,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    ticks: Int = 10,
) {
    var width by remember { mutableIntStateOf(1) }
    val current by rememberUpdatedState(fraction)
    val set by rememberUpdatedState(onChange)
    val half = with(LocalDensity.current) { (THUMB / 2).toPx() }
    fun snap(f: Float) = (f.coerceIn(0f, 1f) * steps).roundToInt() / steps.toFloat()
    fun move(x: Float) = snap((x - half) / (width - 2 * half).coerceAtLeast(1f)).let { if (it != current) set(it) }
    Box(
        modifier.height(36.dp).onSizeChanged { width = it.width.coerceAtLeast(1) }
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f, steps - 1)
                if (enabled) setProgress { set(snap(it)); true } else disabled()
            }
            .then(
                if (!enabled) Modifier
                else Modifier
                    .pointerInput(steps) { detectTapGestures { move(it.x) } }
                    .pointerInput(steps) { detectHorizontalDragGestures { change, _ -> move(change.position.x) } },
            )
            .drawBehind { drawSlider(fraction.coerceIn(0f, 1f), enabled, ticks) },
    )
}

private val THUMB = 11.dp

private fun DrawScope.drawSlider(fraction: Float, enabled: Boolean, ticks: Int) {
    val px = 1.dp.toPx()
    val thumb = THUMB.toPx()
    val room = size.width - thumb
    val top = 11 * px
    translate(0f, top) {
        val groove = Size(size.width, 4 * px)
        drawRect(Win98.DarkEdge, size = groove)
        drawRect(Win98.Shadow, size = Size(groove.width, px))
        drawRect(Win98.Highlight, Offset(0f, groove.height - px), Size(groove.width, px))
    }
    val mark = if (enabled) Win98.Ink else Win98.DisabledInk
    for (i in 0..ticks) drawRect(mark, Offset((thumb - px) / 2 + room * i / ticks, 27 * px), Size(px, 4 * px))
    val box = Size(thumb, 21 * px)
    translate(room * fraction, 3 * px) {
        drawRect(Win98.Face, size = box)
        drawRect(Win98.Highlight, size = Size(box.width, px))
        drawRect(Win98.Highlight, size = Size(px, box.height))
        drawRect(Win98.DarkEdge, Offset(0f, box.height - px), Size(box.width, px))
        drawRect(Win98.DarkEdge, Offset(box.width - px, 0f), Size(px, box.height))
        drawRect(Win98.Shadow, Offset(px, box.height - 2 * px), Size(box.width - 2 * px, px))
        drawRect(Win98.Shadow, Offset(box.width - 2 * px, px), Size(px, box.height - 2 * px))
    }
}
