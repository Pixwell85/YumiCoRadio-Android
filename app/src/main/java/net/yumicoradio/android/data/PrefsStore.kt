// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.data

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import net.yumicoradio.android.chat.ChatFontSize
import net.yumicoradio.android.chat.ChatProtocol
import net.yumicoradio.android.playback.EqualizerSpec
import net.yumicoradio.android.chat.NotificationMode
import net.yumicoradio.android.playback.StreamQuality
import net.yumicoradio.android.ui.theme.SavedTheme
import net.yumicoradio.android.ui.theme.ThemeChoice

/** A damaged settings file throws on every read, so the app could never start again: start from defaults instead. */
internal val resetUnreadableSettings = ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }

private val Context.dataStore by preferencesDataStore(name = "yumi_prefs", corruptionHandler = resetUnreadableSettings)

/** Anything but a real `#rrggbb` means automatic: drawing an invalid colour crashes. */
internal fun nickColorOrAuto(stored: String?): String = stored?.takeIf { ChatProtocol.isValidNickColor(it) }.orEmpty()

private const val RECENT_EMOTES_MAX = 30

class PrefsStore(private val context: Context) {
    private val qualityKey = stringPreferencesKey("stream_quality")
    private val volumeKey = floatPreferencesKey("volume")
    private val nickKey = stringPreferencesKey("chat_nick")
    private val recentEmotesKey = stringPreferencesKey("chat_recent_emotes")
    private val notifyKey = stringPreferencesKey("chat_notify_mode")
    private val stayConnectedKey = booleanPreferencesKey("chat_stay_connected")
    private val chatSessionWantedKey = booleanPreferencesKey("chat_session_wanted")
    private val chatFontSizeKey = stringPreferencesKey("chat_font_size")
    private val chatTimestampsKey = booleanPreferencesKey("chat_show_timestamps")
    private val chatSeparatePresenceKey = booleanPreferencesKey("chat_separate_presence")
    private val chatIgnoredKey = stringSetPreferencesKey("chat_ignored")
    private val chatNickColorKey = stringPreferencesKey("chat_nick_color")
    /** Only read now: the theme replaced it in 1.6.0. */
    private val darkModeKey = booleanPreferencesKey("dark_mode")
    private val themeKey = stringPreferencesKey("theme")
    private val themeColoursKey = stringPreferencesKey("theme_colours")
    private val savedThemesKey = stringPreferencesKey("saved_themes")
    private val desktopBackgroundKey = stringPreferencesKey("desktop_background")
    private val miniPlayerVisibleKey = booleanPreferencesKey("mini_player_visible")
    private val visualizerKey = stringPreferencesKey("player_visualizer")
    private val displayEconomyKey = booleanPreferencesKey("player_display_economy")
    private val displayLightKey = intPreferencesKey("player_display_light")
    private val eqEnabledKey = booleanPreferencesKey("eq_enabled")
    private val eqGainsKey = stringPreferencesKey("eq_gains")
    private val chatRememberPasswordKey = booleanPreferencesKey("chat_remember_password")
    private val reservedNickKey = stringPreferencesKey("chat_reserved_nick")
    private val reservedPasswordKey = stringPreferencesKey("chat_reserved_pw")
    private val batteryPromptDismissedKey = booleanPreferencesKey("chat_battery_prompt_dismissed")
    private val automaticUpdateChecksKey = booleanPreferencesKey("automatic_fdroid_update_checks")
    private val updateQuestionAskedKey = booleanPreferencesKey("update_question_asked")
    private val lastUpdateAttemptKey = longPreferencesKey("last_fdroid_update_attempt")
    private val dismissedUpdateCodeKey = intPreferencesKey("dismissed_fdroid_update_code")
    private val accountTokenKey = stringPreferencesKey("account_session_token")
    private val ratingsVoterTokenKey = stringPreferencesKey("ratings_voter_token")

    val quality: Flow<StreamQuality> =
        context.dataStore.data.map { StreamQuality.fromId(it[qualityKey]) }

