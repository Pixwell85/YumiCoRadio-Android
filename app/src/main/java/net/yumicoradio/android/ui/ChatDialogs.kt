// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import net.yumicoradio.android.R
import net.yumicoradio.android.chat.ChatStatus
import net.yumicoradio.android.chat.ModerationAction
import net.yumicoradio.android.chat.ReservePassword
import net.yumicoradio.android.chat.UploadQuota
import net.yumicoradio.android.chat.model.ChatMessage
import net.yumicoradio.android.chat.model.ChatUser
import net.yumicoradio.android.ui.components.*
import net.yumicoradio.android.ui.components.StatusLed
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98
import net.yumicoradio.android.ui.theme.Win98Type

/** Someone picked in the chat, with the [message] their name was tapped in when there is one. */
internal data class PersonTarget(val nickname: String, val message: ChatMessage? = null)

/** No @name when answering yourself or the Telegram bridge: nobody would be notified. */
internal fun replyPrefix(message: ChatMessage, me: String?): String =
    if (message.type == "bot" || message.user.equals(me, ignoreCase = true)) "" else "@${message.user} "

/** What can be done about someone, or about the message their name was tapped in. */
@Composable
internal fun PersonDialog(
    target: PersonTarget,
    canReply: Boolean,
    canPm: Boolean,
    isIgnored: Boolean,
    canIgnore: Boolean,
    onReply: () -> Unit,
    onPm: () -> Unit,
    onIgnore: () -> Unit,
    onDismiss: () -> Unit,
) {
    Win98Dialog(
        title = target.nickname,
        onDismiss = onDismiss,
        buttons = { Win98Button(stringResource(R.string.cancel), onClick = onDismiss) },
    ) {
        target.message?.let {
            Text(
                it.text, fontFamily = W95FA, fontSize = Win98Type.Body, lineHeight = Win98Type.BodyLineHeight,
                color = Win98.InkDim, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
        }
        listOfNotNull(
            (R.string.chat_reply to onReply).takeIf { canReply },
            (R.string.chat_private to onPm).takeIf { canPm },
            ((if (isIgnored) R.string.chat_unignore else R.string.chat_ignore) to onIgnore).takeIf { canIgnore },
        ).forEach { (label, action) ->
            Win98Button(stringResource(label), modifier = Modifier.fillMaxWidth()) { onDismiss(); action() }
            Spacer(Modifier.height(5.dp))
        }
    }
}

@Composable
internal fun IgnoredDialog(names: List<String>, onRemove: (String) -> Unit, onDismiss: () -> Unit) {
    Win98Dialog(
        title = stringResource(R.string.chat_ignored_title),
        onDismiss = onDismiss,
        buttons = { Win98Button(stringResource(R.string.close), onClick = onDismiss) },
    ) {
        if (names.isEmpty()) DialogText(stringResource(R.string.chat_ignored_empty), color = Win98.InkDim)
        Column(Modifier.weight(1f, fill = false).win98Scroll()) {
            names.forEach { name ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { DialogText(name) }
                    Spacer(Modifier.width(6.dp))
                    Win98Button(stringResource(R.string.chat_unignore)) { onRemove(name) }
                }
            }
        }
    }
}

