// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SleepTimerStatusTest {
    @Test fun active_timer_shows_remaining_time_including_seconds() {
        assertEquals("15:00", sleepTimerStatusLabel(900_000L, 0L))
        assertEquals("1:00", sleepTimerStatusLabel(60_000L, 1L))
        assertEquals("0:01", sleepTimerStatusLabel(1_000L, 999L))
    }

    @Test fun one_hour_timer_keeps_hours_visible() {
        assertEquals("1:00:00", sleepTimerStatusLabel(3_600_000L, 0L))
        assertEquals("59:59", sleepTimerStatusLabel(3_600_000L, 1_000L))
    }

    @Test fun inactive_or_expired_timer_has_no_label() {
        assertNull(sleepTimerStatusLabel(null, 0L))
        assertNull(sleepTimerStatusLabel(1_000L, 1_000L))
        assertNull(sleepTimerStatusLabel(1_000L, 2_000L))
    }
}
