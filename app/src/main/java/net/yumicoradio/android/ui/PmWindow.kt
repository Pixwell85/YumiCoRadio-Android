// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import net.yumicoradio.android.ui.components.win98ScrollBar
import net.yumicoradio.android.chat.ChatScroll
import net.yumicoradio.android.chat.ChatMediaVisibility
import net.yumicoradio.android.chat.AudioTags
import net.yumicoradio.android.chat.MediaLinks
import net.yumicoradio.android.chat.UploadClient
import net.yumicoradio.android.chat.UserRoster
import net.yumicoradio.android.chat.model.ChatMessage
import net.yumicoradio.android.R
import net.yumicoradio.android.ui.components.*
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98
import kotlinx.coroutines.flow.first

/**
 * A private conversation, in its own window over the main one.
 *
 * The title bar means what it says on a real window: `_` [onMinimise] tucks the thread away, still
 * reachable from its button beside the channels, while `✕` [onClose] closes the conversation for
 * good and takes that button with it.
 *
 * `usePlatformDefaultWidth = false` because a Win9x window sizes itself, and Material's default
 * dialog width would pin it to something narrower than the chat it mirrors.
 */
@Composable
fun PmWindow(
    nickname: String,
    messages: List<ChatMessage>,
    colors: Map<String, String>,
    me: String?,
    roster: Map<String, UserRoster.Badge> = emptyMap(),
    canSend: Boolean,
    onSend: (String, (Boolean) -> Unit) -> Unit,
    onMinimise: () -> Unit,
    onClose: () -> Unit,
    onOpenLink: (String) -> Unit,
    inlineVideo: InlineVideoBinding,
    uploadsEnabled: Boolean,
    onUpload: () -> Unit,
    uploading: Boolean,
    uploadProgress: UploadClient.Progress?,
    onCancelUpload: () -> Unit,
    fetchAudioTags: (suspend (String) -> AudioTags?)? = null,
    staged: ChatViewModel.StagedUpload? = null,
    onClearStaged: () -> Unit = {},
    onSendStaged: (String) -> Unit = {},
) {
    var draft by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue("")) }
    var showEmotes by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    // A PM only ever names its two participants, so those are the only mentions to light up.
    val mentionNicks = remember(nickname, me) { listOfNotNull(nickname, me) }
    LaunchedEffect(canSend) {
        if (!canSend) showEmotes = false
    }

    // The same follow rule as the main chat — see ChatContent for why the intent has to be kept
    // apart from the layout fact. A PM window is where the keyboard is up most of the time, so
    // this is the window the bug hurt most.
    val atBottom by remember {
        derivedStateOf {
            ChatScroll.atBottom(
                lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index,
                totalItems = listState.layoutInfo.totalItemsCount,
            )
        }
    }
    var following by remember { mutableStateOf(true) }
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var userScrollStarted by remember { mutableStateOf(false) }
    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            userScrollStarted = true
        } else if (userScrollStarted) {
            snapshotFlow { listState.isScrollInProgress }.first { scrolling -> !scrolling }
            following = ChatScroll.followAfterScroll(
                currentlyFollowing = following,
                userScrollFinished = true,
                atBottom = atBottom,
            )
            userScrollStarted = false
        }
    }
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && following) listState.animateScrollToItem(messages.lastIndex)
    }
    val viewportHeight by remember { derivedStateOf { listState.layoutInfo.viewportSize.height } }
    val density = LocalDensity.current
    val imeBottom = WindowInsets.ime.getBottom(density)
    LaunchedEffect(viewportHeight, imeBottom) {
        // Wait until the resized dialog has produced a list layout before snapping to its end.
        withFrameNanos { }
        if (messages.isNotEmpty() && following) listState.scrollToItem(messages.lastIndex)
    }

    Dialog(
        // Back and a tap outside minimise rather than close: losing a conversation should take a
        // deliberate press on ✕, not a stray gesture.
        onDismissRequest = onMinimise,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        // Its own window, so it needs its own soft-input mode; without this the window never
        // shrinks for the keyboard and the conversation stays buried behind it.
        AdjustResizeForKeyboard()
        Box(Modifier.fillMaxSize().imePadding().padding(12.dp), contentAlignment = Alignment.Center) {
            Win98Window(
                title = stringResource(R.string.pm_title, nickname),
                modifier = Modifier.fillMaxWidth().fillMaxHeight(0.85f),
                icon = R.drawable.ic_win_chat,
                onMinimize = onMinimise,
                onClose = onClose,
            ) {
                Column(
                    Modifier.fillMaxWidth().weight(1f).background(Win98.Sunken).sunkenDeep()
                        .padding(3.dp),
                ) {
                    if (messages.isEmpty()) {
                        Text(
                            stringResource(R.string.pm_hint, nickname),
                            fontSize = 12.sp, fontFamily = W95FA, color = Win98.InkDim,
                            modifier = Modifier.padding(8.dp),
                        )
                    } else {
                        SelectionContainer {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize().win98ScrollBar(listState),
                                state = listState,
                                verticalArrangement = Arrangement.Bottom,
                            ) {
                                itemsIndexed(messages) { index, msg ->
                                    val messageVisible by remember(listState, index) {
                                        derivedStateOf {
                                            ChatMediaVisibility.isVisible(
                                                messageIndex = index,
                                                visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index },
                                            )
                                        }
                                    }
                                    ChatLine(msg, colors, mentionNicks = mentionNicks, me = me, badge = roster[msg.user] ?: UserRoster.Badge.NONE, onOpenLink = onOpenLink)
                                    MediaPreviews(
                                        messageKey = "pm:$nickname:${msg.timestamp}:$index",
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
                Spacer(Modifier.height(6.dp))

                if (showEmotes) {
                    EmotePicker(onPick = { shortcut ->
                        val t = draft.text
                        val next = if (t.isEmpty() || t.endsWith(" ")) "$t$shortcut " else "$t $shortcut "
                        draft = androidx.compose.ui.text.input.TextFieldValue(
                            next, androidx.compose.ui.text.TextRange(next.length),
                        )
                    })
                    Spacer(Modifier.height(6.dp))
                }

                // Inline suggestions while typing, as in the main channel. A PM has only two
                // participants, so the other one is the sole mention to complete — plus emotes.
                val autocomplete = remember(draft.text, nickname, me) {
                    me?.let {
                        net.yumicoradio.android.chat.ChatAutocomplete.suggest(draft.text, listOf(nickname), it)
                    }
                }
                autocomplete?.let { ac ->
                    AutocompleteBar(
                        suggestions = ac.suggestions,
                        onPick = { s ->
                            val next = net.yumicoradio.android.chat.ChatAutocomplete.apply(draft.text, ac.triggerStart, s)
                            draft = androidx.compose.ui.text.input.TextFieldValue(
                                next, androidx.compose.ui.text.TextRange(next.length),
                            )
                        },
                    )
                    Spacer(Modifier.height(6.dp))
                }

                staged?.let { s ->
                    UploadStagingBar(s.name, s.size, s.isImage, onClear = onClearStaged)
                    Spacer(Modifier.height(6.dp))
                }

                ChatInput(
                    value = draft,
                    onValue = { draft = it },
                    onSend = {
                        if (staged != null) {
                            onSendStaged(draft.text)
                            draft = androidx.compose.ui.text.input.TextFieldValue("")
                            following = true
                        } else if (!sending) {
                            sending = true
                            onSend(draft.text) { delivered ->
                                sending = false
                                if (delivered) {
                                    draft = androidx.compose.ui.text.input.TextFieldValue("")
                                    following = true
                                }
                            }
                        }
                    },
                    enabled = canSend && !sending,
                    emotesShown = showEmotes,
                    onToggleEmotes = { showEmotes = !showEmotes },
                    // Same upload endpoint as the channel; only the message announcing the URL
                    // differs, going out as a private-message to this conversation.
                    uploadsEnabled = uploadsEnabled && canSend && !sending,
                    onUpload = onUpload,
                )

                if (uploading) {
                    Spacer(Modifier.height(6.dp))
                    UploadProgress(uploadProgress, onCancel = onCancelUpload)
                }
            }
        }
    }
}
