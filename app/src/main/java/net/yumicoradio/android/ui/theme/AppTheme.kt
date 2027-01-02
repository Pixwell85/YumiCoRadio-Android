// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.theme

import androidx.compose.ui.graphics.Color

private fun rgb(hex: Long) = Color(0xFF000000 or hex)
private fun rgbs(vararg hex: Long) = hex.map(::rgb)

/**
 * The website's Star OS themes (`js/themes.js`), under the site's own ids and names. Each window
 * colour is the theme's `defaultWcPreset`, and [Win98Palette.from] derives the rest from it.
 */
enum class AppTheme(
    val id: String,
    val label: String,
    internal val window: Color,
    internal val ink: Color,
    internal val titlebar: List<Color>,
    internal val desktop: List<Color>,
    internal val link: Color = Win98Palette.LINK,
    internal val readout: Color = Win98Palette.READOUT,
    internal val accent: Color = Win98Palette.AMBER,
    private val inkDim: Color? = null,
    private val error: Color? = null,
) {
    OS99(
        "theme19", "Star OS 99", rgb(0xD4D0C8), Color.Black, rgbs(0x0A246A, 0xA6CAF0), rgbs(0x3A6EA5),
        inkDim = rgb(0x55525A), error = rgb(0x7A0000),
    ),
    OS99_DARK(
        "theme22", "Star OS 99 Dark", rgb(0x2D2D2D), rgb(0xE0E0E0), rgbs(0x000000, 0x0A246A, 0xA6CAF0), rgbs(0x020C1A),
        link = rgb(0xA6CAF0), inkDim = rgb(0x9A9A9A), error = rgb(0xFF6B6B),
    ),
    NT2("theme23", "Star OS NT v2", rgb(0xD4D0C8), Color.Black, rgbs(0x0A246A, 0xB8A6F0), rgbs(0x2F5F8F)),
    NT2_DARK(
        "theme25", "Star OS NT v2 Dark", rgb(0x2E2848), rgb(0xE6E0F8), rgbs(0x0A0620, 0x3A2A8A, 0xB8A6F0), rgbs(0x0E0A24),
        link = rgb(0xC4B4FF), readout = rgb(0xB196FF), accent = rgb(0x6FE6FF),
    ),
    NT1(
        "theme24", "Star OS NT v1", rgb(0xE3E6EC), Color.Black, rgbs(0x2B4C9A, 0x7FA8E0), rgbs(0x5A8DC8),
        readout = rgb(0xEAF5FF), accent = rgb(0xFFA52E),
    ),
    NT1_DARK(
        "theme26", "Star OS NT v1 Dark", rgb(0x1F2C48), rgb(0xDCE8F8), rgbs(0x0A1836, 0x2B4C9A, 0x7FA8E0), rgbs(0x08142A),
        link = rgb(0x9FD0FF), readout = rgb(0x5CB8FF), accent = rgb(0x62F0FF),
    ),
    OS99_BETA(
        "theme20", "Star OS 99 Beta", rgb(0x2D2D2D), rgb(0xE0E0E0), rgbs(0x000000, 0xFFCC00, 0x000000), rgbs(0x000000),
        link = rgb(0xFFD700), readout = rgb(0xFFD700), accent = rgb(0xFF8800),
    ),
    OS97_27(
        "theme6", "Star OS 97 SE 2.7", rgb(0xC0C0C0), Color.Black, rgbs(0x000000, 0x4B0082, 0xFF6347), rgbs(0x000000, 0x4B0082, 0xFF6347),
        readout = rgb(0xFFD700), accent = rgb(0xFF6347),
    ),
    OS97_25(
        "theme1", "Star OS 97 SE 2.5", rgb(0xC0C0C0), Color.Black, rgbs(0x00D9FF, 0xFF4DFF, 0xFF8000, 0xFFD000), rgbs(0x0168B2, 0xF24A12),
        readout = rgb(0xFFD000), accent = rgb(0x00D9FF),
    ),
    OS97(
        "theme9", "Star OS 97", rgb(0xC0C0C0), Color.Black, rgbs(0x000080, 0x1084D0, 0x00E5FF), rgbs(0x1E3C72),
        readout = rgb(0x00FFFF), accent = rgb(0xFF6600),
    ),
    OS96(
        "theme21", "Star OS 96", rgb(0x708090), Color.Black, rgbs(0x350080, 0x708090), rgbs(0x0A0A1A, 0x1A0A2E),
        readout = rgb(0xB300FF), accent = rgb(0x00FFFF),
    );

    /** This theme with the user's own [colours] and desktop over it. */
    fun palette(colours: Map<ThemeColour, Color> = emptyMap(), background: DesktopBackground? = null): Win98Palette {
        val face = colours[ThemeColour.WINDOW]
        val text = colours[ThemeColour.WINDOW_TEXT]
        val own = face == null && text == null
        val left = colours[ThemeColour.TITLE_LEFT]
        val right = colours[ThemeColour.TITLE_RIGHT]
        val title = if (left == null && right == null) titlebar else listOf(left ?: titlebar.first(), right ?: titlebar.last())
        val glass = colours[ThemeColour.GLASS] ?: Win98Palette.GLASS
        // A colour the user did not choose gives way when their own background would hide it.
        fun onGlass(role: ThemeColour, default: Color) = colours[role]
            ?: default.takeIf { ThemeColour.GLASS !in colours || Win98Palette.contrast(it, glass) >= 3f }
            ?: Win98Palette.inkOn(glass)
        return Win98Palette.from(
            seed = face ?: window,
            ink = text ?: ink.takeIf { face == null },
            titlebarStops = title,
            desktopStops = background?.let { listOf(it.top, it.bottom) } ?: desktop,
            link = link,
            inkDim = inkDim.takeIf { own },
            error = error.takeIf { own },
            // The title is written over the left end.
            titlebarText = colours[ThemeColour.TITLE_TEXT] ?: if (left == null) Color.White else Win98Palette.inkOn(left),
            lcdText = onGlass(ThemeColour.READOUT, readout),
            lcdAccent = onGlass(ThemeColour.ACCENT, accent),
            lcdPeak = onGlass(ThemeColour.PEAK, Win98Palette.PEAK),
            glass = glass,
            ledOn = colours[ThemeColour.LED] ?: accent,
        )
    }

    companion object {
        val DEFAULT = OS99
        val DARK = OS99_DARK
    }
}

