// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.playback

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.media3.common.*
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import net.yumicoradio.android.BuildConfig
import net.yumicoradio.android.R
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import androidx.media3.session.LibraryResult
import androidx.media3.session.CommandButton
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import net.yumicoradio.android.YumiApp
import net.yumicoradio.android.data.PrefsStore
import net.yumicoradio.android.metadata.MetadataRepository
import net.yumicoradio.android.metadata.model.NowPlaying
import net.yumicoradio.android.ratings.RatingsRepository
import net.yumicoradio.android.ratings.VoteChoice
import net.yumicoradio.android.ui.MainActivity
import java.io.ByteArrayOutputStream

class RadioPlaybackService : MediaLibraryService() {

    private lateinit var player: ExoPlayer
    private lateinit var sessionPlayer: Player
    private lateinit var session: MediaLibrarySession
    private lateinit var repo: MetadataRepository
    private lateinit var ratings: RatingsRepository
    private lateinit var prefs: PrefsStore
    private lateinit var livePlayback: LiveStreamPlayback
    private var selectedQuality = StreamQuality.DEFAULT
    /** Set once a controller picks a quality explicitly, so the late DataStore read never overrides it. */
    private var qualityChosen = false
    private lateinit var savedQuality: kotlinx.coroutines.Deferred<StreamQuality>
    private var reconnectAfterSuppression = false
    private val reconnect = ReconnectPolicy()
    private val handler = Handler(Looper.getMainLooper())
    private var attempt = 0

    private val sleep = SleepTimer(nowMs = { android.os.SystemClock.elapsedRealtime() })
    private val sleepScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var sleepTicker: kotlinx.coroutines.Job? = null
    private val metaScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val sleepCommand = SessionCommand(CMD_SLEEP, Bundle.EMPTY)
    private val sleepStatusCommand = SessionCommand(CMD_SLEEP_STATUS, Bundle.EMPTY)
    private val quitCommand = SessionCommand(CMD_QUIT, Bundle.EMPTY)
    private val likeCommand = SessionCommand(CMD_LIKE, Bundle.EMPTY)
    private val dislikeCommand = SessionCommand(CMD_DISLIKE, Bundle.EMPTY)

