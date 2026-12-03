// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import org.junit.Test
import java.io.File
import kotlin.test.assertContains
import kotlin.test.assertFalse

class HistoryActionLayoutTest {

    @Test
    fun `shared track actions use an even full-width grid of thumb-sized keys`() {
        val source = File("src/main/java/net/yumicoradio/android/ui/TrackActionsDialog.kt").readText()

        assertFalse(source.contains("Arrangement.SpaceBetween"))
        assertContains(source, "horizontalArrangement = Arrangement.spacedBy(6.dp)")
        // Equal shares of the full width, at least 40dp tall: no fixed widths to clip a label.
        assertContains(source, "val key = Modifier.weight(1f).heightIn(min = 40.dp)")
        assertFalse(source.contains("Modifier.width(92.dp)"))
    }
}
