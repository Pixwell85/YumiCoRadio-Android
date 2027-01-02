// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import net.yumicoradio.android.R
import androidx.compose.ui.res.stringResource
import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri as AndroidUri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.core.content.ContextCompat
import net.yumicoradio.android.chat.ChatAutocomplete
import net.yumicoradio.android.chat.EveryoneMention
import net.yumicoradio.android.chat.ChatEntryAction
import net.yumicoradio.android.chat.chatEntryAction
import net.yumicoradio.android.chat.UserRoster
import net.yumicoradio.android.chat.ModerationPolicy
import net.yumicoradio.android.chat.UploadAction
import net.yumicoradio.android.chat.uploadAction
import net.yumicoradio.android.chat.NotificationMode
import net.yumicoradio.android.chat.BackgroundProtectionMonitor
import net.yumicoradio.android.chat.currentOem
import net.yumicoradio.android.chat.notificationSettingsIntent
import net.yumicoradio.android.chat.openBatterySettings
import net.yumicoradio.android.chat.openOemSettings
import net.yumicoradio.android.chat.readBatteryExemption
import net.yumicoradio.android.chat.readNotificationAccess
import net.yumicoradio.android.chat.readLastProcessExitSummary
import net.yumicoradio.android.chat.shouldShowBackgroundPrompt
import net.yumicoradio.android.chat.model.ConnectionState
import net.yumicoradio.android.chat.model.ChatChannel
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import net.yumicoradio.android.chat.ChatCommand
import net.yumicoradio.android.chat.model.ChatMessage
import net.yumicoradio.android.chat.model.ChatUser
import net.yumicoradio.android.chat.model.NickState
import net.yumicoradio.android.ui.components.*
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

@Composable
fun ColumnScope.ChatContent(
    vm: ChatViewModel,
    playerVm: PlayerViewModel,
    onOpenAccount: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
        val maxUserListHeightDp = UserListLayout.maxHeightDp(maxHeight.value)
        Column(Modifier.fillMaxSize()) {
            ChatContentBody(vm, playerVm, maxUserListHeightDp, onOpenAccount)
        }
    }
}

