// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

import net.yumicoradio.android.chat.model.ChatChannel
import net.yumicoradio.android.chat.model.ChatMessage
import net.yumicoradio.android.chat.model.ReplyQuote
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatHistoryReplyTest {
    private val general = ChatChannel.GENERAL
    private fun line(id: String, user: String = "Neko", text: String = id, old: Boolean = false, reply: ReplyQuote? = null) =
        ChatMessage(user, text, "user", general, messageId = id, old = old, replyTo = reply)
    private fun ChatState.texts() = buffer(general).map { it.text }
    private val motd = ChatMessage("MOTD", "welcome", "system", general)

    @Test fun `parses the history of each channel with its quotes and times`() {
        val messages = ChatProtocol.parseHistory(JSONObject("""{
            "general":[{"user":"Neko","text":"hi","type":"user","messageId":"a","timestamp":1000},
                       {"user":"Shiro","text":"yes","type":"user","messageId":"b","timestamp":2000,
                        "replyTo":{"messageId":"a","user":"Neko","text":"hi"}},
                       {"text":"no author id"}, 7],
            "music":[{"user":"YumiTG","text":"tg","type":"bot","messageId":"c","timestamp":3000}],
            "mods":[{"user":"X","text":"never","messageId":"d"}]}"""))
        assertEquals(listOf("hi", "yes", "tg"), messages.map { it.text })
        assertEquals(listOf(1000L, 2000L, 3000L), messages.map { it.timestamp })
        assertEquals(ReplyQuote("a", "Neko", "hi"), messages[1].replyTo)
        assertEquals(ChatChannel.MUSIC, messages[2].channel)
        assertTrue(messages.all { it.old })
    }

    @Test fun `first history goes above the welcome lines without an unread mark`() {
        val state = ChatState(active = ChatChannel.MUSIC).received(motd)
            .let { it.copy(messageUnread = emptySet()) }
            .receivedHistory(listOf(line("a", old = true), line("b", old = true)), "before")
            .received(line("c"))
        assertEquals(listOf("before", "a", "b", "welcome", "c"), state.texts())
        val early = ChatState(active = ChatChannel.MUSIC).receivedHistory(listOf(line("a", old = true)), "before")
        assertTrue(early.unread.isEmpty())
    }

    @Test fun `a later history adds only the missed messages at the end`() {
        val state = ChatState().receivedHistory(emptyList(), "before").received(line("a"))
            .receivedHistory(listOf(line("a", old = true), line("b", old = true)), "before")
        assertEquals(listOf("a", "b"), state.texts())
        // Cleared locally: they do not come back with the next connection.
        val cleared = state.clearedPublicHistory().receivedHistory(listOf(line("a", old = true), line("b", old = true)), "before")
        assertEquals(emptyList<String>(), cleared.texts())
    }

    @Test fun `ignoring hides messages and quotes, and gives them back`() {
        val state = ChatState(active = ChatChannel.MUSIC).copy(ignored = setOf("pest"))
            .received(line("spam", user = "Pest"))
        assertTrue(state.unread.isEmpty())
        val answered = state.received(line("stop", reply = ReplyQuote("spam", "Pest", "spam")))
        assertEquals(listOf("stop"), answered.texts())
        assertNull(answered.buffer(general).single().replyTo)
        val back = answered.copy(ignored = emptySet())
        assertEquals(listOf("spam", "stop"), back.texts())
        assertEquals("Pest", back.buffer(general).last().replyTo?.user)
    }

    @Test fun `a removed message takes its quotes along`() {
        val state = ChatState().received(line("a")).received(line("b", reply = ReplyQuote("a", "Neko", "a")))
            .deletedMessages(setOf("a"))
        assertNull(state.buffer(general).single().replyTo)
    }

    @Test fun `an answer to me notifies, the history shown on arrival does not`() {
        fun notifies(msg: ChatMessage) =
            NotificationPolicy.shouldNotify(msg, NotificationMode.MENTIONS, "Shiro", isPm = false)
        assertTrue(notifies(line("x", reply = ReplyQuote("m", "Shiro", "hello")).copy(localOrder = 4)))
        assertFalse(notifies(line("x", reply = ReplyQuote("m", "Other", "hello")).copy(localOrder = 4)))
        assertFalse(notifies(line("x", text = "@Shiro", old = true)))
        assertTrue("missed during a lost connection", notifies(line("x", text = "@Shiro", old = true).copy(localOrder = 4)))
    }

    @Test fun `composer commands`() {
        assertEquals(ChatCommand.Say("hello /np"), ChatCommand.parse(" hello /np "))
        assertEquals(ChatCommand.Say("waves", "action"), ChatCommand.parse("/me waves"))
        assertEquals(ChatCommand.NowPlaying, ChatCommand.parse("/NP"))
        assertEquals(ChatCommand.Ignore("Big Pest"), ChatCommand.parse("/ignore @Big Pest"))
        assertEquals(ChatCommand.Ignore(""), ChatCommand.parse("/ignore"))
        assertEquals("is listening to ♪ Macross 82-99 - Horsey", ChatCommand.nowPlaying("Macross 82-99", "Horsey")?.text)
        assertNull(ChatCommand.nowPlaying("", " "))
    }

    @Test fun `sends the answered message id`() {
        val json = ChatProtocol.messagePayload("hi", "user", "abc")
        assertEquals("abc", json.getString("replyTo"))
        assertFalse(ChatProtocol.messagePayload("hi").has("replyTo"))
    }
}
