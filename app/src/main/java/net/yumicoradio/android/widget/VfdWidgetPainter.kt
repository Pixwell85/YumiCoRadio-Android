// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toDrawable
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import net.yumicoradio.android.R
import net.yumicoradio.android.ui.components.DotLine
import net.yumicoradio.android.ui.components.GlassLight
import net.yumicoradio.android.ui.components.averageColours
import net.yumicoradio.android.ui.components.drawGlass
import net.yumicoradio.android.ui.theme.Win98Palette

/**
 * Where things stand in a widget of [width] by [height] dp: the mini player's row when it is low, the
 * player's window when it is tall. The touch areas of each [Shape]'s layout follow [keys].
 */
internal data class WidgetPlan(val width: Float, val height: Float) {
    enum class Shape { ROW, STACK, TRIO, WINDOW }

    val shape = when {
        height >= 140f -> Shape.WINDOW
        height < 80f -> Shape.ROW
        width >= 310f -> Shape.TRIO
        else -> Shape.STACK
    }
    val window = shape == Shape.WINDOW
    val top = if (window) EDGE + TITLE_BAR else EDGE
    val bottom = height - EDGE
    val keys: Map<WidgetKey, Area> = run {
        val right = width - EDGE
        val middle = (top + bottom) / 2
        when (shape) {
            Shape.ROW -> mapOf(
                WidgetKey.LIKE to Area(right - 2 * KEY, top, right - KEY, bottom),
                WidgetKey.PLAY to Area(right - KEY, top, right, bottom),
            )
            Shape.STACK -> mapOf(
                WidgetKey.PLAY to Area(right - KEY, top, right, middle),
                WidgetKey.LIKE to Area(right - KEY, middle, right, bottom),
            )
            Shape.TRIO -> mapOf(
                WidgetKey.PLAY to Area(right - 2 * KEY, top, right - KEY, bottom),
                WidgetKey.LIKE to Area(right - KEY, top, right, middle),
                WidgetKey.DISLIKE to Area(right - KEY, middle, right, bottom),
            )
            Shape.WINDOW -> {
                val third = (right - EDGE) / 3
                WidgetKey.entries.withIndex().associate { (i, key) -> key to Area(EDGE + i * third, bottom - KEY, EDGE + (i + 1) * third, bottom) }
            }
        }
    }
    val glass = if (window) Area(EDGE, top, width - EDGE, bottom - KEY - 2f)
    else Area(EDGE, top, keys.values.minOf { it.left } - 2f, bottom)

    /** The cover stands on the glass, and leaves when the song's name would lose its room. */
    fun cover(withList: Boolean): Float {
        val room = glass.bottom - glass.top - 2 * PAD
        val wide = glass.right - glass.left
        val side = if (!tall) room else if (withList) min(room * 0.4f, 130f) else room - NAMES
        return minOf(side, wide * if (tall) 0.55f else 0.42f, wide - 3 * PAD - 66f).let { if (it < 30f) 0f else it }
    }

    /** High enough for the names to run under the cover, across the whole glass. */
    val tall = glass.bottom - glass.top >= 150f

    /** Room for the last songs, two at least, under a cover of a decent size. */
    val listFits = glass.bottom - glass.top >= 225f

    companion object {
        const val EDGE = 5f
        const val KEY = 48f
        const val PAD = 9f
        const val TITLE_BAR = 20f
        /** The two dotted lines under the cover of a tall widget. */
        const val NAMES = 62f
    }
}

/** Draws the widget with the same colours, bevels, dots and glass as the app's player. */
internal class VfdWidgetPainter(context: Context) : WidgetPainter(context) {
    private val dots: Typeface = ResourcesCompat.getFont(context, R.font.ark_pixel_12_ja) ?: face

    override fun Canvas.draw(look: WidgetLook, width: Float, height: Float) = draw(look, WidgetPlan(width, height))

