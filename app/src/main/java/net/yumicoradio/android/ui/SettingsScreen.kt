// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import net.yumicoradio.android.ui.components.win98Scroll
import net.yumicoradio.android.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.playback.StreamQuality
import kotlin.math.roundToInt
import net.yumicoradio.android.ui.components.VolumeMeterBar
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98Checkbox
import androidx.compose.runtime.saveable.rememberSaveable
import net.yumicoradio.android.ui.components.Win98Fieldset
import net.yumicoradio.android.ui.components.Win98Radio
import net.yumicoradio.android.ui.components.sunken
import net.yumicoradio.android.ui.components.sunkenDeep
import net.yumicoradio.android.ui.components.tappable
import net.yumicoradio.android.ui.theme.DesktopBackground
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

/**
 * The app-wide settings: appearance and audio. Everything specific to the chat lives in the chat's
 * own Options dialog (the toolbar button), the way the website groups it — so chat settings are all
 * in one place, next to the chat.
 */
@Composable
fun ColumnScope.SettingsContent(vm: PlayerViewModel) {
    val quality by vm.quality.collectAsState()
    val darkMode by vm.darkMode.collectAsState()
    val desktop by vm.desktopBackground.collectAsState()
    val automaticUpdateChecks by vm.automaticUpdateChecks.collectAsState()
    val economy by vm.displayEconomy.collectAsState()
    val light by vm.displayLight.collectAsState()
    val miniPlayer by vm.miniPlayerVisible.collectAsState()

    Column(Modifier.fillMaxWidth().weight(1f).win98Scroll()) {
        Win98Fieldset(stringResource(R.string.settings_playback)) {
            Text(stringResource(R.string.settings_stream_quality), fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink)
            Spacer(Modifier.height(2.dp))
            StreamQualityChoice(quality, vm::setQuality)
        }

        Spacer(Modifier.height(10.dp))

        Win98Fieldset(stringResource(R.string.settings_appearance)) {
            // No description: "Dark mode" explains itself, and naming the website's theme only
            // means something to someone who already knows the website.
            Win98Checkbox(
                checked = darkMode,
                label = stringResource(R.string.settings_dark_mode),
                onToggle = { vm.setDarkMode(it) },
            )
            Spacer(Modifier.height(6.dp))
            Win98Checkbox(
                checked = miniPlayer,
                label = stringResource(R.string.settings_mini_player),
                onToggle = vm::setMiniPlayerVisible,
            )
            Spacer(Modifier.height(6.dp))
            DesktopBackgroundPicker(desktop, vm::setDesktopBackground)
        }

        Spacer(Modifier.height(10.dp))

        Win98Fieldset(stringResource(R.string.settings_display)) {
            Win98Checkbox(
                checked = economy,
                label = stringResource(R.string.settings_display_economy),
                onToggle = vm::setDisplayEconomy,
            )
            Text(
                stringResource(R.string.settings_display_economy_text),
                fontFamily = W95FA, fontSize = 10.sp, color = Win98.InkDim, lineHeight = 14.sp,
            )
            if (!economy) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.settings_display_light, light), fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    VolumeMeterBar(
                        volume = light / 200f,
                        onVolume = { vm.setDisplayLight((it * 20).roundToInt() * 10) },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Win98Button(stringResource(R.string.settings_default)) { vm.setDisplayLight(100) }
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Win98Fieldset(stringResource(R.string.settings_updates)) {
            Win98Checkbox(
                checked = automaticUpdateChecks,
                label = stringResource(R.string.settings_auto_updates, vm.updateSource.label),
                onToggle = vm::setAutomaticUpdateChecks,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.settings_auto_updates_text, vm.updateSource.host),
                fontFamily = W95FA,
                fontSize = 10.sp,
                color = Win98.InkDim,
                lineHeight = 14.sp,
            )
        }
    }
}

/** The three streams, for the settings and for the player's own key. */
@Composable
internal fun StreamQualityChoice(quality: StreamQuality, onSelect: (StreamQuality) -> Unit) {
    StreamQuality.entries.forEach { q ->
        Win98Radio(
            selected = q == quality,
            label = stringResource(R.string.settings_stream_option, q.kbps, if (q == StreamQuality.AAC64) "AAC" else "MP3"),
            onSelect = { onSelect(q) },
        )
    }
}

