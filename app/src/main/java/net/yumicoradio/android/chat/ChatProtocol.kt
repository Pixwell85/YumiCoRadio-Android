// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

import net.yumicoradio.android.chat.model.ChatChannel
import net.yumicoradio.android.chat.model.ChatMessage
import net.yumicoradio.android.chat.model.ChatUser
import net.yumicoradio.android.chat.model.ReplyQuote
import org.json.JSONArray
import org.json.JSONObject

/**
 * The chat server's wire format, in one place.
 *
 * Every parse returns null or skips rather than throwing: one malformed frame must not take down
 * the whole stream, and the server is free to add fields this client has never heard of.
 */
object ChatProtocol {

    fun parseMessage(json: JSONObject): ChatMessage? {
        val text = json.optString("text").takeIf { it.isNotEmpty() } ?: return null
        return ChatMessage(
            user = json.optString("user").ifEmpty { "System" },
            text = text,
            type = json.optString("type").ifEmpty { "message" },
            channel = ChatChannel.fromSlug(json.optString("channel").takeIf { it.isNotEmpty() }),
            allChannels = json.optBoolean("allChannels", false),
            messageId = json.optString("messageId").takeIf { it.isNotEmpty() },
            timestamp = json.optLong("timestamp").takeIf { it > 0 } ?: System.currentTimeMillis(),
            replyTo = json.optJSONObject("replyTo")?.let { quote ->
                ReplyQuote(quote.optString("messageId"), quote.optString("user"), quote.optString("text"))
                    .takeIf { it.messageId.isNotEmpty() && it.user.isNotEmpty() }
            },
        )
    }

    /** The `chat-history` payload: channel slug → its recent messages, oldest first. */
    fun parseHistory(json: JSONObject): List<ChatMessage> =
        ChatChannel.entries.filter { it.serverBacked }.flatMap { channel ->
            val lines = json.optJSONArray(channel.slug) ?: return@flatMap emptyList()
            (0 until lines.length()).mapNotNull { i ->
                lines.optJSONObject(i)?.let(::parseMessage)
                    ?.takeIf { it.messageId != null && it.isFromPerson }
                    ?.copy(channel = channel, allChannels = false, old = true)
            }
        }

    fun parsePresence(json: JSONObject, texts: ChatTexts = ChatTexts()): ChatMessage? {
        val nickname = json.optString("nickname").takeIf { it.isNotEmpty() } ?: return null
        val text = when (json.optString("action")) {
            "join" -> texts.joined(nickname)
            "leave" -> texts.left(nickname)
            else -> return null
        }
        return ChatMessage(
            user = "System",
            text = text,
            type = "system",
            channel = ChatChannel.ACTIVITY,
            timestamp = json.optLong("timestamp").takeIf { it > 0 } ?: System.currentTimeMillis(),
        )
    }

    fun parseUserList(array: JSONArray): List<ChatUser> =
        (0 until array.length()).mapNotNull { i ->
            val entry = array.optJSONObject(i) ?: return@mapNotNull null
            val nickname = entry.optString("nickname").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            ChatUser(
                nickname = nickname,
                color = entry.optString("color").takeIf { it.isNotEmpty() },
                status = entry.optString("status").takeIf { it.isNotEmpty() },
                role = entry.optString("role").takeIf { it.isNotEmpty() },
                bot = entry.optBoolean("bot", false),
                moderator = entry.optBoolean("moderator", false),
                onApp = entry.optString("client") == "android",
            )
        }

