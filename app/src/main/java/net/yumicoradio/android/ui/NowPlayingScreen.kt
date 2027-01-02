// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.selected
import java.util.Date
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.saveable.rememberSaveable
import net.yumicoradio.android.playback.EqualizerSpec
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.viewmodel.compose.viewModel
import net.yumicoradio.android.ratings.CurrentVote
import net.yumicoradio.android.ratings.VoteChoice
import net.yumicoradio.android.schedule.Program
import net.yumicoradio.android.schedule.ScheduleBuilder
import androidx.compose.ui.res.stringResource
import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import net.yumicoradio.android.BuildConfig
import net.yumicoradio.android.R
import net.yumicoradio.android.ui.components.*
import net.yumicoradio.android.ui.components.BROKEN_HEART
import net.yumicoradio.android.ui.components.HEART
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98
import net.yumicoradio.android.util.TrackTime
import kotlin.math.roundToInt

private val MAIN_KEY_HEIGHT = 46.dp
private val SMALL_KEY_HEIGHT = 36.dp
private val GLASS_MAX_HEIGHT = 640.dp
private val DECK_GAP = 4.dp

@Composable
fun NowPlayingScreen(
    vm: PlayerViewModel,
    onShare: (String) -> Unit,
    onSleep: () -> Unit,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    ratingsVm: RatingsViewModel,
    modifier: Modifier = Modifier,
) {
    val np by vm.nowPlaying.collectAsState()
    val playing by vm.isPlaying.collectAsState()
    val playbackRequested by vm.playbackRequested.collectAsState()
    val bufferLit by vm.bufferLit.collectAsState()
    val quality by vm.quality.collectAsState()
    val volume by vm.volume.collectAsState()
    // Hoisted so the VFD readout reflects the EQ whether or not the dialog is open; the dialog reuses
    // the same state below.
    val eqEnabled by vm.eqEnabled.collectAsState()
    val eqGains by vm.eqGains.collectAsState()
    val eqPreset by vm.eqPreset.collectAsState()
    val rating by ratingsVm.vote.collectAsState()
    val sleepDeadlineMs by vm.sleepDeadlineMs.collectAsState()

    // The poll is too coarse for a seconds readout, so tick locally between polls — but only while
    // the screen is actually in front of the user; there is nothing to update when it is not.
    var nowSeconds by remember { mutableStateOf(System.currentTimeMillis() / 1000) }
    var nowElapsedMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            nowSeconds = System.currentTimeMillis() / 1000   // fresh on every resume, before the wait
            nowElapsedMs = SystemClock.elapsedRealtime()
            while (true) {
                delay(1000)
                nowSeconds = System.currentTimeMillis() / 1000
                nowElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }

    val context = LocalContext.current
    val visualizer by vm.visualizer.collectAsState()
    val economy by vm.displayEconomy.collectAsState()
    val light by vm.displayLight.collectAsState()
    val time = TrackTime.label(np.playedAt, np.duration, nowSeconds)?.split(" / ")
    val sleep = sleepTimerStatusLabel(sleepDeadlineMs, nowElapsedMs)

    // Without a playlist name there is no telling the programme: say nothing rather than guess.
    val program = np.playlist?.let(Program::fromPlaylist)
    val scheduleVm: ScheduleViewModel = viewModel()
    val timeline by scheduleVm.timeline.collectAsState()
    LaunchedEffect(np.trackId, lifecycleOwner) {
        // Read again with each track, and on return to the app.
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { scheduleVm.refresh() }
    }
    val onAir = remember(timeline, nowSeconds / 10) { ScheduleBuilder.current(timeline, nowSeconds) }

    var showQuality by remember { mutableStateOf(false) }
    // The equalizer takes the visualiser's place on the glass; Back puts the visualiser back.
    var eqOpen by rememberSaveable { mutableStateOf(false) }
    var showPresets by remember { mutableStateOf(false) }
    BackHandler(enabled = eqOpen) { eqOpen = false }
    // Any change is meant to be heard, so it also switches the equalizer on.
    fun choosePreset(name: String) { vm.selectEqPreset(name); if (!eqEnabled) vm.setEqEnabled(true) }
    // Captured on tap, so the window keeps describing that song when the next one starts.
    var details by remember { mutableStateOf<TrackActionTarget?>(null) }
    // Which heart was tapped last, so its LED can blink amber while that vote posts.
    var tappedLike by remember { mutableStateOf<Boolean?>(null) }
    val confirmedVote by ratingsVm.confirmedVote.collectAsState()
    var volumeMoves by remember { mutableIntStateOf(0) }
    var volumeNotice by remember { mutableStateOf(false) }
    LaunchedEffect(volumeMoves) {
        if (volumeMoves == 0) return@LaunchedEffect
        volumeNotice = true
        delay(3000)
        volumeNotice = false
    }
    // The vote for a new track is refreshed once, by the shell; a second request here raced it.

    Win98Window(
        title = "Yumi Co. Radio · v${BuildConfig.VERSION_NAME}",
        modifier = modifier.fillMaxWidth(),
        icon = R.drawable.ic_win_player,
        onMinimize = onMinimize,
        onClose = onClose,
    ) {
        // Everything to read is behind one pane of glass, as on the site's player 3.5; everything to
        // press is under it. On a tall screen the glass stops growing and the window stays centred.
        VfdGlass(
            readout = VfdReadout(
                artist = np.artist.ifBlank { "Yumi Co. Radio" },
                title = np.title,
                artworkUrl = np.artworkUrl,
                playing = playing,
                buffering = bufferLit,
                elapsed = time?.getOrNull(0),
                duration = time?.getOrNull(1),
                progress = TrackTime.progress(np.playedAt, np.duration, nowSeconds),
                listeners = np.listeners,
                eq = if (eqEnabled) (eqPreset ?: stringResource(R.string.player_eq_custom)).uppercase() else null,
                sleep = sleep,
                bitrate = quality.kbps,
                volume = volume,
                program = program?.label?.uppercase(),
                programTime = onAir?.takeIf { it.program == program }?.end?.let { end ->
                    // The phone's own 12 or 24 hour clock; AM and PM in English, the only ones the segments can write.
                    val pattern = if (android.text.format.DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm  a"
                    val clock = java.text.SimpleDateFormat(pattern, java.util.Locale.US)
                    "${clock.format(Date(onAir.start * 1000))} > ${clock.format(Date(end * 1000))}"
                },
                voteNotice = voteNotice(confirmedVote, np.trackId),
                volumeNotice = if (volumeNotice) stringResource(R.string.player_volume_notice, (volume * 100).roundToInt()) else null,
            ),
            settings = VfdSettings(visualizer, economy, light),
            onArtwork = {
                if (np.title.isNotBlank()) {
                    details = TrackActionTarget(np.artist, np.title, artworkUrl = np.artworkUrl, totalsTrackId = np.trackId)
                }
            },
            onTrack = { copyTrack(context, np.artist, np.title) },
            onVisualizer = vm::nextVisualizer,
            onVolume = { vm.setVolume(it); volumeMoves++ },
            equalizer = if (!eqOpen) null else VfdEqualizer(
                enabled = eqEnabled,
                gains = eqGains,
                presetName = (eqPreset ?: stringResource(R.string.player_eq_custom)).uppercase(),
                onToggle = { vm.setEqEnabled(!eqEnabled) },
                onBand = { band, gain -> vm.setEqBand(band, gain); if (!eqEnabled) vm.setEqEnabled(true) },
                onStep = { choosePreset(EqualizerSpec.presetFrom(eqPreset, it)) },
                onPresets = { showPresets = true },
            ),
            modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = GLASS_MAX_HEIGHT),
        )
        Spacer(Modifier.height(8.dp))

        // LEDs as on the site's deck: play lit while asked to play, stop lit while stopped, sleep
        // while a timer runs, EQ while the equaliser is on.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DECK_GAP)) {
            val key = Modifier.weight(1f).height(MAIN_KEY_HEIGHT)
            TransportButton(key.led(if (playbackRequested) LedState.ON else LedState.OFF), { vm.play() }) {
                TransportGlyph(play = true, Modifier.size(16.dp))
            }
            TransportButton(key.led(if (playbackRequested) LedState.OFF else LedState.ON), { vm.stop() }) {
                TransportGlyph(play = false, Modifier.size(16.dp))
            }
            val liked = rating.currentVote?.choice == VoteChoice.LIKE
            val disliked = rating.currentVote?.choice == VoteChoice.DISLIKE
            VoteButton(
                label = stringResource(R.string.player_like), icon = R.drawable.ic_vote_heart,
                active = liked, enabled = !rating.loading,
                modifier = key.led(voteLed(holds = liked, liked = true, pending = rating.loading && tappedLike == true)),
            ) { tappedLike = true; ratingsVm.toggle(VoteChoice.LIKE) }
            VoteButton(
                label = stringResource(R.string.player_dislike), icon = R.drawable.ic_vote_heart_broken,
                active = disliked, enabled = !rating.loading,
                modifier = key.led(voteLed(holds = disliked, liked = false, pending = rating.loading && tappedLike == false)),
            ) { tappedLike = false; ratingsVm.toggle(VoteChoice.DISLIKE) }
        }
        Spacer(Modifier.height(DECK_GAP))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(DECK_GAP)) {
            val key = Modifier.weight(1f).height(SMALL_KEY_HEIGHT)
            // Held down while its panel is open; the LED still tells whether the equalizer is on.
            Box(
                key.led(if (eqEnabled) LedState.ON else LedState.OFF).background(if (eqOpen) Win98.FaceLit else Win98.Face)
                    .semantics { selected = eqOpen }
                    .then(if (eqOpen) Modifier.sunkenDeep().tappable { eqOpen = false } else Modifier.pressable { eqOpen = true }),
                contentAlignment = Alignment.Center,
            ) { KeyLabel("EQ") }
            SleepButton(key.led(if (sleep != null) LedState.ON else LedState.OFF)) { onSleep() }
            val shareText = stringResource(R.string.player_share_text, np.artist, np.title)
            ShareButton(key) { onShare(shareText) }
            val qualityLabel = stringResource(R.string.settings_stream_quality)
            TransportButton(key.semantics(mergeDescendants = true) { contentDescription = qualityLabel }, { showQuality = true }) {
                KeyLabel("${quality.kbps}K \u25BE")
            }
        }
    }

    if (showQuality) {
        Win98Dialog(
            title = stringResource(R.string.settings_stream_quality),
            icon = R.drawable.ic_win_player,
            onDismiss = { showQuality = false },
            buttons = { Win98Button(stringResource(R.string.ok), onClick = { showQuality = false }) },
        ) { StreamQualityChoice(quality, vm::setQuality) }
    }
    if (showPresets) {
        PresetPicker(
            current = eqPreset,
            onPick = { choosePreset(it); showPresets = false },
            onDismiss = { showPresets = false },
        )
    }
    details?.let { track ->
        TrackActionsDialog(
            track = track,
            icon = R.drawable.ic_win_player,
            onDismiss = { details = null },
            loadTotals = ratingsVm::trackTotals,
        )
    }
    rating.message?.let { message ->
        Win98Dialog(
            title = stringResource(R.string.window_track_vote),
            icon = R.drawable.ic_win_rankings,
            onDismiss = ratingsVm::clearVoteMessage,
            buttons = { Win98Button(stringResource(R.string.ok), onClick = ratingsVm::clearVoteMessage) },
        ) { Text(message, color = Win98.Ink, fontFamily = W95FA, fontSize = 11.sp) }
    }
}

