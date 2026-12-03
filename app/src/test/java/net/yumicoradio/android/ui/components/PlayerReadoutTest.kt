// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import net.yumicoradio.android.util.TrackTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayerReadoutTest {
    @Test fun seven_segment_digits_light_the_right_segments() {
        assertEquals(0b0111111, SevenSegment.mask('0'))
        assertEquals(0b0000110, SevenSegment.mask('1'))
        assertEquals(0b1111111, SevenSegment.mask('8'))
        // Every digit is distinct, or two numbers would read the same.
        assertEquals(10, ('0'..'9').map { SevenSegment.mask(it) }.toSet().size)
        assertNull(SevenSegment.mask(':'))
        assertNull(SevenSegment.mask('a'))
    }

    @Test fun separators_have_width_and_unknown_characters_none() {
        assertEquals(0.3f, SevenSegment.advance(':'))
        assertEquals(0f, SevenSegment.advance('x'))
    }

    @Test fun indicator_follows_the_player_state() {
        assertEquals(PlayerIndicator.PLAY, playerIndicator(playing = true))
        assertEquals(PlayerIndicator.STOP, playerIndicator(playing = false))
    }

    @Test fun buffering_counts_only_while_playback_is_wanted() {
        assertEquals(true, net.yumicoradio.android.ui.isBuffering(true, androidx.media3.common.Player.STATE_BUFFERING))
        assertEquals(false, net.yumicoradio.android.ui.isBuffering(false, androidx.media3.common.Player.STATE_BUFFERING))
        assertEquals(false, net.yumicoradio.android.ui.isBuffering(true, androidx.media3.common.Player.STATE_READY))
        assertEquals(1_000L, net.yumicoradio.android.ui.BUFFER_HOLD_MS)
    }

    @Test fun vote_led_shows_the_held_side_and_pends_on_the_tapped_one() {
        assertEquals(LedState.LIKE, voteLed(holds = true, liked = true, pending = false))
        assertEquals(LedState.DISLIKE, voteLed(holds = true, liked = false, pending = false))
        assertEquals(LedState.OFF, voteLed(holds = false, liked = true, pending = false))
        // A first vote: nothing held yet, but the tapped side already blinks.
        assertEquals(LedState.PENDING, voteLed(holds = false, liked = true, pending = true))
    }

    @Test fun progress_is_a_clamped_fraction_and_absent_for_live_sets() {
        assertEquals(0.5f, TrackTime.progress(playedAt = 100, duration = 200, nowSeconds = 200))
        assertEquals(1f, TrackTime.progress(playedAt = 100, duration = 200, nowSeconds = 999))
        assertEquals(0f, TrackTime.progress(playedAt = 100, duration = 200, nowSeconds = 50))
        assertNull(TrackTime.progress(playedAt = 0, duration = 200, nowSeconds = 50))
        assertNull(TrackTime.progress(playedAt = 100, duration = 0, nowSeconds = 150))
    }
}
