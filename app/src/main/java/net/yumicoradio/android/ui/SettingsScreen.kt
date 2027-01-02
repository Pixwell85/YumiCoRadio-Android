// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.R
import net.yumicoradio.android.playback.StreamQuality
import net.yumicoradio.android.ui.components.ThemePreview
import net.yumicoradio.android.ui.components.Win98Button
import net.yumicoradio.android.ui.components.Win98Checkbox
import net.yumicoradio.android.ui.components.Win98Dialog
import net.yumicoradio.android.ui.components.Win98DropDown
import net.yumicoradio.android.ui.components.Win98Fieldset
import net.yumicoradio.android.ui.components.Win98Radio
import net.yumicoradio.android.ui.components.Win98Slider
import net.yumicoradio.android.ui.components.Win98Tabs
import net.yumicoradio.android.ui.components.pressable
import net.yumicoradio.android.ui.components.sunken
import net.yumicoradio.android.ui.components.sunkenDeep
import net.yumicoradio.android.ui.components.tappable
import net.yumicoradio.android.ui.components.win98Scroll
import net.yumicoradio.android.ui.theme.AppTheme
import net.yumicoradio.android.ui.theme.DesktopBackground
import net.yumicoradio.android.ui.theme.SavedTheme
import net.yumicoradio.android.ui.theme.ThemeChoice
import net.yumicoradio.android.ui.theme.ThemeColour
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98
import kotlin.math.roundToInt

/**
 * The app-wide settings, as a Windows property sheet: tabbed pages, with OK, Cancel and Apply under
 * them acting on every page at once. Nothing changes before OK or Apply. Everything specific to the
 * chat lives in the chat's own Options, next to the chat, the way the website groups it.
 */
@Composable
fun ColumnScope.SettingsContent(vm: PlayerViewModel, onDone: () -> Unit) {
    val saved = AppSettings(
        vm.quality.collectAsState().value, vm.miniPlayerVisible.collectAsState().value, vm.automaticUpdateChecks.collectAsState().value,
        vm.displayEconomy.collectAsState().value, vm.displayLight.collectAsState().value, vm.themeChoice.collectAsState().value,
    )
    val draft by vm.settingsDraft.collectAsState()
    val shown = draft ?: saved
    var tab by rememberSaveable { mutableIntStateOf(0) }

    Win98Tabs(
        labels = listOf(R.string.settings_general, R.string.settings_appearance, R.string.settings_display_tab).map { stringResource(it) },
        selected = tab,
        onSelect = { tab = it },
        modifier = Modifier.weight(1f),
    ) {
        key(tab) {
            Column(Modifier.fillMaxWidth().weight(1f).win98Scroll()) {
                when (tab) {
                    0 -> GeneralPage(shown, vm.updateSource.label, vm.updateSource.host, vm::editSettings)
                    1 -> AppearancePage(
                        shown.theme, vm.savedThemes.collectAsState().value, vm::saveTheme, vm::deleteTheme,
                    ) { vm.editSettings(shown.copy(theme = it)) }
                    else -> DisplayPage(shown, vm::editSettings)
                }
            }
        }
    }
    Spacer(Modifier.height(10.dp))
    SheetButtons(pending = shown != saved, onOk = { vm.applySettings(); onDone() }, onCancel = onDone, onApply = vm::applySettings)
}

/** OK, Cancel and Apply, outside the pages since they act on all of them. */
@Composable
internal fun SheetButtons(pending: Boolean, onOk: () -> Unit, onCancel: () -> Unit, onApply: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End)) {
        Win98Button(stringResource(R.string.ok), onClick = onOk)
        Win98Button(stringResource(R.string.cancel), onClick = onCancel)
        Win98Button(stringResource(R.string.apply), enabled = pending, onClick = onApply)
    }
}

/** Closing a property sheet is not cancelling it: changes still waiting are asked about. */
@Composable
internal fun ApplyChangesQuestion(title: String, onYes: () -> Unit, onNo: () -> Unit, onCancel: () -> Unit) {
    Win98Dialog(
        title = title,
        icon = R.drawable.ic_win_info,
        onDismiss = onCancel,
        buttons = {
            Win98Button(stringResource(R.string.yes), onClick = onYes)
            Win98Button(stringResource(R.string.no), onClick = onNo)
            Win98Button(stringResource(R.string.cancel), onClick = onCancel)
        },
    ) { Label(stringResource(R.string.settings_apply_question)) }
}

