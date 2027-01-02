// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import androidx.compose.ui.semantics.selected
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import net.yumicoradio.android.R
import net.yumicoradio.android.ui.UiChromeMetrics
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

/** One Start-menu row, or a separator line when [label] is null. */
data class StartItem(val label: String?, @param:DrawableRes val icon: Int? = null, val onClick: () -> Unit = {})

/** One window button on the taskbar. [active] draws it pressed in, the Win9x "this one is in front". */
data class TaskButton(val label: String, @param:DrawableRes val icon: Int, val active: Boolean, val onClick: () -> Unit)

/**
 * The bottom bar on every screen: Start, the open windows, and a tray with the player's quick
 * controls. It replaces both the per-window menu bar and the old mini player, so everything a thumb
 * needs lives in the bottom 48dp of the screen.
 */
@Composable
fun Taskbar(
    start: List<StartItem>,
    windows: List<TaskButton>,
    /** The like / play-stop / dislike group, or null while the now-playing strip carries it. */
    controls: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().height(48.dp).background(Win98.Face)
            // A taskbar's only bevel is the lit line along its top edge.
            .drawBehind { drawRect(Win98.Highlight, Offset.Zero, androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
            .padding(horizontal = 3.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        StartButton(start)
        // Capped like Win9x task buttons: the slack collects before the tray, which sits flush right.
        // A third window narrows the others rather than pushing one off the bar: each button drops to
        // its icon once its name stops fitting, and never below the tray buttons' own width.
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            windows.forEach { w -> TaskWindowButton(w, Modifier.weight(1f, fill = false).widthIn(min = 40.dp, max = 110.dp)) }
        }
        // The tray: a shallow sunken field, only while it carries the player controls.
        controls?.let {
            Row(
                Modifier.fillMaxHeight().sunken().padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) { it() }
        }
    }
}

/** Like, play/stop and dislike, with their LEDs: in the tray, or in the now-playing strip when shown. */
@Composable
fun PlayerControls(
    playbackRequested: Boolean,
    likeLed: LedState,
    dislikeLed: LedState,
    votesEnabled: Boolean,
    onToggle: () -> Unit,
    onLike: () -> Unit,
    onDislike: () -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        TrayButton(R.drawable.ic_vote_heart, stringResource(R.string.player_like), votesEnabled, likeLed, onLike)
        Box(
            Modifier.size(width = 40.dp, height = 36.dp).background(Win98.Face).pressable(onToggle),
            contentAlignment = Alignment.Center,
        ) {
            TransportGlyph(play = !playbackRequested, Modifier.size(14.dp))
        }
        TrayButton(R.drawable.ic_vote_heart_broken, stringResource(R.string.player_dislike), votesEnabled, dislikeLed, onDislike)
    }
}

