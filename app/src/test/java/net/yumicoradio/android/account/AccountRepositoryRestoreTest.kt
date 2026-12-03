// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.account

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import java.net.SocketTimeoutException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AccountRepositoryRestoreTest {
    private class FakeTokens(var token: String? = "a".repeat(43)) : AccountTokenStore {
        override suspend fun load() = token
        override suspend fun save(token: String) { this.token = token }
        override suspend fun clear() { token = null }
    }

    /** A 200 whose body fails while being read, the way a mobile connection times out mid-response. */
    private fun apiWithBrokenBody(): IdentityApi {
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            val source = object : Source {
                override fun read(sink: Buffer, byteCount: Long): Long = throw SocketTimeoutException("timeout")
                override fun timeout() = Timeout.NONE
                override fun close() {}
            }.buffer()
            val body = object : ResponseBody() {
                override fun contentType() = "application/json".toMediaType()
                override fun contentLength() = -1L
                override fun source(): BufferedSource = source
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK").body(body).build()
        }).build()
        return IdentityApi(client, "https://account.test")
    }

    @Test
    fun `a body that times out while restoring leaves the app running and offline`() = runBlocking {
        val tokens = FakeTokens()
        val idle = CoroutineScope(Job()).also { it.cancel() }
        val repository = AccountRepository(apiWithBrokenBody(), tokens, idle, "test")

        repository.restore()

        val state = repository.state.value
        assertFalse(state.restoring)
        assertTrue(state.offline)
        assertEquals("a".repeat(43), tokens.token, "a network failure must not sign the user out")
    }

    @Test
    fun `an empty reply while restoring is treated as offline, not a crash`() = runBlocking {
        val client = OkHttpClient.Builder().addInterceptor(Interceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(okhttp3.ResponseBody.create("application/json".toMediaType(), "")).build()
        }).build()
        val idle = CoroutineScope(Job()).also { it.cancel() }
        val repository = AccountRepository(IdentityApi(client, "https://account.test"), FakeTokens(), idle, "test")

        repository.restore()

        assertTrue(repository.state.value.offline)
        assertFalse(repository.state.value.restoring)
    }
}