@Composable
private fun GeneralPage(now: AppSettings, updateSource: String, updateHost: String, onChange: (AppSettings) -> Unit) {
    Win98Fieldset(stringResource(R.string.settings_stream_quality)) {
        StreamQualityChoice(now.quality) { onChange(now.copy(quality = it)) }
    }
    Spacer(Modifier.height(10.dp))
    Win98Fieldset(stringResource(R.string.settings_windows)) {
        Win98Checkbox(now.miniPlayer, stringResource(R.string.settings_mini_player), onToggle = { onChange(now.copy(miniPlayer = it)) })
    }
    Spacer(Modifier.height(10.dp))
    Win98Fieldset(stringResource(R.string.settings_updates)) {
        Win98Checkbox(
            now.updates, stringResource(R.string.settings_auto_updates, updateSource),
            onToggle = { onChange(now.copy(updates = it)) },
            description = stringResource(R.string.settings_auto_updates_text, updateHost),
        )
    }
}

@Composable
private fun DisplayPage(now: AppSettings, onChange: (AppSettings) -> Unit) {
    Win98Fieldset(stringResource(R.string.settings_battery)) {
        Win98Checkbox(
            now.economy, stringResource(R.string.settings_display_economy),
            onToggle = { onChange(now.copy(economy = it)) },
            description = stringResource(R.string.settings_display_economy_text),
        )
    }
    Spacer(Modifier.height(10.dp))
    Win98Fieldset(stringResource(R.string.settings_reflections)) {
        // Economy mode draws no light: the slider stays in sight, unavailable.
        val on = !now.economy
        val label = stringResource(R.string.settings_display_light, now.light)
        Label(label, enabled = on)
        Win98Slider(
            label, now.light / 200f, steps = 20, enabled = on, modifier = Modifier.fillMaxWidth(),
            onChange = { onChange(now.copy(light = (it * 20).roundToInt() * 10)) },
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Win98Button(stringResource(R.string.settings_default), enabled = on && now.light != 100) { onChange(now.copy(light = 100)) }
        }
    }
}

/** What the "Item" list offers, and the colours of each, in the order they are shown. */
private enum class Item(@param:StringRes val label: Int, vararg val colours: Pair<ThemeColour, Int>) {
    TITLE_BARS(
        R.string.settings_title_bars, ThemeColour.TITLE_LEFT to R.string.colour_left,
        ThemeColour.TITLE_RIGHT to R.string.colour_right, ThemeColour.TITLE_TEXT to R.string.colour_text,
    ),
    WINDOWS(R.string.settings_windows_buttons, ThemeColour.WINDOW to R.string.colour_background, ThemeColour.WINDOW_TEXT to R.string.colour_text),
    DISPLAY(
        R.string.settings_display, ThemeColour.GLASS to R.string.colour_background, ThemeColour.READOUT to R.string.colour_readout,
        ThemeColour.ACCENT to R.string.colour_accent, ThemeColour.PEAK to R.string.colour_peak,
    ),
    LIGHTS(R.string.settings_lights, ThemeColour.LED to R.string.colour_lit),
    DESKTOP(R.string.settings_desktop),
}

