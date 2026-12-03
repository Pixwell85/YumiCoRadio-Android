// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import net.yumicoradio.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.chat.Oem
import net.yumicoradio.android.chat.NotificationAccess
import net.yumicoradio.android.chat.BackgroundProtectionStatus
import net.yumicoradio.android.chat.BatteryExemption
import net.yumicoradio.android.chat.batteryAction
import net.yumicoradio.android.chat.batteryExemptionSummary
import net.yumicoradio.android.chat.notificationAccessSummary
import net.yumicoradio.android.chat.oemGuidance
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98Dialog
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98
import net.yumicoradio.android.ui.theme.Win98Type

/**
 * Explains why the background chat connection needs a battery-optimization exemption, and takes the
 * user to the screens that grant it: the system one for everyone, plus the OEM autostart/battery
 * screen on manufacturers that kill background apps aggressively.
 *
 * Android's standard exemption is only one status here: OEM autostart remains a separate manual
 * switch that the platform does not expose to applications.
 */
@Composable
fun BackgroundReliabilityDialog(
    batteryExemption: BatteryExemption,
    notificationAccess: NotificationAccess,
    protectionStatus: BackgroundProtectionStatus,
    lastProcessExit: String?,
    oem: Oem,
    onRequestNotifications: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onOpenBattery: () -> Unit,
    onOpenOem: () -> Unit,
    onDismiss: () -> Unit,
) {
    val guidance = oemGuidance(oem)
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.62f).dp
    Win98Dialog(
        title = stringResource(R.string.bg_title),
        onDismiss = onDismiss,
        buttons = { Win98Button(stringResource(R.string.close)) { onDismiss() } },
    ) {
        Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).verticalScroll(rememberScrollState())) {
            Section(stringResource(R.string.bg_android_battery))
            Body(stringResource(batteryExemptionSummary(batteryExemption)))
            batteryAction(batteryExemption)?.let { action ->
                Spacer(Modifier.height(8.dp))
                Win98Button(stringResource(action.label)) { onOpenBattery() }
            }

            Spacer(Modifier.height(12.dp))
            Section(stringResource(R.string.bg_notifications))
            Body(stringResource(notificationAccessSummary(notificationAccess)))
            if (!notificationAccess.appAllowed) {
                Spacer(Modifier.height(8.dp))
                Win98Button(stringResource(R.string.bg_allow_notifications)) { onRequestNotifications() }
            }
            if (notificationAccess.needsAttention) {
                Spacer(Modifier.height(8.dp))
                Win98Button(stringResource(R.string.bg_open_notification_settings)) { onOpenNotificationSettings() }
            }

            Spacer(Modifier.height(12.dp))
            Section(stringResource(R.string.bg_protection_status))
            StatusLine(stringResource(R.string.bg_foreground_service), protectionStatus.serviceRunning)
            lastProcessExit?.let { Body(stringResource(R.string.bg_last_stop, it)) }
            Spacer(Modifier.height(4.dp))
            Body(stringResource(R.string.bg_explainer))

            if (guidance != null) {
                Spacer(Modifier.height(12.dp))
                Section(stringResource(guidance.label))
                Body(stringResource(guidance.instruction))
                Spacer(Modifier.height(8.dp))
                Win98Button(stringResource(R.string.bg_open, stringResource(guidance.label))) { onOpenOem() }
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(
        text,
        fontFamily = W95FA, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Win98.Ink,
    )
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun StatusLine(label: String, active: Boolean) {
    Body(stringResource(if (active) R.string.bg_status_active else R.string.bg_status_inactive, label))
}

@Composable
private fun Body(text: String) {
    Text(
        text,
        fontFamily = W95FA,
        fontSize = Win98Type.Body,
        lineHeight = Win98Type.BodyLineHeight,
        color = Win98.Ink,
    )
}
