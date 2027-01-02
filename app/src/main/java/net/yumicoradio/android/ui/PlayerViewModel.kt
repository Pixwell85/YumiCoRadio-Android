// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import android.app.Application
import android.content.ComponentName
import android.os.Bundle
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import net.yumicoradio.android.YumiApp
import net.yumicoradio.android.ui.components.VisualizerMode
import net.yumicoradio.android.ui.theme.SavedTheme
import net.yumicoradio.android.ui.theme.ThemeChoice
import net.yumicoradio.android.BuildConfig
import net.yumicoradio.android.chat.ChatVideoExternalHandoffState
import net.yumicoradio.android.playback.Equalizer
import net.yumicoradio.android.playback.EqualizerSpec
import net.yumicoradio.android.playback.RadioPlaybackService
import net.yumicoradio.android.playback.StreamQuality
import net.yumicoradio.android.metadata.model.NowPlaying
import net.yumicoradio.android.metadata.model.RecentTrack
import net.yumicoradio.android.update.UpdateChecker
import net.yumicoradio.android.update.UpdatePolicy
import net.yumicoradio.android.update.UpdateResult
import net.yumicoradio.android.update.UpdateSource
import net.yumicoradio.android.update.UpdateState
import net.yumicoradio.android.update.installerPackage

class PlayerViewModel(app: Application) : AndroidViewModel(app) {
    private val yumi = app as YumiApp
    private var controller: MediaController? = null
    private var binding = false
    private val installer = app.installerPackage()
    val updateSource = UpdateSource.of(installer)
    private val updateChecker = UpdateChecker(yumi.http, updateSource)
    private var updateCheckRunning = false
    private val chatVideoExternalHandoff = ChatVideoExternalHandoffState()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    // A live stream may be buffering while playback is still requested. Transport buttons reflect
    // that intent; isPlaying remains the actual audible state used by the status LED and VU meter.
    private val _playbackRequested = MutableStateFlow(false)
    val playbackRequested: StateFlow<Boolean> = _playbackRequested.asStateFlow()

    /**
     * The BUFFER light. Lit while the player rebuffers with playback wanted, and held for
     * [BUFFER_HOLD_MS] after it recovers, as the website holds `#tp-ind-buffer`: a start that
     * buffers for a few milliseconds would otherwise never be seen.
     */
    private val _bufferLit = MutableStateFlow(false)
    val bufferLit: StateFlow<Boolean> = _bufferLit.asStateFlow()
    private var bufferHold: kotlinx.coroutines.Job? = null

    private fun setBuffering(buffering: Boolean) {
        if (buffering) {
            bufferHold?.cancel()
            bufferHold = null
            _bufferLit.value = true
        } else if (_bufferLit.value && bufferHold == null) {
            bufferHold = viewModelScope.launch {
                kotlinx.coroutines.delay(BUFFER_HOLD_MS)
                _bufferLit.value = false
                bufferHold = null
            }
        }
    }

    private val _volume = MutableStateFlow(1f)
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val _sleepDeadlineMs = MutableStateFlow<Long?>(null)
    val sleepDeadlineMs: StateFlow<Long?> = _sleepDeadlineMs.asStateFlow()
    private var sleepStatusRequest = 0L

    val nowPlaying: StateFlow<NowPlaying> = yumi.metadata.nowPlaying
    val recent: StateFlow<List<RecentTrack>> = yumi.metadata.recent
    val quality: StateFlow<StreamQuality> =
        yumi.prefs.quality.stateIn(viewModelScope, SharingStarted.Eagerly, StreamQuality.DEFAULT)
    val themeChoice: StateFlow<ThemeChoice> =
        yumi.prefs.themeChoice.stateIn(viewModelScope, SharingStarted.Eagerly, ThemeChoice())

    val savedThemes: StateFlow<List<SavedTheme>> =
        yumi.prefs.savedThemes.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun saveTheme(name: String, choice: ThemeChoice) {
        viewModelScope.launch { yumi.prefs.editSavedThemes { SavedTheme.add(it, name, choice) } }
    }

    fun deleteTheme(theme: SavedTheme) {
        viewModelScope.launch { yumi.prefs.editSavedThemes { it - theme } }
    }

    val miniPlayerVisible: StateFlow<Boolean> =
        yumi.prefs.miniPlayerVisible.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    fun setMiniPlayerVisible(visible: Boolean) {
        viewModelScope.launch { yumi.prefs.setMiniPlayerVisible(visible) }
    }