@Composable
internal fun ModerationDialog(
    target: ChatUser,
    actions: List<ModerationAction>,
    uploadsEnabled: Boolean,
    chatEnabled: Boolean,
    onAction: (ModerationAction) -> Unit,
    onToggleUploads: () -> Unit,
    onPurgeUploads: () -> Unit,
    onToggleChat: () -> Unit,
    isIgnored: Boolean,
    onIgnore: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var pending by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val purgeConfirm = stringResource(R.string.mod_purge_confirm)
    val disableChatConfirm = stringResource(R.string.mod_disable_chat_confirm)
    val enableChatConfirm = stringResource(R.string.mod_enable_chat_confirm)
    val removesText = stringResource(R.string.mod_removes_messages, target.nickname)
    Win98Dialog(title = stringResource(R.string.mod_title, target.nickname), onDismiss = onDismiss) {
        // Fourteen buttons outgrow a small screen or large text.
        Column(Modifier.weight(1f, fill = false).win98Scroll()) {
            DialogText(stringResource(R.string.mod_choose, target.nickname))
            Spacer(Modifier.height(6.dp))
            if (onIgnore != null) {
                Win98Button(
                    stringResource(if (isIgnored) R.string.chat_unignore else R.string.chat_ignore),
                    modifier = Modifier.fillMaxWidth(), onClick = onIgnore,
                )
                Spacer(Modifier.height(12.dp))
            }
            actions.forEach { action ->
                Win98Button(stringResource(action.label), modifier = Modifier.fillMaxWidth()) {
                    if (action in setOf(
                            ModerationAction.KICK_DELETE,
                            ModerationAction.BAN_PERMANENT_DELETE,
                            ModerationAction.BAN_24H_DELETE,
                        )
                    ) pending = removesText to { onAction(action) }
                    else onAction(action)
                }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(2.dp))
            Win98Button(
                stringResource(if (uploadsEnabled) R.string.mod_disable_uploads else R.string.mod_enable_uploads),
                modifier = Modifier.fillMaxWidth(),
                onClick = onToggleUploads,
            )
            Spacer(Modifier.height(4.dp))
            Win98Button(stringResource(R.string.mod_purge), modifier = Modifier.fillMaxWidth()) {
                pending = purgeConfirm to onPurgeUploads
            }
            Spacer(Modifier.height(4.dp))
            Win98Button(
                stringResource(if (chatEnabled) R.string.mod_disable_chat else R.string.mod_enable_chat),
                modifier = Modifier.fillMaxWidth(),
            ) {
                pending = if (chatEnabled) {
                    disableChatConfirm to onToggleChat
                } else {
                    enableChatConfirm to onToggleChat
                }
            }
        }
    }
    pending?.let { (message, action) ->
        Win98Dialog(
            title = stringResource(R.string.mod_confirm_title),
            onDismiss = { pending = null },
            buttons = {
                Win98Button(stringResource(R.string.cancel)) { pending = null }
                Win98Button(stringResource(R.string.ok)) { pending = null; action() }
            },
        ) { DialogText(message) }
    }
}

/** One line of the quota window: a label on the left, its value on the right, and — for the used
 *  and free shares — a swatch in the pie's own colour so the numbers tie back to the chart. */
@Composable
private fun QuotaRow(label: String, value: String, swatch: Color? = null) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (swatch != null) {
            Box(Modifier.size(9.dp).background(swatch).border(1.dp, Win98.Ink))
            Spacer(Modifier.width(5.dp))
        }
        DialogText(label)
        Spacer(Modifier.weight(1f))
        DialogText(value)
    }
}

/**
 * Body text inside a pop-up, at the chrome size the rest of the app uses.
 *
 * The dialogs each carried their own 12sp and 13sp before this — the scattered sizes the design
 * system exists to stop.
 */
@Composable
internal fun DialogText(text: String, color: Color = Win98.Ink) {
    Text(
        text,
        fontFamily = W95FA,
        fontSize = Win98Type.Body,
        lineHeight = Win98Type.BodyLineHeight,
        color = color,
    )
}

@Composable
internal fun NickDialog(
    initial: String,
    error: String? = null,
    onCancel: (() -> Unit)? = null,
    onJoin: (String) -> Unit,
) {
    var value by remember(initial) { mutableStateOf(initial) }
    // Dismissability rides on `onCancel`: every caller passes one, so the X, back and an outside
    // tap all cancel. While a modal is up the whole app is blocked, so a prompt with no way out is
    // a trap — cancelling simply leaves the chat unjoined.
    Win98Dialog(
        title = stringResource(R.string.nick_choose),
        onDismiss = onCancel,
        buttons = {
            onCancel?.let { Win98Button(stringResource(R.string.cancel), onClick = it) }
            Win98Button(stringResource(R.string.nick_join), enabled = value.isNotBlank()) {
                if (value.isNotBlank()) onJoin(value.trim())
            }
        },
    ) {
        if (error != null) {
            DialogText(error, color = Win98.Error)
            Spacer(Modifier.height(8.dp))
        }
        DialogField(
            label = stringResource(R.string.nick_choose),
            value = value,
            onValue = { value = it },
            mask = false,
            onSubmit = { if (value.isNotBlank()) onJoin(value.trim()) },
        )
    }
}

@Composable
internal fun PasswordDialog(
    nickname: String,
    rememberInitial: Boolean,
    onSubmit: (String, Boolean) -> Unit,
    onCancel: () -> Unit,
) {
    var value by remember { mutableStateOf("") }
    // Named `keep`, not `remember`, so it does not shadow the Compose `remember` function.
    var keep by remember { mutableStateOf(rememberInitial) }
    Win98Dialog(
        title = stringResource(R.string.nick_reserved_title, nickname),
        onDismiss = onCancel,
        buttons = {
            Win98Button(stringResource(R.string.cancel), onClick = onCancel)
            Win98Button(stringResource(R.string.nick_join), enabled = value.isNotBlank()) {
                if (value.isNotBlank()) onSubmit(value, keep)
            }
        },
    ) {
        DialogText(stringResource(R.string.nick_enter_password))
        Spacer(Modifier.height(8.dp))
        DialogField(
            label = stringResource(R.string.nick_enter_password),
            value = value,
            onValue = { value = it },
            mask = true,
            onSubmit = { if (value.isNotBlank()) onSubmit(value, keep) },
        )
        Spacer(Modifier.height(6.dp))
        Win98Checkbox(
            checked = keep,
            label = stringResource(R.string.nick_remember),
            onToggle = { keep = it },
            description = stringResource(R.string.nick_remember_text),
        )
    }
}