    private fun Canvas.draw(look: WidgetLook, plan: WidgetPlan) {
        val p = look.palette
        box(0f, 0f, plan.width, plan.height, p.face)
        bevel(0f, 0f, plan.width, plan.height, p.faceLit, p.darkEdge, p.highlight, p.shadow)
        if (plan.window) {
            titleBar(plan.width, WidgetPlan.TITLE_BAR - 1f, p)
        }
        glass(look, plan)
        plan.keys.forEach { (key, at) -> litKey(key, at, look) }
    }

    private fun Canvas.glass(look: WidgetLook, plan: WidgetPlan) {
        val p = look.palette
        val at = plan.glass
        val wide = ((at.right - at.left) * unit).roundToInt()
        val high = ((at.bottom - at.top) * unit).roundToInt()
        val light = GlassLight(wide, high, max(1, (6 * unit).roundToInt()))
        box(at.left, at.top, at.right, at.bottom, p.glass)

        val recent = if (plan.listFits) look.recent else emptyList()
        val cover = plan.cover(recent.isNotEmpty())
        val left = at.left + WidgetPlan.PAD
        val right = at.right - WidgetPlan.PAD
        val bottom = at.bottom - WidgetPlan.PAD
        // Without a list, what is left of a tall glass goes half above, half below.
        val top = at.top + WidgetPlan.PAD + if (plan.tall && recent.isEmpty()) max(0f, (bottom - at.top - WidgetPlan.PAD - cover - WidgetPlan.NAMES) / 2) else 0f
        if (cover > 0f) look.cover?.let { picture(it, left, if (plan.tall) top else (top + bottom - cover) / 2, cover, at, light) }
        val side = if (cover > 0f) left + cover + 9f else left

        val artist = look.artist.ifEmpty { "Yumi Co. Radio" }
        val title = look.title.ifEmpty { context.getString(if (look.on) R.string.media_live_title else R.string.widget_off) }
        if (!plan.tall) {
            // State, artist, title, programme: as many as the height holds.
            val room = bottom - top
            val program = look.program?.takeIf { room >= 76f }
            val small = if (room >= 52f) 13f else 0f
            val names = room - small * if (program != null) 2 else 1
            val first = min(names * 0.54f, 34f)
            val second = min(names * 0.46f, 28f)
            var y = top + (room - small * (if (program != null) 2 else 1) - first - second) / 2
            if (small > 0f) { state(look, side, y + small / 2, right); y += small }
            val size = dotted(artist, side, y, right, first, p.lcdText, p, at, light); y += first
            dotted(title, side, y, right, min(second, size), p.lcdAccent, p, at, light, second); y += second
            program?.let { onAir(it, side, y + small / 2, right, p) }
        } else {
            // Beside a small cover there is room for one fact; the bitrate then joins the state.
            val both = cover >= 76f
            state(look, side, top + 6f, right, bitrate = !both)
            val facts = listOfNotNull(("BITRATE" to "${look.bitrate}K").takeIf { both }, look.program?.let { "ON AIR" to it })
            val step = ((cover - 14f) / max(1, facts.size)).coerceAtMost(40f)
            facts.forEachIndexed { i, (name, value) ->
                val y = top + 14f + i * step
                write(name, side, y + step * 0.32f, right, 11f, p.lcdText)
                write(value, side, y + step * 0.32f + 14f, right, 13f, p.lcdAccent, bold = true)
            }
            val names = top + cover + 6f
            val size = dotted(artist, left, names, right, 32f, p.lcdText, p, at, light)
            dotted(title, left, names + 32f, right, min(24f, size), p.lcdAccent, p, at, light, 24f)
            var y = names + 32f + 24f + 8f
            if (recent.isNotEmpty() && y + 30f <= bottom) {
                box(left, y, right, y + 1f, p.lcdText.copy(alpha = 0.25f))
                y += 11f
                write("LAST PLAYED", left, y, right, 11f, p.lcdAccent)
                val rows = ((bottom - y - 7f) / 15f).toInt().coerceAtMost(recent.size)
                val step = ((bottom - y - 7f) / max(1, rows)).coerceAtMost(20f)
                repeat(rows) { i ->
                    val song = recent[i]
                    write(listOf(song.artist, song.title).filter(String::isNotBlank).joinToString(" - "), left, y + step * (i + 1), right, 12f, p.lcdText, glow = false)
                }
            }
        }

        light.finish(0.55f)
        save()
        translate(at.left, at.top)
        scale(1 / unit, 1 / unit)
        if (plan.window) CanvasDrawScope().draw(
            Density(unit), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(this), Size(wide.toFloat(), high.toFloat()),
        ) { drawGlass(light) }
        else { clipRect(0, 0, wide, high); light.draw(this) }
        restore()
        if (!plan.window) bevel(at.left, at.top, at.right, at.bottom, p.darkEdge, p.highlight, p.shadow, p.faceLit)
    }

