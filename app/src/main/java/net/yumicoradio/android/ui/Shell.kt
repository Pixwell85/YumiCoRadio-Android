// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import android.media.RingtoneManager
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.flow.first
import net.yumicoradio.android.R
import net.yumicoradio.android.YumiApp
import net.yumicoradio.android.chat.ChatConnectionService
import net.yumicoradio.android.chat.NotificationMode
import net.yumicoradio.android.chat.model.NickState
import net.yumicoradio.android.ui.components.LocalChatFontScale
import net.yumicoradio.android.ui.components.LocalChatShowTimestamps
import net.yumicoradio.android.ui.components.NowPlayingStrip
import net.yumicoradio.android.ui.components.PlayerControls
import net.yumicoradio.android.ui.components.StartItem
import net.yumicoradio.android.ui.components.TaskButton
import net.yumicoradio.android.ui.components.Taskbar
import net.yumicoradio.android.ui.components.voteLed
import net.yumicoradio.android.ui.components.Win98Window
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98Dialog
import net.yumicoradio.android.ui.theme.Win98
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ratings.VoteChoice

/** Enum, not a sealed interface: rememberSaveable's autoSaver needs a Serializable value. */
enum class Screen { Player, History, Rankings, MyVotes, Schedule, Options, About, Chat, Contact, Account }

internal fun shouldRefreshVote(previous: Screen, current: Screen): Boolean =
    previous != Screen.Player && current == Screen.Player

internal fun canOpenMyVotes(signedIn: Boolean): Boolean = true

/**
 * The window the taskbar's own slot remembers. The player and a pinned chat have their own buttons,
 * so visiting either leaves that slot on the window the user opened from the Start menu.
 */
internal fun rememberedTaskWindow(openWindow: Screen?, screen: Screen, chatPinned: Boolean): Screen? =
    if (screen == Screen.Player || (screen == Screen.Chat && chatPinned)) openWindow else screen

/** The taskbar's buttons: the player, the chat while it is kept connected, then that open window. */
internal fun taskbarWindows(openWindow: Screen?, chatPinned: Boolean): List<Screen> = buildList {
    add(Screen.Player)
    if (chatPinned) add(Screen.Chat)
    if (openWindow != null && openWindow !in this) add(openWindow)
}

internal data class MiniPlayerVoteControls(
    val likeActive: Boolean,
    val dislikeActive: Boolean,
    val enabled: Boolean,
)

internal fun miniPlayerVoteControls(vote: VoteChoice, loading: Boolean) = MiniPlayerVoteControls(
    likeActive = vote == VoteChoice.LIKE,
    dislikeActive = vote == VoteChoice.DISLIKE,
    enabled = !loading,
)

