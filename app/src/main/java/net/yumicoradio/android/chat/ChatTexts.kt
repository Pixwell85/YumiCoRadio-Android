// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

import android.content.Context
import net.yumicoradio.android.R

/**
 * The sentences the chat layer writes itself: presence lines, connection notices, sanctions.
 *
 * The repository and protocol have no Android context, so they take these as plain functions. The
 * English defaults keep the JVM tests free of resources; the app passes [from] so they are translated.
 */
class ChatTexts(
    val joined: (String) -> String = { "$it joined the chat." },
    val left: (String) -> String = { "$it left the chat." },
    val disconnected: () -> String = { "Disconnected from the server." },
    val unreachable: (String) -> String = { "Could not reach the chat server ($it). Check your connection and try again." },
    val offline: () -> String = { "Live Chat is temporarily offline. Please try again later." },
    val passwordTooShort: (Int) -> String = { "At least $it characters." },
    val passwordRefused: () -> String = { "The server refused that password." },
    val sanctioned: (action: String, reason: String?) -> String = { a, r -> "You were ${a}ed: ${r ?: "no reason given"}" },
    val accountAuthFailed: () -> String = { "Could not authenticate the account with Live Chat." },
    val historyNotice: () -> String = { "Previous messages (last 24 hours)" },
) {
    companion object {
        fun from(context: Context) = ChatTexts(
            joined = { context.getString(R.string.chat_joined, it) },
            left = { context.getString(R.string.chat_left, it) },
            disconnected = { context.getString(R.string.chat_disconnected) },
            unreachable = { context.getString(R.string.chat_unreachable, it) },
            offline = { context.getString(R.string.chat_offline) },
            passwordTooShort = { context.getString(R.string.pw_min, it) },
            passwordRefused = { context.getString(R.string.chat_password_refused) },
            sanctioned = { action, reason ->
                val why = reason ?: context.getString(R.string.chat_no_reason)
                when (action) {
                    "kick" -> context.getString(R.string.chat_kicked, why)
                    "mute" -> context.getString(R.string.chat_muted, why)
                    "ban" -> context.getString(R.string.chat_banned, why)
                    else -> context.getString(R.string.chat_sanctioned, action, why)
                }
            },
            accountAuthFailed = { context.getString(R.string.chat_account_auth_failed) },
            historyNotice = { context.getString(R.string.chat_history_notice) },
        )
    }
}