/**
 * Desktop colour: the theme's own, one colour, or a top-to-bottom gradient, picked from the
 * Windows 9x 16-colour grid or typed as hex. Applies at once; the strip shows the result.
 */
@Composable
private fun DesktopBackgroundPicker(current: DesktopBackground?, onChange: (DesktopBackground?) -> Unit) {
    // Folded by default: the two colour grids take two screens and are changed once, if ever.
    var open by rememberSaveable { mutableStateOf(false) }
    Win98Button(
        label = stringResource(R.string.settings_desktop) + if (open) "  \u25B4" else "  \u25BE",
        modifier = Modifier.fillMaxWidth(),
        onClick = { open = !open },
    )
    if (!open) return
    Spacer(Modifier.height(4.dp))
    Win98Radio(current == null, stringResource(R.string.settings_theme_colour), onSelect = { onChange(null) })
    Win98Radio(current != null && !current.isGradient, stringResource(R.string.settings_solid), onSelect = {
        onChange(DesktopBackground.solid(current?.top ?: Win98.Desktop))
    })
    Win98Radio(current?.isGradient == true, stringResource(R.string.settings_gradient), onSelect = {
        val top = current?.top ?: Win98.Desktop
        onChange(DesktopBackground(top, if (current?.isGradient == true) current.bottom else Color.Black))
    })
    if (current == null) return
    Spacer(Modifier.height(4.dp))
    Box(Modifier.fillMaxWidth().height(28.dp).background(Win98.DesktopBrush).sunkenDeep())
    Spacer(Modifier.height(6.dp))
    if (current.isGradient) {
        ColourPicker(stringResource(R.string.settings_top), current.top) { onChange(current.copy(top = it)) }
        Spacer(Modifier.height(6.dp))
        ColourPicker(stringResource(R.string.settings_bottom), current.bottom) { onChange(current.copy(bottom = it)) }
    } else {
        ColourPicker(stringResource(R.string.settings_colour), current.top) { onChange(DesktopBackground.solid(it)) }
    }
}

@Composable
private fun ColourPicker(label: String, selected: Color, onPick: (Color) -> Unit) {
    Text(label, fontFamily = W95FA, fontSize = 10.sp, color = Win98.InkDim)
    Spacer(Modifier.height(2.dp))
    DesktopBackground.Win9xColours.chunked(8).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            row.forEach { c ->
                val on = c == selected
                Box(
                    Modifier.weight(1f).aspectRatio(1f)
                        .then(if (on) Modifier.sunkenDeep() else Modifier.sunken())
                        .padding(if (on) 4.dp else 2.dp)
                        .background(c)
                        .tappable { onPick(c) }
                        .semantics {
                            contentDescription = DesktopBackground.hex(c)
                            this.selected = on
                            role = Role.RadioButton
                        },
                )
            }
        }
        Spacer(Modifier.height(3.dp))
    }
    // Any colour, typed as hex: applied as soon as six digits make a colour.
    var text by remember(selected) { mutableStateOf(DesktopBackground.hex(selected).removePrefix("#")) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        val hexLabel = stringResource(R.string.settings_custom_hex).trim()
        Text(hexLabel, fontFamily = W95FA, fontSize = 11.sp, color = Win98.Ink)
        BasicTextField(
            value = text,
            onValueChange = { v ->
                text = v.filter { it.isLetterOrDigit() }.take(6).uppercase()
                DesktopBackground.parseHex(text)?.let(onPick)
            },
            singleLine = true,
            textStyle = TextStyle(fontFamily = W95FA, fontSize = 12.sp, color = Win98.Ink),
            cursorBrush = SolidColor(Win98.Ink),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
            modifier = Modifier.width(90.dp).background(Win98.Sunken).sunkenDeep().padding(horizontal = 6.dp, vertical = 8.dp)
                .semantics { contentDescription = hexLabel },
        )
    }
}
