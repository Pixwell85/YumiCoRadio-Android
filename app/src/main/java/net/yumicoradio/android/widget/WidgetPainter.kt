// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt
import net.yumicoradio.android.R
import net.yumicoradio.android.metadata.model.RecentTrack
import net.yumicoradio.android.ui.theme.Win98Palette

data class WidgetLook(
    val palette: Win98Palette,
    val on: Boolean,
    val artist: String,
    val title: String,
    val liked: Boolean,
    val disliked: Boolean,
    val cover: Bitmap?,
    /** In kbps. */
    val bitrate: Int,
    val program: String?,
    /** The songs before this one, latest first. Empty while the radio is off. */
    val recent: List<RecentTrack>,
)

internal enum class WidgetKey { LIKE, PLAY, DISLIKE }

/** Plain numbers, so that the plan can be tested off the phone. */
internal data class Area(val left: Float, val top: Float, val right: Float, val bottom: Float)

/** What the two widgets share: the picture itself, and the app's lettering, bevels and key signs. */
internal abstract class WidgetPainter(protected val context: Context) {
    protected val face: Typeface = ResourcesCompat.getFont(context, R.font.w95fa) ?: Typeface.DEFAULT
    protected val fill = Paint()
    protected val text = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face }
    /** Pixels per dp. */
    protected var unit = 1f

    /** Draws in dp. */
    protected abstract fun Canvas.draw(look: WidgetLook, width: Float, height: Float)

    /** [maxPixels] keeps the picture within what a launcher accepts. */
    fun paint(look: WidgetLook, askedWidth: Float, askedHeight: Float, maxPixels: Float): Bitmap {
        // A launcher can report odd sizes.
        val width = askedWidth.coerceIn(110f, 1400f)
        val height = askedHeight.coerceIn(40f, 1400f)
        unit = min(context.resources.displayMetrics.density, sqrt(maxPixels / (width * height)))
        val bitmap = Bitmap.createBitmap((width * unit).roundToInt(), (height * unit).roundToInt(), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(unit, unit)
        canvas.draw(look, width, height)
        return bitmap
    }

    /** The bar at the top of a window of [width], [high] dp, with its name up to [end]. */
    protected fun Canvas.titleBar(width: Float, high: Float, p: Win98Palette, end: Float = width - 11f) {
        val right = width - 3f
        fill.shader = LinearGradient(3f, 0f, right, 0f, p.titlebarStops.map { it.toArgb() }.toIntArray(), null, Shader.TileMode.CLAMP)
        drawRect(3f, 3f, right, 3f + high, fill)
        fill.shader = null
        val middle = (3f + high / 2).roundToInt()
        ContextCompat.getDrawable(context, R.drawable.ic_win_player)?.run { setBounds(6, middle - 7, 21, middle + 8); draw(this@titleBar) }
        write("Yumi Co. Radio", 25f, 3f + high / 2, end, 12f, p.titlebarText, bold = true, glow = false)
    }

    /** The sign of [key], around [x] and [y]. */
    protected fun Canvas.glyph(key: WidgetKey, x: Float, y: Float, look: WidgetLook) {
        val p = look.palette
        fun heart(held: Boolean, plain: Int, active: Int) {
            ContextCompat.getDrawable(context, if (held) active else plain)?.mutate()?.run {
                if (!held) setTint((if (look.title.isEmpty()) p.disabledInk else p.ink).toArgb())
                setBounds((x - 10).toInt(), (y - 10).toInt(), (x + 10).toInt(), (y + 10).toInt())
                draw(this@glyph)
            }
        }
        when (key) {
            WidgetKey.LIKE -> heart(look.liked, R.drawable.ic_vote_heart, R.drawable.ic_vote_heart_active)
            WidgetKey.DISLIKE -> heart(look.disliked, R.drawable.ic_vote_heart_broken, R.drawable.ic_vote_heart_broken_active)
            WidgetKey.PLAY -> if (look.on) box(x - 7, y - 7, x + 7, y + 7, p.ink) else {
                fill.color = p.ink.toArgb()
                fill.isAntiAlias = true
                drawPath(Path().apply { moveTo(x - 6, y - 8); lineTo(x + 8, y); lineTo(x - 6, y + 8); close() }, fill)
            }
        }
    }

    /** PLAY and STOP as on the player's glass, and the bitrate when there is room for it. */
    protected fun Canvas.state(look: WidgetLook, x: Float, y: Float, right: Float, bitrate: Boolean = true) {
        val p = look.palette
        val play = "\u25B6 PLAY"
        val stop = "\u25A0 STOP"
        val rate = "${look.bitrate}K"
        text.textSize = 11f
        // In a narrow one, only the lit one.
        val end = if (x + text.measureText(play) + 7f + text.measureText(stop) > right) x + write(if (look.on) play else stop, x, y, right, 11f, p.lcdAccent)
        else (x + write(play, x, y, right, 11f, p.lcdAccent, lit = look.on) + 7f).let { it + write(stop, it, y, right, 11f, p.lcdAccent, lit = !look.on) }
        val from = right - text.measureText(rate)
        if (bitrate && from > end + 6f) write(rate, from, y, right, 11f, p.lcdText)
    }

    /** A key of the player, with its light. */
    protected fun Canvas.litKey(key: WidgetKey, at: Area, look: WidgetLook) {
        val p = look.palette
        val x0 = at.left + 1f; val y0 = at.top + 1f; val x1 = at.right - 1f; val y1 = at.bottom - 1f
        val x = (x0 + x1) / 2; val y = (y0 + y1) / 2
        box(x0, y0, x1, y1, p.face)
        bevel(x0, y0, x1, y1, p.highlight, p.darkEdge, p.faceLit, p.shadow)
        glyph(key, x, y, look)
        val led = when (key) {
            WidgetKey.LIKE -> p.ledLike.takeIf { look.liked }
            WidgetKey.DISLIKE -> p.ledDislike.takeIf { look.disliked }
            WidgetKey.PLAY -> p.ledOn.takeIf { look.on }
        }
        fill.isAntiAlias = true
        fill.color = (led ?: p.ledOff).toArgb()
        drawCircle(x1 - 7, y0 + 7, 2.5f, fill)
    }

    protected fun Canvas.box(l: Float, t: Float, r: Float, b: Float, colour: Color) {
        fill.isAntiAlias = false
        fill.color = colour.toArgb()
        drawRect(l, t, r, b, fill)
    }

    /** The app's two-ring bevel, as in `Win98.kt`. */
    protected fun Canvas.bevel(l: Float, t: Float, r: Float, b: Float, outerLit: Color, outerDark: Color, innerLit: Color, innerDark: Color) {
        fun ring(inset: Float, lit: Color, dark: Color) {
            val x0 = l + inset; val y0 = t + inset; val x1 = r - inset; val y1 = b - inset
            box(x0, y0, x1, y0 + 1, lit); box(x0, y0, x0 + 1, y1, lit)
            box(x0, y1 - 1, x1, y1, dark); box(x1 - 1, y0, x1, y1, dark)
        }
        ring(0f, outerLit, outerDark)
        ring(1f, innerLit, innerDark)
    }

    /** Returns the width written. Lettering that is not [lit] leaves a dark trace, as on the player's glass. */
    protected fun Canvas.write(
        line: String, x: Float, middle: Float, right: Float, size: Float, colour: Color,
        bold: Boolean = false, lit: Boolean = true, glow: Boolean = true,
    ): Float {
        if (right <= x) return 0f
        text.textSize = size
        text.color = (if (lit) colour else colour.copy(alpha = 0.2f)).toArgb()
        text.isFakeBoldText = bold
        if (lit && glow) text.setShadowLayer(3f, 0f, 0f, colour.copy(alpha = 0.8f).toArgb()) else text.clearShadowLayer()
        val shown = TextUtils.ellipsize(line, text, right - x, TextUtils.TruncateAt.END)
        // Centred on the font's own height: a fallback font for Japanese is taller, and must not move the line.
        val metrics = text.fontMetrics
        drawText(shown, 0, shown.length, x, middle - (metrics.ascent + metrics.descent) / 2, text)
        return text.measureText(shown, 0, shown.length)
    }
}
