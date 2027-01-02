// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import net.yumicoradio.android.ui.components.win98Scroll
import net.yumicoradio.android.R
import net.yumicoradio.android.ratings.MyVoteRow
import net.yumicoradio.android.ratings.MyVotesFilter
import net.yumicoradio.android.ratings.RankingPeriodType
import net.yumicoradio.android.ratings.RankingRow
import net.yumicoradio.android.ratings.RankingTab
import net.yumicoradio.android.ratings.VoteChoice
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98Dialog
import net.yumicoradio.android.ui.components.Win98Fieldset
import net.yumicoradio.android.ui.components.Win98ProgressBar
import net.yumicoradio.android.ui.components.Win98Tabs
import net.yumicoradio.android.ui.components.pressable
import net.yumicoradio.android.ui.components.sunkenDeep
import net.yumicoradio.android.ui.components.sunken
import net.yumicoradio.android.ui.components.tappable
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

@Composable
fun ColumnScope.RankingsContent(vm: RatingsViewModel, initialMyVotes: Boolean = false) {
    val state by vm.rankings.collectAsState()
    val account by vm.account.collectAsState()
    var selectedTrack by remember { mutableStateOf<TrackActionTarget?>(null) }

    LaunchedEffect(Unit) { if (initialMyVotes) vm.openMyVotes() else vm.openRankings() }
    // Polls only while the screen is in front of the user: the radio service keeps the process alive
    // in the background, and a request every 30 s there is traffic nobody sees.
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner, state.showingMyVotes, state.tab, state.type, state.anchor, state.myFilter) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                delay(30_000)
                if (state.showingMyVotes) vm.refreshMyVotes() else vm.refreshRankings()
            }
        }
    }

    Win98Tabs(
        labels = listOf(
            stringResource(R.string.rankings_tab_likes),
            stringResource(R.string.rankings_tab_dislikes),
            stringResource(R.string.rankings_tab_my_votes),
        ),
        selected = when {
            state.showingMyVotes -> 2
            state.tab == RankingTab.DISLIKE -> 1
            else -> 0
        },
        onSelect = { i ->
            when (i) {
                0 -> vm.showRankingTab(RankingTab.LIKE)
                1 -> vm.showRankingTab(RankingTab.DISLIKE)
                else -> vm.openMyVotes()
            }
        },
        enabled = { i -> i != 2 || canOpenMyVotes(account.signedIn) },
        modifier = Modifier.weight(1f),
    ) {
        if (state.showingMyVotes) {
            MyVotesPane(vm, state, account.signedIn, onTrackSelected = { selectedTrack = it })
        } else {
            RankingsPane(vm, state, onTrackSelected = { selectedTrack = it })
        }
    }

    selectedTrack?.let { track ->
        TrackActionsDialog(
            track = track,
            icon = R.drawable.ic_win_rankings,
            onDismiss = { selectedTrack = null },
            onChangeVote = vm::changeMyVote,
            loadTotals = vm::trackTotals,
        )
    }

    state.message?.let { message ->
        Win98Dialog(
            title = stringResource(R.string.window_rankings),
            icon = R.drawable.ic_win_rankings,
            onDismiss = vm::clearMessage,
            buttons = { Win98Button(stringResource(R.string.ok), onClick = vm::clearMessage) },
        ) { RankingText(message) }
    }
}

