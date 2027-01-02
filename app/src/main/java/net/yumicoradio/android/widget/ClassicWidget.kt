// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextUtils
import androidx.compose.ui.graphics.toArgb
import net.yumicoradio.android.R
import net.yumicoradio.android.ui.theme.Win98Palette
import kotlin.math.max
import kotlin.math.min

/** The second widget: a plain Windows 9x window, after the CD Player that came with Windows. */
class ClassicWidget : RadioWidget()

/**
 * Where things stand in the classic window. The layouts `widget_classic_low` and `widget_classic` follow it.
 * The [mini] player keeps the low one at any height.
 */
internal data class ClassicPlan(val width: Float, val height: Float, val mini: Boolean = false) {
    /** High enough for the named fields, a row of buttons and the status bar. */
    val full = !mini && height >= 140f
    /** Too low a widget, as one row of a phone held sideways, gives its title bar up. */
    val titled = height >= 66f
    val top = if (titled) TOP else EDGE
    val keys: Map<WidgetKey, Area> = run {
        val right = width - EDGE
        if (full) {
            val third = (right - EDGE) / 3
            val bottom = height - STATUS
            WidgetKey.entries.withIndex().associate { (i, key) -> key to Area(EDGE + i * third, bottom - KEY_ROW, EDGE + (i + 1) * third, bottom) }
        } else {
            val shown = if (width >= 310f) WidgetKey.entries else listOf(WidgetKey.LIKE, WidgetKey.PLAY)
            shown.withIndex().associate { (i, key) -> (right - (shown.size - i) * KEY).let { key to Area(it, top, it + KEY, height - EDGE) } }
        }
    }
    val body = if (full) Area(EDGE + 2f, TOP + 2f, width - EDGE - 2f, height - STATUS - KEY_ROW - 4f)
    else Area(EDGE, top, keys.values.minOf { it.left } - 2f, height - EDGE)

    /** Room for the list of the last songs under the cover and the fields. */
    val listFits = full && body.bottom - body.top >= 134f
    private val upper = (body.bottom - body.top).let { if (listFits) (it * 0.42f).coerceIn(72f, 120f) else it }
    val listTop = body.top + upper + 6f

    /** The cover shrinks, then leaves, so that the song's name keeps its room. */
    val cover = (body.right - body.left).let { wide ->
        min(upper, if (full) min(wide * 0.42f, wide - 92f) else wide - if (mini) 113f else 93f).let { if (it < 34f) 0f else it }
    }
    val fields = Area(body.left + if (cover > 0f) cover + (if (full) 8f else 3f) else 0f, body.top, body.right, body.top + upper)

    companion object {
        const val EDGE = 5f
        const val TITLE_BAR = 18f
        /** Under the title bar. */
        const val TOP = 24f
        const val KEY = 44f
        const val KEY_ROW = 40f
        /** The status bar and the frame under it. */
        const val STATUS = 24f
    }
}

internal class ClassicWidgetPainter(context: Context) : WidgetPainter(context) {