    /**
     * The `motd-all` payload: channel slug → the lines to print for it.
     *
     * Each channel's value is an array of `{text, type}` objects, where the type drives the colour
     * (`system`, `info`, …) exactly as it does for ordinary messages. A plain string is accepted
     * too, since older servers sent one.
     */
    fun parseMotd(json: JSONObject): Map<ChatChannel, List<ChatMessage>> =
        ChatChannel.entries.filter { it.serverBacked }.mapNotNull { channel ->
            val lines = when (val raw = json.opt(channel.slug)) {
                is JSONArray -> (0 until raw.length()).mapNotNull { i ->
                    val entry = raw.optJSONObject(i) ?: return@mapNotNull null
                    val text = entry.optString("text").takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    ChatMessage(
                        user = MOTD_USER,
                        text = text,
                        type = entry.optString("type").ifEmpty { "system" },
                        channel = channel,
                    )
                }

                is String -> raw.lines().filter { it.isNotBlank() }.map { line ->
                    ChatMessage(MOTD_USER, line, "system", channel)
                }

                else -> emptyList()
            }
            lines.takeIf { it.isNotEmpty() }?.let { channel to it }
        }.toMap()

    fun joinPayload(
        nickname: String,
        password: String?,
        color: String? = null,
        reconnectToken: String? = null,
        accountTicket: String? = null,
    ): JSONObject =
        JSONObject().put("nickname", nickname)
            // Tells the server this client can be reserved: it only prompts clients that say so.
            .put("caps", JSONArray().put("reserve-v1").put("presence-v1").put("history-v1"))
            .apply {
                if (!password.isNullOrEmpty()) put("password", password)
                // Only a well-formed hex reaches the wire; anything else means "Auto", which the
                // server represents by the field's absence. Same guard the server applies itself.
                if (color != null && isValidNickColor(color)) put("color", color)
                if (!reconnectToken.isNullOrEmpty()) put("reconnectToken", reconnectToken)
                if (!accountTicket.isNullOrEmpty()) put("accountTicket", accountTicket)
            }

    /** A nickname-colour override the server will accept: `#rrggbb`, case-insensitive. */
    fun isValidNickColor(color: String): Boolean = color.matches(NICK_COLOR)

    private val NICK_COLOR = Regex("^#[0-9a-fA-F]{6}$")

    fun messagePayload(text: String, type: String = "user", replyTo: String? = null): JSONObject =
        JSONObject().put("text", text).put("type", type).apply { if (replyTo != null) put("replyTo", replyTo) }

    fun channelPayload(channel: ChatChannel): JSONObject = JSONObject().put("channel", channel.slug)

    fun moderationCommand(action: ModerationAction, target: String): ModerationCommand {
        val payload = JSONObject().put("user", target)
        val event = when (action) {
            ModerationAction.KICK -> "mod:kick"
            ModerationAction.KICK_DELETE -> "mod:kick".also { payload.put("deleteMessages", true) }
            ModerationAction.MUTE_5M -> "mod:mute".also { payload.put("duration", "5m") }
            ModerationAction.MUTE_30M -> "mod:mute".also { payload.put("duration", "30m") }
            ModerationAction.MUTE_1H -> "mod:mute".also { payload.put("duration", "1h") }
            ModerationAction.BAN_PERMANENT -> "mod:ban"
            ModerationAction.BAN_PERMANENT_DELETE -> "mod:ban".also { payload.put("deleteMessages", true) }
            ModerationAction.BAN_24H -> "mod:ban".also { payload.put("duration", "24h") }
            ModerationAction.BAN_24H_DELETE -> "mod:ban".also {
                payload.put("duration", "24h").put("deleteMessages", true)
            }
            ModerationAction.RESET_QUOTA -> "mod:reset-quota"
        }
        return ModerationCommand(event, payload)
    }

    fun uploadsCommand(enabled: Boolean): ModerationCommand =
        ModerationCommand("mod:uploads", JSONObject().put("enabled", enabled))

    fun purgeUploadsCommand() = ModerationCommand("mod:purge-uploads", JSONObject())

    fun chatEnabledCommand(enabled: Boolean) =
        ModerationCommand("mod:chat", JSONObject().put("enabled", enabled))

    /** MOTD lines have no author; this stands in so they render without a `<nick>` prefix. */
    const val MOTD_USER = "MOTD"
}
