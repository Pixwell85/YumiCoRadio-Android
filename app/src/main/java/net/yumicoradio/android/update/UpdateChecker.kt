// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.update

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request

/** Where this copy of the app gets its updates: F-Droid when a client of it installed the app, GitHub otherwise. */
enum class UpdateSource(val label: String, val host: String, val page: String) {
    FDROID("F-Droid", "f-droid.org", "https://f-droid.org/packages/net.yumicoradio.android/"),
    GITHUB("GitHub", "github.com", "https://github.com/Pixwell85/YumiCoRadio-Android/releases/latest"),
    ;

    companion object {
        private val FDROID_CLIENTS = setOf(
            "org.fdroid.fdroid", "org.fdroid.fdroid.privileged", "org.fdroid.basic",
            "com.looker.droidify", "com.machiav3lli.fdroid",
        )

        fun of(installer: String?): UpdateSource = if (installer in FDROID_CLIENTS) FDROID else GITHUB

        /** Obtainium and its forks follow GitHub themselves, so their users are told already. */
        fun needsQuestion(installer: String?): Boolean =
            of(installer) == GITHUB && installer?.contains("obtain") != true
    }
}

/** The app that installed this one, or null when Android does not know. */
fun Context.installerPackage(): String? = runCatching {
    if (Build.VERSION.SDK_INT >= 30) packageManager.getInstallSourceInfo(packageName).installingPackageName
    else @Suppress("DEPRECATION") packageManager.getInstallerPackageName(packageName)
}.getOrNull()

object UpdateParser {
    fun suggestedVersionCode(json: String): Int? = runCatching {
        Json.parseToJsonElement(json)
            .jsonObject["suggestedVersionCode"]
            ?.jsonPrimitive
            ?.intOrNull
            ?.takeIf { it > 0 }
    }.getOrNull()

    /** The tag of a GitHub release, once its APK is there to download. */
    fun releaseTag(json: String): String? = runCatching {
        val release = Json.parseToJsonElement(json).jsonObject
        val hasApk = release.getValue("assets").jsonArray
            .any { it.jsonObject.getValue("name").jsonPrimitive.content.endsWith(".apk") }
        release.getValue("tag_name").jsonPrimitive.content.takeIf { hasApk && Regex("v[0-9.]+").matches(it) }
    }.getOrNull()

    fun gradleVersionCode(script: String): Int? =
        Regex("""^\s*versionCode\s*=\s*(\d+)""", RegexOption.MULTILINE).find(script)?.groupValues?.get(1)?.toIntOrNull()
}

sealed interface UpdateResult {
    data object UpToDate : UpdateResult
    data class Available(val versionCode: Int) : UpdateResult
    data class Failure(val message: String) : UpdateResult
}

class UpdateChecker(private val http: OkHttpClient, private val source: UpdateSource) {
    suspend fun check(currentVersionCode: Int): UpdateResult = withContext(Dispatchers.IO) {
        runCatching {
            val code = when (source) {
                UpdateSource.FDROID -> UpdateParser.suggestedVersionCode(get(FDROID_API))
                // Version names carry day then month, so they do not sort: the code is read from the tagged source.
                UpdateSource.GITHUB -> UpdateParser.releaseTag(get(GITHUB_API))
                    ?.let { UpdateParser.gradleVersionCode(get("$GITHUB_RAW/$it/app/build.gradle.kts")) }
            } ?: error("${source.label} returned an invalid response.")
            if (code > currentVersionCode) UpdateResult.Available(code) else UpdateResult.UpToDate
        }.getOrElse { error ->
            UpdateResult.Failure(error.message ?: "Could not contact ${source.label}.")
        }
    }

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).build()).execute().use { response ->
            if (!response.isSuccessful) error("${source.label} returned HTTP ${response.code}.")
            response.body?.string().orEmpty()
        }

    private companion object {
        const val FDROID_API = "https://f-droid.org/api/v1/packages/net.yumicoradio.android"
        const val GITHUB_API = "https://api.github.com/repos/Pixwell85/YumiCoRadio-Android/releases/latest"
        const val GITHUB_RAW = "https://raw.githubusercontent.com/Pixwell85/YumiCoRadio-Android"
    }
}
