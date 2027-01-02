// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.os.Build
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.yumicoradio.android.chat.BackgroundProtectionMonitor
import net.yumicoradio.android.chat.ChatConnectionService
import net.yumicoradio.android.chat.ChatRepository
import net.yumicoradio.android.chat.ChatSessionRestorer
import net.yumicoradio.android.chat.ConnectionServiceAction
import net.yumicoradio.android.chat.SecurePasswordStore
import net.yumicoradio.android.chat.connectionServiceAction
import net.yumicoradio.android.chat.shouldRunConnectionService
import net.yumicoradio.android.chat.GifDecoderKind
import net.yumicoradio.android.chat.gifDecoderKind
import net.yumicoradio.android.chat.model.NickState
import net.yumicoradio.android.account.AccountRepository
import net.yumicoradio.android.account.IdentityApi
import net.yumicoradio.android.account.SecureAccountTokenStore
import net.yumicoradio.android.data.PrefsStore
import net.yumicoradio.android.ratings.RatingsApi
import net.yumicoradio.android.ratings.RatingsRepository
import net.yumicoradio.android.ratings.SecureVoterTokenStore
import net.yumicoradio.android.metadata.*
import net.yumicoradio.android.playback.Equalizer
import net.yumicoradio.android.widget.RadioWidget

class YumiApp : Application(), ImageLoaderFactory {
    // Explicit Dispatchers.Default: the auto-away heartbeat's delay() must run on a real background
    // dispatcher, not be left to inference from a scope with no dispatcher element.
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val http by lazy { OkHttpClient() }
    lateinit var prefs: PrefsStore; private set
    lateinit var metadata: MetadataRepository; private set
    lateinit var chat: ChatRepository; private set
    lateinit var account: AccountRepository; private set
    lateinit var ratings: RatingsRepository; private set

    /** Whether the radio is asked to play. The playback service writes it; the widget and the tile read it. */
    val radioOn = MutableStateFlow(false)

    // True while any activity is started (app on screen). The connection service reads it to skip a
    // PM notification the user would hear twice — the in-app ding already covers a foreground PM.
    @Volatile
    var isForeground: Boolean = false
        private set

    // True while the Chat window is on screen: what the reader is looking at needs no notification.
    @Volatile
    var chatOnScreen: Boolean = false

    /**
     * Coil 2 does not discover its optional GIF decoders from the dependency alone. Owning the
     * singleton loader here makes the extension part of the real decode pipeline used by every
     * AsyncImage in the app while leaving Coil's normal bitmap components intact.
     */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .components {
                when (gifDecoderKind(Build.VERSION.SDK_INT)) {
                    GifDecoderKind.IMAGE_DECODER -> add(ImageDecoderDecoder.Factory())
                    GifDecoderKind.GIF_DECODER -> add(GifDecoder.Factory())
                }
            }
            .build()