    val visualizer: StateFlow<VisualizerMode> =
        yumi.prefs.visualizer.map(VisualizerMode::fromId)
            .stateIn(viewModelScope, SharingStarted.Eagerly, VisualizerMode.SPECTRUM)
    val displayEconomy: StateFlow<Boolean> =
        yumi.prefs.displayEconomy.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val displayLight: StateFlow<Int> =
        yumi.prefs.displayLight.stateIn(viewModelScope, SharingStarted.Eagerly, 100)

    fun nextVisualizer() {
        viewModelScope.launch { yumi.prefs.setVisualizer(visualizer.value.next().id) }
    }

    fun setDisplayEconomy(on: Boolean) {
        viewModelScope.launch { yumi.prefs.setDisplayEconomy(on) }
    }

    fun setDisplayLight(percent: Int) {
        viewModelScope.launch { yumi.prefs.setDisplayLight(percent) }
    }

    val automaticUpdateChecks: StateFlow<Boolean> =
        yumi.prefs.automaticUpdateChecks.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    private val _updateQuestion = MutableStateFlow(false)
    val updateQuestion: StateFlow<Boolean> = _updateQuestion.asStateFlow()

    val eqEnabled: StateFlow<Boolean> =
        yumi.prefs.eqEnabled.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _eqGains = MutableStateFlow(EqualizerSpec.ZERO_GAINS)
    val eqGains: StateFlow<List<Int>> = _eqGains.asStateFlow()

    /** The preset name matching the current gains, or null once they are hand-tweaked. */
    val eqPreset: StateFlow<String?> = _eqGains
        .map { EqualizerSpec.presetFor(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, EqualizerSpec.FLAT)

    init {
        // Keep the meter in sync with the persisted level (and any later external change).
        viewModelScope.launch { yumi.prefs.volume.collect { _volume.value = it } }
        // The application owns the audio-thread binding; this screen only mirrors gains for its UI.
        viewModelScope.launch { yumi.prefs.eqGains.collect { _eqGains.value = it } }
        // DataStore first emits the default false, then the persisted opt-in. Only the latter may
        // contact F-Droid or GitHub, and the policy enforces the daily ceiling before any request is made.
        viewModelScope.launch {
            automaticUpdateChecks.collect { enabled ->
                if (enabled) checkForUpdates(manual = false)
            }
        }
        if (UpdateSource.needsQuestion(installer)) viewModelScope.launch {
            _updateQuestion.value = !yumi.prefs.automaticUpdateChecks.first() && !yumi.prefs.updateQuestionAsked()
        }
    }

    fun answerUpdateQuestion(yes: Boolean) {
        _updateQuestion.value = false
        viewModelScope.launch {
            yumi.prefs.setUpdateQuestionAsked()
            if (yes) yumi.prefs.setAutomaticUpdateChecks(true)
        }
    }

    fun setAutomaticUpdateChecks(enabled: Boolean) {
        viewModelScope.launch { yumi.prefs.setAutomaticUpdateChecks(enabled) }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (updateCheckRunning) return
        updateCheckRunning = true
        viewModelScope.launch {
            try {
                val now = System.currentTimeMillis()
                if (!manual && !UpdatePolicy.shouldCheckAutomatically(
                        enabled = automaticUpdateChecks.value,
                        now = now,
                        lastAttempt = yumi.prefs.lastUpdateAttempt(),
                    )
                ) return@launch

                if (manual) _updateState.value = UpdateState.Checking
                yumi.prefs.setLastUpdateAttempt(now)
                when (val result = updateChecker.check(BuildConfig.VERSION_CODE)) {
                    is UpdateResult.Available -> {
                        val show = manual || UpdatePolicy.shouldShowAutomatically(
                            result.versionCode,
                            yumi.prefs.dismissedUpdateCode(),
                        )
                        _updateState.value = if (show) {
                            UpdateState.Available(result.versionCode)
                        } else {
                            UpdateState.Idle
                        }
                    }
                    UpdateResult.UpToDate -> {
                        _updateState.value = if (manual) UpdateState.UpToDate else UpdateState.Idle
                    }
                    is UpdateResult.Failure -> {
                        _updateState.value = if (manual) {
                            UpdateState.Error(result.message)
                        } else {
                            UpdateState.Idle
                        }
                    }
                }
            } finally {
                updateCheckRunning = false
            }
        }
    }

    fun dismissUpdateState() {
        val current = _updateState.value
        _updateState.value = UpdateState.Idle
        if (current is UpdateState.Available) {
            viewModelScope.launch { yumi.prefs.setDismissedUpdateCode(current.versionCode) }
        }
    }

    fun bind() {
        // The ViewModel outlives the Activity, but `bind()` is driven from a LaunchedEffect(Unit)
        // that re-runs on every recreation (rotation, config change). Without this guard each
        // recreation would build another MediaController and strand the previous one — onCleared
        // releases only the last. Cover the in-flight window too: two buildAsync() calls before the
        // first completes would both assign, leaking one.
        if (controller != null || binding) return
        binding = true
        val token = SessionToken(getApplication(), ComponentName(getApplication(), RadioPlaybackService::class.java))
        val future = MediaController.Builder(getApplication(), token).buildAsync()
        future.addListener({
            binding = false
            controller = future.get().also { c ->
                c.addListener(object : Player.Listener {
                    // Read on every event, not in onIsPlayingChanged: when Stop takes the session to IDLE the
                    // controller's isPlaying turns false without that callback firing, and the
                    // player kept showing LIVE / PLAY over a silent stream.
                    override fun onEvents(player: Player, events: Player.Events) { _isPlaying.value = player.isPlaying }
                    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                        _playbackRequested.value = playWhenReady
                        setBuffering(isBuffering(playWhenReady, c.playbackState))
                    }
                    override fun onPlaybackStateChanged(state: Int) {
                        setBuffering(isBuffering(c.playWhenReady, state))
                    }
                    override fun onVolumeChanged(v: Float) { _volume.value = v }
                })
                _isPlaying.value = c.isPlaying
                _playbackRequested.value = c.playWhenReady
                // An activity opening onto a stream that is already buffering lights BUFFER now.
                setBuffering(isBuffering(c.playWhenReady, c.playbackState))
                c.volume = _volume.value          // apply the persisted volume to the session
                requestSleepStatus(c, RadioPlaybackService.CMD_SLEEP_STATUS, Bundle.EMPTY)
            }
            if (playWhenBound) { playWhenBound = false; playOnOpen() }
        }, MoreExecutors.directExecutor())
    }

