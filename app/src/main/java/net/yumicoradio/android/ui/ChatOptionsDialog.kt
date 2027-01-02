// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.selected
import net.yumicoradio.android.ui.components.win98Scroll
import net.yumicoradio.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import net.yumicoradio.android.chat.ChatFontSize
import net.yumicoradio.android.chat.NickColors
import net.yumicoradio.android.chat.NotificationMode
import net.yumicoradio.android.chat.NotificationAccess
import net.yumicoradio.android.chat.BatteryExemption
import net.yumicoradio.android.chat.backgroundReliabilitySummary
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98Checkbox
import net.yumicoradio.android.ui.components.Win98Dialog
import net.yumicoradio.android.ui.components.Win98Radio
import net.yumicoradio.android.ui.components.pressable
import net.yumicoradio.android.ui.components.Win98Fieldset
import net.yumicoradio.android.ui.components.Win98Tabs
import net.yumicoradio.android.ui.components.sunkenDeep
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

/** Everything the chat's Options set, as one value: edited as a draft, applied by OK or Apply. */
data class ChatOptions(
    /** `#rrggbb`, or `""` for automatic. */
    val nickColor: String,
    val fontSize: ChatFontSize,
    val timestamps: Boolean,
    val separatePresence: Boolean,
    val notify: NotificationMode,
    val stayConnected: Boolean,
    val rememberPassword: Boolean,
)

/**
 * The chat's Options, a property sheet like the app's own: two pages, and OK, Cancel and Apply under
 * them. [nick] is the name shown in the live preview. The two windows opened from here change things
 * at once and stack over this one.
 */
