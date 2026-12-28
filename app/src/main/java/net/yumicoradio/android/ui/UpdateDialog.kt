// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.R
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98Dialog
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98
import net.yumicoradio.android.update.UpdateSource
import net.yumicoradio.android.update.UpdateState

@Composable
fun UpdateDialog(state: UpdateState, source: UpdateSource, onDismiss: () -> Unit, onOpen: () -> Unit) {
    when (state) {
        is UpdateState.Available -> Win98Dialog(
            title = stringResource(R.string.update_available),
            icon = R.drawable.ic_win_info,
            onDismiss = onDismiss,
            buttons = {
                Win98Button(stringResource(R.string.update_later), onClick = onDismiss)
                Win98Button(stringResource(R.string.update_open, source.label), onClick = onOpen)
            },
        ) {
            DialogCopy(stringResource(R.string.update_available_text, source.label))
        }

        UpdateState.UpToDate -> Win98Dialog(
            title = stringResource(R.string.update_none),
            icon = R.drawable.ic_win_info,
            onDismiss = onDismiss,
            buttons = { Win98Button(stringResource(R.string.ok), onClick = onDismiss) },
        ) {
            DialogCopy(stringResource(R.string.update_none_text, source.label))
        }

        is UpdateState.Error -> Win98Dialog(
            title = stringResource(R.string.update_failed),
            icon = R.drawable.ic_win_info,
            onDismiss = onDismiss,
            buttons = { Win98Button(stringResource(R.string.ok), onClick = onDismiss) },
        ) {
            // The exception text is technical and English; the user gets the plain sentence.
            DialogCopy(stringResource(R.string.update_failed_text, source.label), color = Win98.Error)
        }

        UpdateState.Idle, UpdateState.Checking -> Unit
    }
}

/** Closing the window counts as a no; the option stays in Options. */
@Composable
fun UpdateQuestion(onAnswer: (Boolean) -> Unit) {
    Win98Dialog(
        title = stringResource(R.string.settings_updates),
        icon = R.drawable.ic_win_info,
        onDismiss = { onAnswer(false) },
        buttons = {
            Win98Button(stringResource(R.string.no), onClick = { onAnswer(false) })
            Win98Button(stringResource(R.string.yes), onClick = { onAnswer(true) })
        },
    ) { DialogCopy(stringResource(R.string.update_question)) }
}

@Composable
private fun DialogCopy(text: String, color: Color = Win98.Ink) {
    Text(text, fontFamily = W95FA, fontSize = 11.sp, color = color, lineHeight = 15.sp)
}