/** What the title line says after a vote, while the voted song is still on air. */
internal fun voteNotice(vote: CurrentVote?, trackId: String?): String? {
    if (vote == null || vote.track.trackId != trackId) return null
    // In English everywhere, like the rest of the lettering on the glass.
    return when (vote.choice) {
        VoteChoice.LIKE -> "$HEART Liked"
        VoteChoice.DISLIKE -> "$BROKEN_HEART Disliked"
        VoteChoice.NONE -> "Vote removed"
    }
}

/** Copies "artist - title" to the clipboard for a search or a share, as the website's readout does. */
private fun copyTrack(context: android.content.Context, artist: String, title: String) {
    val text = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ")
    if (text.isNotBlank()) copyText(context, text)
}

internal fun copyText(context: android.content.Context, text: String) {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    clipboard.setPrimaryClip(android.content.ClipData.newPlainText(context.getString(R.string.player_clip_label), text))
    // Android 13+ shows its own "copied" chip; a Toast on top of it would just double up.
    if (android.os.Build.VERSION.SDK_INT < 33) {
        android.widget.Toast.makeText(context, context.getString(R.string.player_copied), android.widget.Toast.LENGTH_SHORT).show()
    }
}

/** Raised transport button. Sized by the caller so it matches the rest of the deck. */
@Composable
private fun TransportButton(modifier: Modifier, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        modifier.background(Win98.Face).pressable(onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun VoteButton(
    label: String,
    icon: Int,
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.background(Win98.Face).pressable(enabled, onClick).semantics { selected = active },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = label,
            tint = when { !enabled -> Win98.Shadow; active -> Color(0xFFCC2020); else -> Win98.Ink },
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Lettering sized like an icon: it must fit its key at any system font size. */
@Composable
private fun KeyLabel(text: String) {
    val size = with(LocalDensity.current) { 13.dp.toSp() }
    Text(text, color = Win98.Ink, fontFamily = W95FA, fontWeight = FontWeight.Bold, fontSize = size, lineHeight = size, maxLines = 1)
}
