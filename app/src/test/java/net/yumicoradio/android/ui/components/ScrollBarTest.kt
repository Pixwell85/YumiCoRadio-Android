// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals

class ScrollBarTest {
    @Test fun the_thumb_tells_the_share_and_the_place() {
        assertEquals(0f to 50f, ScrollExtent(0f, 100f, 200f).thumb(100f, 10f))
        assertEquals(50f to 50f, ScrollExtent(100f, 100f, 200f).thumb(100f, 10f))
        // Never too small to grab, and never out of its track.
        assertEquals(90f to 10f, ScrollExtent(99_900f, 100f, 100_000f).thumb(100f, 10f))
        assertEquals(0f to 100f, ScrollExtent(0f, 100f, 80f).thumb(100f, 10f))
        assertEquals(0f to 0f, ScrollExtent(0f, 100f, 200f).thumb(0f, 10f))
    }

    @Test fun unseen_rows_count_as_the_average_and_seen_ones_are_remembered() {
        val heights = RowHeights()
        assertEquals(ScrollExtent(0f, 30f, 200f), heights.extent(10, 0, 0, 30, listOf(0 to 10, 1 to 30)))
        // Row 9 is tall: rows 0 and 1 keep their own heights, the seven others take the average.
        val end = heights.extent(10, 9, 5, 30, listOf(9 to 80))
        assertEquals(10f + 30f + 7 * 40f + 5f, end.offset)
        assertEquals(10f + 30f + 7 * 40f + 80f, end.content)
        // A shorter list is another list.
        assertEquals(ScrollExtent(0f, 30f, 60f), heights.extent(3, 0, 0, 30, listOf(0 to 20)))
    }
}