    override fun onCreate() {
        super.onCreate()
        net.yumicoradio.android.util.AppText.resolve = { id -> getString(id) }
        prefs = PrefsStore(this)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var started = 0
            override fun onActivityStarted(activity: Activity) {
                started++
                isForeground = true
                metadata.setForeground(true)
            }
            override fun onActivityStopped(activity: Activity) {
                if (--started <= 0) {
                    started = 0
                    isForeground = false
                    metadata.setForeground(false)
                }
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        metadata = MetadataRepository(
            fetchSnapshot = AzuraNowPlayingApi(http)::fetch,
            scope = appScope,
        )
        account = AccountRepository(
            api = IdentityApi(http),
            tokens = SecureAccountTokenStore(prefs),
            scope = appScope,
            deviceLabel = listOf(Build.MANUFACTURER, Build.MODEL)
                .map(String::trim).filter(String::isNotEmpty).distinct().joinToString(" ").take(80)
                .ifEmpty { "Android device" },
        )
        ratings = RatingsRepository(
            api = RatingsApi(http),
            voterTokens = SecureVoterTokenStore(prefs),
            accounts = account,
            scope = appScope,
        )
        // Application-scoped so navigating between screens does not disconnect — a screen-scoped
        // connection would broadcast a join/quit pair to every user on every visit.
        chat = ChatRepository(
            scope = appScope,
            accountUsername = { account.state.value.username },
            requestAccountTicket = account::chatTicket,
            texts = net.yumicoradio.android.chat.ChatTexts.from(this),
        )

        // Apply stored audio/chat settings even when Android starts a service before the user opens
        // the Player or Live Chat screen (notably after an app update or process recreation).
        bindRuntimeSettings(
            scope = appScope,
            eqEnabled = prefs.eqEnabled,
            eqGains = prefs.eqGains,
            chatNickColor = prefs.chatNickColor,
            applyEqEnabled = Equalizer::setEnabled,
            applyEqGains = Equalizer::setGains,
            applyChatNickColor = chat::setNickColor,
        )

        appScope.launch { prefs.chatIgnored.collect(chat::setIgnoredNames) }

        // The home-screen widget follows the radio, the song, the vote, the quality and the theme.
        appScope.launch {
            combine(
                radioOn, metadata.nowPlaying.map { listOf(it.artist, it.title, it.artworkUrl, it.playlist) },
                ratings.state.map { it.currentVote?.choice }, prefs.themeChoice, combine(prefs.quality, metadata.recent, ::Pair),
            ) { on, song, vote, theme, rest -> listOf(on, song, vote, theme, rest) }
                .distinctUntilChanged().collectLatest { RadioWidget.refresh(this@YumiApp) }
        }

        // A foreground service makes process removal less likely, not impossible. Rehydrate the
        // application-scoped repository once when Android recreates us, before any screen needs to
        // exist. The encrypted password is primed before connect so a reserved nickname's first join
        // carries it.
        appScope.launch {
            // Prime the colour before reconnecting. The long-lived binding above keeps later picks
            // synchronized, while this ordering prevents the first join using the default colour.
            chat.setNickColor(prefs.chatNickColor.first())
            chat.setSeparatePresenceActivity(prefs.chatSeparatePresence.first())
            val accountState = account.state.first { !it.restoring }
            val restorer = ChatSessionRestorer(
                loadPassword = SecurePasswordStore(prefs)::load,
                primePassword = chat::primePassword,
                connect = chat::connect,
            )
            restorer.restore(
                stayConnected = prefs.stayConnected.first(),
                sessionWanted = prefs.chatSessionWanted.first(),
                savedNick = accountState.username ?: prefs.chatNick.first(),
                connection = chat.connection.value,
                nick = chat.nick.value,
            )
        }

        // Login while a guest session is active upgrades that same chat to the immutable account
        // nickname. Logout never falls back to a guest identity under a protected account name.
        appScope.launch {
            account.state.map { if (it.restoring) null else it.username }
                .distinctUntilChanged().drop(1).collect { username ->
                    val joined = chat.nick.value as? NickState.Joined
                    if (username != null) {
                        prefs.setChatNick(username)
                        if (joined != null) chat.connect(username)
                    } else if (joined != null) {
                        chat.disconnect()
                        prefs.setChatSessionWanted(false)
                    }
                }
        }

        // A terminal server rejection is not a reconnectable session. Clear the persisted intent
        // even when no Chat screen/view model exists (for example during a service-only restart).
        appScope.launch {
            chat.nick.collect { state ->
                if (state is NickState.Rejected) prefs.setChatSessionWanted(false)
            }
        }

        // One place decides whether the background service — and its permanent notification — runs.
        // It follows the actual session, not just the preference: with "stay connected" on but no one
        // joined, there is nothing to keep alive, and a notification claiming otherwise is the bug
        // this replaced. The service self-arrives again the moment the user rejoins.
        appScope.launch {
            combine(
                prefs.stayConnected,
                chat.nick,
                chat.transferHold,
                prefs.chatSessionWanted,
                BackgroundProtectionMonitor.status,
            ) { stay, nick, hold, wanted, protection ->
                connectionServiceAction(
                    shouldRun = shouldRunConnectionService(
                        stay, nick, hold, sessionWanted = wanted,
                    ),
                    serviceRunning = protection.serviceRunning,
                )
            }
                .distinctUntilChanged()
                .collect { action ->
                    when (action) {
                        ConnectionServiceAction.START -> {
                            ChatConnectionService.start(this@YumiApp).onFailure {
                                chat.showNotice(getString(R.string.chat_protection_failed))
                            }
                        }
                        ConnectionServiceAction.STOP -> ChatConnectionService.stop(this@YumiApp)
                        ConnectionServiceAction.NONE -> Unit
                    }
                }
        }
    }
}