    /**
     * The station logo as PNG bytes, decoded once. Embedded directly (not as a URI) so the
     * notification and lock screen show a cover even with no network fetch, matching the in-app
     * player's fallback.
     */
    private val defaultArtwork: ByteArray by lazy {
        val bmp = BitmapFactory.decodeResource(resources, R.drawable.default_cover)
        ByteArrayOutputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it); it.toByteArray() }
    }

    /** Push resolved live title/artist/cover into the current item so notification + lockscreen + Auto show it. */
    private fun applyNowPlayingMetadata(np: NowPlaying) {
        val cur = player.currentMediaItem ?: return
        val meta = cur.mediaMetadata.buildUpon()
            .setStation("Yumi Co. Radio")
            .setTitle(np.title.ifBlank { getString(R.string.media_live_title) })
        if (np.artist.isNotBlank()) meta.setArtist(np.artist)
        // buildUpon() keeps earlier artwork bytes, which would win over the new URI.
        if (!np.artworkUrl.isNullOrBlank()) meta.setArtworkData(null, null).setArtworkUri(Uri.parse(np.artworkUrl))
        else meta.setArtworkData(defaultArtwork, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        val updated = cur.buildUpon().setMediaMetadata(meta.build()).build()
        // Same URI → Media3 updates metadata in place, no re-buffer.
        player.replaceMediaItem(player.currentMediaItemIndex, updated)
    }

    /** minutes<=0 cancels. Expiry performs a real stop so no delayed live buffer survives. */
    fun startSleep(minutes: Int) {
        if (minutes <= 0) { sleep.cancel(); return }
        sleep.start(minutes * 60_000L) { livePlayback.stop() }
        // One tick loop at a time: restarting the timer must not leave the previous loop running.
        sleepTicker?.cancel()
        sleepTicker = sleepScope.launch {
            while (sleep.isActive) { sleep.tick(); delay(1000) }
        }
    }

    /**
     * What the stream server sees. Every part of this string is ours to choose — the platform
     * imposes nothing once a User-Agent is set explicitly.
     *
     * Product and version come first so the app is identifiable and so a problem can be pinned to a
     * release. The Android version and device model follow because they are what a playback report
     * turns on, and because they were already being sent in the default agent — this narrows what
     * leaves the device rather than widening it.
     */
    private fun userAgent(): String =
        "YumiCoRadio/${BuildConfig.VERSION_NAME} (Android ${Build.VERSION.RELEASE}; ${Build.MODEL})"

    override fun onCreate() {
        super.onCreate()
        val app = application as YumiApp
        repo = app.metadata
        ratings = app.ratings
        prefs = app.prefs
        // Seed the session before any automotive controller can issue PLAY. onPlaybackResumption is
        // optional for browsers, so relying on it left Android Auto with an empty timeline and it
        // fell back to asking the driver to choose one of three streams on every connection.
        repo.start()

        // A renderers factory whose audio sink carries the level tap. Overriding buildAudioSink is
        // the supported seam for this; the alternative — reading levels with the platform
        // Visualizer API — would drag RECORD_AUDIO into a radio player. See AudioLevels.
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: android.content.Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean,
            ): AudioSink = DefaultAudioSink.Builder(context)
                // The equaliser sits before the tap, so the meter reflects what you hear.
                .setAudioProcessors(arrayOf(EqualizerProcessor(), TeeAudioProcessor(AudioLevels.sink)))
                // Float output would bypass the 16-bit measurement and leave the meter dead.
                .setEnableFloatOutput(false)
                .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                .build()
        }

        // Identify the app to the stream server. Without this the request goes out with the
        // platform's default, `Dalvik/2.1.0 (Linux; U; Android 16; SM-...)`, which AzuraCast reads
        // as a generic "Android Browser" — the app's own listeners are indistinguishable from
        // someone opening the stream URL in Chrome.
        val http = DefaultHttpDataSource.Factory().setUserAgent(userAgent())

        player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)   // pause on headset unplug
            // WAKE_LOCK is declared for this: without it the CPU and Wi-Fi may sleep mid-stream with the screen off.
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.setMediaItem(buildStreamItem(selectedQuality))
        // Read off the main thread's critical path: a blocking read here delays the service start
        // (ANR risk on a cold DataStore). Controllers that need the saved quality await this first.
        savedQuality = metaScope.async {
            val saved = prefs.quality.first()
            if (!qualityChosen && saved != selectedQuality) {
                selectedQuality = saved
                if (player.playbackState == Player.STATE_IDLE && !player.playWhenReady) {
                    player.setMediaItem(buildStreamItem(saved))
                }
            }
            saved
        }

        livePlayback = LiveStreamPlayback(object : LiveStreamBackend {
            override fun stop() {
                handler.removeCallbacksAndMessages(null)
                player.playWhenReady = false
                player.stop()
            }
            override fun stopped() = dismissIfStoppedInBackground()
            override fun pause() {
                handler.removeCallbacksAndMessages(null)
                player.pause()
            }
            override fun replaceStream() {
                player.setMediaItem(buildStreamItem(selectedQuality), true)
                // The fresh item carries only the generic title; put the current track back on it.
                applyNowPlayingMetadata(repo.nowPlaying.value)
            }
            override fun prepare() { player.prepare() }
            override fun play() { player.play() }
        })
        sessionPlayer = LiveSessionPlayer(player, livePlayback)

        player.addListener(object : Player.Listener {
            override fun onMetadata(metadata: Metadata) {
                for (i in 0 until metadata.length()) {
                    val e = metadata.get(i)
                    if (e is androidx.media3.extractor.metadata.icy.IcyInfo) {
                        repo.onIcyTitle(e.title)
                    }
                }
            }
            override fun onPlayerError(error: PlaybackException) {
                val delay = reconnect.delayForAttempt(++attempt)
                handler.postDelayed({
                    livePlayback.playLive()
                }, delay)
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) attempt = 0
            }
            // The notification follows the intent to play, so it does not flip to Play while buffering.
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = updateMediaControls()
            override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                if (playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                    reconnectAfterSuppression = true
                }
            }
            // Continue metadata updates while the UI is visible even if audio stops. If Android
            // resumes after a transient audio-focus loss, reconnect to the current live edge.
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying && reconnectAfterSuppression) {
                    reconnectAfterSuppression = false
                    livePlayback.playLive()
                    return
                }
                repo.setPlaying(isPlaying)
                updateMediaControls()
            }
        })

        val openApp = PendingIntent.getActivity(
            this, MainActivity.REQ_OPEN_PLAYER,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                // Explicitly the player: a media tap must land here, not on whatever tab was last open.
                .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaLibrarySession.Builder(this, sessionPlayer, LibraryCallback())
            .setSessionActivity(openApp)   // tap notification/lockscreen → reopen app
            .build()
        updateMediaControls()
        ProcessLifecycleOwner.get().lifecycle.addObserver(appVisibility)

        metaScope.launch {
            var previousTrack = ""
            repo.nowPlaying.collect { np ->
                applyNowPlayingMetadata(np)
                val track = "${np.artist}\u0000${np.title}\u0000${np.playedAt}"
                if (track != previousTrack) {
                    previousTrack = track
                    ratings.refreshCurrent()
                }
            }
        }
        metaScope.launch {
            ratings.state.collect { updateMediaControls() }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    private val appVisibility = object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) = dismissIfStoppedInBackground()
    }

    // Clearing the item removes the stopped card; the next Play rebuilds it through playLive().
    private fun dismissIfStoppedInBackground() {
        val visible = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        if (shouldDismissStoppedPlayer(visible, player.playbackState, player.playWhenReady, player.mediaItemCount > 0)) {
            player.clearMediaItems()
        }
    }

    override fun onDestroy() {
        ProcessLifecycleOwner.get().lifecycle.removeObserver(appVisibility)
        (application as YumiApp).radioOn.value = false
        repo.stop()
        sleepScope.cancel()
        metaScope.cancel()
        session.release()
        player.release()
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // --- browse tree + media resolution + custom commands ---
    private inner class LibraryCallback : MediaLibrarySession.Callback {
        // Advertise our custom sleep command so controllers are allowed to send it.
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val base = super.onConnect(session, controller)
            // A seeded item alone is still STATE_IDLE, which legacy Android Auto exposes as
            // STATE_NONE and sends the driver to the browse tree. Prepare the saved station when
            // the car connects, but leave playWhenReady false: Android Auto decides when to Play.
            if (shouldPrepareCarSession(
                    session.isAutoCompanionController(controller) || session.isAutomotiveController(controller),
                    player.playbackState,
                    player.currentMediaItem != null,
                )
            ) {
                player.prepare()
            }
            val commands = base.availableSessionCommands.buildUpon()
                .add(sleepCommand).add(sleepStatusCommand)
                .add(quitCommand).add(likeCommand).add(dislikeCommand).build()
            return MediaSession.ConnectionResult.accept(commands, base.availablePlayerCommands)
        }

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ): ListenableFuture<SessionResult> {
            if (customCommand.customAction == CMD_QUIT) {
                // Stop, drop the item so Media3 tears the notification down, then end the service.
                // finish() alone would leave both alive: playback deliberately outlives the UI.
                player.stop()
                player.clearMediaItems()
                stopSelf()
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            if (customCommand.customAction == CMD_SLEEP) {
                startSleep(args.getInt(KEY_SLEEP_MIN, 0))
                return sleepStatusResult()
            }
            if (customCommand.customAction == CMD_SLEEP_STATUS) {
                return sleepStatusResult()
            }
            if (customCommand.customAction == CMD_LIKE || customCommand.customAction == CMD_DISLIKE) {
                val choice = if (customCommand.customAction == CMD_LIKE) VoteChoice.LIKE else VoteChoice.DISLIKE
                metaScope.launch { ratings.toggle(choice) }
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

        private fun sleepStatusResult(): ListenableFuture<SessionResult> {
            val extras = Bundle().apply {
                putLong(KEY_SLEEP_DEADLINE_MS, sleep.deadlineMs ?: 0L)
            }
            return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS, extras))
        }

        // Resolve a requested media id (from UI or Android Auto) into a playable MediaItem with a URI.
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> {
            val future = SettableFuture.create<MutableList<MediaItem>>()
            metaScope.launch {
                try {
                    savedQuality.await()
                    val resolved = mediaItems.map { requested ->
                        val quality = androidAutoQualityFor(requested.mediaId, selectedQuality)
                        if (quality != selectedQuality) {
                            qualityChosen = true
                            selectedQuality = quality
                            launch { prefs.setQuality(quality) }
                        }
                        buildStreamItem(quality)
                    }.toMutableList()
                    future.set(resolved)
                } catch (e: Exception) {
                    future.setException(e)
                }
            }
            return future
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            isForPlayback: Boolean,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // isForPlayback is false only when System UI builds its resume card after a reboot.
            // An empty answer means no card; a headset Play (isForPlayback = true) still resumes.
            if (!isForPlayback) {
                return Futures.immediateFuture(
                    MediaSession.MediaItemsWithStartPosition(emptyList(), 0, C.TIME_UNSET),
                )
            }
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            metaScope.launch {
                try {
                    val quality = prefs.quality.first()
                    selectedQuality = quality
                    future.set(
                        MediaSession.MediaItemsWithStartPosition(
                            listOf(buildStreamItem(quality)),
                            0,
                            C.TIME_UNSET,
                        ),
                    )
                } catch (error: Throwable) {
                    future.setException(error)
                }
            }
            return future
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            // Legacy Android Auto may reach this callback through an app-package compat browser,
            // bypassing the car-only onConnect check. Keep its saved station playable here too.
            if (shouldPrepareBrowseSession(
                    session.isAutoCompanionController(browser) || session.isAutomotiveController(browser),
                    player.playbackState,
                    player.currentMediaItem != null,
                )
            ) {
                player.prepare()
            }
            val root = MediaItem.Builder()
                .setMediaId(AndroidAutoLibrary.ROOT)
                .setMediaMetadata(
                    MediaMetadata.Builder().setIsBrowsable(true).setIsPlayable(false)
                        .setTitle("Yumi Co. Radio").build()
                ).build()
            return Futures.immediateFuture(LibraryResult.ofItem(root, params))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val entries = androidAutoChildren(parentId, selectedQuality)
            val children = ImmutableList.copyOf(entries.map { entry ->
                when (entry) {
                    is AndroidAutoEntry.Play -> browsableStreamNode(
                        id = if (parentId == AndroidAutoLibrary.ROOT) AndroidAutoLibrary.LIVE else entry.quality.mediaId,
                        label = if (parentId == AndroidAutoLibrary.ROOT) {
                            getString(R.string.auto_play, entry.quality.kbps)
                        } else {
                            getString(R.string.auto_quality, entry.quality.kbps)
                        },
                    )
                    is AndroidAutoEntry.Browse -> browsableFolderNode(entry.mediaId, getString(R.string.auto_stream_quality))
                }
            })
            return Futures.immediateFuture(LibraryResult.ofItemList(children, params))
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ): ListenableFuture<LibraryResult<MediaItem>> {
            return Futures.immediateFuture(
                LibraryResult.ofItem(buildStreamItem(androidAutoQualityFor(mediaId, selectedQuality)), null),
            )
        }
    }

    private fun browsableStreamNode(id: String, label: String): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(label).setStation("Yumi Co. Radio")
                    .setIsBrowsable(false).setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_RADIO_STATION)
                    .build()
            ).build()

    private fun browsableFolderNode(id: String, label: String): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(label).setStation("Yumi Co. Radio")
                    .setIsBrowsable(true).setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_RADIO_STATIONS)
                    .build()
            ).build()

    private fun buildStreamItem(q: StreamQuality): MediaItem =
        MediaItem.Builder()
            .setMediaId(q.mediaId)
            .setUri(q.url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setStation("Yumi Co. Radio")
                    .setTitle(getString(R.string.media_live_title))
                    .setIsBrowsable(false).setIsPlayable(true)
                    .build()
            )
            .setLiveConfiguration(MediaItem.LiveConfiguration.Builder().build())
            .build()

    private fun updateMediaControls() {
        if (!::session.isInitialized) return
        (application as YumiApp).radioOn.value = player.playWhenReady
        val snapshot = ratings.state.value
        val vote = snapshot.currentVote?.choice ?: VoteChoice.NONE
        val controls = radioControlLayout(player.playWhenReady, vote).map { control ->
            when (control.action) {
                RadioControlAction.LIKE -> CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setCustomIconResId(
                        when (control.icon) {
                            RadioControlIcon.LIKE_ACTIVE -> R.drawable.ic_vote_heart_active
                            RadioControlIcon.LIKE_INACTIVE -> R.drawable.ic_vote_heart_notification
                            else -> error("Unexpected Like icon: ${control.icon}")
                        },
                    )
                    .setDisplayName(getString(if (control.active) R.string.media_remove_like else R.string.player_like))
                    .setSessionCommand(likeCommand)
                    .setSlots(CommandButton.SLOT_BACK)
                    .setEnabled(!snapshot.loading)
                    .build()
                RadioControlAction.DISLIKE -> CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setCustomIconResId(
                        when (control.icon) {
                            RadioControlIcon.DISLIKE_ACTIVE -> R.drawable.ic_vote_heart_broken_active
                            RadioControlIcon.DISLIKE_INACTIVE -> R.drawable.ic_vote_heart_broken_notification
                            else -> error("Unexpected Dislike icon: ${control.icon}")
                        },
                    )
                    .setDisplayName(getString(if (control.active) R.string.media_remove_dislike else R.string.player_dislike))
                    .setSessionCommand(dislikeCommand)
                    .setSlots(CommandButton.SLOT_FORWARD)
                    .setEnabled(!snapshot.loading)
                    .build()
                RadioControlAction.PLAY -> CommandButton.Builder(CommandButton.ICON_PLAY)
                    .setDisplayName(getString(R.string.media_play_live))
                    .setPlayerCommand(Player.COMMAND_PLAY_PAUSE)
                    .setSlots(CommandButton.SLOT_CENTRAL)
                    .build()
                RadioControlAction.STOP -> CommandButton.Builder(CommandButton.ICON_STOP)
                    .setDisplayName(getString(R.string.player_stop))
                    .setPlayerCommand(Player.COMMAND_STOP)
                    .setSlots(CommandButton.SLOT_CENTRAL)
                    .build()
            }
        }
        session.setMediaButtonPreferences(controls)
        session.setCustomLayout(controls)
    }

    companion object {
        const val CMD_SLEEP = "net.yumicoradio.SLEEP"
        const val CMD_SLEEP_STATUS = "net.yumicoradio.SLEEP_STATUS"
        const val CMD_QUIT = "net.yumicoradio.QUIT"
        const val CMD_LIKE = "net.yumicoradio.LIKE"
        const val CMD_DISLIKE = "net.yumicoradio.DISLIKE"
        const val KEY_SLEEP_MIN = "minutes"
        const val KEY_SLEEP_DEADLINE_MS = "deadline_elapsed_ms"
    }
}
