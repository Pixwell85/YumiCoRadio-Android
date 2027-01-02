// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import net.yumicoradio.android.ui.components.win98Scroll
import net.yumicoradio.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.playback.EqualizerSpec
import net.yumicoradio.android.ui.components.*
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

/** The 22 presets, in the site's order; the current one shown in bold. */
@Composable
internal fun PresetPicker(current: String?, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    Win98Dialog(
        title = stringResource(R.string.eq_presets),
        onDismiss = onDismiss,
        buttons = { Win98Button(stringResource(R.string.cancel)) { onDismiss() } },
    ) {
        Column(Modifier.heightIn(max = 280.dp).win98Scroll()) {
            EqualizerSpec.PRESETS.keys.forEach { name ->
                Text(
                    name,
                    fontFamily = W95FA, fontSize = 12.sp, color = Win98.Ink,
                    fontWeight = if (name == current) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.fillMaxWidth().semantics { selected = name == current }.tappable { onPick(name) }
                        .padding(vertical = 8.dp, horizontal = 2.dp),
                )
            }
        }
    }
}