    private var playWhenBound = false

    /** For the "Listen" shortcut, which can arrive before the player is connected. Never restarts a stream. */
    fun playOnOpen() {
        val c = controller
        if (c == null) playWhenBound = true else if (!c.playWhenReady) play()
    }

    fun toggle() {
        val c = controller ?: return
        if (_playbackRequested.value || c.playWhenReady) stop()
        else play()
    }

    fun play() {
        val c = controller ?: return
        _playbackRequested.value = true
        // Light BUFFER from the tap itself: the player's own BUFFERING state can come and go
        // before the first frame is drawn.
        setBuffering(true)
        setQualityItem(quality.value)
        c.play()
    }

    fun setVolume(v: Float) {
        val clamped = v.coerceIn(0f, 1f)
        controller?.volume = clamped
        _volume.value = clamped
        viewModelScope.launch { yumi.prefs.setVolume(clamped) }
    }

    /** A radio cannot be paused: Stop releases the old stream buffer and position. */
    fun stop() {
        _playbackRequested.value = false
        bufferHold?.cancel(); bufferHold = null
        _bufferLit.value = false
        controller?.stop()
    }

    /**
     * Gives a short in-app video the radio's place without losing the user's original intent.
     * The returned flag belongs to that video dialog and is the only reason it may resume later.
     */
    fun pauseForChatVideo(): Boolean {
        val wasPlaying = controller?.isPlaying == true
        if (wasPlaying) stop()
        return wasPlaying
    }

    /** Reclaims audio focus after a chat video only when [pauseForChatVideo] returned true. */
    fun resumeAfterChatVideo() {
        val c = controller ?: return
        _playbackRequested.value = true
        setQualityItem(quality.value)
        c.play()
    }

    /** Retained by this ViewModel if Android recreates the Activity while another player is open. */
    fun deferChatVideoRadioResume(shouldResumeRadio: Boolean) {
        chatVideoExternalHandoff.defer(shouldResumeRadio)
    }

    fun completeChatVideoExternalHandoff() {
        if (chatVideoExternalHandoff.consumeResumeIntent()) resumeAfterChatVideo()
    }

    /** The Options window's unapplied choices. Here, they outlive a trip to another window or a rotation. */
    private val _settingsDraft = MutableStateFlow<AppSettings?>(null)
    val settingsDraft: StateFlow<AppSettings?> = _settingsDraft.asStateFlow()

