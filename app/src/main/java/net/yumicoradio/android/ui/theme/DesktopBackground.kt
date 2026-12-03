// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * The user's own desktop colour behind the windows: one colour, or a top-to-bottom gradient.
 * Absent (null) means "follow the theme", which is what a new install gets.
 *
 * Stored as text so the preference stays readable: `#RRGGBB` or `#RRGGBB,#RRGGBB`.
 */
data class DesktopBackground(val top: Color, val bottom: Color, val isGradient: Boolean = true) {

    fun encode(): String = if (isGradient) "${hex(top)},${hex(bottom)}" else hex(top)

    companion object {
        fun solid(c: Color) = DesktopBackground(c, c, isGradient = false)

        /** Null for "theme default" and for anything malformed, so a bad value can never blank the app. */
        fun parse(raw: String?): DesktopBackground? {
            val parts = raw?.split(',')?.map { parseHex(it.trim()) ?: return null } ?: return null
            return when (parts.size) {
                1 -> solid(parts[0])
                2 -> DesktopBackground(parts[0], parts[1])
                else -> null
            }
        }

        /** `#RRGGBB` or `RRGGBB`, case-insensitive; null otherwise. */
        fun parseHex(s: String): Color? {
            val h = s.removePrefix("#")
            if (h.length != 6 || h.any { it.lowercaseChar() !in "0123456789abcdef" }) return null
            return Color(0xFF000000 or h.toLong(16))
        }

        fun hex(c: Color): String = "#%02X%02X%02X".format(
            (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt(),
        )

        /** The 16 colours of the Windows 9x display settings grid, in its order. */
        val Win9xColours: List<Color> = listOf(
            0x000000, 0x800000, 0x008000, 0x808000, 0x000080, 0x800080, 0x008080, 0xC0C0C0,
            0x808080, 0xFF0000, 0x00FF00, 0xFFFF00, 0x0000FF, 0xFF00FF, 0x00FFFF, 0xFFFFFF,
        ).map { Color(0xFF000000 or it.toLong()) }
    }
}
