// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.R
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98Palette

/** Heights of the sample bars, out of [BAR_ROWS] segments. */
private val BARS = listOf(3, 5, 4, 7, 8, 6, 5, 7, 4, 6, 3, 2, 4, 5, 3, 2)
private const val BAR_ROWS = 8

/**
 * A small window and display in [p], a palette that is not in force yet. That is why nothing here
 * reads `Win98`: the rest of the app keeps its colours until OK or Apply.
 */
@Composable
fun ThemePreview(p: Win98Palette, modifier: Modifier = Modifier) {
    fun Modifier.frame() = drawBehind { bevel(p.faceLit, p.darkEdge, p.highlight, p.shadow) }
    fun Modifier.button() = background(p.face).drawBehind { bevel(p.highlight, p.darkEdge, p.faceLit, p.shadow) }
    Box(modifier.fillMaxWidth().sunkenDeep().padding(2.dp).background(p.desktopBrush()).padding(12.dp).clearAndSetSemantics { }) {
        Column(Modifier.fillMaxWidth().background(p.face).frame().padding(3.dp)) {
            Row(
                Modifier.fillMaxWidth().background(Brush.horizontalGradient(p.titlebarStops)).padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Sample("Yumi Co. Radio", p.titlebarText, Modifier.weight(1f), FontWeight.Bold)
                Box(Modifier.size(14.dp).button(), contentAlignment = Alignment.Center) { Sample("x", p.ink) }
            }
            Column(Modifier.padding(6.dp)) {
                Row(Modifier.fillMaxWidth().background(p.glass).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Sample("ARTIST", p.lcdText)
                        Sample("SONG TITLE", p.lcdAccent)
                    }
                    Box(Modifier.size(width = 112.dp, height = 31.dp).drawBehind {
                        val cell = Size(size.width / BARS.size, size.height / BAR_ROWS)
                        BARS.forEachIndexed { x, lit ->
                            for (y in 0 until lit) drawRect(
                                if (y >= 7) p.lcdPeak else if (y >= 5) p.lcdAccent else p.lcdText,
                                Offset(x * cell.width, size.height - (y + 1) * cell.height), Size(cell.width * 0.7f, cell.height * 0.7f),
                            )
                        }
                    })
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Sample(stringResource(R.string.settings_sample_text), p.ink, Modifier.weight(1f))
                    for (on in listOf(true, false)) {
                        Spacer(Modifier.width(4.dp))
                        Box(
                            Modifier.size(width = 44.dp, height = 22.dp).button().drawBehind {
                                val r = 2.5.dp.toPx()
                                val at = Offset(size.width - 3 * r, 3 * r)
                                drawCircle(if (on) p.ledOn else p.ledOff, r, at)
                            },
                            contentAlignment = Alignment.Center,
                        ) { Sample(if (on) "▶" else "■", p.ink) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sample(text: String, colour: Color, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal) =
    Text(text, modifier, color = colour, fontFamily = W95FA, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = weight, maxLines = 1)
