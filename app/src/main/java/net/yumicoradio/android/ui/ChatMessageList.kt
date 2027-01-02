// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.yumicoradio.android.R
import net.yumicoradio.android.chat.AudioTags
import net.yumicoradio.android.chat.ChatMediaVisibility
import net.yumicoradio.android.chat.ChatScroll
import net.yumicoradio.android.chat.EveryoneMention
import net.yumicoradio.android.chat.MediaLinks
import net.yumicoradio.android.chat.UserRoster
import net.yumicoradio.android.chat.model.ChatChannel
import net.yumicoradio.android.chat.model.ChatMessage
import net.yumicoradio.android.chat.model.ChatUser
import net.yumicoradio.android.ui.components.*
import net.yumicoradio.android.ui.components.win98ScrollBar
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

private val FoundMessage = Color(0x59FFC800)

/**
 * The conversation: its lines, their media, and the scrolling that follows it. [following] is shared
 * with the composer, which turns it back on when something is sent.
 */
@Composable
internal fun ChatMessageList(
    messages: List<ChatMessage>,
    channel: ChatChannel,
    connected: Boolean,
    following: MutableState<Boolean>,
    users: List<ChatUser>,
    colors: Map<String, String>,
    me: String?,
    roster: Map<String, UserRoster.Badge>,
    mentionNicks: List<String>,
    inlineVideo: InlineVideoBinding,
    fetchAudioTags: suspend (String) -> AudioTags?,
    onOpenLink: (String) -> Unit,
    onPerson: (PersonTarget) -> Unit,
    modifier: Modifier = Modifier,
) {
    var following by following
    var foundMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // Whether the end of the list is on screen right now. A fact about the current layout.
    val atBottom by remember {
        derivedStateOf {
            ChatScroll.atBottom(
                lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index,
                totalItems = listState.layoutInfo.totalItemsCount,
            )
        }
    }

    // Whether to keep following the conversation. Deliberately *not* the same thing as [atBottom]:
    // it is an intent, it sticks, and only a real scroll gesture changes it.
    //
    // Gating the auto-scroll on [atBottom] alone was the bug. Opening the keyboard shrinks the
    // viewport and pushes the last message out of view, which is indistinguishable from the reader
    // having scrolled up — so the chat stopped following exactly when someone started typing.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            // Read the position once the list has settled; mid-fling it means nothing.
            if (!scrolling) following = atBottom
        }
    }

    // A new message, or a channel switch.
    LaunchedEffect(messages.size, channel) {
        if (messages.isNotEmpty() && following) listState.animateScrollToItem(messages.lastIndex)
    }

    // The viewport itself resizing — the keyboard opening or closing, the emote picker appearing,
    // a rotation. No message arrives, so the effect above never fires, and before this the last
    // line simply stayed hidden behind whatever had just appeared.
    //
    // Instant rather than animated: this runs while the keyboard is still sliding, and an
    // animation racing that resize reads as lag.
    val viewportHeight by remember { derivedStateOf { listState.layoutInfo.viewportSize.height } }
    LaunchedEffect(viewportHeight) {
        if (messages.isNotEmpty() && following) listState.scrollToItem(messages.lastIndex)
    }

    // Returning to the Chat tab must land on the newest line. The list state is recreated on every
    // entry (it is not saved), so it starts at the top and none of the effects above re-fire for an
    // unchanged buffer — snap to the end once on (re)entry and re-arm following.
    LaunchedEffect(Unit) {
        if (messages.isNotEmpty()) listState.scrollToItem(messages.lastIndex)
        following = true
    }

    // For a screen reader: what others say while the conversation is open, not its history.
    var arrival by remember { mutableStateOf("") }
    var newest by remember(channel) { mutableStateOf(messages.lastOrNull()?.timestamp) }
    LaunchedEffect(messages.size, channel) {
        val last = messages.lastOrNull() ?: return@LaunchedEffect
        if (last.timestamp == newest) return@LaunchedEffect
        // The first lines to arrive are the history.
        if (newest != null && !last.old && last.isFromPerson && !last.user.equals(me, ignoreCase = true)) arrival = "${last.user}: ${last.text}"
        newest = last.timestamp
    }
    Spacer(Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite; contentDescription = arrival })

    Column(
        modifier.fillMaxWidth().background(Win98.Sunken).sunkenDeep().padding(3.dp),
    ) {
        if (messages.isEmpty()) {
            Text(
                if (channel == ChatChannel.ACTIVITY) {
                    stringResource(R.string.chat_empty_activity)
                } else if (connected) {
                    stringResource(R.string.chat_empty)
                } else {
                    stringResource(R.string.chat_connecting)
                },
                fontSize = 12.sp, fontFamily = W95FA, color = Win98.InkDim,
                modifier = Modifier.padding(8.dp),
            )
        } else {
            // Wraps the list so a long-press selects the message text to copy — the site lets you
            // select chat text, the app did not. Links still open on tap (they are LinkAnnotations,
            // which selection leaves clickable); rows carry no other gesture to clash with.
            SelectionContainer {
                LazyColumn(Modifier.fillMaxSize().win98ScrollBar(listState), state = listState) {
                    itemsIndexed(messages) { index, msg ->
                        val messageVisible by remember(listState, index) {
                            derivedStateOf {
                                ChatMediaVisibility.isVisible(
                                    messageIndex = index,
                                    visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index },
                                )
                            }
                        }
                        Column(
                            Modifier.fillMaxWidth().alpha(if (msg.old) 0.7f else 1f)
                                .background(if (msg.messageId != null && msg.messageId == foundMessage) FoundMessage else Color.Transparent),
                            ) {
                            msg.replyTo?.let { quote ->
                                DisableSelection {
                                    ReplyQuoteLine(quote) {
                                        val at = messages.indexOfFirst { it.messageId == quote.messageId }
                                        if (at >= 0) scope.launch {
                                            following = false
                                            listState.animateScrollToItem(maxOf(0, at - 2))
                                            foundMessage = quote.messageId
                                            delay(1500)
                                            foundMessage = null
                                        }
                                    }
                                }
                            }
                            ChatLine(
                                msg, colors, onNick = if (msg.isFromPerson) ({ onPerson(PersonTarget(msg.user, msg)) }) else null, mentionNicks = mentionNicks, me = me, badge = roster[msg.user] ?: UserRoster.Badge.NONE,
                                callsEveryone = EveryoneMention.isCall(msg, users), onOpenLink = onOpenLink,
                            )
                            MediaPreviews(
                                messageKey = "channel:${channel.slug}:${msg.timestamp}:$index",
                                links = MediaLinks.find(msg.text),
                                onOpen = onOpenLink,
                                inlineVideo = inlineVideo,
                                fetchAudioTags = fetchAudioTags,
                                messageVisible = messageVisible,
                            )
                        }
                    }
                }
            }
        }
    }
}