/**
 * Choosing a password for a nickname an admin is reserving. Two fields with a confirmation, unlike
 * [PasswordDialog] which enters a known one. Validated locally before sending; the slot name is
 * shown because it may differ from the nickname the user is currently on (a password reset comes in
 * under a temporary name).
 */
@Composable
internal fun SetPasswordDialog(
    slot: String,
    error: String?,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var localError by remember { mutableStateOf<String?>(null) }

    fun attempt() {
        when (ReservePassword.validate(password, confirm)) {
            ReservePassword.Error.TOO_SHORT ->
                localError = context.getString(R.string.pw_min, ReservePassword.MIN_LENGTH)
            ReservePassword.Error.TOO_LONG ->
                localError = context.getString(R.string.pw_max, ReservePassword.MAX_LENGTH)
            ReservePassword.Error.MISMATCH ->
                localError = context.getString(R.string.pw_mismatch)
            null -> { localError = null; onSubmit(password) }
        }
    }

    Win98Dialog(
        title = stringResource(R.string.reserve_title, slot),
        onDismiss = onCancel,
        buttons = {
            Win98Button(stringResource(R.string.cancel), onClick = onCancel)
            Win98Button(stringResource(R.string.ok), enabled = password.isNotBlank() && confirm.isNotBlank()) { attempt() }
        },
    ) {
        DialogText(stringResource(R.string.reserve_text, slot))
        Spacer(Modifier.height(8.dp))
        DialogField(stringResource(R.string.a11y_password), value = password, onValue = { password = it }, mask = true, onSubmit = ::attempt)
        Spacer(Modifier.height(6.dp))
        DialogField(stringResource(R.string.a11y_password_again), value = confirm, onValue = { confirm = it }, mask = true, onSubmit = ::attempt)
        // The server's rejection (error) or the local one; the local check catches all but a race.
        (localError ?: error)?.let {
            Spacer(Modifier.height(6.dp))
            Text(it, color = Win98.Error, fontFamily = W95FA, fontSize = 12.sp)
        }
    }
}

/**
 * [onSubmit] is what the keyboard's own action key does. Without it the key just closed the
 * keyboard, leaving the reader to hunt for "Join" — the same defect the chat composer had, and one
 * that shows up on every launch because a reserved nickname is asked for its password each time.
 *
 * It carries the same blank check as the button, so the key cannot submit what the button refuses.
 */
@Composable
internal fun DialogField(
    label: String,
    value: String,
    onValue: (String) -> Unit,
    mask: Boolean,
    onSubmit: () -> Unit,
) {
    Box(
        Modifier.fillMaxWidth().background(Win98.Sunken).sunken()
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValue,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                // A password field must not be autocorrected or suggested into the IME's history.
                keyboardType = if (mask) KeyboardType.Password else KeyboardType.Text,
                autoCorrectEnabled = !mask,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            visualTransformation =
                if (mask) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(color = Win98.Ink, fontFamily = W95FA, fontSize = 13.sp),
            cursorBrush = SolidColor(Win98.Ink),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        )
    }
}

/**
 * The three-way presence chooser, as the site's status context menu: a LED and label per state,
 * the current one marked. A plain dialog rather than a floating menu — it is opened rarely and this
 * keeps it dismissable the same way every other dialog here is.
 */