@Composable
private fun ColumnScope.ChatContentBody(
    vm: ChatViewModel,
    playerVm: PlayerViewModel,
    maxUserListHeightDp: Float,
    onOpenAccount: () -> Unit,
) {
    val state by vm.state.collectAsState()
    val users by vm.users.collectAsState()
    val nickState by vm.nick.collectAsState()
    val connection by vm.connection.collectAsState()
    val notice by vm.notice.collectAsState()
    val colors by vm.colors.collectAsState()
    val storedNick by vm.storedNick.collectAsState()
    val accountUsername by vm.accountUsername.collectAsState()
    val rememberPassword by vm.rememberPassword.collectAsState()
    val separatePresenceActivity by vm.separatePresenceActivity.collectAsState()

    // A TextFieldValue, not a String, so a programmatic edit (autocomplete, the emote picker) can put
    // the caret at the end — a String field would leave it at the old offset, mid-word.
    var draft by remember { mutableStateOf(TextFieldValue("")) }
    // Lets the toolbar reopen the nickname dialog while already joined.
    var askNick by remember { mutableStateOf(false) }
    var showUsers by remember { mutableStateOf(false) }
    var showEmotes by remember { mutableStateOf(false) }
    var showQuota by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showUploadAccountRequired by remember { mutableStateOf(false) }
    var showOptions by remember { mutableStateOf(false) }
    var showStatusMenu by remember { mutableStateOf(false) }
    var showStaffTools by remember { mutableStateOf(false) }
    var moderationTarget by remember { mutableStateOf<ChatUser?>(null) }
    // A tap on a name in a message, or a long press in the user list.
    var personTarget by remember { mutableStateOf<PersonTarget?>(null) }
    var showIgnored by remember { mutableStateOf(false) }
    var replyTarget by remember { mutableStateOf<ChatMessage?>(null) }
    val composerFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val nowPlaying by playerVm.nowPlaying.collectAsState()
    val ignoredNames by vm.ignored.collectAsState()
    // Preserves the old one-entry-only rule while still waiting for DataStore. Without this guard,
    // a deliberate Disconnect would immediately satisfy the keyed startup effect and auto-join.
    var entryHandled by remember { mutableStateOf(false) }

    val quota by vm.quota.collectAsState()
    val status by vm.status.collectAsState()
    val pm by vm.pm.collectAsState()
    val uploadsEnabled by vm.uploadsEnabled.collectAsState()
    val uploadAccessAllowed by vm.uploadAccessAllowed.collectAsState()
    val chatEnabled by vm.chatEnabled.collectAsState()
    val uploading by vm.uploading.collectAsState()
    val uploadProgress by vm.uploadProgress.collectAsState()
    val staged by vm.staged.collectAsState()
    val context = LocalContext.current
    val lastProcessExit = remember(context) { readLastProcessExitSummary(context) }

    var showBackgroundHelp by remember { mutableStateOf(false) }
    var notificationAccess by remember { mutableStateOf(readNotificationAccess(context)) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        notificationAccess = readNotificationAccess(context)
    }
    val requestNotifications = {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // Seeded from the real value so a not-exempt user is not missed on the first joined frame; the
    // effect below refreshes it whenever the user returns from the settings screen.
    var batteryExemption by remember { mutableStateOf(readBatteryExemption(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            batteryExemption = readBatteryExemption(context)
            notificationAccess = readNotificationAccess(context)
        }
    }

    val stayConnected by vm.stayConnected.collectAsState()
    val protectionStatus by BackgroundProtectionMonitor.status.collectAsState()
    val batteryPromptDismissed by vm.batteryPromptDismissed.collectAsState()
    // Explain protection once when either Android sleep policy or notifications need attention.
    // The flag is persisted only when the user dismisses the dialog; merely showing it is not proof
    // that any setting was changed. The Options row can always reopen it later.
    LaunchedEffect(
        nickState, stayConnected, batteryExemption,
        notificationAccess.needsAttention, batteryPromptDismissed,
    ) {
        if (shouldShowBackgroundPrompt(
                hasSession = nickState is NickState.Joined,
                stayConnected = stayConnected,
                batteryExemption = batteryExemption,
                notificationNeedsAttention = notificationAccess.needsAttention,
                dismissed = batteryPromptDismissed,
            )
        ) {
            // Close Options first: enabling "Stay connected" from inside that dialog is the trigger's
            // most natural path, and two stacked dialogs would otherwise render at once.
            showOptions = false
            showBackgroundHelp = true
        }
    }

    // Which conversation the next pick belongs to: a nickname for a PM, null for the channel.
    // Held outside the launcher because the result arrives long after the button was pressed.
    var uploadTarget by rememberSaveable { mutableStateOf<String?>(null) }

    // The system picker grants access to the one file chosen, so the app needs no storage
    // permission of its own.
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        // A cancelled pick still has to release the hold taken when the picker was launched.
        if (uri != null) vm.stageUpload(uri, uploadTarget) else vm.releaseTransferHold()
    }
    val openLink: (String) -> Unit = { url ->
        // Only hand http(s) links to the OS. A chat message is untrusted input; ACTION_VIEW on an
        // arbitrary scheme (intent:, custom deep links) could route into another app.
        if (url.startsWith("http://") || url.startsWith("https://")) {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, AndroidUri.parse(url)))
            }
        }
    }
    val openExternalVideo: (String) -> Boolean = { url ->
        if (!url.startsWith("http://") && !url.startsWith("https://")) {
            false
        } else {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(AndroidUri.parse(url), "video/*")
                }
                context.startActivity(Intent.createChooser(intent, context.getString(R.string.chat_open_video_with)))
                true
            }.getOrDefault(false)
        }
    }
    // One owner spans the public channel and every PM. It creates no ExoPlayer until a visible
    // inline Play control is pressed, and its lifecycle hook releases that player on background.
    val videoSession = rememberChatVideoSession(playerVm)
    val inlineVideo = InlineVideoBinding(
        activeKey = videoSession.activeKey,
        activeUrl = videoSession.activeUrl,
        fullscreenKey = videoSession.fullscreenKey,
        player = videoSession.player,
        errorKey = videoSession.errorKey,
        volume = videoSession.volume,
        play = videoSession::play,
        updateVisibility = videoSession::updateVisibility,
        enterFullscreen = videoSession::enterFullscreen,
        exitFullscreen = videoSession::exitFullscreen,
        setVolume = videoSession::updateVolume,
        toggleMute = videoSession::toggleMute,
        openExternal = { key, url -> videoSession.openExternal(key, url, openExternalVideo) },
    )
    FullscreenChatVideo(inlineVideo)
    val messages = state.buffer(state.active)
    val channelWritable = state.active.writable

    // For highlighting @mentions: the names to match, and who "you" are so a mention of yourself
    // stands out more than one of someone else — exactly as the website does it.
    val mentionNicks = remember(users) { users.map { it.nickname } }
    // The rank badge to draw before a speaker's nick, looked up by name from the live user list —
    // so a line shows the same @/+ the roster does. Absent (left, or a stale line) means no badge.
    val roster = remember(users) { users.associate { it.nickname to UserRoster.badge(it) } }
    val me = (nickState as? NickState.Joined)?.nickname
    val moderationActor = remember(users, me) {
        users.firstOrNull { user -> user.nickname.equals(me, ignoreCase = true) }
    }

    val isStaff: (String) -> Boolean = { name ->
        users.any { it.nickname.equals(name, ignoreCase = true) && ModerationPolicy.canModerate(it) }
    }
    val canIgnore: (String) -> Boolean = { !it.equals(me, ignoreCase = true) && !isStaff(it) }
    val cannotIgnoreText = stringResource(R.string.chat_cannot_ignore)
    val noSongText = stringResource(R.string.chat_np_unavailable)
    val songLine = ChatCommand.nowPlaying(nowPlaying.artist, nowPlaying.title)
    val cancelReply = {
        replyTarget?.let { draft = draft.text.removePrefix(replyPrefix(it, me)).let { t -> TextFieldValue(t, TextRange(t.length)) } }
        replyTarget = null
    }
    val startReply: (ChatMessage) -> Unit = { message ->
        cancelReply()
        replyTarget = message
        // The @name also tells Telegram and older versions of the app, which do not show the quote.
        val prefix = replyPrefix(message, me)
        val text = if (draft.text.startsWith(prefix)) draft.text else prefix + draft.text
        draft = TextFieldValue(text, TextRange(text.length))
        vm.onUserActivity()
        scope.launch {
            delay(150)   // the dialog has to give the window back before the keyboard can open
            runCatching { composerFocus.requestFocus() }
        }
    }

    // Whether the list keeps up with the conversation; see ChatMessageList.
    val following = remember { mutableStateOf(true) }

    ChatToolbar(
        canConnect = storedNick != null && connection != ConnectionState.CONNECTED,
        canDisconnect = connection != ConnectionState.DISCONNECTED,
        canChangeNickname = accountUsername == null,
        usersShown = showUsers,
        userCount = users.size,
        status = status,
        onConnect = {
            val saved = storedNick
            if (saved != null) {
                if (saved.isBlank()) askNick = true else vm.join(saved)
            }
        },
        onDisconnect = { vm.leave() },
        onNickname = { if (accountUsername == null) { vm.onUserActivity(); askNick = true } },
        onToggleUsers = { vm.onUserActivity(); showUsers = !showUsers },
        onStatus = { vm.onUserActivity(); showStatusMenu = true },
        onClear = { vm.onUserActivity(); showClearConfirm = true },
        onQuota = { vm.onUserActivity(); vm.refreshQuota(); showQuota = true },
        canShareSong = nickState is NickState.Joined && channelWritable && songLine != null,
        // Into the composer, not straight to everyone: a stray tap must not post.
        onShareSong = {
            vm.onUserActivity()
            songLine?.let { val t = "/me ${it.text}"; draft = TextFieldValue(t, TextRange(t.length)) }
        },
        onOptions = { vm.onUserActivity(); showOptions = true },
    )
    if (showOptions) {
        val nickColor by vm.nickColor.collectAsState()
        val nickState by vm.nick.collectAsState()
        val userList by vm.users.collectAsState()
        val joinedNick = (nickState as? net.yumicoradio.android.chat.model.NickState.Joined)?.nickname
        val myNick = joinedNick ?: storedNick.orEmpty()
        // The roster contract is authoritative, but only its explicit admin/voice roles count.
        val myReserved = accountUsername == null && UserRoster.isCurrentNicknameReserved(nickState, userList)
        val notifyMode by vm.notificationMode.collectAsState()
        val fontSize by vm.chatFontSize.collectAsState()
        val showTimestamps by vm.showTimestamps.collectAsState()
        val options = ChatOptions(nickColor, fontSize, showTimestamps, separatePresenceActivity, notifyMode, stayConnected, rememberPassword)
        ChatOptionsDialog(
            saved = options,
            nick = myNick,
            showReserved = myReserved,
            batteryExemption = batteryExemption,
            notificationAccess = notificationAccess,
            onOpenBackgroundReliability = { showBackgroundHelp = true },
            ignoredCount = ignoredNames.size,
            onOpenIgnored = { showIgnored = true },
            onApply = { next ->
                // Only what changed: some of these also talk to the server or ask for a permission.
                if (next.nickColor != options.nickColor) vm.setNickColor(next.nickColor)
                if (next.fontSize != options.fontSize) vm.setChatFontSize(next.fontSize)
                if (next.timestamps != options.timestamps) vm.setShowTimestamps(next.timestamps)
                if (next.separatePresence != options.separatePresence) vm.setSeparatePresenceActivity(next.separatePresence)
                if (next.rememberPassword != options.rememberPassword) vm.setRememberPassword(next.rememberPassword)
                if (next.notify != options.notify) vm.setNotificationMode(next.notify)
                if (next.stayConnected != options.stayConnected) vm.setStayConnected(next.stayConnected)
                if ((next.notify != options.notify && next.notify != NotificationMode.NONE) ||
                    (next.stayConnected && !options.stayConnected)
                ) requestNotifications()
            },
            onDismiss = { showOptions = false },
        )
    }
    if (showStatusMenu) {
        StatusMenu(
            current = status,
            onPick = { vm.setStatus(it); showStatusMenu = false },
            onStaffTools = if (ModerationPolicy.canModerate(moderationActor)) ({
                showStatusMenu = false
                showStaffTools = true
            }) else null,
            onDismiss = { showStatusMenu = false },
        )
    }
    if (showStaffTools && ModerationPolicy.canModerate(moderationActor)) {
        StaffToolsDialog(
            uploadsEnabled = uploadsEnabled,
            chatEnabled = chatEnabled,
            onToggleUploads = { vm.setUploadsEnabled(!uploadsEnabled) },
            onPurgeUploads = vm::purgeUploads,
            onToggleChat = { vm.setChatEnabled(!chatEnabled) },
            onDismiss = { showStaffTools = false },
        )
    }
    if (showBackgroundHelp) {
        BackgroundReliabilityDialog(
            batteryExemption = batteryExemption,
            notificationAccess = notificationAccess,
            protectionStatus = protectionStatus,
            lastProcessExit = lastProcessExit,
            oem = currentOem(),
            onRequestNotifications = requestNotifications,
            onOpenNotificationSettings = {
                runCatching { context.startActivity(notificationSettingsIntent(context)) }
            },
            onOpenBattery = { openBatterySettings(context) },
            onOpenOem = { openOemSettings(context, currentOem()) },
            onDismiss = {
                vm.dismissBatteryPrompt()
                showBackgroundHelp = false
            },
        )
    }
    Spacer(Modifier.height(6.dp))

    if (showUsers) {
        UserListPanel(
            users = users,
            colors = colors,
            onPick = { vm.onUserActivity(); vm.openPm(it) },
            onLongPick = { target ->
                vm.onUserActivity()
                if (ModerationPolicy.actionsFor(moderationActor, target).isNotEmpty()) moderationTarget = target
                else if (!target.nickname.equals(me, ignoreCase = true)) personTarget = PersonTarget(target.nickname)
            },
            ignored = state.ignored,
            modifier = Modifier.heightIn(max = maxUserListHeightDp.dp),
        )
        Spacer(Modifier.height(6.dp))
    }

    ChannelBar(
        active = state.active,
        activityEnabled = state.separatePresenceActivity,
        unread = state.unread,
        onPick = { vm.onUserActivity(); if (it != state.active) cancelReply(); vm.switchChannel(it) },
        pmThreads = pm.open.toList(),
        pmUnread = pm.unread,
        activePm = pm.active,
        onPickPm = { vm.onUserActivity(); vm.openPm(it) },
    )
    Spacer(Modifier.height(6.dp))

    ChatMessageList(
        messages = messages,
        channel = state.active,
        connected = connection == ConnectionState.CONNECTED,
        following = following,
        users = users,
        colors = colors,
        me = me,
        roster = roster,
        mentionNicks = mentionNicks,
        inlineVideo = inlineVideo,
        fetchAudioTags = vm::audioTags,
        onOpenLink = openLink,
        onPerson = { personTarget = it },
        modifier = Modifier.weight(1f),
    )
    Spacer(Modifier.height(4.dp))

    Text(
        stringResource(
            R.string.chat_online_in, users.size,
            if (state.active == ChatChannel.ACTIVITY) stringResource(R.string.chat_activity) else state.active.label,
        ),
        fontSize = 11.sp, fontFamily = W95FA, color = Win98.Ink,
    )
    Spacer(Modifier.height(6.dp))

    if (showEmotes && channelWritable) {
        EmotePicker(onPick = { shortcut ->
            vm.onUserActivity()
            // Appended with a trailing space so shortcuts never run into each other or the next word.
            val t = draft.text
            val next = if (t.isEmpty() || t.endsWith(" ")) "$t$shortcut " else "$t $shortcut "
            draft = TextFieldValue(next, TextRange(next.length))
        })
        Spacer(Modifier.height(6.dp))
    }

    // Inline suggestions for the @mention or :emote: being typed, above the composer. Only while
    // joined — a disconnected composer is disabled, so it must not float a suggestion bar.
    val autocomplete = remember(draft.text, users, me, channelWritable) {
        if (channelWritable) me?.let {
            val everyone = if (EveryoneMention.canCall(it, users)) listOf(EveryoneMention.NAME) else emptyList()
            ChatAutocomplete.suggest(draft.text, everyone + users.map { user -> user.nickname }, it)
        } else null
    }
    autocomplete?.let { ac ->
        AutocompleteBar(
            suggestions = ac.suggestions,
            onPick = { s ->
                val next = ChatAutocomplete.apply(draft.text, ac.triggerStart, s)
                draft = TextFieldValue(next, TextRange(next.length))
                vm.onUserActivity()
            },
        )
        Spacer(Modifier.height(6.dp))
    }

    staged?.takeIf { it.target == null && channelWritable }?.let { s ->
        UploadStagingBar(s.name, s.size, s.isImage, onClear = { vm.clearStaged() })
        Spacer(Modifier.height(4.dp))
    }
    replyTarget?.takeIf { channelWritable }?.let { target ->
        ComposerBar("${target.user}: ${target.text}", onClear = { cancelReply() })
        Spacer(Modifier.height(4.dp))
    }
    val channelUploadAction = uploadAction(
        composerEnabled = nickState is NickState.Joined && channelWritable,
        uploadsEnabled = uploadsEnabled,
        accessAllowed = uploadAccessAllowed,
        uploading = uploading,
    )
    ChatInput(
        value = draft,
        // Typing resets the auto-away clock — but only on a real content change. Some IMEs re-emit
        // onValueChange with the same text during composition, which must not count as activity.
        onValue = { val changed = it.text != draft.text; draft = it; if (changed) vm.onUserActivity() },
        // Speaking rejoins the conversation: having your own message land off-screen because you
        // had scrolled up to read back is never what you meant. A staged file leaves on this Send,
        // with any typed text going first as its own line.
        onSend = {
            val s = staged
            val replyId = replyTarget?.messageId
            var keep = false
            if (s != null && s.target == null) vm.sendStaged(draft.text, replyId)
            else when (val command = ChatCommand.parse(draft.text)) {
                is ChatCommand.Say -> vm.send(command, replyId)
                ChatCommand.NowPlaying ->
                    if (songLine != null) vm.send(songLine, replyId) else { vm.showNotice(noSongText); keep = true }
                is ChatCommand.Ignore -> when {
                    command.nickname.isEmpty() -> showIgnored = true
                    !canIgnore(command.nickname) -> vm.showNotice(cannotIgnoreText.format(command.nickname))
                    else -> vm.setIgnored(command.nickname, ignoredNames.none { it.equals(command.nickname, ignoreCase = true) })
                }
            }
            if (!keep) { draft = TextFieldValue(""); replyTarget = null }
            following.value = true
        },
        focusRequester = composerFocus,
        enabled = nickState is NickState.Joined && channelWritable,
        emotesShown = showEmotes,
        onToggleEmotes = { showEmotes = !showEmotes; vm.onUserActivity() },
        uploadsEnabled = channelUploadAction != UploadAction.DISABLED,
        onUpload = {
            when (channelUploadAction) {
                UploadAction.DISABLED -> Unit
                UploadAction.REQUIRE_ACCOUNT -> showUploadAccountRequired = true
                UploadAction.PICK_FILE -> {
                    uploadTarget = null
                    vm.holdForTransfer()
                    pickFile.launch("*/*")
                }
            }
        },
    )

    // Joining on arrival is what makes the Chat tab feel like opening a chat. It only asks for a
    // nickname when there is none to use — pressing Disconnect must never summon this dialog.
    LaunchedEffect(connection, nickState, storedNick, entryHandled) {
        if (!entryHandled) {
            when (val action = chatEntryAction(connection, nickState, storedNick)) {
                ChatEntryAction.WAIT -> Unit
                ChatEntryAction.ASK_NICKNAME -> {
                    entryHandled = true
                    askNick = true
                }
                ChatEntryAction.NONE -> entryHandled = true
                is ChatEntryAction.JoinNickname -> {
                    entryHandled = true
                    vm.join(action.nickname)
                }
            }
        }
    }

    // Dialogs. The nickname is remembered between launches; the password never is.
    when (val ns = nickState) {
        is NickState.NeedsNick -> if (accountUsername == null)
            NickDialog(
                initial = storedNick.orEmpty(),
                onCancel = { askNick = false; vm.cancelNickPrompt() },
                onJoin = { askNick = false; vm.join(it) },
            )
        is NickState.NeedsPassword -> if (accountUsername == null)
            PasswordDialog(
                nickname = ns.nickname,
                rememberInitial = rememberPassword,
                onSubmit = { pw, rem -> vm.submitPassword(ns.nickname, pw, rem) },
                onCancel = { vm.leave() },
            )
        is NickState.SettingPassword -> if (accountUsername == null)
            SetPasswordDialog(
                slot = ns.slot,
                error = ns.error,
                onSubmit = { vm.submitReservePassword(it) },
                onCancel = { vm.cancelReservePassword(ns.previousNick) },
            )
        is NickState.Rejected -> if (accountUsername == null)
            NickDialog(
                initial = ns.nickname,
                error = when (ns.reason) {
                    "taken" -> stringResource(R.string.nick_taken)
                    "invalid" -> stringResource(R.string.nick_invalid)
                    else -> stringResource(R.string.nick_refused)
                },
                onCancel = { askNick = false; vm.cancelNickPrompt() },
                onJoin = { vm.join(it) },
            )
        else -> Unit
    }

    // Asked for from the toolbar, or by a connect attempt with no stored nickname. Always
    // cancellable — joining again under a new nickname is what the server's `join` does, so there
    // is nothing to undo if the user changes their mind.
    if (askNick && accountUsername == null && nickState !is NickState.NeedsNick) {
        NickDialog(
        initial = storedNick.orEmpty(),
            onJoin = { askNick = false; vm.join(it) },
            onCancel = { askNick = false },
        )
    }

    if (uploading) {
        Spacer(Modifier.height(4.dp))
        UploadProgress(uploadProgress, onCancel = vm::cancelUpload)
    }

    if (showQuota) QuotaDialog(quota, uploadsEnabled, onDismiss = { showQuota = false })

    if (showClearConfirm) ClearDialog(onClear = vm::clearPublicHistory, onDismiss = { showClearConfirm = false })

    personTarget?.let { target ->
        val name = target.nickname
        PersonDialog(
            target = target,
            canReply = target.message?.messageId != null && nickState is NickState.Joined && channelWritable,
            canPm = !name.equals(me, ignoreCase = true) && users.any { it.nickname == name },
            isIgnored = name.lowercase() in state.ignored,
            canIgnore = canIgnore(name),
            onReply = { target.message?.let(startReply) },
            onPm = { vm.onUserActivity(); vm.openPm(name) },
            onIgnore = { vm.setIgnored(name, name.lowercase() !in state.ignored) },
            onDismiss = { personTarget = null },
        )
    }

    if (showIgnored) {
        IgnoredDialog(ignoredNames.sortedBy { it.lowercase() }, onRemove = { vm.setIgnored(it, false) }, onDismiss = { showIgnored = false })
    }

    moderationTarget?.let { target ->
        val actions = ModerationPolicy.actionsFor(moderationActor, target)
        if (actions.isNotEmpty()) {
            ModerationDialog(
                target = target,
                actions = actions,
                uploadsEnabled = uploadsEnabled,
                chatEnabled = chatEnabled,
                onAction = { action ->
                    vm.moderate(target.nickname, action)
                    moderationTarget = null
                },
                onToggleUploads = {
                    vm.setUploadsEnabled(!uploadsEnabled)
                    moderationTarget = null
                },
                onPurgeUploads = {
                    vm.purgeUploads()
                    moderationTarget = null
                },
                onToggleChat = {
                    vm.setChatEnabled(!chatEnabled)
                    moderationTarget = null
                },
                isIgnored = target.nickname.lowercase() in state.ignored,
                onIgnore = if (canIgnore(target.nickname)) ({
                    vm.setIgnored(target.nickname, target.nickname.lowercase() !in state.ignored)
                    moderationTarget = null
                }) else null,
                onDismiss = { moderationTarget = null },
            )
        }
    }

    pm.active?.let { nick ->
        val pmUploadAction = uploadAction(
            composerEnabled = connection == ConnectionState.CONNECTED &&
                nickState is NickState.Joined && pm.isOnline(nick),
            uploadsEnabled = uploadsEnabled,
            accessAllowed = uploadAccessAllowed,
            uploading = uploading,
        )
        PmWindow(
            nickname = nick,
            messages = pm.messages(nick),
            colors = colors,
            me = me,
            roster = roster,
            canSend = connection == ConnectionState.CONNECTED &&
                nickState is NickState.Joined && pm.isOnline(nick),
            onSend = { text, result -> vm.sendPm(nick, text, result) },
            onMinimise = { vm.closePm() },
            onClose = { vm.hidePm(nick) },
            onOpenLink = openLink,
            inlineVideo = inlineVideo,
            uploadsEnabled = pmUploadAction != UploadAction.DISABLED,
            onUpload = {
                when (pmUploadAction) {
                    UploadAction.DISABLED -> Unit
                    UploadAction.REQUIRE_ACCOUNT -> showUploadAccountRequired = true
                    UploadAction.PICK_FILE -> {
                        uploadTarget = nick
                        vm.holdForTransfer()
                        pickFile.launch("*/*")
                    }
                }
            },
            uploading = uploading,
            uploadProgress = uploadProgress,
            onCancelUpload = vm::cancelUpload,
            fetchAudioTags = vm::audioTags,
            staged = staged?.takeIf { it.target == nick },
            onClearStaged = { vm.clearStaged() },
            onSendStaged = { vm.sendStaged(it) },
        )
    }

    // Render after the PM window so a blocked PM upload cannot hide this explanation behind it.
    if (showUploadAccountRequired) {
        UploadAccountDialog(onOpenAccount, onDismiss = { showUploadAccountRequired = false })
    }

    notice?.let { text ->
        Win98Dialog(
            title = stringResource(R.string.chat_notice_title),
            onDismiss = { vm.clearNotice() },
            buttons = { Win98Button(stringResource(R.string.ok)) { vm.clearNotice() } },
        ) {
            DialogText(text)
        }
    }
}
