// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskbarNavigationTest {
    @Test fun `background chat has a slot from launch without opening the chat`() {
        assertEquals(listOf(Screen.Player, Screen.Chat), taskbarWindows(null, chatPinned = true))
        assertEquals(listOf(Screen.Player), taskbarWindows(null, chatPinned = false))
    }

    @Test fun `switching to pinned chat or player keeps the other window`() {
        var remembered = rememberedTaskWindow(null, Screen.History, chatPinned = true)
        remembered = rememberedTaskWindow(remembered, Screen.Chat, chatPinned = true)
        remembered = rememberedTaskWindow(remembered, Screen.Player, chatPinned = true)
        assertEquals(listOf(Screen.Player, Screen.Chat, Screen.History), taskbarWindows(remembered, chatPinned = true))
    }

    @Test fun `chat uses the normal window slot when not pinned`() {
        val remembered = rememberedTaskWindow(Screen.Options, Screen.Chat, chatPinned = false)
        assertEquals(listOf(Screen.Player, Screen.Chat), taskbarWindows(remembered, chatPinned = false))
        assertEquals(listOf(Screen.Player, Screen.Chat), taskbarWindows(remembered, chatPinned = true))
        assertEquals(listOf(Screen.Player, Screen.Options), taskbarWindows(Screen.Options, chatPinned = false))
    }

    @Test fun `the taskbar never carries more than the player, the chat and one other window`() {
        val remembered = rememberedTaskWindow(Screen.History, Screen.About, chatPinned = true)
        assertEquals(listOf(Screen.Player, Screen.Chat, Screen.About), taskbarWindows(remembered, chatPinned = true))
    }
}
