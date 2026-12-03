// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.history

import java.util.Locale
import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryDaysTest {
    private fun entry(epoch: Long) = HistoryEntry("A", "T$epoch", epoch)

    @Test
    fun `tracks are grouped by local day with one heading each`() {
        // 2026-12-02 23:30 UTC, 2026-12-02 22:00 UTC, 2026-12-01 09:00 UTC (newest first, as served).
        val utc = TimeZone.getTimeZone("UTC")
        val days = groupHistoryByDay(listOf(entry(1796254200), entry(1796248800), entry(1796115600)), Locale.US, utc)
        assertEquals(2, days.size)
        assertEquals(listOf(2, 1), days.map { it.rows.size })
        assertEquals("December 2, 2026", days[0].label)
        assertEquals("December 1, 2026", days[1].label)
    }

    @Test
    fun `the day follows the device time zone, not UTC`() {
        // 23:30 UTC on 2 December is already 3 December in Paris (UTC+1 in winter).
        val paris = TimeZone.getTimeZone("Europe/Paris")
        val days = groupHistoryByDay(listOf(entry(1796254200)), Locale.FRANCE, paris)
        assertEquals("3 décembre 2026", days.single().label)
    }

    @Test
    fun `an empty list gives no heading`() {
        assertEquals(emptyList(), groupHistoryByDay(emptyList()))
    }
}
