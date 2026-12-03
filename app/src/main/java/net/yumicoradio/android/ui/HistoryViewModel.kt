// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import net.yumicoradio.android.YumiApp
import net.yumicoradio.android.history.HistoryPage
import net.yumicoradio.android.history.PublicHistoryApi

data class HistoryUiState(
    val query: String = "",
    /** The last page that loaded; null until one does, and the screen falls back to the short list. */
    val page: HistoryPage? = null,
    val loading: Boolean = false,
    val failed: Boolean = false,
)

/**
 * The paged history. It only talks to the server when the window opens, on a page change and on a
 * search: never on a timer, since one request makes the relay query AzuraCast several times.
 */
class HistoryViewModel(application: Application) : AndroidViewModel(application) {
    private val api = PublicHistoryApi((application as YumiApp).http)
    private val _state = MutableStateFlow(HistoryUiState())
    val state: StateFlow<HistoryUiState> = _state.asStateFlow()
    private var job: Job? = null

    /** Opening the window shows the newest page again, whatever was left from last time. */
    fun open() = load(page = 1, query = _state.value.query)

    fun search(query: String) = load(page = 1, query = query.trim())

    fun goTo(delta: Int) {
        val current = _state.value.page ?: return
        val target = current.page + delta
        if (target in 1..current.totalPages) load(target, _state.value.query)
    }

    private fun load(page: Int, query: String) {
        job?.cancel()
        _state.value = _state.value.copy(query = query, loading = true, failed = false)
        job = viewModelScope.launch {
            val result = api.page(page, query)
            _state.value = if (result != null) {
                _state.value.copy(page = result, loading = false, failed = false)
            } else {
                _state.value.copy(loading = false, failed = true)
            }
        }
    }
}
