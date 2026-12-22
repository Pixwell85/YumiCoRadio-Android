// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import kotlin.math.roundToInt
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import net.yumicoradio.android.BuildConfig
import net.yumicoradio.android.R
import net.yumicoradio.android.ui.components.*
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98
import net.yumicoradio.android.util.TrackTime

/** One height and one gap for the whole control deck, so the four buttons cannot drift apart. */
private val DECK_BUTTON_HEIGHT = 30.dp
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
    var showEq by remember { mutableStateOf(false) }
    // Captured on tap, so the window keeps describing that song when the next one starts.
    var details by remember { mutableStateOf<TrackActionTarget?>(null) }
    // Which heart was tapped last, so its LED can blink amber while that vote posts.
    var tappedLike by remember { mutableStateOf<Boolean?>(null) }
    // The vote for a new track is refreshed once, by the shell; a second request here raced it.

    Win98Window(
        title = "Yumi Co. Radio · v${BuildConfig.VERSION_NAME}",
        modifier = modifier.fillMaxWidth(),
        icon = R.drawable.ic_win_player,
        onMinimize = onMinimize,
        onClose = onClose,
        statusBar = {
            Win98StatusBar {
                StatusField(Modifier.weight(1f)) {
                    StatusLed(on = playing)
                    StatusText(stringResource(if (playing) R.string.player_live else R.string.player_stopped))
                }
                // Time and bitrate used to sit here; they moved into the LCD panel, where the eye
                // already is. Repeating them would only make the footer noisy.
                StatusField { StatusText(stringResource(R.string.player_listeners, np.listeners)) }
            }
        },
    ) {
        // Artwork hero.
        // The artwork gets what height is left once every control fits, staying square and centred:
        // full width on a tall phone, smaller on a short one, so the deck never falls off screen.
        Box(
            Modifier.weight(1f, fill = false)
                .aspectRatio(1f, matchHeightConstraintsFirst = true)
                .align(Alignment.CenterHorizontally)
                .sunkenDeep()
                .tappable {
                    if (np.title.isNotBlank()) {
                        details = TrackActionTarget(np.artist, np.title, artworkUrl = np.artworkUrl, totalsTrackId = np.trackId)
                    }
                }
                .padding(4.dp),
        ) {
            AsyncImage(
                model = np.artworkUrl, contentDescription = stringResource(R.string.track_details),
                contentScale = ContentScale.Crop,
                placeholder = painterResource(R.drawable.default_cover),
                error = painterResource(R.drawable.default_cover),
                fallback = painterResource(R.drawable.default_cover),
                modifier = Modifier.fillMaxSize().background(Color(0xFF000000)),
            )
        }
        Spacer(Modifier.height(8.dp))

        // LCD track panel — it also carries the timer and the bitrate, as the site's readout does.
        // Tapping it copies "artist — title", the way the website's readout does.
        LcdPanel(
            artist = np.artist,
            title = np.title,
            time = TrackTime.label(np.playedAt, np.duration, nowSeconds),
            progress = TrackTime.progress(np.playedAt, np.duration, nowSeconds),
            indicator = playerIndicator(playing),
            buffering = bufferLit,
            sleep = sleepTimerStatusLabel(sleepDeadlineMs, nowElapsedMs),
            volumePercent = (volume * 100).roundToInt(),
            bitrate = "${quality.kbps}K",
            eqOn = eqEnabled,
            eq = if (!eqEnabled) "OFF" else (eqPreset ?: stringResource(R.string.player_eq_custom)).uppercase(),
            onTap = { copyTrack(context, np.artist, np.title) },
        )
        Spacer(Modifier.height(8.dp))

        // The visualiser sits directly under the readout it belongs with, where the eye already is.
        VuMeter(volume = volume, playing = playing)
        Spacer(Modifier.height(6.dp))

        // Every control on one deck: transport first, then the two app actions. Sleep and Share
        // used to sit bare on the window face below; loose buttons beside a panelled instrument
        // were the last thing that still read as improvised.
        ControlPanel(Modifier.fillMaxWidth()) {
            // One size for all four. Sleep and Share are the widest of them, so the deck is laid out
            // in equal shares rather than left to each button's own content — four controls in three
            // sizes was the giveaway that they had been added at different times.
            val key = Modifier.weight(1f).height(DECK_BUTTON_HEIGHT)
            // LEDs as on the site's deck: play lit while asked to play, stop lit while stopped,
            // sleep while a timer runs, EQ while the equaliser is on.
            TransportButton(key.led(if (playbackRequested) LedState.ON else LedState.OFF), { vm.play() }) { TransportGlyph(play = true) }
            Spacer(Modifier.width(DECK_GAP))
            TransportButton(key.led(if (playbackRequested) LedState.OFF else LedState.ON), { vm.stop() }) { TransportGlyph(play = false) }
            Spacer(Modifier.width(DECK_GAP))
            SleepButton(key.led(if (sleepTimerStatusLabel(sleepDeadlineMs, nowElapsedMs) != null) LedState.ON else LedState.OFF)) { onSleep() }
            Spacer(Modifier.width(DECK_GAP))
            val shareText = stringResource(R.string.player_share_text, np.artist, np.title)
            ShareButton(key) { onShare(shareText) }
            Spacer(Modifier.width(DECK_GAP))
            TransportButton(key.led(if (eqEnabled) LedState.ON else LedState.OFF), { showEq = true }) {
                // A label sized like an icon: it must fit the 30dp key at any system font size.
                val size = with(LocalDensity.current) { 13.dp.toSp() }
                Text("EQ", color = Win98.Ink, fontFamily = W95FA, fontWeight = FontWeight.Bold,
                    fontSize = size, lineHeight = size)
            }
        }
        Spacer(Modifier.height(6.dp))

        ControlPanel(Modifier.fillMaxWidth()) {
            val liked = rating.currentVote?.choice == net.yumicoradio.android.ratings.VoteChoice.LIKE
            val disliked = rating.currentVote?.choice == net.yumicoradio.android.ratings.VoteChoice.DISLIKE
            VoteButton(
                label = stringResource(R.string.player_like), icon = R.drawable.ic_vote_heart,
                active = liked,
                enabled = !rating.loading,
                modifier = Modifier.weight(1f).height(DECK_BUTTON_HEIGHT)
                    .led(voteLed(holds = liked, liked = true, pending = rating.loading && tappedLike == true)),
            ) { tappedLike = true; ratingsVm.toggle(net.yumicoradio.android.ratings.VoteChoice.LIKE) }
            Spacer(Modifier.width(DECK_GAP))
            VoteButton(
                label = stringResource(R.string.player_dislike), icon = R.drawable.ic_vote_heart_broken,
                active = disliked,
                enabled = !rating.loading,
                modifier = Modifier.weight(1f).height(DECK_BUTTON_HEIGHT)
                    .led(voteLed(holds = disliked, liked = false, pending = rating.loading && tappedLike == false)),
            ) { tappedLike = false; ratingsVm.toggle(net.yumicoradio.android.ratings.VoteChoice.DISLIKE) }
        }
        Spacer(Modifier.height(6.dp))

        // The volume slider gets the full width to itself: it is the one control here you aim at
        // rather than tap, and precision costs nothing but a row.
        ControlPanel(Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.player_volume_short), color = Win98.Ink, fontFamily = W95FA, fontSize = 10.sp)
            Spacer(Modifier.width(6.dp))
            VolumeMeterBar(volume = volume, onVolume = { vm.setVolume(it) }, modifier = Modifier.weight(1f))
        }
    }

    if (showEq) {
        EqualizerDialog(
            enabled = eqEnabled,
            gains = eqGains,
            preset = eqPreset,
            onToggle = { vm.setEqEnabled(it) },
            onBand = { i, g -> vm.setEqBand(i, g) },
            onPreset = { vm.selectEqPreset(it) },
            onDismiss = { showEq = false },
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

/** Copies "artist - title" to the clipboard for a search or a share, as the website's readout does. */
private fun copyTrack(context: android.content.Context, artist: String, title: String) {
    val text = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ")
    if (text.isBlank()) return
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
        modifier.background(Win98.Face).pressable { if (enabled) onClick() },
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

/** A sunken instrument field. The controls sit inside these rather than loose on the window face. */
@Composable
private fun ControlPanel(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier.sunken().padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}