@Composable
private fun ColumnScope.RankingsPane(
    vm: RatingsViewModel,
    state: RankingsUiState,
    onTrackSelected: (TrackActionTarget) -> Unit,
) {
    var countdownNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.type, state.anchor, state.page?.period?.current) {
        while (true) {
            countdownNowMs = System.currentTimeMillis()
            if (state.page?.period?.current == true &&
                currentRankingAnchor(state.type) != state.anchor
            ) {
                vm.refreshRankings()
                return@LaunchedEffect
            }
            delay(1_000)
        }
    }

    PeriodStrip(
        labels = listOf(R.string.rankings_day, R.string.rankings_week, R.string.rankings_month).map { stringResource(it) },
        selected = state.type.ordinal,
        onSelect = { vm.setPeriod(RankingPeriodType.entries[it]) },
    )
    Spacer(Modifier.height(6.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Win98Button("<", onClick = vm::previousPeriod)
        Text(
            state.page?.period?.key ?: state.anchor,
            modifier = Modifier.weight(1f),
            fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Win98Button(">", enabled = state.page?.period?.canGoNext == true, onClick = vm::nextPeriod)
    }
    Spacer(Modifier.height(6.dp))
    if (state.page?.period?.current == true) {
        Text(
            rankingResetCountdown(state.type, countdownNowMs).let { c ->
                val left = if (c.days > 0) stringResource(R.string.rankings_days_time, c.days.toInt(), c.clock) else c.clock
                stringResource(rankingResetPrefix(state.type), left)
            },
            modifier = Modifier.fillMaxWidth().background(Win98.Sunken).sunken().padding(4.dp),
            fontFamily = W95FA,
            fontSize = 11.sp,
            color = Win98.Ink,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
    }
    if (state.loading && state.page == null) {
        Win98ProgressBar(0.65f)
    }
    Column(Modifier.fillMaxWidth().weight(1f).win98Scroll().padding(end = 2.dp)) {
        val rows = state.page?.rows.orEmpty()
        if (!state.loading && rows.isEmpty()) Win98Fieldset(stringResource(R.string.rankings_results)) { RankingText(stringResource(R.string.rankings_no_votes_period)) }
        rows.forEach { row -> RankingEntry(row, state.tab, onTrackSelected) }
    }
    Spacer(Modifier.height(6.dp))
    Pagination(
        page = state.page?.page ?: 1,
        pages = state.page?.totalPages ?: 0,
        previous = { vm.page(-1) },
        next = { vm.page(1) },
    )
}

@Composable
private fun ColumnScope.MyVotesPane(
    vm: RatingsViewModel,
    state: RankingsUiState,
    signedIn: Boolean,
    onTrackSelected: (TrackActionTarget) -> Unit,
) {
    PeriodStrip(
        labels = listOf(R.string.rankings_filter_all, R.string.rankings_filter_liked, R.string.rankings_filter_disliked)
            .map { stringResource(it) },
        selected = state.myFilter.ordinal,
        onSelect = { vm.setMyFilter(MyVotesFilter.entries[it]) },
    )
    Spacer(Modifier.height(6.dp))
    RankingText(
        stringResource(if (signedIn) R.string.rankings_synced else R.string.rankings_local),
        dim = true,
    )
    Spacer(Modifier.height(6.dp))
    if (state.loading && state.myVotes == null) Win98ProgressBar(0.65f)
    Column(Modifier.fillMaxWidth().weight(1f).win98Scroll().padding(end = 2.dp)) {
        val rows = state.myVotes?.rows.orEmpty()
        if (!state.loading && rows.isEmpty()) Win98Fieldset(stringResource(R.string.rankings_tab_my_votes)) { RankingText(stringResource(R.string.rankings_no_saved_votes)) }
        rows.forEach { row -> MyVoteEntry(row, onTrackSelected) }
    }
    Spacer(Modifier.height(6.dp))
    Pagination(
        page = state.myVotes?.page ?: 1,
        pages = state.myVotes?.totalPages ?: 0,
        previous = { vm.myVotesPage(-1) },
        next = { vm.myVotesPage(1) },
    )
}

@Composable
private fun RankingEntry(
    row: RankingRow,
    tab: RankingTab,
    onTrackSelected: (TrackActionTarget) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 5.dp).background(Win98.Face).sunken()
            .tappable { onTrackSelected(row.trackActionTarget()) }.padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(row.track.artworkUrl, null, Modifier.size(44.dp).background(Win98.Sunken),
            placeholder = painterResource(R.drawable.default_cover), error = painterResource(R.drawable.default_cover))
        Spacer(Modifier.size(7.dp))
        Column(Modifier.weight(1f)) {
            RankingText("#${row.rank}  ${row.track.artist}")
            RankingText(row.track.title, dim = true)
        }
        RankingVoteCount(tab, row.count, row.visitorHasMatchingVote)
    }
}

@Composable
private fun MyVoteEntry(row: MyVoteRow, onTrackSelected: (TrackActionTarget) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = 5.dp).background(Win98.Face).sunken()
            .tappable { onTrackSelected(row.trackActionTarget()) }.padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(row.track.artworkUrl, null, Modifier.size(44.dp).background(Win98.Sunken),
            placeholder = painterResource(R.drawable.default_cover), error = painterResource(R.drawable.default_cover))
        Spacer(Modifier.size(7.dp))
        Column(Modifier.weight(1f)) {
            RankingText(row.track.artist)
            RankingText(row.track.title, dim = true)
        }
        Icon(
            painter = painterResource(rankingVoteIcon(row.latestChoice)),
            contentDescription = stringResource(if (row.latestChoice == VoteChoice.LIKE) R.string.player_like else R.string.player_dislike),
            tint = VoteHeartRed,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun RankingVoteCount(tab: RankingTab, count: Int, visitorVote: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(rankingVoteIcon(tab)),
            contentDescription = pluralStringResource(
                if (tab == RankingTab.LIKE) R.plurals.rankings_likes_count else R.plurals.rankings_dislikes_count, count, count,
            ),
            tint = VoteHeartRed,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(3.dp))
        RankingText(count.toString())
        if (visitorVote) {
            Spacer(Modifier.size(4.dp))
            RankingText("✓")
        }
    }
}

@Composable
internal fun Pagination(page: Int, pages: Int, previous: () -> Unit, next: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Win98Button("<", enabled = page > 1, onClick = previous)
        Text(stringResource(R.string.rankings_page, page, maxOf(1, pages)), Modifier.weight(1f), fontFamily = W95FA,
            fontSize = 11.sp, color = Win98.Ink, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Win98Button(">", enabled = page < pages, onClick = next)
    }
}

@Composable
private fun RankingText(text: String, dim: Boolean = false) {
    Text(text, fontFamily = W95FA, fontSize = 11.sp, lineHeight = 14.sp,
        color = if (dim) Win98.InkDim else Win98.Ink)
}

internal val VoteHeartRed = Color(0xFFCC2020)

/**
 * The second level of choice inside a tab: Day / Week / Month, or All / Liked / Disliked.
 *
 * A segmented row of buttons where the chosen one stays pressed in, the Win9x toolbar-toggle idiom.
 * A second tab strip nested in the first would read as a stack of cards inside a card.
 */
@Composable
private fun PeriodStrip(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                Modifier.weight(1f).heightIn(min = 34.dp).semantics { this.selected = on }
                    .background(if (on) Win98.FaceLit else Win98.Face)
                    .then(if (on) Modifier.sunkenDeep().tappable { } else Modifier.pressable { onSelect(i) }),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