    suspend fun setQuality(q: StreamQuality) {
        context.dataStore.edit { it[qualityKey] = q.id }
    }

    /** 0.0–1.0; defaults to full volume the first time. */
    val volume: Flow<Float> =
        context.dataStore.data.map { (it[volumeKey] ?: 1f).coerceIn(0f, 1f) }

    suspend fun setVolume(v: Float) {
        context.dataStore.edit { it[volumeKey] = v.coerceIn(0f, 1f) }
    }

    /**
     * The chat nickname, blank until the user picks one.
     *
     * Only the nickname is stored. The password for a reserved nickname is deliberately never
     * persisted — it is asked for once per launch, as the website does.
     */
    val chatNick: Flow<String> =
        context.dataStore.data.map { it[nickKey].orEmpty() }

    suspend fun setChatNick(nick: String) {
        context.dataStore.edit { it[nickKey] = nick }
    }

    /** Shortcuts of the last emotes picked, newest first. */
    val recentEmotes: Flow<List<String>> =
        context.dataStore.data.map { it[recentEmotesKey].orEmpty().split('\n').filter(String::isNotEmpty) }

    suspend fun addRecentEmote(shortcut: String) {
        context.dataStore.edit {
            val recent = listOf(shortcut) + it[recentEmotesKey].orEmpty().split('\n').filter { s -> s.isNotEmpty() && s != shortcut }
            it[recentEmotesKey] = recent.take(RECENT_EMOTES_MAX).joinToString("\n")
        }
    }

    /** Defaults to mentions and PMs: every message is a lot, and nothing is a surprise. */
    val notificationMode: Flow<NotificationMode> =
        context.dataStore.data.map { NotificationMode.fromId(it[notifyKey]) }

    suspend fun setNotificationMode(mode: NotificationMode) {
        context.dataStore.edit { it[notifyKey] = mode.id }
    }

    /**
     * Whether to hold the chat connection while the app is in the background.
     *
     * On by default: the chat is a live room, and a message that only arrives when the app is
     * open is a message missed. It costs a permanent notification and some battery, and a user who
     * does not want that can turn it off — an explicit `false` is honoured, only the never-touched
     * default changed.
     */
    val stayConnected: Flow<Boolean> =
        context.dataStore.data.map { it[stayConnectedKey] ?: true }

    suspend fun setStayConnected(enabled: Boolean) {
        context.dataStore.edit { it[stayConnectedKey] = enabled }
    }

    /**
     * Whether the user has an active chat session that should survive process recreation.
     *
     * This is deliberately separate from [chatNick]: remembering the last nickname is convenient,
     * but it must not undo an explicit Disconnect the next time Android starts the process.
     */
    val chatSessionWanted: Flow<Boolean> =
        context.dataStore.data.map { it[chatSessionWantedKey] ?: false }

    suspend fun setChatSessionWanted(wanted: Boolean) {
        context.dataStore.edit { it[chatSessionWantedKey] = wanted }
    }

    /**
     * Whether the one-time "keep the chat alive in the background" battery guidance has been shown.
     * Set once the dialog auto-appears so it never nags; the Chat Options row still opens it on
     * demand regardless of this flag.
     */
    val batteryPromptDismissed: Flow<Boolean> =
        context.dataStore.data.map { it[batteryPromptDismissedKey] ?: false }

    suspend fun setBatteryPromptDismissed(value: Boolean) {
        context.dataStore.edit { it[batteryPromptDismissedKey] = value }
    }

    /** Explicit opt-in: false until the user enables contact with F-Droid or GitHub for update checks. */
    val automaticUpdateChecks: Flow<Boolean> =
        context.dataStore.data.map { it[automaticUpdateChecksKey] ?: false }

    suspend fun setAutomaticUpdateChecks(enabled: Boolean) {
        context.dataStore.edit { it[automaticUpdateChecksKey] = enabled }
    }

    /** The question put once to those whose installer does not follow updates. */
    suspend fun updateQuestionAsked(): Boolean =
        context.dataStore.data.first()[updateQuestionAskedKey] ?: false

