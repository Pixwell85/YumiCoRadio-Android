// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

import net.yumicoradio.android.R
import androidx.annotation.StringRes
import net.yumicoradio.android.chat.model.ChatUser
import org.json.JSONObject

enum class ModerationAction(@param:StringRes val label: Int) {
    KICK(R.string.mod_kick),
    KICK_DELETE(R.string.mod_kick_delete),
    MUTE_5M(R.string.mod_mute_5m),
    MUTE_30M(R.string.mod_mute_30m),
    MUTE_1H(R.string.mod_mute_1h),
    BAN_PERMANENT(R.string.mod_ban),
    BAN_PERMANENT_DELETE(R.string.mod_ban_delete),
    BAN_24H(R.string.mod_ban_24h),
    BAN_24H_DELETE(R.string.mod_ban_24h_delete),
    RESET_QUOTA(R.string.mod_reset_quota),
}

data class ModerationCommand(val event: String, val payload: JSONObject)

/** Mirrors the server's permission boundary so the UI never offers an action it cannot perform. */
object ModerationPolicy {
    fun canModerate(user: ChatUser?): Boolean =
        user != null && (UserRoster.isAdmin(user) || user.moderator)

    fun canToggleUploads(user: ChatUser?): Boolean = canModerate(user)

    fun actionsFor(actor: ChatUser?, target: ChatUser): List<ModerationAction> {
        if (!canModerate(actor) || actor == null) return emptyList()
        if (actor.nickname.equals(target.nickname, ignoreCase = true)) return emptyList()
        if (!UserRoster.isAdmin(actor) && UserRoster.isAdmin(target)) return emptyList()

        return buildList {
            add(ModerationAction.KICK)
            add(ModerationAction.KICK_DELETE)
            add(ModerationAction.MUTE_5M)
            add(ModerationAction.MUTE_30M)
            add(ModerationAction.MUTE_1H)
            if (UserRoster.isAdmin(actor)) {
                add(ModerationAction.BAN_PERMANENT)
                add(ModerationAction.BAN_PERMANENT_DELETE)
            }
            add(ModerationAction.BAN_24H)
            add(ModerationAction.BAN_24H_DELETE)
            add(ModerationAction.RESET_QUOTA)
        }
    }
}
