// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import net.yumicoradio.android.R
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import net.yumicoradio.android.YumiApp
import net.yumicoradio.android.account.AccountDevice
import net.yumicoradio.android.account.AccountSnapshot
import net.yumicoradio.android.account.AdminAccountPage
import net.yumicoradio.android.account.AdminStats
import net.yumicoradio.android.account.AltchaSolver
import net.yumicoradio.android.ratings.MyVotesFilter

class AccountViewModel(application: Application) : AndroidViewModel(application) {
    private fun t(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    private val yumi = application as YumiApp
    private val repository = yumi.account
    private val ratings = yumi.ratings
    val state: StateFlow<AccountSnapshot> = repository.state

    private val _devices = MutableStateFlow<List<AccountDevice>>(emptyList())
    val devices: StateFlow<List<AccountDevice>> = _devices.asStateFlow()

    private val _recoveryCodes = MutableStateFlow<List<String>>(emptyList())
    val recoveryCodes: StateFlow<List<String>> = _recoveryCodes.asStateFlow()

    private val _result = MutableStateFlow<String?>(null)
    val result: StateFlow<String?> = _result.asStateFlow()

    private val _adminStats = MutableStateFlow<AdminStats?>(null)
    val adminStats: StateFlow<AdminStats?> = _adminStats.asStateFlow()

    private val _adminAccounts = MutableStateFlow<AdminAccountPage?>(null)
    val adminAccounts: StateFlow<AdminAccountPage?> = _adminAccounts.asStateFlow()

    private val _voteCount = MutableStateFlow<Int?>(null)
    val voteCount: StateFlow<Int?> = _voteCount.asStateFlow()

    init {
        // Everything above belongs to one account: when the signed-in account changes or ends, the
        // next person on this device must not see the previous one's devices or admin lists.
        viewModelScope.launch {
            repository.state.map { it.session?.accountId }.distinctUntilChanged().collect {
                _devices.value = emptyList()
                _recoveryCodes.value = emptyList()
                _result.value = null
                _adminStats.value = null
                _adminAccounts.value = null
                _voteCount.value = null
            }
        }
    }

    fun clearResult() { _result.value = null }
    fun clearRecoveryCodes() { _recoveryCodes.value = emptyList() }

    fun loadVoteCount(signedIn: Boolean) {
        if (!signedIn) {
            _voteCount.value = null
            return
        }
        viewModelScope.launch {
            ratings.myVotes(MyVotesFilter.ALL, 1)
                .onSuccess { _voteCount.value = it.totalRows }
                .onFailure { _voteCount.value = null }
        }
    }

    fun login(identifier: String, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.login(identifier, password).map { t(R.string.acc_signed_in, it.username) }
    }

    fun register(username: String, email: String, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.register(username, email, password, AltchaSolver()).map {
            t(R.string.acc_created)
        }
    }

    fun claim(username: String, legacyPassword: String, email: String, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.claim(username, legacyPassword, email, password, AltchaSolver()).map {
            t(R.string.acc_claimed)
        }
    }

    fun forgot(identifier: String, done: (Boolean) -> Unit) = run(done) {
        repository.forgot(identifier, AltchaSolver()).map {
            t(R.string.acc_recovery_sent)
        }
    }

    fun recover(username: String, code: String, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.recoverWithCode(username, code, password).map { t(R.string.acc_password_reset) }
    }

    fun reset(token: String, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.resetPassword(token, password).map { t(R.string.acc_password_reset) }
    }

    fun logout() = run {
        repository.logout().map { t(R.string.acc_signed_out) }
    }

    fun refresh() = run { repository.refresh().map { t(R.string.acc_refreshed) } }

    fun loadDevices() = run {
        repository.devices().map { list -> _devices.value = list; t(R.string.acc_devices_refreshed) }
    }

    fun revokeSession(sessionId: String) = run {
        repository.revokeSession(sessionId).map {
            _devices.value = _devices.value.filterNot { device -> device.sessionId == sessionId }
            t(R.string.acc_device_signed_out)
        }
    }

    fun revokeOthers() = run {
        repository.revokeOthers().map { count ->
            _devices.value = _devices.value.filter(AccountDevice::current)
            getApplication<Application>().resources.getQuantityString(R.plurals.acc_others_signed_out, count, count)
        }
    }

    fun changePassword(current: String, replacement: String, done: (Boolean) -> Unit) = run(done) {
        repository.changePassword(current, replacement).map { t(R.string.acc_password_changed) }
    }

    fun changeEmail(email: String, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.changeEmail(email, password).map { t(R.string.acc_check_email) }
    }

    fun confirmEmail(token: String, done: (Boolean) -> Unit) = run(done) {
        repository.confirmEmail(token).map { repository.refresh(); t(R.string.acc_email_changed) }
    }

    fun regenerateCodes(password: String, done: (Boolean) -> Unit) = run(done) {
        repository.recoveryCodes(password).map { codes ->
            _recoveryCodes.value = codes
            t(R.string.acc_codes_generated)
        }
    }

    fun deleteAccount(password: String, confirmation: String, done: (Boolean) -> Unit) = run(done) {
        repository.deleteAccount(password, confirmation).map { t(R.string.acc_deleted) }
    }

    fun loadAdmin(page: Int = adminAccounts.value?.page ?: 1, showResult: Boolean = false) {
        viewModelScope.launch {
            val statsResult = repository.adminStats()
            val accountsResult = repository.adminAccounts(page)
            statsResult.onSuccess { _adminStats.value = it }
            accountsResult.onSuccess { _adminAccounts.value = it }
            val error = statsResult.exceptionOrNull() ?: accountsResult.exceptionOrNull()
            if (error != null || showResult) {
                _result.value = error?.message ?: t(R.string.acc_list_refreshed)
            }
        }
    }

    fun adminRename(accountId: String, username: String, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.adminRename(accountId, username, password).map {
            loadAdmin(); t(R.string.acc_renamed, it)
        }
    }

    fun adminModerator(accountId: String, enabled: Boolean, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.adminModerator(accountId, enabled, password).map {
            loadAdmin(); if (it) t(R.string.acc_mod_on) else t(R.string.acc_mod_off)
        }
    }

    fun adminDelete(accountId: String, password: String, done: (Boolean) -> Unit) = run(done) {
        repository.adminDelete(accountId, password).map {
            loadAdmin(); t(R.string.acc_deleted)
        }
    }

    private fun run(done: ((Boolean) -> Unit)? = null, block: suspend () -> Result<String>) {
        viewModelScope.launch {
            val result = runCatching { block() }.getOrElse { Result.failure(it) }
            _result.value = result.fold({ it }, { it.message ?: t(R.string.acc_request_failed) })
            done?.invoke(result.isSuccess)
        }
    }
}
