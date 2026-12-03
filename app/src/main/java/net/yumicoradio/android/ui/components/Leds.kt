// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import android.provider.Settings
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import net.yumicoradio.android.ui.theme.Win98

/** What one button LED shows. The site's `.player-control-led` / `.rating-led` states. */
enum class LedState { OFF, ON, LIKE, DISLIKE, PENDING }

/**
 * Like / dislike LED: amber on the side just tapped while its vote posts, then green or red on the
 * side that holds the vote. [pending] is per side, so a first vote blinks before anything is held.
 */
fun voteLed(holds: Boolean, liked: Boolean, pending: Boolean): LedState = when {
    pending -> LedState.PENDING
    !holds -> LedState.OFF
    liked -> LedState.LIKE
    else -> LedState.DISLIKE
}

private fun LedState.colour(): Color = when (this) {
    LedState.OFF -> Win98.LedOff
    LedState.ON -> Win98.LedOn
    LedState.LIKE -> Win98.LedLike
    LedState.DISLIKE -> Win98.LedDislike
    LedState.PENDING -> Win98.LedPending
}

/**
 * Draws a 6dp LED in the top-right corner of whatever it modifies, 3dp in from the edges.
 *
 * Drawn over the content rather than laid out, so a button keeps its size and its label stays
 * centred. A lit LED gets a soft halo; a pending one blinks unless animations are switched off.
 */
fun Modifier.led(state: LedState): Modifier = composed {
    val context = LocalContext.current
    val motion = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val blink = if (state == LedState.PENDING && motion) {
        val t = rememberInfiniteTransition(label = "led")
        val a by t.animateFloat(
            1f, 0.2f,
            infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
            label = "led-blink",
        )
        a
    } else 1f
    drawWithContent {
        drawContent()
        val r = 3.dp.toPx()
        val c = Offset(size.width - 3.dp.toPx() - r, 3.dp.toPx() + r)
        val colour = state.colour()
        if (state != LedState.OFF) {
            drawCircle(
                Brush.radialGradient(listOf(colour.copy(alpha = 0.55f * blink), Color.Transparent), c, r * 3.5f),
                r * 3.5f, c,
            )
        }
        drawCircle(colour.copy(alpha = colour.alpha * blink), r, c)
        // The glass rim and its specular dot: a LED reads as a lens, not a painted spot.
        drawCircle(Color.Black.copy(alpha = 0.6f), r, c, style = Stroke(1.dp.toPx() * 0.75f))
        drawCircle(Color.White.copy(alpha = if (state == LedState.OFF) 0.15f else 0.5f), r * 0.35f, c - Offset(r * 0.3f, r * 0.35f))
    }
}
