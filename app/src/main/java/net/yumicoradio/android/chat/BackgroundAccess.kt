// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.chat

import net.yumicoradio.android.R
import androidx.annotation.StringRes
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri

enum class NotificationImportance { ENABLED, BLOCKED }

enum class NotificationSettingsDestination { APP_DETAILS, APP_NOTIFICATIONS }

fun notificationSettingsDestination(sdkInt: Int): NotificationSettingsDestination =
    if (sdkInt >= 26) {
        NotificationSettingsDestination.APP_NOTIFICATIONS
    } else {
        NotificationSettingsDestination.APP_DETAILS
    }

data class NotificationAccess(
    val appAllowed: Boolean,
    val connectionChannelAllowed: Boolean,
    val messagesChannelAllowed: Boolean,
) {
    val connectionVisible: Boolean get() = appAllowed && connectionChannelAllowed
    val messagesVisible: Boolean get() = appAllowed && messagesChannelAllowed
    val needsAttention: Boolean get() = !connectionVisible || !messagesVisible
}

fun notificationAccess(
    appAllowed: Boolean,
    connectionChannelImportance: NotificationImportance?,
    messagesChannelImportance: NotificationImportance?,
): NotificationAccess = NotificationAccess(
    appAllowed = appAllowed,
    connectionChannelAllowed = connectionChannelImportance != NotificationImportance.BLOCKED,
    messagesChannelAllowed = messagesChannelImportance != NotificationImportance.BLOCKED,
)

fun readNotificationAccess(context: Context): NotificationAccess {
    val compat = NotificationManagerCompat.from(context)
    val manager = context.getSystemService(NotificationManager::class.java)

    fun channel(id: String): NotificationImportance? {
        if (Build.VERSION.SDK_INT < 26) return NotificationImportance.ENABLED
        val current = manager.getNotificationChannel(id) ?: return null
        return if (current.importance == NotificationManager.IMPORTANCE_NONE) {
            NotificationImportance.BLOCKED
        } else {
            NotificationImportance.ENABLED
        }
    }

    return notificationAccess(
        appAllowed = compat.areNotificationsEnabled(),
        connectionChannelImportance = channel(ChatConnectionService.CONNECTION_CHANNEL),
        messagesChannelImportance = channel(ChatConnectionService.MESSAGES_CHANNEL),
    )
}

fun notificationSettingsIntent(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            "package:${context.packageName}".toUri(),
        )
    }

@StringRes
fun notificationAccessSummary(access: NotificationAccess): Int = when {
    !access.appAllowed -> R.string.notif_access_off
    !access.connectionChannelAllowed -> R.string.notif_connection_off
    !access.messagesChannelAllowed -> R.string.notif_messages_off
    else -> R.string.notif_allowed
}

fun backgroundReliabilitySummary(
    stayConnected: Boolean,
    batteryExemption: BatteryExemption,
    notificationAccess: NotificationAccess,
): Int = when {
    stayConnected && notificationAccess.needsAttention -> notificationAccessSummary(notificationAccess)
    stayConnected && batteryExemption != BatteryExemption.ALLOWED ->
        batteryExemptionSummary(batteryExemption)
    stayConnected -> R.string.bg_summary_ready
    else -> R.string.bg_summary_off
}

fun shouldShowBackgroundPrompt(
    hasSession: Boolean,
    stayConnected: Boolean,
    batteryExemption: BatteryExemption,
    notificationNeedsAttention: Boolean,
    dismissed: Boolean,
): Boolean = hasSession && stayConnected && !dismissed &&
    (batteryExemption != BatteryExemption.ALLOWED || notificationNeedsAttention)
