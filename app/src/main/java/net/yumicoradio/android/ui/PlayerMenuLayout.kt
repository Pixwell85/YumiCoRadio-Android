// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import net.yumicoradio.android.R

internal enum class MenuDestination {
    HISTORY, RANKINGS, SCHEDULE, OPTIONS, CHAT, ACCOUNT, CONTACT, ABOUT, WEBSITE,
}

internal sealed interface PlayerMenuEntry {
    @get:StringRes val label: Int

    data class Action(
        @get:StringRes override val label: Int,
        val destination: MenuDestination,
        @param:DrawableRes val icon: Int? = null,
    ) : PlayerMenuEntry

    data class Group(
        @get:StringRes override val label: Int,
        val items: List<Action>,
    ) : PlayerMenuEntry
}

/** The Start menu's destinations, grouped; a rule separates the groups. */
internal fun playerMenuLayout(): List<PlayerMenuEntry> = listOf(
    PlayerMenuEntry.Group(R.string.menu_radio, listOf(
        PlayerMenuEntry.Action(R.string.menu_history, MenuDestination.HISTORY, R.drawable.ic_win_history),
        PlayerMenuEntry.Action(R.string.menu_rankings, MenuDestination.RANKINGS, R.drawable.ic_win_rankings),
        PlayerMenuEntry.Action(R.string.menu_schedule, MenuDestination.SCHEDULE, R.drawable.ic_win_schedule),
    )),
    PlayerMenuEntry.Group(R.string.menu_community, listOf(
        PlayerMenuEntry.Action(R.string.menu_chat, MenuDestination.CHAT, R.drawable.ic_win_chat),
        PlayerMenuEntry.Action(R.string.menu_account, MenuDestination.ACCOUNT, R.drawable.ic_win_account),
    )),
    PlayerMenuEntry.Action(R.string.menu_options, MenuDestination.OPTIONS, R.drawable.ic_win_settings),
    PlayerMenuEntry.Group(R.string.menu_help, listOf(
        PlayerMenuEntry.Action(R.string.menu_website, MenuDestination.WEBSITE, R.drawable.ic_start_star),
        PlayerMenuEntry.Action(R.string.menu_contact, MenuDestination.CONTACT, R.drawable.ic_win_contact),
        PlayerMenuEntry.Action(R.string.menu_about, MenuDestination.ABOUT, R.drawable.ic_win_about),
    )),
)
