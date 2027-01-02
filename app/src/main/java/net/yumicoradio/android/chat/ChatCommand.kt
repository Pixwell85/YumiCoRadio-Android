// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

/** What the composer was asked to do: an ordinary line, or one of the website's slash commands. */
sealed interface ChatCommand {
    data class Say(val text: String, val type: String = "user") : ChatCommand
    data object NowPlaying : ChatCommand
    /** An empty [nickname] asks for the list. */
    data class Ignore(val nickname: String) : ChatCommand

    companion object {
        fun parse(input: String): ChatCommand {
            val text = input.trim()
            val name = text.substringBefore(' ').lowercase()
            val rest = text.substringAfter(' ', "").trim()
            return when {
                name == "/me" && rest.isNotEmpty() -> Say(rest, "action")
                name == "/np" -> NowPlaying
                name == "/ignore" -> Ignore(rest.removePrefix("@"))
                else -> Say(text)
            }
        }

        /** In English like the other lines everyone in the channel reads; null while no song is known. */
        fun nowPlaying(artist: String, title: String): Say? =
            listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ")
                .takeIf { it.isNotEmpty() }?.let { Say("is listening to ♪ $it", "action") }
    }
}
