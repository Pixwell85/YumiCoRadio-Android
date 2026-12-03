// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.history

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class HistoryEntry(val artist: String, val title: String, val playedAt: Long, val imageUrl: String? = null)

data class HistoryPage(val page: Int, val totalPages: Int, val total: Int, val tracks: List<HistoryEntry>)

/** The website's own checks on `public-history.php`: a reply that does not fit is dropped, not shown. */
object PublicHistoryParser {
    const val PAGE_SIZE = 20

    fun parse(json: String): HistoryPage? = runCatching {
        val root = Json.parseToJsonElement(json).jsonObject
        val page = root.int("page") ?: return null
        val totalPages = root.int("total_pages") ?: return null
        val total = root.int("total") ?: return null
        val rows = root["tracks"]?.jsonArray ?: return null
        if (page < 1 || totalPages < 1 || page > totalPages || total < 0 || rows.size > PAGE_SIZE) return null
        val tracks = rows.map { row ->
            val o = row.jsonObject
            val artist = o["artist"]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull ?: return null
            val title = o["title"]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull ?: return null
            val playedAt = o["played_at"]?.jsonPrimitive?.longOrNull?.takeIf { it > 0 } ?: return null
            // The relay only passes this station's own cover URLs; the app checks again before loading one.
            val art = o["art"]?.jsonPrimitive?.takeIf { it.isString }?.contentOrNull?.takeIf(::isStationArt)
            HistoryEntry(artist, title, playedAt, art)
        }
        HistoryPage(page, totalPages, total, tracks)
    }.getOrNull()

    private val STATION_ART = Regex("""^https://yumicoradio\.net/api/station/[A-Za-z0-9._-]{1,64}/art/[0-9a-f]{24}(-[0-9]{1,12})?(\.(jpg|jpeg|png|gif|webp))?$""")

    internal fun isStationArt(url: String): Boolean = STATION_ART.matches(url)

    private fun JsonObject.int(key: String): Int? = this[key]?.jsonPrimitive?.longOrNull?.toInt()
}

/**
 * The station's public history relay: 20 tracks a page, up to 400, or a 15-day text search. A search
 * can take several seconds on the server, hence the generous call timeout.
 */
class PublicHistoryApi(
    http: OkHttpClient,
    private val baseUrl: String = "https://yumicoradio.net/queue-api/public-history.php",
) {
    private val client = http.newBuilder().callTimeout(25, TimeUnit.SECONDS).build()

    /** Null on any failure, including a relay that is not installed (404): the caller falls back. */
    suspend fun page(page: Int, query: String): HistoryPage? = withContext(Dispatchers.IO) {
        runCatching {
            val url = baseUrl.toHttpUrl().newBuilder().addQueryParameter("page", page.toString())
                .apply { if (query.isNotBlank()) addQueryParameter("q", query.trim()) }.build()
            val request = Request.Builder().url(url).header("Accept", "application/json").build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body ?: return@use null
                if (body.contentLength() > MAX_BYTES) return@use null
                val text = body.string()
                if (text.length > MAX_BYTES) null else PublicHistoryParser.parse(text)
            }
        }.getOrNull()
    }

    private companion object { const val MAX_BYTES = 256 * 1024 }
}