@Composable
fun Shell(
    vm: PlayerViewModel,
    onShare: (String) -> Unit,
    onSleep: () -> Unit,
    onMinimize: () -> Unit,
    onQuit: () -> Unit,
    openChatSignal: Int = 0,
    openPlayerSignal: Int = 0,
) {
    var screen by rememberSaveable { mutableStateOf(Screen.Player) }
    var previousScreen by remember { mutableStateOf(Screen.Player) }
    var openWindow by rememberSaveable { mutableStateOf<Screen?>(null) }
    val ratingsVm: RatingsViewModel = viewModel()
    val context = LocalContext.current
    val app = context.applicationContext as YumiApp
    // Null until the stored preference arrives: the chat's own slot is not given away in that frame.
    val chatPinned by app.prefs.stayConnected.collectAsState(initial = null)

    LaunchedEffect(screen, chatPinned) {
        if (shouldRefreshVote(previousScreen, screen)) ratingsVm.refreshVote()
        chatPinned?.let { openWindow = rememberedTaskWindow(openWindow, screen, it) }
        previousScreen = screen
    }

    // A chat notification was tapped: jump to the Chat tab. Keyed on the signal so a fresh tap while
    // the app is already open still switches, and so the initial value from a cold launch works too.
    LaunchedEffect(openChatSignal) {
        if (openChatSignal > 0) screen = Screen.Chat
    }

    // The media notification was tapped: land on the Player, whatever tab was last open.
    LaunchedEffect(openPlayerSignal) {
        if (openPlayerSignal > 0) screen = Screen.Player
    }

    // A PM ding while the app is on screen (any tab). repeatOnLifecycle(STARTED) means it does not
    // fire in the background — there, ChatConnectionService's own notification already sounds.
    val uriHandler = LocalUriHandler.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            app.chat.pmSound.collect {
                // Respect "Nothing" the same way the notifications do: a user who silenced chat
                // should not be dinged either.
                if (app.prefs.notificationMode.first() == NotificationMode.NONE) return@collect
                runCatching {
                    RingtoneManager
                        .getRingtone(context, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
                        ?.play()
                }
            }
        }
    }

    // Android Back brings the player to the front and leaves the window on the taskbar; the window's
    // own X closes it.
    val back = { screen = Screen.Player }
    val close = {
        if (openWindow == screen) openWindow = null
        screen = Screen.Player
    }
    BackHandler(enabled = screen != Screen.Player) { back() }

    fun openMenuDestination(destination: MenuDestination) {
        screen = when (destination) {
            MenuDestination.HISTORY -> Screen.History
            MenuDestination.RANKINGS -> Screen.Rankings
            MenuDestination.SCHEDULE -> Screen.Schedule
            MenuDestination.OPTIONS -> Screen.Options
            MenuDestination.CHAT -> Screen.Chat
            MenuDestination.ACCOUNT -> Screen.Account
            MenuDestination.CONTACT -> Screen.Contact
            MenuDestination.ABOUT -> Screen.About
            MenuDestination.WEBSITE -> {
                runCatching { uriHandler.openUri("https://yumicoradio.net") }
                screen
            }
        }
    }

    // The old menu bar's entries, flattened into one Start menu with a rule between groups.
    val startItems = playerMenuLayout().flatMapIndexed { i, entry ->
        val rows = when (entry) {
            is PlayerMenuEntry.Action -> listOf(StartItem(stringResource(entry.label), entry.icon) { openMenuDestination(entry.destination) })
            is PlayerMenuEntry.Group -> entry.items.map { StartItem(stringResource(it.label), it.icon) { openMenuDestination(it.destination) } }
        }
        if (i == 0) rows else listOf(StartItem(null)) + rows
    }

    val np by vm.nowPlaying.collectAsState()
    val playbackRequested by vm.playbackRequested.collectAsState()
    val rating by ratingsVm.vote.collectAsState()
    val vote = rating.currentVote?.choice ?: VoteChoice.NONE
    LaunchedEffect(np.artist, np.title) { ratingsVm.refreshVote() }
    var tappedLike by remember { mutableStateOf<Boolean?>(null) }
    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0

    // The desktop behind the windows: the website's own body gradient, not a flat colour.
    Column(Modifier.fillMaxSize().background(Win98.DesktopBrush).imePadding()) {
      Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        when (screen) {
            Screen.Player -> PlayerFrame { maxWindowHeight ->
                NowPlayingScreen(
                    modifier = Modifier.heightIn(max = maxWindowHeight),
                    vm = vm, onShare = onShare, onSleep = onSleep,
                    onMinimize = onMinimize, onClose = onQuit, ratingsVm = ratingsVm,
                )
            }
            Screen.History ->
                SubView(stringResource(R.string.window_history), R.drawable.ic_win_history, ratingsVm, close, onMinimize) { HistoryContent(vm) }
            Screen.Rankings -> {
                SubView(stringResource(R.string.window_rankings), R.drawable.ic_win_rankings, ratingsVm, close, onMinimize) {
                    RankingsContent(ratingsVm)
                }
            }
            Screen.MyVotes -> {
                SubView(stringResource(R.string.window_my_votes), R.drawable.ic_win_rankings, ratingsVm, close, onMinimize) {
                    RankingsContent(ratingsVm, initialMyVotes = true)
                }
            }
            Screen.Options -> {
                var askToApply by remember { mutableStateOf(false) }
                val closeOptions = { vm.discardSettings(); close() }
                SubView(
                    stringResource(R.string.window_options), R.drawable.ic_win_settings, ratingsVm,
                    onClose = { if (vm.settingsPending()) askToApply = true else closeOptions() }, onMinimize,
                ) { SettingsContent(vm, onDone = closeOptions) }
                if (askToApply) ApplyChangesQuestion(
                    title = stringResource(R.string.window_options),
                    onYes = { vm.applySettings(); closeOptions() },
                    onNo = closeOptions,
                    onCancel = { askToApply = false },
                )
            }
            Screen.Contact ->
                SubView(stringResource(R.string.window_contact), R.drawable.ic_win_contact, ratingsVm, close, onMinimize) {
                    ContactContent()
                }
            Screen.Account -> {
                val accountVm: AccountViewModel = viewModel()
                SubView(stringResource(R.string.window_account), R.drawable.ic_win_account, ratingsVm, close, onMinimize) {
                    AccountContent(accountVm, onOpenMyVotes = { screen = Screen.MyVotes })
                }
            }
            Screen.About ->
                SubView(stringResource(R.string.window_about), R.drawable.ic_win_about, ratingsVm, close, onMinimize) { AboutContent(vm) }
            Screen.Schedule -> {
                val scheduleVm: ScheduleViewModel = viewModel()
                SubView(stringResource(R.string.window_schedule), R.drawable.ic_win_schedule, ratingsVm, close, onMinimize) {
                    ScheduleContent(scheduleVm)
                }
            }
            Screen.Chat -> {
                val chatVm: ChatViewModel = viewModel()
                // However the chat was reached, seeing it clears its notifications.
                LifecycleStartEffect(app) {
                    app.chatOnScreen = true
                    ChatConnectionService.clearMessages(app)
                    onStopOrDispose { app.chatOnScreen = false }
                }
                // Provided above the sub-view so it reaches the chat body and the PM dialog alike;
                // every piece of chat text reads it for its size.
                val fontSize by chatVm.chatFontSize.collectAsState()
                val showTimestamps by chatVm.showTimestamps.collectAsState()
                // Once joined, the title bar carries the nickname and presence, the way the website's
                // Live Chat window does. The bar ellipsises, so a long nick degrades gracefully.
                val nickState by chatVm.nick.collectAsState()
                val status by chatVm.status.collectAsState()
                val chatTitle = (nickState as? NickState.Joined)?.let {
                    stringResource(R.string.window_chat_joined, it.nickname, stringResource(status.label))
                } ?: stringResource(R.string.window_chat)
                CompositionLocalProvider(
                    LocalChatFontScale provides fontSize.scale,
                    LocalChatShowTimestamps provides showTimestamps,
                ) {
                    SubView(chatTitle, R.drawable.ic_win_chat, ratingsVm, close, onMinimize) {
                        ChatContent(chatVm, vm, onOpenAccount = { screen = Screen.Account })
                    }
                }
            }
        }
      }
        // Hidden while typing: the keyboard is the bottom of the screen then, and the chat's own
        // send bar needs the room.
        if (!imeOpen) {
            val miniOn by vm.miniPlayerVisible.collectAsState()
            val quality by vm.quality.collectAsState()
            val playing by vm.isPlaying.collectAsState()
            val bufferLit by vm.bufferLit.collectAsState()
            val voteControls = miniPlayerVoteControls(vote, rating.loading)
            val controls = @Composable {
                PlayerControls(
                    playbackRequested = playbackRequested,
                    likeLed = voteLed(voteControls.likeActive, liked = true, pending = rating.loading && tappedLike == true),
                    dislikeLed = voteLed(voteControls.dislikeActive, liked = false, pending = rating.loading && tappedLike == false),
                    votesEnabled = voteControls.enabled,
                    onToggle = { vm.toggle() },
                    onLike = { tappedLike = true; ratingsVm.toggle(VoteChoice.LIKE) },
                    onDislike = { tappedLike = false; ratingsVm.toggle(VoteChoice.DISLIKE) },
                )
            }
            // The controls live in the strip when it is shown, in the tray otherwise; never on the
            // player, which has its own full-size deck.
            val stripShown = miniOn && screen != Screen.Player
            if (stripShown) {
                val confirmedVote by ratingsVm.confirmedVote.collectAsState()
                NowPlayingStrip(
                    np.artist, voteNotice(confirmedVote, np.trackId) ?: np.title, np.artworkUrl, "${quality.kbps}K", playing, bufferLit,
                    onOpen = { screen = Screen.Player }, controls = controls,
                )
            }
            Box(Modifier.background(Win98.Face).navigationBarsPadding()) {
                Taskbar(
                    start = startItems,
                    windows = taskbarWindows(openWindow, chatPinned == true).map { w ->
                        val (label, icon) = taskLabel(w)
                        TaskButton(stringResource(label), icon, screen == w) { screen = w }
                    },
                    controls = if (stripShown || screen == Screen.Player) null else controls,
                )
            }
        }
    }

    val updateState by vm.updateState.collectAsState()
    UpdateDialog(
        state = updateState,
        onDismiss = vm::dismissUpdateState,
        source = vm.updateSource,
        onOpen = {
            runCatching { uriHandler.openUri(vm.updateSource.page) }
            vm.dismissUpdateState()
        },
    )
    val updateQuestion by vm.updateQuestion.collectAsState()
    if (updateQuestion) UpdateQuestion(vm::answerUpdateQuestion)
}

