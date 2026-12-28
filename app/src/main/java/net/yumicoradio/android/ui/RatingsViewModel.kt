// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.yumicoradio.android.YumiApp
import net.yumicoradio.android.ratings.CurrentVote
import net.yumicoradio.android.ratings.MyVotesFilter
import net.yumicoradio.android.ratings.MyVotesPage
import net.yumicoradio.android.ratings.RankingPage
import net.yumicoradio.android.ratings.RankingPeriodType
import net.yumicoradio.android.ratings.RankingTab
import net.yumicoradio.android.ratings.RatingsApiException
import net.yumicoradio.android.ratings.RatingsSnapshot
import net.yumicoradio.android.ratings.TrackTotals
import net.yumicoradio.android.ratings.VoteChoice
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/** As long as on the website. */
private const val VOTE_NOTICE_MS = 8_000L

data class RankingsUiState(
    val tab: RankingTab = RankingTab.LIKE,
    val type: RankingPeriodType = RankingPeriodType.DAY,
    val anchor: String = today(),
    val page: RankingPage? = null,
    val myVotes: MyVotesPage? = null,
    val myFilter: MyVotesFilter = MyVotesFilter.ALL,
    val showingMyVotes: Boolean = false,
    val loading: Boolean = false,
    val message: String? = null,
)

class RatingsViewModel(application: Application) : AndroidViewModel(application) {
    private val yumi = application as YumiApp
    private val repository = yumi.ratings
    val vote: StateFlow<RatingsSnapshot> = repository.state
    val account = yumi.account.state

    private val _rankings = MutableStateFlow(RankingsUiState())
    val rankings: StateFlow<RankingsUiState> = _rankings.asStateFlow()
    private var loadGeneration = 0

    fun refreshVote() { viewModelScope.launch { repository.refreshCurrent() } }

    /** The vote just recorded, for as long as the title line tells about it. */
    private val _confirmedVote = MutableStateFlow<CurrentVote?>(null)
    val confirmedVote: StateFlow<CurrentVote?> = _confirmedVote.asStateFlow()
    private var hideConfirmed: Job? = null

    fun toggle(choice: VoteChoice) {
        viewModelScope.launch {
            repository.toggle(choice).onSuccess { vote ->
                hideConfirmed?.cancel()
                _confirmedVote.value = vote
                hideConfirmed = launch { delay(VOTE_NOTICE_MS); _confirmedVote.value = null }
            }
        }
    }
    fun clearVoteMessage() = repository.clearMessage()

    /** Null when the service cannot answer: the details window simply goes without the counts. */
    suspend fun trackTotals(trackId: String): TrackTotals? = repository.trackTotals(trackId).getOrNull()

    fun openRankings() {
        _rankings.value = _rankings.value.copy(showingMyVotes = false).startAtCurrentPeriod()
        refreshRankings()
    }

    fun openMyVotes() {
        _rankings.value = _rankings.value.copy(showingMyVotes = true)
        refreshMyVotes()
    }

    fun showRankingTab(tab: RankingTab) {
        _rankings.value = _rankings.value.selectRankingTab(tab)
        loadRankings(1)
    }

    fun setPeriod(type: RankingPeriodType) {
        _rankings.value = _rankings.value.copy(
            type = type,
            anchor = currentRankingAnchor(type),
            page = null,
        )
        refreshRankings()
    }

    fun previousPeriod() { shiftPeriod(-1) }
    fun nextPeriod() { if (_rankings.value.page?.period?.canGoNext == true) shiftPeriod(1) }

    fun page(delta: Int) {
        val state = _rankings.value
        val current = state.page?.page ?: 1
        val target = (current + delta).coerceIn(1, maxOf(1, state.page?.totalPages ?: 1))
        loadRankings(target)
    }

    fun setMyFilter(filter: MyVotesFilter) {
        _rankings.value = _rankings.value.copy(myFilter = filter, myVotes = null)
        loadMyVotes(1)
    }

    fun myVotesPage(delta: Int) {
        val state = _rankings.value
        val current = state.myVotes?.page ?: 1
        val target = (current + delta).coerceIn(1, maxOf(1, state.myVotes?.totalPages ?: 1))
        loadMyVotes(target)
    }

    fun changeMyVote(trackId: String, choice: VoteChoice, onResult: (Result<VoteChoice>) -> Unit) {
        viewModelScope.launch {
            val result = repository.changeExistingVote(trackId, choice)
            onResult(result.map { it.choice })
            val expired = (result.exceptionOrNull() as? RatingsApiException)?.code == "vote_not_active"
            if (result.isSuccess || expired) refreshMyVotes()
        }
    }

