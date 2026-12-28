// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A 7-segment readout drawn in code.
 *
 * The website sets its timer in LED-Digital-7, a freeware font that is not free software and so
 * cannot ship on F-Droid. Drawing the segments costs nothing and carries no licence at all.
 */
object SevenSegment {
    // Bit order: a (top), b (top right), c (bottom right), d (bottom), e (bottom left), f (top left), g (middle).
    private val masks = intArrayOf(
        0b0111111, // 0: a b c d e f
        0b0000110, // 1: b c
        0b1011011, // 2: a b d e g
        0b1001111, // 3: a b c d g
        0b1100110, // 4: b c f g
        0b1101101, // 5: a c d f g
        0b1111101, // 6: a c d e f g
        0b0000111, // 7: a b c
        0b1111111, // 8: all
        0b1101111, // 9: a b c d f g
    )

    /** Lit segments for [c], or null for what seven segments cannot show. */
    fun mask(c: Char): Int? = when (c) {
        in '0'..'9' -> masks[c - '0']
        'A' -> 0b1110111
        'P' -> 0b1110011
        UNLIT -> 0
        else -> null
    }

    /** A digit's place with nothing lit in it: counters keep the same width whatever they show. */
    const val UNLIT = '_'

    fun padded(value: Int, digits: Int): String = value.toString().padStart(digits, UNLIT)

    /** Width of [c] in digit-heights, so a caller can size the readout before drawing it. */
    fun advance(c: Char): Float = when (c) {
        in '0'..'9', 'A', 'P', UNLIT -> 0.62f
        'M' -> 0.82f
        ':' -> 0.3f
        '/', '>' -> 0.5f
        ' ' -> 0.25f
        else -> 0f
    }
}

/**
 * [text] in 7-segment digits, [height] tall. Draws digits, `:`, `/`, `>`, AM, PM and spaces;
 * anything else is skipped. Unlit segments show as a faint ghost, the way a real VFD's dark glass does.
 */
@Composable
fun SevenSegmentText(text: String, color: Color, height: Dp, modifier: Modifier = Modifier, description: String = text) {
    val width = height * text.sumOf { SevenSegment.advance(it).toDouble() }.toFloat()
    Canvas(modifier.width(width).height(height).semantics { contentDescription = description }) {
        val h = size.height
        var x = 0f
        for (c in text) {
            val mask = SevenSegment.mask(c)
            when {
                mask != null -> drawDigit(x, h, mask, color)
                c == ':' -> {
                    val r = h * 0.06f
                    drawCircle(color, r, Offset(x + h * 0.15f, h * 0.3f))
                    drawCircle(color, r, Offset(x + h * 0.15f, h * 0.72f))
                }
                c == '/' -> drawLine(
                    color.copy(alpha = color.alpha * 0.7f),
                    Offset(x + h * 0.38f, h * 0.1f), Offset(x + h * 0.12f, h * 0.9f), h * 0.07f,
                )
                c == 'M' -> drawM(x, h, color)
                c == '>' -> {
                    val tip = Offset(x + h * 0.36f, h * 0.5f)
                    for (y in floatArrayOf(0.24f, 0.76f)) glowingLine(color, Offset(x + h * 0.1f, h * y), tip, h * 0.1f)
                }
            }
            x += h * SevenSegment.advance(c)
        }
    }
}

/** Seven segments have no M: a wider place with a third stem, in the same strokes. */
private fun DrawScope.drawM(x: Float, h: Float, color: Color) {
    val w = h * 0.7f
    val t = h * 0.1f
    glowingLine(color, Offset(x + t, t / 2), Offset(x + w - t, t / 2), t)
    for (stem in floatArrayOf(x + t / 2, x + w - t / 2)) {
        glowingLine(color, Offset(stem, t), Offset(stem, h / 2 - t / 2), t)
        glowingLine(color, Offset(stem, h / 2 + t / 2), Offset(stem, h - t), t)
    }
    glowingLine(color, Offset(x + w / 2, t * 1.5f), Offset(x + w / 2, h / 2 - t / 2), t)
}

private fun DrawScope.glowingLine(color: Color, from: Offset, to: Offset, thickness: Float) {
    for (spread in 2 downTo 1) drawLine(color.copy(alpha = 0.10f), from, to, thickness * (1 + 1.2f * spread))
    drawLine(color, from, to, thickness)
}

private fun DrawScope.drawDigit(x: Float, h: Float, mask: Int, lit: Color) {
    val w = h * 0.5f
    val t = h * 0.1f               // segment thickness
    val half = h / 2f
    val ghost = lit.copy(alpha = lit.alpha * 0.1f)
    // Each segment as (left, top, width, height), indexed a..g.
    val segs = arrayOf(
        Triple(Offset(x + t, 0f), Size(w - 2 * t, t), 0),                    // a
        Triple(Offset(x + w - t, t), Size(t, half - 1.5f * t), 1),           // b
        Triple(Offset(x + w - t, half + t / 2), Size(t, half - 1.5f * t), 2),// c
        Triple(Offset(x + t, h - t), Size(w - 2 * t, t), 3),                 // d
        Triple(Offset(x, half + t / 2), Size(t, half - 1.5f * t), 4),        // e
        Triple(Offset(x, t), Size(t, half - 1.5f * t), 5),                   // f
        Triple(Offset(x + t, half - t / 2), Size(w - 2 * t, t), 6),          // g
    )
    for ((topLeft, size, bit) in segs) {
        val on = mask and (1 shl bit) != 0
        drawRect(if (on) lit else ghost, topLeft, size)
        if (on) for (spread in 1..2) {
            val r = t * 0.6f * spread
            drawRect(lit.copy(alpha = 0.10f), topLeft - Offset(r, r), Size(size.width + 2 * r, size.height + 2 * r))
        }
    }
}
