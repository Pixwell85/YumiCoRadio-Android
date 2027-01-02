// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

internal val LcdBg: Color get() = Win98.Glass
private val Scanline = Color(0x0800FF80) // rgba(0,255,128,0.03)

/**
 * The dark VFD well the readouts sit in: a sunken frame, its own dark glass, and faint scanlines.
 */
fun Modifier.lcdWell(): Modifier = this
    .sunkenDeep()
    .background(LcdBg)
    .drawWithContent {
        drawContent()
        var y = 0f
        val gap = 3.dp.toPx()
        while (y < size.height) {
            drawRect(
                Scanline,
                topLeft = Offset(0f, y),
                size = Size(size.width, 1.dp.toPx()),
            )
            y += gap
        }
    }

internal val indicatorStyle = TextStyle(
    lineHeight = 14.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

@Composable
internal fun Indicator(label: String, lit: Boolean, blink: Boolean = false) {
    val on = Win98.LcdAccent
    val alpha = if (lit && blink) {
        val t = rememberInfiniteTransition(label = "ind")
        val a by t.animateFloat(
            1f, 0f, infiniteRepeatable(tween(600, easing = { if (it < 0.5f) 0f else 1f })),
            label = "ind-blink",
        )
        a
    } else 1f
    Text(
        label,
        color = if (lit) on.copy(alpha = alpha) else Win98.LcdText.copy(alpha = 0.35f),
        fontFamily = W95FA, fontSize = 11.sp, letterSpacing = 1.sp, maxLines = 1,
        // One fixed line box: the ▶ and ■ glyphs come from a fallback font with taller metrics, which
        // lifted the plain-text SLEEP above them.
        style = indicatorStyle.let { if (lit) it.copy(shadow = Shadow(on.copy(alpha = alpha), blurRadius = 8f)) else it },
    )
}