    suspend fun setUpdateQuestionAsked() {
        context.dataStore.edit { it[updateQuestionAskedKey] = true }
    }

    suspend fun lastUpdateAttempt(): Long =
        context.dataStore.data.first()[lastUpdateAttemptKey] ?: 0L

    suspend fun setLastUpdateAttempt(timestamp: Long) {
        context.dataStore.edit { it[lastUpdateAttemptKey] = timestamp }
    }

    suspend fun dismissedUpdateCode(): Int =
        context.dataStore.data.first()[dismissedUpdateCodeKey] ?: 0

    suspend fun setDismissedUpdateCode(versionCode: Int) {
        context.dataStore.edit { it[dismissedUpdateCodeKey] = versionCode }
    }

    /** How large chat text is drawn. Defaults to Normal. */
    val chatFontSize: Flow<ChatFontSize> =
        context.dataStore.data.map { ChatFontSize.fromId(it[chatFontSizeKey]) }

    suspend fun setChatFontSize(size: ChatFontSize) {
        context.dataStore.edit { it[chatFontSizeKey] = size.id }
    }

    /** `[HH:mm]` before each line, chat and PM, as the website shows. On by default, like the site. */
    val chatShowTimestamps: Flow<Boolean> =
        context.dataStore.data.map { it[chatTimestampsKey] ?: true }

    suspend fun setChatShowTimestamps(enabled: Boolean) {
        context.dataStore.edit { it[chatTimestampsKey] = enabled }
    }

    /** True keeps join/leave notices in Activity; false restores the classic public-channel view. */
    val chatSeparatePresence: Flow<Boolean> =
        context.dataStore.data.map { it[chatSeparatePresenceKey] ?: false }

    suspend fun setChatSeparatePresence(enabled: Boolean) {
        context.dataStore.edit { it[chatSeparatePresenceKey] = enabled }
    }

    /** People whose chat messages are hidden on this device. */
    val chatIgnored: Flow<Set<String>> = context.dataStore.data.map { it[chatIgnoredKey].orEmpty() }

    suspend fun setChatIgnored(nickname: String, ignored: Boolean) {
        context.dataStore.edit { prefs ->
            val others = prefs[chatIgnoredKey].orEmpty().filterNot { it.equals(nickname, ignoreCase = true) }.toSet()
            prefs[chatIgnoredKey] = if (ignored) others + nickname else others
        }
    }

    /** The user's own nickname-colour override: `#rrggbb`, or `""` for the hash-derived default. */
    val chatNickColor: Flow<String> =
        context.dataStore.data.map { nickColorOrAuto(it[chatNickColorKey]) }

    suspend fun setChatNickColor(color: String) {
        context.dataStore.edit { it[chatNickColorKey] = color }
    }

    val chatRememberPassword: Flow<Boolean> =
        context.dataStore.data.map { it[chatRememberPasswordKey] ?: false }

    suspend fun setChatRememberPassword(enabled: Boolean) {
        context.dataStore.edit { it[chatRememberPasswordKey] = enabled }
    }

    /** The stored reserved nick and its encrypted password blob, or null if none. */
    suspend fun reservedPassword(): Pair<String, String>? {
        val prefs = context.dataStore.data.first()
        val nick = prefs[reservedNickKey]
        val blob = prefs[reservedPasswordKey]
        return if (nick != null && blob != null) nick to blob else null
    }

    suspend fun setReservedPassword(nick: String, blob: String) {
        context.dataStore.edit { it[reservedNickKey] = nick; it[reservedPasswordKey] = blob }
    }

    suspend fun clearReservedPassword() {
        context.dataStore.edit { it.remove(reservedNickKey); it.remove(reservedPasswordKey) }
    }

    /** Encrypted blobs only. Their plaintext values never enter DataStore. */
    suspend fun accountTokenBlob(): String? = context.dataStore.data.first()[accountTokenKey]

    suspend fun setAccountTokenBlob(blob: String) {
        context.dataStore.edit { it[accountTokenKey] = blob }
    }

