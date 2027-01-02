// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.res.stringResource
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.annotation.PluralsRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.AsyncImage
import net.yumicoradio.android.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.history.HistoryActions
import net.yumicoradio.android.ratings.MyVoteRow
import net.yumicoradio.android.ratings.RankingRow
import net.yumicoradio.android.ratings.RankingTab
import net.yumicoradio.android.ratings.RatingsApiException
import net.yumicoradio.android.ratings.TrackTotals
import net.yumicoradio.android.ratings.VoteChoice
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98Dialog
import net.yumicoradio.android.ui.components.Win98Fieldset
import net.yumicoradio.android.ui.components.LedState
import net.yumicoradio.android.ui.components.led
import net.yumicoradio.android.ui.components.pressable
import net.yumicoradio.android.ui.components.sunkenDeep
import net.yumicoradio.android.ui.components.tappable
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

/** A ballot from My Votes that can still be changed until its week ends. */
internal data class EditableVote(val trackId: String, val choice: VoteChoice, val weekEndMs: Long)

internal data class TrackActionTarget(
    val artist: String,
    val title: String,
    val vote: EditableVote? = null,
    val artworkUrl: String? = null,
    /** Set where the website shows all-time votes too: the player and the rankings. */
    val totalsTrackId: String? = null,
)

internal fun RankingRow.trackActionTarget() = 
    TrackActionTarget(track.artist, track.title, artworkUrl = track.artworkUrl, totalsTrackId = track.trackId)
internal fun MyVoteRow.trackActionTarget(): TrackActionTarget {
    val weekEnd = currentWeekEndMs
    val vote = if (currentChoice != VoteChoice.NONE && weekEnd != null) {
        EditableVote(track.trackId, currentChoice, weekEnd)
    } else null
    return TrackActionTarget(track.artist, track.title, vote, track.artworkUrl)
}

internal fun EditableVote.isEditable(nowMs: Long) = choice != VoteChoice.NONE && weekEndMs > nowMs

internal fun voteChangedMessage(choice: VoteChoice): Int = when (choice) {
    VoteChoice.LIKE -> R.string.track_vote_changed_like
    VoteChoice.DISLIKE -> R.string.track_vote_changed_dislike
    VoteChoice.NONE -> R.string.track_vote_removed
}