/**
 * Centres the player window, and scrolls instead of clipping when it outgrows the screen.
 *
 * `heightIn(min = maxHeight)` is what makes both work: inside a scroll container the column is
 * measured with unbounded height, so `Arrangement.Center` would have nothing to centre within.
 * Forcing a minimum of one viewport gives it that space back.
 */
@Composable
private fun PlayerFrame(content: @Composable ColumnScope.(maxWindowHeight: Dp) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The window is capped at the screen so its display shrinks to fit. Below 520dp of room the
        // readouts and keys no longer fit, so the cap stops there and the frame scrolls instead.
        val cap = maxOf(maxHeight - 24.dp, 520.dp)
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(12.dp),
            verticalArrangement = Arrangement.Center,
        ) { content(cap) }
    }
}

/**
 * Sub-view chrome: the window fills the frame above the taskbar. Closing it returns to the player
 * and takes its taskbar button away — closing a window reveals what is behind it.
 */
@Composable
private fun SubView(
    title: String,
    @DrawableRes icon: Int,
    ratingsVm: RatingsViewModel,
    onClose: () -> Unit,
    onMinimize: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val rating by ratingsVm.vote.collectAsState()
    Win98Window(
        title = title,
        modifier = Modifier.fillMaxSize().padding(12.dp),
        icon = icon,
        onMinimize = onMinimize,
        onClose = onClose,
    ) {
        content()
    }

    rating.message?.let { message ->
        Win98Dialog(
            title = stringResource(R.string.window_track_vote),
            icon = R.drawable.ic_win_rankings,
            onDismiss = ratingsVm::clearVoteMessage,
            buttons = { Win98Button(stringResource(R.string.ok), onClick = ratingsVm::clearVoteMessage) },
        ) {
            Text(message, color = Win98.Ink, fontFamily = W95FA, fontSize = 11.sp)
        }
    }
}

/** Taskbar label and icon for a sub-view: short, since two buttons share the bar with Start and the tray. */
private fun taskLabel(screen: Screen): Pair<Int, Int> = when (screen) {
    Screen.History -> R.string.menu_history to R.drawable.ic_win_history
    Screen.Rankings -> R.string.menu_rankings to R.drawable.ic_win_rankings
    Screen.MyVotes -> R.string.menu_my_votes to R.drawable.ic_win_rankings
    Screen.Schedule -> R.string.menu_schedule to R.drawable.ic_win_schedule
    Screen.Options -> R.string.menu_options to R.drawable.ic_win_settings
    Screen.Chat -> R.string.menu_chat to R.drawable.ic_win_chat
    Screen.Account -> R.string.menu_account to R.drawable.ic_win_account
    Screen.Contact -> R.string.menu_contact to R.drawable.ic_win_contact
    Screen.About -> R.string.menu_about to R.drawable.ic_win_about
    Screen.Player -> R.string.menu_player to R.drawable.ic_win_player
}