@Composable
internal fun StatusMenu(
    current: ChatStatus,
    onPick: (ChatStatus) -> Unit,
    onStaffTools: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    Win98Dialog(
        title = stringResource(R.string.status_title),
        onDismiss = onDismiss,
        buttons = { Win98Button(stringResource(R.string.cancel), onClick = onDismiss) },
    ) {
        ChatStatus.entries.forEach { s ->
            Row(
                Modifier.fillMaxWidth().semantics { selected = s == current }
                    .tappable { onPick(s) }
                    .padding(vertical = 8.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusLed(s, size = 10.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(s.label),
                    fontFamily = W95FA, fontSize = Win98Type.Body, color = Win98.Ink,
                    fontWeight = if (s == current) FontWeight.Bold else FontWeight.Normal,
                )
                if (s == current) {
                    Spacer(Modifier.weight(1f))
                    Text("•", fontFamily = W95FA, fontSize = Win98Type.Body, color = Win98.Ink)
                }
            }
        }
        if (onStaffTools != null) {
            Spacer(Modifier.height(6.dp))
            Win98Button(stringResource(R.string.mod_tools), modifier = Modifier.fillMaxWidth(), onClick = onStaffTools)
        }
    }
}

@Composable
internal fun StaffToolsDialog(
    uploadsEnabled: Boolean,
    chatEnabled: Boolean,
    onToggleUploads: () -> Unit,
    onPurgeUploads: () -> Unit,
    onToggleChat: () -> Unit,
    onDismiss: () -> Unit,
) {
    var pending by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    val purgeConfirm = stringResource(R.string.mod_purge_confirm)
    val disableChatConfirm = stringResource(R.string.mod_disable_chat_confirm)
    val enableChatConfirm = stringResource(R.string.mod_enable_chat_confirm)
    Win98Dialog(
        title = stringResource(R.string.mod_tools),
        onDismiss = onDismiss,
        buttons = { Win98Button(stringResource(R.string.close), onClick = onDismiss) },
    ) {
        Win98Button(stringResource(if (uploadsEnabled) R.string.mod_disable_uploads else R.string.mod_enable_uploads), modifier = Modifier.fillMaxWidth(), onClick = onToggleUploads)
        Spacer(Modifier.height(5.dp))
        Win98Button(stringResource(R.string.mod_purge), modifier = Modifier.fillMaxWidth()) {
            pending = purgeConfirm to onPurgeUploads
        }
        Spacer(Modifier.height(5.dp))
        Win98Button(stringResource(if (chatEnabled) R.string.mod_disable_chat else R.string.mod_enable_chat), modifier = Modifier.fillMaxWidth()) {
            pending = if (chatEnabled) {
                disableChatConfirm to onToggleChat
            } else enableChatConfirm to onToggleChat
        }
    }
    pending?.let { (message, action) ->
        Win98Dialog(
            title = stringResource(R.string.mod_confirm_title),
            onDismiss = { pending = null },
            buttons = {
                Win98Button(stringResource(R.string.cancel)) { pending = null }
                Win98Button(stringResource(R.string.ok)) { pending = null; action() }
            },
        ) { DialogText(message) }
    }
}

@Composable
internal fun QuotaDialog(quota: UploadQuota, uploadsEnabled: Boolean, onDismiss: () -> Unit) {
    Win98Dialog(
        title = stringResource(R.string.quota_title),
        onDismiss = onDismiss,
        buttons = { Win98Button(stringResource(R.string.ok)) { onDismiss() } },
    ) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            QuotaPie(usedBytes = quota.used, totalBytes = quota.limit)
        }
        Spacer(Modifier.height(8.dp))
        QuotaRow(stringResource(R.string.quota_used), quota.format(quota.used), swatch = Color(0xFF0000CC))
        QuotaRow(stringResource(R.string.quota_free), quota.format(quota.remaining), swatch = Color(0xFFFF00FF))
        QuotaRow(stringResource(R.string.quota_total), quota.format(quota.limit))
        quota.resetLabel()?.let { QuotaRow(stringResource(R.string.quota_resets), it) }
        if (!uploadsEnabled) {
            Spacer(Modifier.height(8.dp))
            DialogText(stringResource(R.string.quota_disabled))
        }
    }
}

@Composable
internal fun ClearDialog(onClear: () -> Unit, onDismiss: () -> Unit) {
    Win98Dialog(
        title = stringResource(R.string.clear_title),
        onDismiss = onDismiss,
        buttons = {
            Win98Button(stringResource(R.string.cancel)) { onDismiss() }
            Win98Button(stringResource(R.string.clear_button)) { onClear(); onDismiss() }
        },
    ) {
        DialogText(stringResource(R.string.clear_text))
        Spacer(Modifier.height(4.dp))
        DialogText(stringResource(R.string.clear_note), color = Win98.InkDim)
    }
}

@Composable
internal fun UploadAccountDialog(onOpenAccount: () -> Unit, onDismiss: () -> Unit) {
    Win98Dialog(
        title = stringResource(R.string.upload_account_title),
        onDismiss = onDismiss,
        buttons = {
            Win98Button(stringResource(R.string.cancel)) { onDismiss() }
            Win98Button(stringResource(R.string.upload_account_open)) {
                onDismiss()
                onOpenAccount()
            }
        },
    ) {
        DialogText(stringResource(R.string.upload_account_text))
    }
}
