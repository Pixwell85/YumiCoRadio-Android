// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import net.yumicoradio.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

internal val LcdBg = Color(0xFF0A1628)
private val Scanline = Color(0x0800FF80) // rgba(0,255,128,0.03)

/** Which of PLAY / STOP is lit. BUFFER is its own light, as on the site: it can share the row with PLAY. */
enum class PlayerIndicator { PLAY, STOP }

fun playerIndicator(playing: Boolean): PlayerIndicator =
    if (playing) PlayerIndicator.PLAY else PlayerIndicator.STOP

/**
 * The dark VFD well the readouts sit in: a sunken frame, near-black navy, and faint scanlines.
 *
 * Shared so every display in the player stands in the same material — the visualiser included.
 * Before this, the meter sat in a grey Win9x field while the track sat in a black one, and the two
 * read as parts of different machines.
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

/**
 * The player's VFD readout, in the site's theme19/theme22 colours: pale blue text with a glow, red
 * indicators, a 7-segment timer and a red progress line.
 *
 * Indicators follow `.tp-ind` on the site: unlit ones keep 35% of the text colour, the lit one goes
 * red and glows. BUFFER blinks while it is lit, as `.tp-ind--buffer.active` does. The timer row and
 * the progress line drop out together when there is no finite track (a live set).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LcdPanel(
    artist: String,
    title: String,
    modifier: Modifier = Modifier,
    time: String? = null,
    progress: Float? = null,
    indicator: PlayerIndicator = PlayerIndicator.STOP,
    buffering: Boolean = false,
    sleep: String? = null,
    volumePercent: Int? = null,
    bitrate: String? = null,
    eqOn: Boolean = false,
    eq: String? = null,
    onTap: (() -> Unit)? = null,
) {
    val text = Win98.LcdText
    val glow = Shadow(text, blurRadius = 8f)
    Column(
        modifier
            .fillMaxWidth()
            .lcdWell()
            .then(if (onTap != null) Modifier.tappable(onTap) else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Text(
            artist.ifBlank { "Yumi Co. Radio" },
            color = text, fontFamily = W95FA, fontWeight = FontWeight.Bold,
            fontSize = 18.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(shadow = glow),
        )
        Text(
            title.ifBlank { stringResource(R.string.player_stopped) },
            color = text.copy(alpha = 0.85f), fontFamily = W95FA,
            fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(shadow = glow),
        )
        Spacer(Modifier.height(4.dp))
        // A flow, not a row: on a narrow screen or a large font the VOL / BUFFER pair drops to its
        // own line instead of being cut off.
        FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
            Indicator("▶ PLAY", indicator == PlayerIndicator.PLAY)
            Spacer(Modifier.width(8.dp))
            Indicator("■ STOP", indicator == PlayerIndicator.STOP)
            Spacer(Modifier.width(8.dp))
            // The sleep timer lives on the readout like the site's #tp-ind-sleep: lit with its
            // countdown while it runs, a dim label otherwise.
            Indicator(if (sleep != null) "SLEEP $sleep" else "SLEEP", sleep != null)
            Spacer(Modifier.weight(1f))
            Row(Modifier.padding(start = 8.dp)) {
                if (volumePercent != null) {
                    Text("VOL $volumePercent%", color = text, fontFamily = W95FA, fontSize = 11.sp, letterSpacing = 1.sp,
                        maxLines = 1, style = indicatorStyle.copy(shadow = glow))
                    Spacer(Modifier.width(8.dp))
                }
                Indicator("BUFFER", buffering, blink = true)
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (time != null) SevenSegmentText(time, text, 18.dp)
            Spacer(Modifier.weight(1f))
            // "EQ:" in the LED colour and its value in the readout colour, as `#tp-ind-eq` does.
            if (eq != null) {
                Indicator("EQ:", eqOn)
                Spacer(Modifier.width(3.dp))
                Text(eq, color = text, fontFamily = W95FA, fontSize = 11.sp, maxLines = 1,
                    style = TextStyle(shadow = glow))
            }
            if (bitrate != null) {
                Spacer(Modifier.width(8.dp))
                Indicator(bitrate, lit = true)
            }
        }
        if (progress != null) {
            Spacer(Modifier.height(4.dp))
            ProgressLine(progress)
        }
    }
}

internal val indicatorStyle = TextStyle(
    lineHeight = 14.sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

@Composable
internal fun Indicator(label: String, lit: Boolean, blink: Boolean = false) {
    val on = Win98.LedOn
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

/** `.progress-bar`: a 5dp sunken track, filled red with a glow. */
@Composable
private fun ProgressLine(fraction: Float) {
    val on = Win98.LedOn
    Box(
        Modifier.fillMaxWidth().height(5.dp).background(Color.Black.copy(alpha = 0.3f)).sunken()
            .drawBehind {
                val w = size.width * fraction.coerceIn(0f, 1f)
                drawRect(on.copy(alpha = 0.35f), Offset(0f, -1.dp.toPx()), Size(w, size.height + 2.dp.toPx()))
                drawRect(on, Offset.Zero, Size(w, size.height))
            },
    )
}