/** The colours that can be changed one by one. [id] is what is stored: never rename one. */
enum class ThemeColour(val id: String, private val read: (Win98Palette) -> Color) {
    WINDOW("window", { it.face }),
    WINDOW_TEXT("window_text", { it.ink }),
    TITLE_LEFT("title_left", { it.titlebarStops.first() }),
    TITLE_RIGHT("title_right", { it.titlebarStops.last() }),
    TITLE_TEXT("title_text", { it.titlebarText }),
    GLASS("glass", { it.glass }),
    READOUT("readout", { it.lcdText }),
    ACCENT("accent", { it.lcdAccent }),
    PEAK("peak", { it.lcdPeak }),
    LED("led", { it.ledOn });

    fun of(palette: Win98Palette): Color = read(palette)
}

/** A theme, and what the user changed in it. */
data class ThemeChoice(
    val theme: AppTheme = AppTheme.DEFAULT,
    val colours: Map<ThemeColour, Color> = emptyMap(),
    /** Null for the theme's own. */
    val desktop: DesktopBackground? = null,
) {
    val isCustom: Boolean get() = colours.isNotEmpty() || desktop != null

    fun palette(): Win98Palette = theme.palette(colours, desktop)

    fun encodeColours(): String = colours.entries.joinToString(";") { (role, c) -> "${role.id}=${DesktopBackground.hex(c)}" }

    /** One line to copy and send: paste it into the app on another phone to get the same look. */
    fun code(): String = listOf(CODE, theme.id, encodeColours(), desktop?.encode().orEmpty()).joinToString("|")

    companion object {
        private const val CODE = "YUMI1"

        /** Null unless [text] is a code for a theme this version knows. It may come from anyone: bad colours are left out. */
        fun fromCode(text: String): ThemeChoice? {
            val parts = text.trim().takeIf { it.length <= 400 }?.split('|') ?: return null
            if (parts.size != 4 || parts[0] != CODE || AppTheme.entries.none { it.id == parts[1] }) return null
            return parse(parts[1], parts[2], parts[3], wasDark = false)
        }

        /** [wasDark] is the old "Dark mode" box, which decides until a theme is chosen. Unknown values are left out. */
        fun parse(theme: String?, colours: String?, desktop: String?, wasDark: Boolean) = ThemeChoice(
            theme = AppTheme.entries.firstOrNull { it.id == theme } ?: if (theme == null && wasDark) AppTheme.DARK else AppTheme.DEFAULT,
            colours = colours.orEmpty().split(';').mapNotNull { part ->
                val role = ThemeColour.entries.firstOrNull { it.id == part.substringBefore('=') } ?: return@mapNotNull null
                DesktopBackground.parseHex(part.substringAfter('=', ""))?.let { role to it }
            }.toMap(),
            desktop = DesktopBackground.parse(desktop),
        )
    }
}