    fun refreshRankings() {
        val advanced = _rankings.value.advanceCurrentPeriod()
        _rankings.value = advanced
        loadRankings(advanced.page?.page ?: 1, silent = true)
    }
    fun refreshMyVotes() = loadMyVotes(_rankings.value.myVotes?.page ?: 1, silent = true)
    fun clearMessage() { _rankings.value = _rankings.value.copy(message = null) }

    /** [silent]: a background refresh keeps what is on screen and raises no dialog when it fails. */
    private fun loadRankings(page: Int, silent: Boolean = false) {
        val selected = _rankings.value
        val generation = ++loadGeneration
        viewModelScope.launch {
            _rankings.value = _rankings.value.copy(loading = true, message = if (silent) _rankings.value.message else null)
            repository.rankings(selected.tab, selected.type, selected.anchor, page)
                .onSuccess { result ->
                    if (generation == loadGeneration) _rankings.value = _rankings.value.copy(
                        page = result, anchor = result.period.key, loading = false,
                    )
                }
                .onFailure { error ->
                    if (generation == loadGeneration) {
                        _rankings.value = _rankings.value.copy(loading = false, message = if (silent) _rankings.value.message else error.message)
                    }
                }
        }
    }

    private fun loadMyVotes(page: Int, silent: Boolean = false) {
        val selected = _rankings.value
        val generation = ++loadGeneration
        viewModelScope.launch {
            _rankings.value = _rankings.value.copy(loading = true, message = if (silent) _rankings.value.message else null)
            repository.myVotes(selected.myFilter, page)
                .onSuccess { result ->
                    if (generation == loadGeneration) {
                        _rankings.value = _rankings.value.copy(myVotes = result, loading = false)
                    }
                }
                .onFailure { error ->
                    if (generation == loadGeneration) {
                        _rankings.value = _rankings.value.copy(loading = false, message = if (silent) _rankings.value.message else error.message)
                    }
                }
        }
    }

    private fun shiftPeriod(amount: Int) {
        val state = _rankings.value
        val calendar = Calendar.getInstance().apply {
            time = formatter(state.type).parse(state.anchor) ?: DateFallback
            add(when (state.type) {
                RankingPeriodType.DAY -> Calendar.DAY_OF_MONTH
                RankingPeriodType.WEEK -> Calendar.WEEK_OF_YEAR
                RankingPeriodType.MONTH -> Calendar.MONTH
            }, amount)
        }
        _rankings.value = state.copy(anchor = formatter(state.type).format(calendar.time), page = null)
        loadRankings(1)
    }
}

private val DateFallback get() = Calendar.getInstance().time
private fun formatter(type: RankingPeriodType, zone: java.util.TimeZone = java.util.TimeZone.getDefault()) =
    SimpleDateFormat(if (type == RankingPeriodType.MONTH) "yyyy-MM" else "yyyy-MM-dd", Locale.ROOT)
        .apply { timeZone = zone }

internal fun currentRankingAnchor(
    type: RankingPeriodType,
    now: Calendar = Calendar.getInstance(),
): String {
    val selected = (now.clone() as Calendar).apply {
        if (type == RankingPeriodType.WEEK) {
            val daysSinceMonday = (get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
            add(Calendar.DAY_OF_MONTH, -daysSinceMonday)
        }
    }
    return formatter(type, selected.timeZone).format(selected.time)
}

internal fun RankingsUiState.selectRankingTab(tab: RankingTab): RankingsUiState =
    copy(tab = tab, showingMyVotes = false, page = null, message = null)

internal fun RankingsUiState.advanceCurrentPeriod(
    now: Calendar = Calendar.getInstance(),
): RankingsUiState {
    if (page?.period?.current != true) return this
    val currentAnchor = currentRankingAnchor(type, now)
    return if (anchor == currentAnchor) this else copy(anchor = currentAnchor, page = null)
}

/** The anchor is set when the app starts; opening Rankings days later must show today, not that day. */
internal fun RankingsUiState.startAtCurrentPeriod(
    now: Calendar = Calendar.getInstance(),
): RankingsUiState {
    val currentAnchor = currentRankingAnchor(type, now)
    return if (anchor == currentAnchor) this else copy(anchor = currentAnchor, page = null)
}

private fun today() = currentRankingAnchor(RankingPeriodType.DAY)