@Composable
private fun AppearancePage(
    now: ThemeChoice,
    saved: List<SavedTheme>,
    onSave: (String, ThemeChoice) -> Unit,
    onDelete: (SavedTheme) -> Unit,
    onChange: (ThemeChoice) -> Unit,
) {
    val palette = remember(now) { now.palette() }
    var item by rememberSaveable { mutableStateOf(Item.TITLE_BARS) }

    Label(stringResource(R.string.settings_preview))
    Spacer(Modifier.height(3.dp))
    ThemePreview(palette)
    Spacer(Modifier.height(10.dp))

    val themeLabel = stringResource(R.string.settings_theme)
    Label(themeLabel)
    Spacer(Modifier.height(3.dp))
    // The user's own themes come first, as on the site. One is shown as chosen while nothing in it was changed.
    val mine = saved.indexOfFirst { it.choice == now }
    Win98DropDown(
        themeLabel, saved.map { it.name } + AppTheme.entries.map { it.label },
        if (mine >= 0) mine else saved.size + now.theme.ordinal,
        onSelect = { i ->
            // A theme starts from its own colours, as on the site.
            if (i < saved.size) onChange(saved[i].choice)
            else AppTheme.entries[i - saved.size].let { if (it != now.theme || mine >= 0) onChange(ThemeChoice(it)) }
        },
    )
    Spacer(Modifier.height(6.dp))
    var naming by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    FlowRow(
        Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Win98Button(stringResource(R.string.theme_save_as)) { naming = true }
        Win98Button(stringResource(R.string.theme_delete), enabled = mine >= 0) { onDelete(saved[mine]) }
        Win98Button(stringResource(R.string.theme_code)) { sharing = true }
    }
    if (naming) ThemeNameDialog(saved.getOrNull(mine)?.name.orEmpty(), onSave = { naming = false; onSave(it, now) }, onCancel = { naming = false })
    if (sharing) ThemeCodeDialog(now, onUse = { sharing = false; onChange(it) }, onCancel = { sharing = false })
    Spacer(Modifier.height(10.dp))

    val itemLabel = stringResource(R.string.settings_item)
    Label(itemLabel)
    Spacer(Modifier.height(3.dp))
    Win98DropDown(itemLabel, Item.entries.map { stringResource(it.label) }, item.ordinal, onSelect = { item = Item.entries[it] })
    Spacer(Modifier.height(8.dp))

    item.colours.forEach { (role, label) ->
        ColourRow(stringResource(label), role.of(palette)) { onChange(now.copy(colours = now.colours + (role to it))) }
    }
    if (item == Item.DESKTOP) {
        val top = palette.desktopStops.first()
        val bottom = palette.desktopStops.last()
        // A theme's own gradient counts as one; an explicit choice keeps its word even with twice the same colour.
        val gradient = now.desktop?.isGradient ?: (palette.desktopStops.size > 1)
        Win98Checkbox(gradient, stringResource(R.string.settings_gradient), onToggle = {
            onChange(now.copy(desktop = if (it) DesktopBackground(top, Color.Black) else DesktopBackground.solid(top)))
        })
        if (gradient) {
            ColourRow(stringResource(R.string.settings_top), top) { onChange(now.copy(desktop = DesktopBackground(it, bottom))) }
            ColourRow(stringResource(R.string.settings_bottom), bottom) { onChange(now.copy(desktop = DesktopBackground(top, it))) }
        } else ColourRow(stringResource(R.string.settings_colour), top) { onChange(now.copy(desktop = DesktopBackground.solid(it))) }
    }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Win98Button(stringResource(R.string.settings_theme_colours), enabled = now.isCustom) { onChange(ThemeChoice(now.theme)) }
    }
}

@Composable
private fun ThemeNameDialog(initial: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    val submit = { if (SavedTheme.cleanName(name).isNotEmpty()) onSave(name) }
    Win98Dialog(
        title = stringResource(R.string.theme_save_title),
        onDismiss = onCancel,
        buttons = {
            Win98Button(stringResource(R.string.ok), enabled = SavedTheme.cleanName(name).isNotEmpty(), onClick = submit)
            Win98Button(stringResource(R.string.cancel), onClick = onCancel)
        },
    ) {
        val label = stringResource(R.string.theme_name)
        Label(label)
        Spacer(Modifier.height(4.dp))
        DialogField(label, name, onValue = { name = it.take(SavedTheme.MAX_NAME) }, mask = false, onSubmit = submit)
    }
}

/** The current look as a code to copy; a code pasted over it is used by OK. */
@Composable
private fun ThemeCodeDialog(now: ThemeChoice, onUse: (ThemeChoice) -> Unit, onCancel: () -> Unit) {
    var code by remember { mutableStateOf(now.code()) }
    val read = ThemeChoice.fromCode(code)
    val submit = { read?.let(onUse); Unit }
    val context = LocalContext.current
    Win98Dialog(
        title = stringResource(R.string.theme_code_title),
        onDismiss = onCancel,
        buttons = {
            Win98Button(stringResource(R.string.theme_copy), enabled = read != null) { copyText(context, code.trim()) }
            Win98Button(stringResource(R.string.ok), enabled = read != null, onClick = submit)
            Win98Button(stringResource(R.string.cancel), onClick = onCancel)
        },
    ) {
        Label(stringResource(R.string.theme_code_text))
        Spacer(Modifier.height(6.dp))
        DialogField(stringResource(R.string.theme_code_title), code, onValue = { code = it }, mask = false, onSubmit = submit)
        if (read == null) {
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.theme_code_bad), fontFamily = W95FA, fontSize = 11.sp, color = Win98.Error)
        }
    }
}

