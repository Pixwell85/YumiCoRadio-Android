// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import net.yumicoradio.android.R
import kotlin.math.min

/** The third widget: the app's mini player under a title bar. It grows in width only. */
class MiniWidget : RadioWidget()

internal class MiniWidgetPainter(context: Context) : WidgetPainter(context) {

    override fun Canvas.draw(look: WidgetLook, width: Float, height: Float) {
        val plan = ClassicPlan(width, height, mini = true)
        val p = look.palette
        box(0f, 0f, width, height, p.face)
        bevel(0f, 0f, width, height, p.faceLit, p.darkEdge, p.highlight, p.shadow)
        if (plan.titled) titleBar(width, ClassicPlan.TITLE_BAR, p)

        val at = plan.fields
        if (plan.cover > 0f) {
            val left = plan.body.left
            val top = (at.top + at.bottom - plan.cover) / 2
            val right = left + plan.cover
            val bottom = top + plan.cover
            look.cover?.let {
                drawBitmap(it, Rect(0, 0, it.width, it.height), RectF(left + 2, top + 2, right - 2, bottom - 2), Paint(Paint.FILTER_BITMAP_FLAG))
            }
            bevel(left, top, right, bottom, p.darkEdge, p.highlight, p.shadow, p.faceLit)
        }

        box(at.left, at.top, at.right, at.bottom, p.glass)
        val left = at.left + 8f
        val right = at.right - 7f
        val three = at.bottom - at.top >= 50f
        // The lettering follows the height a launcher gives to its row, where the glass is wide enough for it.
        val size = min((at.bottom - at.top) / 59f, (right - left) / 110f).coerceIn(1f, 1.35f)
        val step = 15.5f * size
        var y = (at.top + at.bottom - step * if (three) 2 else 1) / 2
        write(look.artist.ifEmpty { "Yumi Co. Radio" }, left, y, right, 13f * size, p.lcdText, bold = true)
        y += step
        write(look.title.ifEmpty { context.getString(if (look.on) R.string.media_live_title else R.string.widget_off) }, left, y, right, 12f * size, p.lcdAccent)
        if (three) state(look, left, y + step, right)
        // The faint lines of the app's small displays.
        var line = at.top + 2f
        while (line < at.bottom - 2f) { box(at.left + 2f, line, at.right - 2f, line + 1f, SCANLINE); line += 3f }
        bevel(at.left, at.top, at.right, at.bottom, p.darkEdge, p.highlight, p.shadow, p.faceLit)

        plan.keys.forEach { (key, area) -> litKey(key, area, look) }
    }

    private companion object { val SCANLINE = Color(0x0800FF80) }
}