@Composable
fun ChatOptionsDialog(
    saved: ChatOptions,
    nick: String,
    showReserved: Boolean,
    batteryExemption: BatteryExemption,
    notificationAccess: NotificationAccess,
    onOpenBackgroundReliability: () -> Unit,
    ignoredCount: Int,
    onOpenIgnored: () -> Unit,
    onApply: (ChatOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(saved) }
    var tab by remember { mutableIntStateOf(0) }
    var askToApply by remember { mutableStateOf(false) }
    val pending = draft != saved
    val title = stringResource(R.string.chatopt_title)

    Win98Dialog(title = title, onDismiss = { if (pending) askToApply = true else onDismiss() }) {
        Win98Tabs(
            labels = listOf(stringResource(R.string.chatopt_tab_display), stringResource(R.string.chatopt_tab_connection)),
            selected = tab,
            onSelect = { tab = it },
            // One height for both pages: the window must not jump from one to the other.
            modifier = Modifier.height((LocalConfiguration.current.screenHeightDp * 0.62f).dp).weight(1f, fill = false),
        ) {
            key(tab) {
                Column(Modifier.fillMaxWidth().weight(1f).win98Scroll()) {
                    if (tab == 0) DisplayPage(draft, nick) { draft = it }
                    else ConnectionPage(draft, showReserved, batteryExemption, notificationAccess, onOpenBackgroundReliability, ignoredCount, onOpenIgnored) { draft = it }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SheetButtons(pending, onOk = { if (pending) onApply(draft); onDismiss() }, onCancel = onDismiss, onApply = { onApply(draft) })
    }
    if (askToApply) ApplyChangesQuestion(
        title, onYes = { onApply(draft); onDismiss() }, onNo = onDismiss, onCancel = { askToApply = false },
    )
}

@Composable
private fun DisplayPage(now: ChatOptions, nick: String, onChange: (ChatOptions) -> Unit) {
    Win98Fieldset(stringResource(R.string.chatopt_nick_colour)) {
        // Live preview: the name the way the chat will draw it.
        val previewName = nick.ifBlank { stringResource(R.string.chatopt_you) }
        val previewColor = Color((if (now.nickColor.isBlank()) NickColors.forNick(previewName) else now.nickColor).toColorInt())
        Row(
            Modifier.fillMaxWidth().background(Win98.Sunken).sunkenDeep().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.chatopt_preview), fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink)
            Spacer(Modifier.width(8.dp))
            Text("<$previewName>", fontFamily = W95FA, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = previewColor)
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Auto first, as on the site: no override, hash-derived colour.
            AutoChip(isSelected = now.nickColor.isBlank(), onClick = { onChange(now.copy(nickColor = "")) })
            NickColors.NAMED.forEach { (hex, name) ->
                Swatch(
                    color = Color(hex.toColorInt()),
                    name = name,
                    isSelected = now.nickColor.equals(hex, ignoreCase = true),
                    onClick = { onChange(now.copy(nickColor = hex)) },
                )
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    Win98Fieldset(stringResource(R.string.chatopt_text_size)) {
        ChatFontSize.entries.forEach { size ->
            Win98Radio(size == now.fontSize, stringResource(size.label), onSelect = { onChange(now.copy(fontSize = size)) })
        }
    }
    Spacer(Modifier.height(10.dp))
    Win98Fieldset(stringResource(R.string.chatopt_messages)) {
        Win98Checkbox(
            checked = now.timestamps,
            label = stringResource(R.string.chatopt_timestamps),
            description = stringResource(R.string.chatopt_timestamps_text),
            onToggle = { onChange(now.copy(timestamps = it)) },
        )
        Win98Checkbox(
            checked = now.separatePresence,
            label = stringResource(R.string.chatopt_activity),
            description = stringResource(R.string.chatopt_activity_text),
            onToggle = { onChange(now.copy(separatePresence = it)) },
        )
    }
}

@Composable
private fun ConnectionPage(
    now: ChatOptions,
    showReserved: Boolean,
    batteryExemption: BatteryExemption,
    notificationAccess: NotificationAccess,
    onOpenBackgroundReliability: () -> Unit,
    ignoredCount: Int,
    onOpenIgnored: () -> Unit,
    onChange: (ChatOptions) -> Unit,
) {
    Win98Fieldset(stringResource(R.string.chatopt_notify)) {
        NotificationMode.entries.forEach { mode ->
            Win98Radio(mode == now.notify, stringResource(mode.label), onSelect = { onChange(now.copy(notify = mode)) })
        }
    }
    Spacer(Modifier.height(10.dp))
    Win98Fieldset(stringResource(R.string.chatopt_background)) {
        Win98Checkbox(
            checked = now.stayConnected,
            label = stringResource(R.string.chatopt_stay),
            description = stringResource(R.string.chatopt_stay_text),
            onToggle = { onChange(now.copy(stayConnected = it)) },
        )
        Spacer(Modifier.height(6.dp))
        // Only a live problem when the user actually wants a background connection; with "Stay
        // connected" off, being non-exempt is moot, so it is not dressed as a warning.
        val atRisk = now.stayConnected &&
            (batteryExemption != BatteryExemption.ALLOWED || notificationAccess.needsAttention)
        Text(
            stringResource(if (atRisk) R.string.chatopt_reliability_risk else R.string.chatopt_reliability),
            fontFamily = W95FA, fontSize = 11.sp, color = if (atRisk) Win98.Error else Win98.Ink,
        )
        Text(
            stringResource(backgroundReliabilitySummary(now.stayConnected, batteryExemption, notificationAccess)),
            fontFamily = W95FA, fontSize = 11.sp, lineHeight = 15.sp, color = Win98.InkDim,
        )
        ButtonLine(stringResource(R.string.chatopt_set_up), onOpenBackgroundReliability)
    }
    if (ignoredCount > 0) {
        Spacer(Modifier.height(10.dp))
        Win98Fieldset(stringResource(R.string.chat_ignored_title)) {
            ButtonLine(stringResource(R.string.chatopt_ignored_list, ignoredCount), onOpenIgnored)
        }
    }
    // Only a reserved nickname has a password to remember; hide the section for everyone else.
    if (showReserved) {
        Spacer(Modifier.height(10.dp))
        Win98Fieldset(stringResource(R.string.chatopt_reserved)) {
            Win98Checkbox(
                checked = now.rememberPassword,
                label = stringResource(R.string.nick_remember),
                onToggle = { onChange(now.copy(rememberPassword = it)) },
                description = stringResource(R.string.nick_remember_text),
            )
        }
    }
}

@Composable
private fun ButtonLine(label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) { Win98Button(label, onClick = onClick) }
}

/** A colour cell; the selected one wears a heavy ink border so the pick is unmistakable. */
@Composable
private fun Swatch(color: Color, name: String, isSelected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(30.dp)
            .semantics { contentDescription = name; selected = isSelected }
            .then(if (isSelected) Modifier.border(2.dp, Win98.Ink) else Modifier.border(1.dp, Win98.Shadow))
            .padding(if (isSelected) 2.dp else 3.dp)
            .background(color)
            .pressable(onClick),
    )
}

/** The "Auto" option, a labelled chip rather than a colour. */
@Composable
private fun AutoChip(isSelected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(30.dp)
            .semantics { selected = isSelected }
            .then(if (isSelected) Modifier.border(2.dp, Win98.Ink) else Modifier.border(1.dp, Win98.Shadow))
            .background(Win98.Face)
            .pressable(onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(stringResource(R.string.chatopt_auto), fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink)
    }
}