@Composable
internal fun TrackActionsDialog(
    track: TrackActionTarget,
    @DrawableRes icon: Int,
    onDismiss: () -> Unit,
    onChangeVote: ((trackId: String, choice: VoteChoice, onResult: (Result<VoteChoice>) -> Unit) -> Unit)? = null,
    loadTotals: (suspend (trackId: String) -> TrackTotals?)? = null,
) {
    val context = LocalContext.current
    val query = HistoryActions.displayText(track.artist, track.title)
    val open: (String) -> Unit = { url ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    val copy = {
        context.getSystemService(ClipboardManager::class.java)
            ?.setPrimaryClip(ClipData.newPlainText(context.getString(R.string.track_clip_label), query))
    }

    val totals by produceState<TrackTotals?>(null, track.totalsTrackId) {
        value = track.totalsTrackId?.let { loadTotals?.invoke(it) }
    }

    Win98Dialog(title = stringResource(R.string.track_details), icon = icon, onDismiss = onDismiss) {
        // The track as the player shows it: cover in a sunken frame, artist over title.
        Row(verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(
                model = track.artworkUrl, contentDescription = null, contentScale = ContentScale.Crop,
                placeholder = painterResource(R.drawable.default_cover),
                fallback = painterResource(R.drawable.default_cover),
                error = painterResource(R.drawable.default_cover),
                modifier = Modifier.size(64.dp).sunkenDeep().padding(2.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(track.artist, fontFamily = W95FA, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    color = Win98.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text(track.title, fontFamily = W95FA, fontSize = 12.sp, color = Win98.InkDim,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                totals?.let { TotalsLine(it) }
            }
        }
        Spacer(Modifier.height(10.dp))
        val key = Modifier.weight(1f).heightIn(min = 40.dp)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Win98Button(stringResource(R.string.track_copy), modifier = key) { copy() }
                Win98Button("YouTube", modifier = key) { open(HistoryActions.youtubeUrl(query)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Win98Button("Google", modifier = key) { open(HistoryActions.googleUrl(query)) }
                Win98Button("Spotify", modifier = key) { open(HistoryActions.spotifyUrl(query)) }
            }
        }
        if (track.vote != null && onChangeVote != null) {
            VoteEditor(track.vote, onChangeVote)
        }
    }
}

/** "All time ♥ 12 💔 1", as in the website's track window. Wraps rather than clips at large font sizes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TotalsLine(totals: TrackTotals) {
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.track_all_time), fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink)
        TotalCount(RankingTab.LIKE, R.plurals.rankings_likes_count, totals.likes)
        TotalCount(RankingTab.DISLIKE, R.plurals.rankings_dislikes_count, totals.dislikes)
    }
}

@Composable
private fun TotalCount(tab: RankingTab, @PluralsRes description: Int, count: Int) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(rankingVoteIcon(tab)), pluralStringResource(description, count, count),
            Modifier.size(14.dp), tint = VoteHeartRed)
        Spacer(Modifier.width(3.dp))
        Text(count.toString(), fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink)
    }
}

@Composable
private fun VoteEditor(
    vote: EditableVote,
    onChangeVote: (String, VoteChoice, (Result<VoteChoice>) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var choice by remember(vote) { mutableStateOf(vote.choice) }
    var pending by remember(vote) { mutableStateOf<VoteChoice?>(null) }
    var status by remember(vote) { mutableStateOf<String?>(null) }
    var expired by remember(vote) { mutableStateOf(false) }
    val change: (VoteChoice) -> Unit = { next ->
        if (pending == null && next != choice) {
            pending = next
            onChangeVote(vote.trackId, next) { result ->
                pending = null
                result.onSuccess { confirmed ->
                    choice = confirmed
                    status = context.getString(voteChangedMessage(confirmed))
                }.onFailure { error ->
                    expired = (error as? RatingsApiException)?.code == "vote_not_active"
                    status = error.message ?: context.getString(R.string.ratings_request_failed)
                }
            }
        }
    }

    Spacer(Modifier.height(8.dp))
    if (!expired && vote.copy(choice = choice).isEditable(System.currentTimeMillis())) {
        Win98Fieldset(stringResource(R.string.track_vote_week)) {
            // The player's hearts: the held side is pressed in with its LED lit; tapping it again
            // removes the vote, tapping the other side changes it.
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HeartKey(R.drawable.ic_vote_heart, stringResource(R.string.player_like), choice, VoteChoice.LIKE, pending, change)
                HeartKey(R.drawable.ic_vote_heart_broken, stringResource(R.string.player_dislike), choice, VoteChoice.DISLIKE, pending, change)
            }
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.track_vote_hint), fontFamily = W95FA, fontSize = 11.sp,
                color = Win98.InkDim)
        }
    }
    status?.let {
        Spacer(Modifier.height(6.dp))
        Text(it, fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink)
    }
}

@Composable
private fun RowScope.HeartKey(
    @DrawableRes iconRes: Int,
    label: String,
    choice: VoteChoice,
    side: VoteChoice,
    pending: VoteChoice?,
    change: (VoteChoice) -> Unit,
) {
    val held = choice == side
    val led = when {
        pending == side || (held && pending == VoteChoice.NONE) -> LedState.PENDING
        held -> if (side == VoteChoice.LIKE) LedState.LIKE else LedState.DISLIKE
        else -> LedState.OFF
    }
    Box(
        Modifier.weight(1f).height(44.dp).semantics { selected = held }.led(led)
            .background(if (held) Win98.FaceLit else Win98.Face)
            .then(if (held) Modifier.sunkenDeep().tappable { change(VoteChoice.NONE) }
                  else Modifier.pressable { change(side) }),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(iconRes), contentDescription = label, modifier = Modifier.size(22.dp),
            tint = if (held) Win98.Ink else Win98.InkDim,
        )
    }
}
