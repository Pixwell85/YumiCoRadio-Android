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

    @Test fun programme_hours_are_written_whole_in_segments() {
        for (c in "02:06 > 11:31 AM PM") assert(SevenSegment.advance(c) > 0f) { "'$c' would be skipped" }
    }

    @Test fun counters_keep_their_width_with_unlit_places() {
        assertEquals("_47", SevenSegment.padded(47, 3))
        assertEquals("100", SevenSegment.padded(100, 3))
        assertEquals(0, SevenSegment.mask(SevenSegment.UNLIT))
        assertEquals(SevenSegment.advance('8'), SevenSegment.advance(SevenSegment.UNLIT))
    }

    @Test fun equalizer_bands_light_from_the_zero_line_and_follow_the_finger() {
        val rows = 0..24
        assertEquals(listOf(12), rows.filter { EqualizerView.lit(it, 0) })
        assertEquals((9..12).toList(), rows.filter { EqualizerView.lit(it, 3) })
        assertEquals((12..24).toList(), rows.filter { EqualizerView.lit(it, -12) })
        assertEquals(12, EqualizerView.gainAt(0f))
        assertEquals(0, EqualizerView.gainAt(0.5f))
        assertEquals(-12, EqualizerView.gainAt(1.2f))
    }

    @Test fun preset_arrows_go_round_the_list() {
        val spec = net.yumicoradio.android.playback.EqualizerSpec
        assertEquals("Rock", spec.presetFrom("Flat", 1))
        assertEquals("City Pop", spec.presetFrom("Flat", -1))
        assertEquals("Flat", spec.presetFrom("City Pop", 1))
        assertEquals("Flat", spec.presetFrom(null, 1))
    }

    @Test fun a_tap_goes_through_every_visualiser() {
        assertEquals(VisualizerMode.entries.toList(), generateSequence(VisualizerMode.SPECTRUM) { it.next() }.take(4).toList())
        assertEquals(VisualizerMode.SPECTRUM, VisualizerMode.MATRIX.next())
        assertEquals(VisualizerMode.SPECTRUM, VisualizerMode.fromId("unknown"))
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

    @Test fun a_vote_then_the_volume_take_the_place_of_the_title() {
        val track = VfdReadout(
            artist = "Artist", title = "Title", artworkUrl = null, playing = true, buffering = false, elapsed = null,
            duration = null, progress = null, listeners = 1, eq = null, sleep = null, bitrate = 256, volume = 1f,
            program = null, programTime = null,
        )
        assertEquals("Title", track.titleLine)
        assertEquals("Volume: 45%", track.copy(volumeNotice = "Volume: 45%").titleLine)
        assertEquals("Liked: Title", track.copy(volumeNotice = "Volume: 45%", voteNotice = "Liked: Title").titleLine)
    }
}
