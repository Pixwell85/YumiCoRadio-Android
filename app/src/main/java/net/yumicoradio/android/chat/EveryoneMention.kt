// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

import net.yumicoradio.android.chat.model.ChatMessage
import net.yumicoradio.android.chat.model.ChatUser

/**
 * `@everyone` calls the whole channel, as on the website. Only admins and moderators can use it:
 * from anyone else, or from a bridge bot relaying a stranger with the same name, it is plain text.
 */
object EveryoneMention {
    const val NAME = "everyone"

    /** Ranks come from the server's list alone; [UserRoster.DEFAULT_ADMINS] is only a badge. */
    fun canCall(nickname: String?, users: List<ChatUser>): Boolean =
        users.any { it.nickname == nickname && (it.role == "admin" || it.moderator) }

    fun isCall(message: ChatMessage, users: List<ChatUser>): Boolean =
        message.type != "bot" && canCall(message.user, users) &&
            MentionParser.parse(message.text, listOf(NAME), me = null).any { it is MentionParser.Token.Mention }
}