    private fun Canvas.onAir(program: String, x: Float, y: Float, right: Float, p: Win98Palette) {
        val wide = write("ON AIR", x, y, right, 11f, p.lcdAccent)
        write(program, x + wide + 7f, y, right, 11f, p.lcdText)
    }

    private fun Canvas.picture(cover: Bitmap, x: Float, y: Float, side: Float, glass: Area, light: GlassLight) {
        drawBitmap(cover, Rect(0, 0, cover.width, cover.height), RectF(x, y, x + side, y + side), Paint(Paint.FILTER_BITMAP_FLAG))
        // Its edges light the glass around it, as in the player.
        val colours = averageColours(cover.toDrawable(context.resources)) ?: return
        val part = side / 4 * unit
        val left = (x - glass.left) * unit
        val top = (y - glass.top) * unit
        val out = 3 * unit
        for (i in 0..3) {
            val along = (i + 0.5f) * part
            light.add(left + along, top - out, colours[i], part * part * 0.3f)
            light.add(left + along, top + side * unit + out, colours[12 + i], part * part * 0.3f)
            light.add(left - out, top + along, colours[i * 4], part * part * 0.3f)
            light.add(left + side * unit + out, top + along, colours[i * 4 + 3], part * part * 0.3f)
        }
    }

    /**
     * A line in lit dots up to [high] dp, in the middle of [room]; a long one is written smaller. Below the
     * size where dots still shine, it is plain lettering. Returns the height used.
     */
    private fun Canvas.dotted(
        line: String, x: Float, y: Float, right: Float, high: Float, colour: Color, p: Win98Palette, glass: Area, light: GlassLight, room: Float = high,
    ): Float {
        val wide = ((right - x) * unit).toInt()
        val pen = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = dots; textSize = 12f }
        val largest = (high * unit / DotLine.ROWS).toInt()
        val smallest = max(2, (1.3f * unit).roundToInt())
        val pitch = (largest downTo smallest).firstOrNull { pen.measureText(line) < wide / it - 1 }
        if (pitch == null) {
            val size = min(high * 0.72f, 14f)
            write(line, x, y + room / 2, right, size, colour, bold = true)
            return size / 0.72f
        }
        val dotLine = DotLine(wide, pitch * DotLine.ROWS, colour.toArgb(), p.glass.toArgb(), dots)
        dotLine.show(line, atOnce = true)
        dotLine.step(0f, trails = false)
        val px = (x * unit).roundToInt()
        val py = ((y + room / 2) * unit - pitch * DotLine.ROWS / 2f).roundToInt()
        save()
        scale(1 / unit, 1 / unit)
        dotLine.grid.draw(this, px, py)
        restore()
        dotLine.grid.shine(light, px - glass.left * unit, py - glass.top * unit, 0.8f)
        return pitch * DotLine.ROWS / unit + 0.1f
    }
}