    suspend fun clearAccountTokenBlob() {
        context.dataStore.edit { it.remove(accountTokenKey) }
    }

    suspend fun ratingsVoterTokenBlob(): String? = context.dataStore.data.first()[ratingsVoterTokenKey]

    suspend fun setRatingsVoterTokenBlob(blob: String) {
        context.dataStore.edit { it[ratingsVoterTokenKey] = blob }
    }

    suspend fun clearRatingsVoterTokenBlob() {
        context.dataStore.edit { it.remove(ratingsVoterTokenKey) }
    }

    /** The theme and the colours changed in it. Not seeded from the system's dark mode: on the site, dark is a theme you pick. */
    val themeChoice: Flow<ThemeChoice> = context.dataStore.data.map {
        ThemeChoice.parse(it[themeKey], it[themeColoursKey], it[desktopBackgroundKey], wasDark = it[darkModeKey] ?: false)
    }

    suspend fun setThemeChoice(choice: ThemeChoice) {
        context.dataStore.edit {
            it[themeKey] = choice.theme.id
            it[themeColoursKey] = choice.encodeColours()
            val desktop = choice.desktop?.encode()
            if (desktop == null) it.remove(desktopBackgroundKey) else it[desktopBackgroundKey] = desktop
        }
    }

    val savedThemes: Flow<List<SavedTheme>> = context.dataStore.data.map { SavedTheme.parse(it[savedThemesKey]) }

    suspend fun editSavedThemes(change: (List<SavedTheme>) -> List<SavedTheme>) {
        context.dataStore.edit { it[savedThemesKey] = SavedTheme.encode(change(SavedTheme.parse(it[savedThemesKey]))) }
    }

    /** Id of the player's visualiser; null until one is chosen. */
    val visualizer: Flow<String?> = context.dataStore.data.map { it[visualizerKey] }

    suspend fun setVisualizer(id: String) {
        context.dataStore.edit { it[visualizerKey] = id }
    }

    /** Fewer images per second, no trails and no light in the player's display. */
    val displayEconomy: Flow<Boolean> = context.dataStore.data.map { it[displayEconomyKey] ?: false }

    suspend fun setDisplayEconomy(on: Boolean) {
        context.dataStore.edit { it[displayEconomyKey] = on }
    }

    /** Strength of the light on the display's glass, 0 to 200 percent. */
    val displayLight: Flow<Int> = context.dataStore.data.map { (it[displayLightKey] ?: 100).coerceIn(0, 200) }

    suspend fun setDisplayLight(percent: Int) {
        context.dataStore.edit { it[displayLightKey] = percent.coerceIn(0, 200) }
    }

    /** The now-playing strip above the taskbar, in windows other than the player. On by default. */
    val miniPlayerVisible: Flow<Boolean> = context.dataStore.data.map { it[miniPlayerVisibleKey] ?: true }

    suspend fun setMiniPlayerVisible(visible: Boolean) {
        context.dataStore.edit { it[miniPlayerVisibleKey] = visible }
    }

    /** Whether the graphic equaliser is switched on. Off by default — the site starts flat too. */
    val eqEnabled: Flow<Boolean> =
        context.dataStore.data.map { it[eqEnabledKey] ?: false }

    suspend fun setEqEnabled(enabled: Boolean) {
        context.dataStore.edit { it[eqEnabledKey] = enabled }
    }

    /** The ten band gains, stored as a comma-separated string. Malformed or wrong-length → flat. */
    val eqGains: Flow<List<Int>> =
        context.dataStore.data.map { prefs ->
            val parsed = prefs[eqGainsKey]
                ?.split(',')
                ?.mapNotNull { it.trim().toIntOrNull() }
                ?.map { it.coerceIn(EqualizerSpec.MIN_DB, EqualizerSpec.MAX_DB) }
            if (parsed != null && parsed.size == EqualizerSpec.BAND_COUNT) parsed else EqualizerSpec.ZERO_GAINS
        }

    suspend fun setEqGains(gains: List<Int>) {
        context.dataStore.edit { it[eqGainsKey] = gains.joinToString(",") }
    }
}