@Composable
private fun StartButton(items: List<StartItem>) {
    var open by remember { mutableStateOf(false) }
    // Where the Start button sits, so the menu can be capped to the room above it.
    var anchorTop by remember { mutableIntStateOf(0) }
    Box(Modifier.onGloballyPositioned { anchorTop = it.positionInWindow().y.toInt() }) {
        Row(
            Modifier.fillMaxHeight().background(Win98.Face)
                .then(if (open) Modifier.sunkenDeep() else Modifier.pressable { open = true })
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The station's own star, drawn by its owner (see ATTRIBUTION.md, station assets).
            Image(painterResource(R.drawable.ic_start_star), null, Modifier.size(22.dp))
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.menu_start), color = Win98.Ink, fontFamily = W95FA, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
        if (open) {
            // A Popup rather than a Material DropdownMenu: that one keeps a margin from its anchor
            // and pads its content, so the menu floated above the taskbar with the banner short of
            // its edges. A Win9x Start menu stands on the taskbar, flush with the screen's left edge.
            val gap = with(LocalDensity.current) { 4.dp.roundToPx() } // the taskbar's top padding
            Popup(
                popupPositionProvider = object : PopupPositionProvider {
                    override fun calculatePosition(
                        anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize,
                    ) = IntOffset(0, anchorBounds.top - gap - popupContentSize.height)
                },
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                // Capped to the space between the status bar and the taskbar, and scrolling past it:
                // in landscape or split screen the eight rows do not fit.
                val density = LocalDensity.current
                val statusBar = WindowInsets.statusBars.getTop(density)
                val maxHeight = with(density) { (anchorTop - gap - statusBar).coerceAtLeast(0).toDp() }
                Box(
                    Modifier.background(Win98.Face).windowFrame().padding(3.dp)
                        .heightIn(max = maxHeight).win98Scroll(),
                ) {
                    Row(Modifier.height(IntrinsicSize.Min)) {
                        StartBanner()
                        Column(Modifier.width(IntrinsicSize.Max).widthIn(min = 180.dp)) {
                            items.forEach { item ->
                                if (item.label == null) {
                                    Box(Modifier.fillMaxWidth().padding(vertical = 3.dp, horizontal = 4.dp).height(2.dp).sunken())
                                } else {
                                    StartRow(item) { open = false; item.onClick() }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One Start-menu row: 44dp for the thumb, navy highlight while pressed, the Win9x menu idiom. */
@Composable
private fun StartRow(item: StartItem, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(
        Modifier.fillMaxWidth().height(44.dp)
            .background(if (pressed) Win98.DialogBlue else Color.Transparent)
            .clickable(interactionSource = source, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item.icon?.let { Image(painterResource(it), null, Modifier.size(UiChromeMetrics.MenuIconSizeDp.dp)) }
        Spacer(Modifier.width(10.dp))
        Text(item.label.orEmpty(), fontFamily = W95FA, fontSize = UiChromeMetrics.MenuTextSizeSp.sp,
            color = if (pressed) Color.White else Win98.Ink, maxLines = 1)
    }
}

private const val START_BANNER_TEXT = "Yumi Co. Radio - Star OS 99 SE Lite"

/** The vertical name strip down the left of a Win9x Start menu, in the title-bar gradient. */
@Composable
private fun StartBanner() {
    val text = Win98.TitlebarText
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontFamily = W95FA, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = text)
    // Drawn rotated on a canvas: rotating a laid-out Text fights its own measured width.
    Canvas(
        Modifier.fillMaxHeight().width(26.dp)
            .background(Brush.verticalGradient(Win98.TitlebarStops.reversed())),
    ) {
        var laid = measurer.measure(START_BANNER_TEXT, style)
        // The longer name can overrun a short menu: shrink it to the strip instead of clipping it.
        val room = size.height - 12.dp.toPx()
        if (laid.size.width > room) {
            laid = measurer.measure(START_BANNER_TEXT, style.copy(fontSize = style.fontSize * (room / laid.size.width)))
        }
        rotate(-90f, pivot = Offset.Zero) {
            // After the turn, x runs up the strip: start 6dp above the bottom, centred across it.
            drawText(laid, topLeft = Offset(-size.height + 6.dp.toPx(), (size.width - laid.size.height) / 2))
        }
    }
}

@Composable
private fun TaskWindowButton(w: TaskButton, modifier: Modifier) {
    val style = TextStyle(fontFamily = W95FA, fontSize = 11.sp, fontWeight = if (w.active) FontWeight.Bold else FontWeight.Normal)
    BoxWithConstraints(
        modifier.fillMaxHeight().semantics { selected = w.active }
            .background(if (w.active) Win98.FaceLit else Win98.Face)
            .then(if (w.active) Modifier.sunkenDeep().tappable(w.onClick) else Modifier.pressable(w.onClick))
            .padding(horizontal = 5.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Icon only when the name will not fit whole: a small screen or a large font left "P…".
        val showLabel = labelFits(w.label, style, maxWidth - 20.dp)
        Row(
            Modifier.align(if (showLabel) Alignment.CenterStart else Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Image(painterResource(w.icon), if (showLabel) null else w.label, Modifier.size(16.dp))
            if (showLabel) {
                Spacer(Modifier.width(4.dp))
                Text(w.label, color = Win98.Ink, style = style, maxLines = 1)
            }
        }
    }
}

/** Whether [label] fits on one line in [available] at [style]: lets a button drop to its icon. */
@Composable
internal fun labelFits(label: String, style: TextStyle, available: androidx.compose.ui.unit.Dp): Boolean {
    val measurer = rememberTextMeasurer()
    val width = remember(label, style) { measurer.measure(label, style).size.width }
    return with(LocalDensity.current) { width <= available.toPx() }
}

@Composable
private fun TrayButton(@DrawableRes icon: Int, label: String, enabled: Boolean, led: LedState, onClick: () -> Unit) {
    Box(
        Modifier.size(width = 40.dp, height = 36.dp).led(led).background(Win98.Face).pressable(enabled, onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(icon), contentDescription = label, modifier = Modifier.size(18.dp),
            tint = if (enabled) Win98.Ink else Win98.DisabledInk,
        )
    }
}

/**
 * A line of the strip that never changes height. Japanese letters come from a taller fallback font
 * that ignores `lineHeight`, so the box is fixed and the text centred in it.
 */
@Composable
private fun Modifier.fixedLine(height: TextUnit): Modifier =
    height(with(LocalDensity.current) { height.toDp() }).wrapContentHeight(unbounded = true)

/**
 * The mini player above the taskbar, in the 0.86 design: a raised bar with the cover, the title over
 * the artist, then a dim line with listeners and bitrate. A tap on the bar brings the player forward;
 * the controls beside it keep their own taps.
 */
@Composable
fun NowPlayingStrip(
    artist: String,
    title: String,
    artworkUrl: String?,
    bitrate: String,
    playing: Boolean,
    buffering: Boolean,
    onOpen: () -> Unit,
    controls: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
            .background(Win98.Face)
            .raised()
            .tappable(onOpen)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        coil.compose.AsyncImage(
            model = artworkUrl, contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            placeholder = painterResource(R.drawable.default_cover),
            fallback = painterResource(R.drawable.default_cover),
            error = painterResource(R.drawable.default_cover),
            modifier = Modifier.size(40.dp).sunkenDeep(),
        )
        Spacer(Modifier.width(8.dp))
        // The same VFD well as the player's readout: pale glowing text, a lit PLAY / STOP, scanlines.
        val glow = Shadow(Win98.LcdText, blurRadius = 8f)
        Column(Modifier.weight(1f).lcdWell().padding(horizontal = 6.dp, vertical = 3.dp)) {
            // Same order as the player's readout: the artist large and bold, the title under it.
            Text(artist.ifBlank { "Yumi Co. Radio" }, fontSize = 13.sp, fontFamily = W95FA, fontWeight = FontWeight.Bold,
                color = Win98.LcdText, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = TextStyle(shadow = glow), modifier = Modifier.fixedLine(13.sp))
            val heart = when (title.firstOrNull()) {
                HEART -> R.drawable.ic_vote_heart
                BROKEN_HEART -> R.drawable.ic_vote_heart_broken
                else -> null
            }
            // Sized with the text, so the heart always fits its line.
            val heartSize = with(LocalDensity.current) { 11.sp.toDp() }
            Row(Modifier.fixedLine(12.sp), verticalAlignment = Alignment.CenterVertically) {
                if (heart != null) Icon(painterResource(heart), null, Modifier.size(heartSize), tint = Win98.LcdText)
                Text((if (heart == null) title else title.drop(1)).ifBlank { " " }, fontSize = 11.sp, fontFamily = W95FA,
                    color = Win98.LcdText.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(shadow = glow))
            }
            // Every light keeps its own slot, lit or not, as on the player's readout.
            Row(verticalAlignment = Alignment.CenterVertically) {
                // On a narrow screen the last light leaves whole, rather than cutting the bitrate.
                FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), maxLines = 1) {
                    Indicator("▶ PLAY", playing)
                    Indicator("■ STOP", !playing)
                    Indicator("BUFFER", buffering, blink = true)
                }
                Indicator(bitrate, lit = true)
            }
        }
        Spacer(Modifier.width(6.dp))
        controls()
    }
}
