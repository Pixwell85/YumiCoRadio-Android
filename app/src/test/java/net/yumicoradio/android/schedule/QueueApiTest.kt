// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.schedule

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.test.assertTrue

/**
 * The queue proxy is a public, read-only endpoint — the same one the website polls — so hitting it
 * from a test has no side effect on the station or the chat.
 *
 * It exists because an empty queue is invisible in the UI: the schedule simply extends the current
 * programme to the end of the hour, which looks plausible and is wrong.
 */
class QueueApiTest {

    @Test
    fun `the live queue proxy returns upcoming entries`() = runBlocking {
        val http = OkHttpClient()
        val api = QueueApi(http)

        // A live endpoint can miss one answer (a dropped connection, the queue rebuilding between two
        // tracks), so a single miss is retried; a real regression fails every attempt.
        var entries = api.fetch()
        var attempts = 1
        while (attempts < ATTEMPTS && !usable(entries)) {
            delay(RETRY_DELAY_MS)
            entries = api.fetch()
            attempts++
        }

        assumeTrue("no network in this environment", entries.isNotEmpty() || hasNetwork())

        // QueueApi swallows every error and returns an empty list, so on failure say what the server did.
        val why = if (usable(entries)) "" else " after $attempts attempts; the server answered: ${probe(http)}"
        assertTrue(entries.isNotEmpty(), "the queue proxy returned nothing$why")
        val now = System.currentTimeMillis() / 1000
        assertTrue(
            entries.any { it.startedAt > now },
            "the queue holds no future entries; schedule would show nothing coming up$why",
        )
        assertTrue(
            entries.any { it.duration > 0 },
            "no entry carried a duration; blocks would have zero width and vanish",
        )
    }

    private fun usable(entries: List<ScheduleEntry>): Boolean {
        val now = System.currentTimeMillis() / 1000
        return entries.any { it.startedAt > now } && entries.any { it.duration > 0 }
    }

    /** One raw request, only to describe a failure: status and the start of the body. */
    private fun probe(http: OkHttpClient): String = runCatching {
        val request = Request.Builder().url("https://yumicoradio.net/queue-api/public-queue.php?t=${System.currentTimeMillis()}").build()
        http.newCall(request).execute().use { "HTTP ${it.code} ${it.body?.string().orEmpty().take(160)}" }
    }.getOrElse { "no answer (${it::class.simpleName}: ${it.message})" }

    private fun hasNetwork(): Boolean = runCatching {
        java.net.InetAddress.getByName("yumicoradio.net")
        true
    }.getOrDefault(false)

    private companion object {
        const val ATTEMPTS = 3
        const val RETRY_DELAY_MS = 2_000L
    }
}