    override fun Canvas.draw(look: WidgetLook, width: Float, height: Float) {
        val plan = ClassicPlan(width, height)
        val p = look.palette
        box(0f, 0f, width, height, p.face)
        bevel(0f, 0f, width, height, p.faceLit, p.darkEdge, p.highlight, p.shadow)
        if (plan.titled) {
            titleBar(width, ClassicPlan.TITLE_BAR, p, end = width - 60f)
            captionButtons(width - 5f, p)
        }

        if (plan.cover > 0f) {
            val top = (plan.fields.top + plan.fields.bottom - plan.cover) / 2
            val at = Area(plan.body.left, top, plan.body.left + plan.cover, top + plan.cover)
            look.cover?.let {
                drawBitmap(it, Rect(0, 0, it.width, it.height), RectF(at.left + 2, at.top + 2, at.right - 2, at.bottom - 2), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            sunken(at, p)
        }
        val artist = look.artist.ifEmpty { "Yumi Co. Radio" }
        val title = look.title.ifEmpty { context.getString(if (look.on) R.string.media_live_title else R.string.widget_off) }
        if (plan.full) {
            fields(plan, listOf(R.string.tag_artist to artist, R.string.tag_title to title), p)
            if (plan.listFits) list(Area(plan.body.left, plan.listTop, plan.body.right, plan.body.bottom), look)
            statusBar(plan, look)
        } else {
            well(plan.fields, p)
            val lines = ((plan.fields.bottom - plan.fields.top - 6f) / 14f).toInt().coerceIn(2, 4)
            paragraph(artist, title, plan.fields, lines, p)
        }
        plan.keys.forEach { (key, at) -> key(key, at, look) }
    }

    /** Minimize, maximize and close. Like the rest of the window, they open the app. */
    private fun Canvas.captionButtons(right: Float, p: Win98Palette) {
        val top = 5f
        fun button(x: Float) { box(x, top, x + 16f, top + 14f, p.face); bevel(x, top, x + 16f, top + 14f, p.highlight, p.darkEdge, p.faceLit, p.shadow) }
        val close = right - 16f
        val zoom = close - 18f
        val low = zoom - 16f
        button(low); button(zoom); button(close)
        box(low + 4, top + 9, low + 10, top + 11, p.ink)
        box(zoom + 3, top + 2, zoom + 12, top + 4, p.ink)
        box(zoom + 3, top + 2, zoom + 4, top + 11, p.ink); box(zoom + 11, top + 2, zoom + 12, top + 11, p.ink); box(zoom + 3, top + 10, zoom + 12, top + 11, p.ink)
        // In steps of one, as the original's bitmap.
        for (i in 0..6) {
            box(close + 4 + i, top + 3 + i, close + 6 + i, top + 4 + i, p.ink)
            box(close + 10 - i, top + 3 + i, close + 12 - i, top + 4 + i, p.ink)
        }
    }

    /** Named boxes: the name above its box when there is height for it, before it otherwise. */
    private fun Canvas.fields(plan: ClassicPlan, rows: List<Pair<Int, String>>, p: Win98Palette) {
        val at = plan.fields
        val names = rows.map { context.getString(it.first) + ":" }
        text.textSize = 11f
        text.isFakeBoldText = false
        val widest = names.maxOf { text.measureText(it) } + 6f
        val above = at.bottom - at.top >= 70f
        val before = !above && at.right - at.left - widest >= 90f
        val step = min((at.bottom - at.top) / rows.size, if (above) 42f else 26f)
        var y = (at.top + at.bottom - step * rows.size) / 2
        rows.forEachIndexed { i, (_, value) ->
            val high = if (above) 14f else 0f
            if (above) write(names[i], at.left, y + 7f, at.right, 11f, p.ink, glow = false)
            if (before) write(names[i], at.left, y + step / 2, at.right, 11f, p.ink, glow = false)
            val left = at.left + if (before) widest else 0f
            val box = (step - high - 2f).coerceAtMost(22f)
            val top = if (above) y + high else y + (step - box) / 2
            well(Area(left, top, at.right, top + box), p)
            write(value, left + 6f, top + box / 2, at.right - 5f, 12f, p.ink, bold = i == 0, glow = false)
            y += step
        }
    }

    /** A list with its column heads; rows are empty while the radio is off. */
    private fun Canvas.list(at: Area, look: WidgetLook) {
        val p = look.palette
        well(at, p)
        val top = at.top + 2f
        val split = at.left + (at.right - at.left) * 0.4f
        for ((l, r, name) in listOf(Triple(at.left + 2f, split, R.string.tag_artist), Triple(split, at.right - 2f, R.string.tag_title))) {
            box(l, top, r, top + 17f, p.face)
            bevel(l, top, r, top + 17f, p.highlight, p.darkEdge, p.faceLit, p.shadow)
            write(context.getString(name), l + 6f, top + 8.5f, r - 4f, 11f, p.ink, glow = false)
        }
        val rows = ((at.bottom - top - 21f) / 15f).toInt()
        look.recent.take(rows).forEachIndexed { i, song ->
            val y = top + 19f + 15f * i + 8f
            write(song.artist, at.left + 8f, y, split - 4f, 12f, p.ink, glow = false)
            write(song.title, split + 6f, y, at.right - 5f, 12f, p.ink, glow = false)
        }
    }

    private fun Canvas.statusBar(plan: ClassicPlan, look: WidgetLook) {
        val p = look.palette
        val top = plan.height - ClassicPlan.STATUS + 3f
        val bottom = plan.height - 4f
        text.textSize = 11f
        text.isFakeBoldText = false
        var right = plan.width - 4f
        fun panel(left: Float, words: String) {
            bevelOnce(left, top, right, bottom, p)
            write(words, left + 5f, (top + bottom) / 2, right - 4f, 11f, p.ink, glow = false)
            right = left - 2f
        }
        // The size grip stands in the last panel.
        val grip = 12f
        val rate = "${look.bitrate} kbps"
        panel(right - text.measureText(rate) - 11f - grip, rate)
        for (i in 0..2) for (d in 0..(2 + 3 * i)) {
            box(plan.width - 6f - d, bottom - 2f - (2 + 3 * i - d), plan.width - 5f - d, bottom - 1f - (2 + 3 * i - d), p.shadow)
        }
        look.program?.let { val wide = text.measureText(it) + 11f; if (right - wide > 74f) panel(right - wide, it) }
        panel(4f, context.getString(if (look.on) R.string.widget_playing else R.string.widget_off))
    }

    /** The artist, then the title over what is left of [lines]. */
    private fun Canvas.paragraph(artist: String, title: String, at: Area, lines: Int, p: Win98Palette) {
        val left = at.left + 6f
        val wide = at.right - 5f - left
        text.clearShadowLayer()
        text.textSize = 12f
        text.color = p.ink.toArgb()
        text.isFakeBoldText = false
        // Laid out in whole pixels, then drawn at the scale of the canvas.
        val layout = StaticLayout.Builder.obtain(title, 0, title.length, text, max(1, wide.toInt()))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(lines - 1).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
        val high = 15f + layout.height
        val top = (at.top + at.bottom - high) / 2
        write(artist, left, top + 7f, at.right - 5f, 12f, p.ink, bold = true, glow = false)
        text.isFakeBoldText = false
        save()
        translate(left, top + 15f)
        layout.draw(this)
        restore()
    }

    /** A vote that holds keeps its button down, as a toolbar's. */
    private fun Canvas.key(key: WidgetKey, at: Area, look: WidgetLook) {
        val p = look.palette
        val x0 = at.left + 1f; val y0 = at.top + 1f; val x1 = at.right - 1f; val y1 = at.bottom - 1f
        val down = key == WidgetKey.LIKE && look.liked || key == WidgetKey.DISLIKE && look.disliked
        box(x0, y0, x1, y1, if (down) p.faceLit else p.face)
        if (down) bevel(x0, y0, x1, y1, p.darkEdge, p.highlight, p.shadow, p.faceLit)
        else bevel(x0, y0, x1, y1, p.highlight, p.darkEdge, p.faceLit, p.shadow)
        val shift = if (down) 1f else 0f
        val y = (y0 + y1) / 2 + shift
        val middle = (x0 + x1) / 2 + shift
        if (key != WidgetKey.PLAY || x1 - x0 < 76f) return glyph(key, middle, y, look)
        val name = context.getString(if (look.on) R.string.player_stop else R.string.player_play)
        text.textSize = 12f
        text.isFakeBoldText = false
        val wide = min(text.measureText(name), x1 - x0 - 34f)
        val left = middle - (wide + 22f) / 2
        glyph(key, left + 7f, y, look)
        write(name, left + 22f, y, left + 23f + wide, 12f, p.ink, glow = false)
    }

    private fun Canvas.well(at: Area, p: Win98Palette) {
        box(at.left, at.top, at.right, at.bottom, p.sunken)
        sunken(at, p)
    }

    private fun Canvas.sunken(at: Area, p: Win98Palette) = bevel(at.left, at.top, at.right, at.bottom, p.shadow, p.highlight, p.darkEdge, p.faceLit)

    /** The single thin ring of a status bar's panel. */
    private fun Canvas.bevelOnce(l: Float, t: Float, r: Float, b: Float, p: Win98Palette) {
        box(l, t, r, t + 1, p.shadow); box(l, t, l + 1, b, p.shadow)
        box(l, b - 1, r, b, p.highlight); box(r - 1, t, r, b, p.highlight)
    }
}
