// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AppThemeTest {
    private fun parse(theme: String? = null, colours: String? = null, desktop: String? = null, wasDark: Boolean = false) =
        ThemeChoice.parse(theme, colours, desktop, wasDark)

    private fun assertReadable(text: Color, ground: Color, least: Float, what: String) =
        Win98Palette.contrast(text, ground).let { assertTrue(it >= least, "$what: $it") }

    @Test
    fun `the old dark mode box decides only until a theme is chosen`() {
        assertEquals(AppTheme.OS99, parse().theme)
        assertEquals(AppTheme.OS99_DARK, parse(wasDark = true).theme)
        assertEquals(AppTheme.OS99, parse(theme = "theme19", wasDark = true).theme)
        assertEquals(DesktopBackground.solid(Color.Red), parse(desktop = "#FF0000", wasDark = true).desktop)
    }

    @Test
    fun `a choice survives storage`() {
        val choice = ThemeChoice(
            AppTheme.NT1_DARK, mapOf(ThemeColour.GLASS to Color(0xFF123456), ThemeColour.LED to Color(0xFF00FF7F)),
            DesktopBackground(Color.Black, Color.White),
        )
        assertEquals(choice, parse(choice.theme.id, choice.encodeColours(), choice.desktop?.encode()))
        assertEquals(ThemeChoice(), parse("theme19", ThemeChoice().encodeColours()))
    }

    @Test
    fun `damaged or unknown values are left out`() {
        val choice = parse("theme999", "glass=#12;nope=#112233;=;led=#00FF00;;window", "#zz")
        assertEquals(ThemeChoice(AppTheme.DEFAULT, mapOf(ThemeColour.LED to Color(0xFF00FF00))), choice)
    }

    @Test
    fun `ids are unique`() {
        assertEquals(AppTheme.entries.size, AppTheme.entries.map { it.id }.toSet().size)
        assertEquals(ThemeColour.entries.size, ThemeColour.entries.map { it.id }.toSet().size)
    }

    @Test
    fun `every theme can be read`() {
        for (theme in AppTheme.entries) {
            val p = theme.palette()
            assertReadable(p.ink, p.face, 4.5f, "$theme text")
            assertReadable(p.ink, p.sunken, 4.5f, "$theme text in a well")
            assertReadable(p.inkDim, p.face, 4.5f, "$theme secondary text")
            assertReadable(p.link, p.face, 3f, "$theme link")
            assertReadable(p.link, p.sunken, 4.5f, "$theme link in a well")
            assertReadable(p.lcdText, p.glass, 3f, "$theme display")
            assertReadable(p.lcdAccent, p.glass, 4.5f, "$theme display title")
        }
    }

    /** Whatever single background is picked, the text nobody chose stays readable. */
    @Test
    fun `text follows a background picked by hand`() {
        for (theme in AppTheme.entries) for (c in DesktopBackground.Win9xColours) {
            val window = theme.palette(mapOf(ThemeColour.WINDOW to c))
            assertReadable(window.ink, window.face, 3.9f, "$theme on $c")
            assertReadable(window.ink, window.sunken, 4.5f, "$theme in a well of $c")
            val title = theme.palette(mapOf(ThemeColour.TITLE_LEFT to c))
            assertReadable(title.titlebarText, title.titlebarStops.first(), 4.5f, "$theme title on $c")
            val glass = theme.palette(mapOf(ThemeColour.GLASS to c))
            for (role in listOf(glass.lcdText, glass.lcdAccent, glass.lcdPeak)) assertReadable(role, c, 3f, "$theme display on $c")
        }
    }

    /** White text over a light window would vanish in its white wells: they turn dark instead. */
    @Test
    fun `wells follow a text colour picked by hand`() {
        for (ink in listOf(Color.White, Color.Black, Color.Red, Color.Yellow, Color.Blue)) for (theme in AppTheme.entries) {
            val p = theme.palette(mapOf(ThemeColour.WINDOW_TEXT to ink))
            assertReadable(ink, p.sunken, 3.9f, "$theme $ink")
            assertEquals(Win98Palette.luminance(p.sunken) < 100, p.isDark)
        }
    }

    @Test
    fun `one changed end makes a plain two colour title bar`() {
        val p = AppTheme.OS99_DARK.palette(mapOf(ThemeColour.TITLE_LEFT to Color.Red))
        assertEquals(listOf(Color.Red, Color(0xFFA6CAF0)), p.titlebarStops)
        assertEquals(3, AppTheme.OS99_DARK.palette().titlebarStops.size)
    }

    @Test
    fun `a theme code brings back the same look and refuses anything else`() {
        val choice = ThemeChoice(AppTheme.OS96, mapOf(ThemeColour.PEAK to Color(0xFFABCDEF)), DesktopBackground.solid(Color.Blue))
        assertEquals(choice, ThemeChoice.fromCode("  ${choice.code()}\n"))
        assertEquals(ThemeChoice(), ThemeChoice.fromCode(ThemeChoice().code()))
        for (bad in listOf("", "hello", "YUMI1|theme999||", "YUMI2|theme19||", "YUMI1|theme19|", "YUMI1|theme19||" + "x".repeat(500))) {
            assertEquals(null, ThemeChoice.fromCode(bad), bad)
        }
    }

    @Test
    fun `saved themes survive storage, and the same name is replaced`() {
        val red = ThemeChoice(colours = mapOf(ThemeColour.LED to Color.Red))
        var list = SavedTheme.add(emptyList(), "  Mon\tth\u00e8me | n\u00b01\n ", red)
        list = SavedTheme.add(list, "Autre", ThemeChoice(AppTheme.NT1))
        assertEquals(listOf("Month\u00e8me | n\u00b01", "Autre"), list.map { it.name })
        assertEquals(list, SavedTheme.parse(SavedTheme.encode(list)))
        list = SavedTheme.add(list, "AUTRE", red)
        assertEquals(listOf("Month\u00e8me | n\u00b01", "AUTRE"), list.map { it.name })
        assertEquals(list, SavedTheme.add(list, "   ", red))
        assertEquals(emptyList(), SavedTheme.parse("rubbish\nYUMI1|theme19||\t "))
    }
}
