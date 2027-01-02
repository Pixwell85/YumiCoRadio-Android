// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

import net.yumicoradio.android.chat.model.ChatChannel
import net.yumicoradio.android.chat.model.ChatMessage

/**
 * The mIRC-style view model: every channel keeps its own buffer, only the active one is on screen,
 * and the others raise an unread flag.
 *
 * Immutable, so the repository can hand each new value straight to a StateFlow, and so this is
 * testable without a socket or a coroutine.
 */
data class ChatState(
    val active: ChatChannel = ChatChannel.DEFAULT,
    val lastPublicChannel: ChatChannel = ChatChannel.DEFAULT,
    val buffers: Map<ChatChannel, List<ChatMessage>> = emptyMap(),
    val presenceHistory: List<ChatMessage> = emptyList(),
    val separatePresenceActivity: Boolean = false,
    val messageUnread: Set<ChatChannel> = emptySet(),
    val nextLocalOrder: Long = 0,
    /** Lower-case nicknames whose messages are hidden, not removed: they return when un-ignored. */
    val ignored: Set<String> = emptySet(),
    val historyShown: Boolean = false,
    /** Messages already received, so the history adds only missed ones, even after a local clear. */
    val seenIds: Set<String> = emptySet(),
) {
    private fun hides(user: String) = user.lowercase() in ignored

    val unread: Set<ChatChannel> get() = messageUnread

    /** Derives the visible channel from regular messages plus the canonical presence history. */
    fun buffer(channel: ChatChannel): List<ChatMessage> {
        val presence = when {
            separatePresenceActivity && channel == ChatChannel.ACTIVITY -> presenceHistory
            !separatePresenceActivity && channel.serverBacked -> presenceHistory
            else -> emptyList()
        }
        return (buffers[channel].orEmpty().visible() + presence)
            .sortedBy { it.localOrder }
            .takeLast(MAX_PER_CHANNEL)
    }

    private fun List<ChatMessage>.visible(): List<ChatMessage> =
        if (ignored.isEmpty()) this
        else mapNotNull { msg ->
            when {
                msg.isFromPerson && hides(msg.user) -> null
                msg.replyTo != null && hides(msg.replyTo.user) -> msg.copy(replyTo = null)
                else -> msg
            }
        }

    /**
     * Files the server's recent messages. On the first arrival they go above everything else, under
     * [notice]; after a lost connection only the missed ones are added, at the end.
     */
    fun receivedHistory(messages: List<ChatMessage>, notice: String): ChatState {
        val missed = messages.filter { it.messageId !in seenIds }
        if (historyShown) return missed.fold(this) { state, msg -> state.received(msg) }
        val nextBuffers = buffers.toMutableMap()
        missed.groupBy { it.channel }.forEach { (channel, lines) ->
            val title = ChatMessage("System", notice, "info", channel, timestamp = lines.first().timestamp)
            nextBuffers[channel] = listOf(title) + lines.map { it.copy(localOrder = 0) } + buffers[channel].orEmpty()
        }
        return copy(
            buffers = nextBuffers,
            historyShown = true,
            seenIds = seenIds.with(missed.mapNotNull { it.messageId }),
        )
    }

    private fun Set<String>.with(ids: List<String>): Set<String> {
        val all = this + ids
        return if (all.size > MAX_SEEN) all.toList().takeLast(MAX_SEEN / 2).toSet() else all
    }

    /**
     * Files [msg] into its channel — or into every channel when it is a server notice — and raises
     * the unread flag on any channel that is not the one being looked at.
     */
    fun received(msg: ChatMessage): ChatState {
        val localOrder = msg.localOrder.takeIf { it > 0 } ?: (nextLocalOrder + 1)
        val orderedMessage = msg.copy(localOrder = localOrder)
        val targets = if (msg.allChannels) {
            ChatChannel.entries.filter { it.serverBacked }
        } else {
            listOf(msg.channel)
        }
        val nextBuffers = buffers.toMutableMap()
        targets.forEach { channel ->
            nextBuffers[channel] = (buffers[channel].orEmpty() + orderedMessage)
                .sortedBy { it.localOrder }
                .takeLast(MAX_PER_CHANNEL)
        }
        return copy(
            buffers = nextBuffers,
            messageUnread = if (msg.isFromPerson && hides(msg.user)) messageUnread
                else messageUnread + targets.filter { it != active },
            nextLocalOrder = maxOf(nextLocalOrder, localOrder),
            seenIds = if (msg.messageId == null) seenIds else seenIds.with(listOf(msg.messageId)),
        )
    }

    /** Retains presence once, then derives either Activity or regular-channel views from it. */
    fun receivedPresence(msg: ChatMessage): ChatState {
        val localOrder = msg.localOrder.takeIf { it > 0 } ?: (nextLocalOrder + 1)
        return copy(
            presenceHistory = (presenceHistory + msg.copy(localOrder = localOrder))
                .sortedBy { it.localOrder }
                .takeLast(MAX_PER_CHANNEL),
            nextLocalOrder = maxOf(nextLocalOrder, localOrder),
        )
    }

    /** Changes only the derived view; retained messages stay untouched and in timestamp order. */
    fun withPresenceRouting(enabled: Boolean): ChatState = copy(
        active = if (!enabled && active == ChatChannel.ACTIVITY) lastPublicChannel else active,
        separatePresenceActivity = enabled,
    )

    fun switchedTo(channel: ChatChannel): ChatState {
        if (channel == ChatChannel.ACTIVITY && !separatePresenceActivity) return this
        return copy(
            active = channel,
            lastPublicChannel = if (channel.serverBacked) channel else lastPublicChannel,
            messageUnread = messageUnread - channel,
        )
    }

    /** Clears all local public messages and presence; private conversations are stored elsewhere. */
    fun clearedPublicHistory(): ChatState = copy(
        buffers = emptyMap(),
        presenceHistory = emptyList(),
        messageUnread = emptySet(),
    )

    fun deletedMessages(messageIds: Set<String>): ChatState {
        if (messageIds.isEmpty()) return this
        val nextBuffers = buffers.mapValues { (_, messages) ->
            messages.filterNot { it.messageId != null && it.messageId in messageIds }
                .withoutQuotesOf(messageIds)
        }
        return copy(
            buffers = nextBuffers,
            messageUnread = messageUnread.filterTo(mutableSetOf()) { nextBuffers[it].orEmpty().isNotEmpty() },
        )
    }

    fun purgedUploads(messageIds: Set<String>): ChatState {
        val nextBuffers = buffers.mapValues { (_, messages) ->
            messages.filterNot { message ->
                (message.messageId != null && message.messageId in messageIds) ||
                    MediaLinks.find(message.text).any { it.isUpload }
            }.withoutQuotesOf(messageIds)
        }
        return copy(
            buffers = nextBuffers,
            messageUnread = messageUnread.filterTo(mutableSetOf()) { nextBuffers[it].orEmpty().isNotEmpty() },
        )
    }

    /** A quote goes away with the message it repeats. */
    private fun List<ChatMessage>.withoutQuotesOf(messageIds: Set<String>): List<ChatMessage> =
        map { if (it.replyTo != null && it.replyTo.messageId in messageIds) it.copy(replyTo = null) else it }

    companion object {
        /** An uncapped buffer is a slow leak with nothing to gain. */
        const val MAX_PER_CHANNEL = 500

        /** Well above what the server can send back: 50 messages for each channel. */
        private const val MAX_SEEN = 2000
    }
}

/** The Activity selector does not exist in the UI while its derived view is disabled. */
fun visibleChatChannels(activityEnabled: Boolean): List<ChatChannel> =
    ChatChannel.entries.filter { activityEnabled || it != ChatChannel.ACTIVITY }