@Composable
private fun Label(text: String, modifier: Modifier = Modifier, enabled: Boolean = true) =
    Text(text, modifier, fontFamily = W95FA, fontSize = 11.sp, lineHeight = 15.sp, color = if (enabled) Win98.Ink else Win98.DisabledInk)

/** A colour's name, and the button that shows it and opens the colour window. */
@Composable
private fun ColourRow(label: String, colour: Color, onPick: (Color) -> Unit) {
    var choosing by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.weight(1f))
        Box(
            Modifier.size(width = 84.dp, height = 30.dp)
                .semantics { contentDescription = "$label ${DesktopBackground.hex(colour)}"; role = Role.Button }
                .background(Win98.Face).pressable { choosing = true }.padding(5.dp).background(Win98.DarkEdge).padding(1.dp).background(colour),
        )
    }
    if (choosing) ColourDialog(label, colour, onPick = { choosing = false; onPick(it) }, onCancel = { choosing = false })
}

/** The colour window: the 16 basic colours, or any other by sliders or by its code. */
@Composable
private fun ColourDialog(label: String, initial: Color, onPick: (Color) -> Unit, onCancel: () -> Unit) {
    var colour by remember { mutableStateOf(initial) }
    // Follows the colour, except while it is being typed.
    var code by remember { mutableStateOf(DesktopBackground.hex(initial).drop(1)) }
    fun set(c: Color) { colour = c; code = DesktopBackground.hex(c).drop(1) }
    Win98Dialog(
        title = stringResource(R.string.colour_title),
        onDismiss = onCancel,
        buttons = {
            Win98Button(stringResource(R.string.ok)) { onPick(colour) }
            Win98Button(stringResource(R.string.cancel), onClick = onCancel)
        },
    ) {
        Column(Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.6f).dp).win98Scroll()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label(label, Modifier.weight(1f))
                Box(Modifier.size(width = 84.dp, height = 30.dp).sunkenDeep().padding(2.dp).background(colour))
            }
            Spacer(Modifier.height(8.dp))
            DesktopBackground.Win9xColours.chunked(8).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    row.forEach { c ->
                        val on = c == colour
                        Box(
                            Modifier.weight(1f).aspectRatio(1f)
                                .then(if (on) Modifier.sunkenDeep() else Modifier.sunken())
                                .padding(if (on) 4.dp else 2.dp)
                                .background(c)
                                .tappable { set(c) }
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
            Spacer(Modifier.height(5.dp))
            ChannelSlider(stringResource(R.string.colour_red), colour.red) { set(colour.copy(red = it)) }
            ChannelSlider(stringResource(R.string.colour_green), colour.green) { set(colour.copy(green = it)) }
            ChannelSlider(stringResource(R.string.colour_blue), colour.blue) { set(colour.copy(blue = it)) }
            Spacer(Modifier.height(5.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                val codeLabel = stringResource(R.string.colour_code)
                Label(codeLabel, Modifier.padding(end = 8.dp))
                BasicTextField(
                    value = code,
                    onValueChange = { v ->
                        code = v.filter { it.isLetterOrDigit() }.take(6).uppercase()
                        DesktopBackground.parseHex(code)?.let { colour = it }
                    },
                    singleLine = true,
                    textStyle = TextStyle(fontFamily = W95FA, fontSize = 12.sp, color = Win98.Ink),
                    cursorBrush = SolidColor(Win98.Ink),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    modifier = Modifier.width(90.dp).background(Win98.Sunken).sunkenDeep().padding(horizontal = 6.dp, vertical = 8.dp)
                        .semantics { contentDescription = codeLabel },
                )
            }
        }
    }
}

@Composable
private fun ChannelSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(label, Modifier.width(52.dp))
        Win98Slider(label, value, steps = 255, ticks = 8, modifier = Modifier.weight(1f), onChange = onChange)
        Label("${(value * 255).roundToInt()}", Modifier.width(30.dp).padding(start = 8.dp))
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
