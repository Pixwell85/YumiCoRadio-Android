// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Pure logic for the volume meter, split out so it is JVM-testable without Compose.
 * Ten segments, tiered 6 green / 2 orange / 2 red — matching the site's led-volume-display.
 */
object VolumeMeter {
    const val SEGMENTS = 10

    enum class Tier { GREEN, ORANGE, RED }

    /** How many of the [SEGMENTS] segments light up for a 0.0–1.0 volume. */
    fun litSegments(volume: Float): Int = (volume.coerceIn(0f, 1f) * SEGMENTS).roundToInt()

    /** Colour tier of the segment at [index] (0-based). */
    fun tier(index: Int): Tier = when {
        index <= 5 -> Tier.GREEN
        index <= 7 -> Tier.ORANGE
        else -> Tier.RED
    }
}

/** The display's segments: main colour, then amber, then red. */
internal val Normal = Color(0xFF74E6FF)
internal val Warn = Color(0xFFFFC94A)
internal val Peak = Color(0xFFFF4A3A)

/** Unlit segments are drawn, not omitted: the whole scale stays visible, as on the site. */
internal const val UNLIT_ALPHA = 0.15f

/**
 * The volume control in the player's readout style: the VU meter's blocks in the same dark VFD well,
 * pale blue then amber then red, unlit blocks kept at 15% so the whole scale shows. Drag or tap
 * anywhere sets [volume] (0.0 to 1.0) through [onVolume]. 24dp tall for a comfortable touch target.
 */
@Composable
fun VolumeMeterBar(
    volume: Float,
    onVolume: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onInteractionStart: () -> Unit = {},
    onInteractionEnd: () -> Unit = {},
) {
    var widthPx by remember { mutableStateOf(1) }
    val v = volume.coerceIn(0f, 1f)
    Box(
        modifier
            .height(24.dp)
            .lcdWell()
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onInteractionStart()
                        tryAwaitRelease()
                        onInteractionEnd()
                    },
                    onTap = { pos -> onVolume((pos.x / widthPx).coerceIn(0f, 1f)) },
                )
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { onInteractionStart() },
                    onDragEnd = onInteractionEnd,
                    onDragCancel = onInteractionEnd,
                ) { change, _ -> onVolume((change.position.x / widthPx).coerceIn(0f, 1f)) }
            }
            .drawBehind { drawVolumeBlocks(v) },
    )
}

private fun DrawScope.drawVolumeBlocks(v: Float) {
    val gap = 2.dp.toPx()
    val n = VolumeMeter.SEGMENTS
    val segWidth = (size.width - (n - 1) * gap) / n
    val lit = VolumeMeter.litSegments(v)
    for (i in 0 until n) {
        val colour = when (VolumeMeter.tier(i)) {
            VolumeMeter.Tier.GREEN -> Normal
            VolumeMeter.Tier.ORANGE -> Warn
            VolumeMeter.Tier.RED -> Peak
        }
        drawRect(colour, Offset(i * (segWidth + gap), 0f), Size(segWidth, size.height), alpha = if (i < lit) 1f else UNLIT_ALPHA)
    }
}