    fun savedSettings() = AppSettings(
        quality.value, miniPlayerVisible.value, automaticUpdateChecks.value, displayEconomy.value, displayLight.value, themeChoice.value,
    )

    fun settingsPending(): Boolean = _settingsDraft.value.let { it != null && it != savedSettings() }

    fun editSettings(next: AppSettings) { _settingsDraft.value = next }

    fun discardSettings() { _settingsDraft.value = null }

    fun applySettings() {
        val next = _settingsDraft.value ?: return
        val saved = savedSettings()
        if (next.quality != saved.quality) setQuality(next.quality)
        if (next.miniPlayer != saved.miniPlayer) setMiniPlayerVisible(next.miniPlayer)
        if (next.updates != saved.updates) setAutomaticUpdateChecks(next.updates)
        if (next.economy != saved.economy) setDisplayEconomy(next.economy)
        if (next.light != saved.light) setDisplayLight(next.light)
        if (next.theme != saved.theme) viewModelScope.launch { yumi.prefs.setThemeChoice(next.theme) }
    }

    fun setEqEnabled(on: Boolean) {
        Equalizer.setEnabled(on)
        viewModelScope.launch { yumi.prefs.setEqEnabled(on) }
    }

    /** Drag on one band. Updates the live filter at once; persists in the background. */
    fun setEqBand(index: Int, gainDb: Int) {
        val next = _eqGains.value.toMutableList().also {
            it[index] = gainDb.coerceIn(EqualizerSpec.MIN_DB, EqualizerSpec.MAX_DB)
        }
        _eqGains.value = next
        Equalizer.setGains(next)
        viewModelScope.launch { yumi.prefs.setEqGains(next) }
    }

    fun selectEqPreset(name: String) {
        val gains = EqualizerSpec.PRESETS[name] ?: return
        _eqGains.value = gains
        Equalizer.setGains(gains)
        viewModelScope.launch { yumi.prefs.setEqGains(gains) }
    }

    fun setQuality(q: StreamQuality) {
        // Also chosen from the player's own key: an open Options window must not bring the old one back.
        _settingsDraft.value = _settingsDraft.value?.copy(quality = q)
        viewModelScope.launch { yumi.prefs.setQuality(q) }
        val wasPlaying = playbackRequested.value
        setQualityItem(q)
        if (wasPlaying) controller?.play()
    }

    /** Stops playback and ends the service, so no notification survives the window closing. */
    fun quit() {
        _playbackRequested.value = false
        controller?.sendCustomCommand(
            SessionCommand(RadioPlaybackService.CMD_QUIT, Bundle.EMPTY), Bundle.EMPTY,
        )
    }

    fun startSleep(minutes: Int) {
        val c = controller ?: return
        val args = Bundle().apply { putInt(RadioPlaybackService.KEY_SLEEP_MIN, minutes) }
        requestSleepStatus(c, RadioPlaybackService.CMD_SLEEP, args)
    }

    private fun requestSleepStatus(c: MediaController, action: String, args: Bundle) {
        val request = ++sleepStatusRequest
        val result = c.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args)
        result.addListener({
            val response = runCatching { result.get() }.getOrNull()
            viewModelScope.launch {
                if (request != sleepStatusRequest || response?.resultCode != SessionResult.RESULT_SUCCESS) {
                    return@launch
                }
                _sleepDeadlineMs.value = response.extras
                    .getLong(RadioPlaybackService.KEY_SLEEP_DEADLINE_MS, 0L)
                    .takeIf { it > SystemClock.elapsedRealtime() }
            }
        }, MoreExecutors.directExecutor())
    }

    private fun setQualityItem(q: StreamQuality) {
        controller?.setMediaItem(MediaItem.Builder().setMediaId(q.mediaId).build())
    }

    override fun onCleared() { controller?.release(); controller = null }
}

/** Hold time of the BUFFER light after the stream recovers. The site holds 2 s; the app 1 s. */
internal const val BUFFER_HOLD_MS = 1_000L

/** Buffering that matters to the listener: the player is filling its buffer while asked to play. */
internal fun isBuffering(playWhenReady: Boolean, playbackState: Int): Boolean =
    playWhenReady && playbackState == Player.STATE_BUFFERING

/** Everything the Options window sets, as one value: edited as a draft, applied by OK or Apply. */
data class AppSettings(
    val quality: StreamQuality,
    val miniPlayer: Boolean,
    val updates: Boolean,
    val economy: Boolean,
    val light: Int,
    val theme: ThemeChoice,
)
