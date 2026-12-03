// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopBackgroundTest {
    @Test fun solid_and_gradient_round_trip() {
        val solid = DesktopBackground.solid(Color(0xFF008080))
        assertEquals("#008080", solid.encode())
        assertEquals(solid, DesktopBackground.parse(solid.encode()))
        assertFalse(solid.isGradient)

        val gradient = DesktopBackground(Color(0xFF000080), Color(0xFF000000))
        assertEquals("#000080,#000000", gradient.encode())
        assertEquals(gradient, DesktopBackground.parse(gradient.encode()))
        assertTrue(gradient.isGradient)
    }

    @Test fun a_gradient_stays_a_gradient_when_its_colours_match() {
        // Choosing Gradient from a black desktop gives black to black: it must still offer two pickers.
        val same = DesktopBackground(Color.Black, Color.Black)
        assertTrue(same.isGradient)
        assertEquals(same, DesktopBackground.parse(same.encode()))
    }

    @Test fun missing_or_malformed_values_follow_the_theme() {
        assertNull(DesktopBackground.parse(null))
        assertNull(DesktopBackground.parse(""))
        assertNull(DesktopBackground.parse("#12345"))
        assertNull(DesktopBackground.parse("#GGGGGG"))
        assertNull(DesktopBackground.parse("#000000,#111111,#222222"))
    }

    @Test fun hex_is_case_insensitive_with_or_without_hash() {
        assertEquals(Color(0xFFAABBCC), DesktopBackground.parseHex("aabbcc"))
        assertEquals(Color(0xFFAABBCC), DesktopBackground.parseHex("#AaBbCc"))
    }

    @Test fun the_grid_is_the_sixteen_win9x_colours() {
        assertEquals(16, DesktopBackground.Win9xColours.toSet().size)
        assertEquals(Color(0xFF008080), DesktopBackground.Win9xColours[6])
    }
}
