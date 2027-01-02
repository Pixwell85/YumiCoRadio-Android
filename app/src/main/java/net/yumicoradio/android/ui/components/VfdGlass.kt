// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import net.yumicoradio.android.playback.EqualizerSpec
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.util.UnstableApi
import coil.compose.AsyncImage
import coil.request.ImageRequest
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import net.yumicoradio.android.R
import net.yumicoradio.android.playback.AudioLevels
import net.yumicoradio.android.playback.Spectrum
import net.yumicoradio.android.playback.VisualizerLevels
import net.yumicoradio.android.ui.theme.W95FA
import net.yumicoradio.android.ui.theme.Win98

/** Everything the display shows, already formatted. */
data class VfdReadout(
    val artist: String,
    val title: String,
    val artworkUrl: String?,
    val playing: Boolean,
    val buffering: Boolean,
    /** Null when the track has no known length, as during a live set. */
    val elapsed: String?,
    val duration: String?,
    val progress: Float?,
    val listeners: Int,
    /** The preset's name, or null while the equalizer is off. */
    val eq: String?,
    val sleep: String?,
    /** In kbps. */
    val bitrate: Int,
    val volume: Float,
    val program: String?,
    val programTime: String?,
    /** Shown for a moment in place of the title. */
    val voteNotice: String? = null,
    val volumeNotice: String? = null,
) {
    val titleLine: String get() = voteNotice ?: volumeNotice ?: title
}

/** The equalizer as the display shows it, and what its controls do. */
class VfdEqualizer(
    val enabled: Boolean,
    val gains: List<Int>,
    val presetName: String,
    val onToggle: () -> Unit,
    val onBand: (Int, Int) -> Unit,
    /** -1 for the previous preset, 1 for the next. */
    val onStep: (Int) -> Unit,
    val onPresets: () -> Unit,
)

data class VfdSettings(val visualizer: VisualizerMode, val economy: Boolean, val light: Int)

private const val VOLUME_SEGMENTS = 20

/** Just enough for FUTURE FUNK, and for SLEEP with a full hour left, against the right edge. */
private val INDICATORS_WIDTH = 70.dp

/** The moving parts of the display and the light they give, redrawn only when something changed. */
@UnstableApi
@Stable
private class VfdEngine(private val face: Typeface, private val dots: Typeface, private val dp: Float, private val colors: VfdColors) {
    var frame by mutableIntStateOf(0)
        private set

    var artist: DotLine? = null
    var title: DotLine? = null
    var visualizer: VisualizerView? = null
    var equalizer: EqualizerView? = null
    var volume: SegmentGrid? = null
    var light: GlassLight? = null

    var glass: LayoutCoordinates? = null
    var artistAt = Offset.Zero
    var titleAt = Offset.Zero
    var visualizerAt = Offset.Zero
    var volumeAt = Offset.Zero
    var artworkAt = Offset.Zero
    var artworkSize = 0f

    /** Average colours of the cover, 4 by 4: its edges light the glass around it. */
    var artwork: IntArray? = null

    var readout: VfdReadout? = null
    var settings: VfdSettings? = null

    /** Set while the equalizer takes the visualiser's place. */
    var bands: VfdEqualizer? = null
    private var shownBands = false
    private var shownSettings: VfdSettings? = null

    private val levels = VisualizerLevels()
    private val spectrum = Spectrum()
    private val reader = AudioLevels.Reader()
    private val decibels = FloatArray(Spectrum.SIZE / 2)
    private var rate = 0
    private var edges = IntArray(0)

    /** Wakes the loop when it sleeps. */
    val wake = Channel<Unit>(Channel.CONFLATED)

    fun placed(): (LayoutCoordinates, (Offset) -> Unit) -> Unit = { it, set ->
        glass?.takeIf { g -> g.isAttached && it.isAttached }?.let { g -> set(g.localPositionOf(it, Offset.Zero)); wake.trySend(Unit) }
    }

    fun layoutArtist(w: Int, h: Int) { artist = DotLine(w, h, colors.main, colors.background, dots); wake.trySend(Unit) }
    fun layoutTitle(w: Int, h: Int) { title = DotLine(w, h, colors.warn, colors.background, dots); wake.trySend(Unit) }
    fun layoutVisualizer(mode: VisualizerMode, w: Int, h: Int) {
        visualizer = VisualizerView(mode, w, h, dp, colors, face)
        wake.trySend(Unit)
    }
    fun layoutEqualizer(w: Int, h: Int) { equalizer = EqualizerView(w, h, colors); wake.trySend(Unit) }
    fun layoutVolume(w: Int, h: Int) {
        val pitch = max(2, w / VOLUME_SEGMENTS)
        volume = SegmentGrid(VOLUME_SEGMENTS, 1, pitch, h, max(1, (2 * dp).roundToInt()), 0, colors.background, 0.12f) { i, _ ->
            if (i >= 18) colors.peak else if (i >= 15) colors.warn else colors.main
        }
        wake.trySend(Unit)
    }

    /** Draws the next image. Returns the time until the following one, endless when all is still. */
    fun step(elapsed: Float): Float {
        val now = readout ?: return Float.POSITIVE_INFINITY
        val look = settings ?: return Float.POSITIVE_INFINITY
        val trails = !look.economy
        val every = if (look.economy) 50f else 33f
        var changed = look != shownSettings
        shownSettings = look
        var wait = Float.POSITIVE_INFINITY

        artist?.run { show(now.artist); step(elapsed, trails).let { (moved, rest) -> changed = changed || moved; wait = min(wait, rest) } }
        title?.run { show(now.titleLine, atOnce = now.voteNotice == null && now.volumeNotice != null); step(elapsed, trails).let { (moved, rest) -> changed = changed || moved; wait = min(wait, rest) } }

        val bands = bands
        if (shownBands != (bands != null)) { shownBands = bands != null; changed = true }
        if (bands != null) {
            if (equalizer?.step(elapsed, bands.gains, bands.enabled, trails) == true) { changed = true; wait = 0f }
        } else {
            val live = now.playing && reader.read(elapsed)
            if (live) {
                if (rate != AudioLevels.sampleRate) {
                    rate = AudioLevels.sampleRate
                    edges = Spectrum.edges(rate, VisualizerLevels.BARS)
                }
                spectrum.analyze(reader.mono, decibels)
            }
            levels.step(elapsed, decibels.takeIf { live }, edges, reader.left, reader.right)
            visualizer?.let { if (it.step(elapsed, levels, reader.mono.takeIf { live }, trails)) { changed = true; wait = 0f } }
            if (now.playing || !levels.resting) wait = 0f
        }

        volume?.let { grid ->
            val lit = (now.volume * VOLUME_SEGMENTS).roundToInt()
            for (i in 0 until VOLUME_SEGMENTS) grid.target[i] = if (i < lit) 1f else 0f
            if (grid.step(1f, if (trails) 0.4f else 1f)) { changed = true; wait = 0f }
        }

        if (changed) {
            shine(look)
            frame++
        }
        return max(every, wait)
    }

    private fun shine(look: VfdSettings) {
        val light = light ?: return
        if (look.economy || look.light == 0) return
        light.clear()
        artist?.let { it.grid.shine(light, artistAt.x + it.x, artistAt.y + it.y, 0.8f) }
        title?.let { it.grid.shine(light, titleAt.x + it.x, titleAt.y + it.y, 0.8f) }
        if (shownBands) equalizer?.let { it.grid.shine(light, visualizerAt.x + it.x, visualizerAt.y + it.y, 0.7f) }
        else visualizer?.grids?.forEach { it.grid.shine(light, visualizerAt.x + it.x, visualizerAt.y + it.y, 0.7f) }
        volume?.shine(light, volumeAt.x, volumeAt.y, 0.7f)
        artwork?.let { cover ->
            // Just outside the picture, so that it keeps its own colours.
            val part = artworkSize / 4
            val out = 3 * dp
            val area = part * part * 0.3f
            for (i in 0..3) {
                val along = (i + 0.5f) * part
                light.add(artworkAt.x + along, artworkAt.y - out, cover[i], area)
                light.add(artworkAt.x + along, artworkAt.y + artworkSize + out, cover[12 + i], area)
                light.add(artworkAt.x - out, artworkAt.y + along, cover[i * 4], area)
                light.add(artworkAt.x + artworkSize + out, artworkAt.y + along, cover[i * 4 + 3], area)
            }
        }
        light.finish(0.55f * look.light / 100f)
    }
}

internal fun averageColours(drawable: Drawable): IntArray? = runCatching {
    val side = 32
    val small = drawable.toBitmap(side, side, Bitmap.Config.ARGB_8888)
    val pixels = IntArray(side * side).also { small.getPixels(it, 0, side, 0, 0, side, side) }
    IntArray(16) { part ->
        val sums = IntArray(3)
        for (y in 0 until side / 4) for (x in 0 until side / 4) {
            val pixel = pixels[(part / 4 * side / 4 + y) * side + part % 4 * side / 4 + x]
            for (c in 0..2) sums[c] += pixel shr (16 - 8 * c) and 0xFF
        }
        val count = side * side / 16
        0xFF shl 24 or (sums[0] / count shl 16) or (sums[1] / count shl 8) or (sums[2] / count)
    }
}.getOrNull()

/**
 * The player's fluorescent display: cover, track, counters, visualiser, volume and programme behind
 * one pane of glass, after the site's player 3.5. It takes the height it is given and leaves what
 * the readouts do not need to the visualiser.
 *
 * Its lettering keeps one size whatever the system's font scale: it is drawn on the glass, and the
 * two largest lines are already well above any enlarged text.
 */
@OptIn(ExperimentalLayoutApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VfdGlass(
    readout: VfdReadout,
    settings: VfdSettings,
    onArtwork: () -> Unit,
    onTrack: () -> Unit,
    onVisualizer: () -> Unit,
    onVolume: (Float) -> Unit,
    modifier: Modifier = Modifier,
    /** Shown in place of the visualiser when not null. */
    equalizer: VfdEqualizer? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val main = Win98.LcdText
    val led = Win98.LcdAccent
    val engine = remember(density.density, Win98.palette) {
        val face = ResourcesCompat.getFont(context, R.font.w95fa) ?: Typeface.MONOSPACE
        val dots = ResourcesCompat.getFont(context, R.font.ark_pixel_12_ja) ?: face
        VfdEngine(face, dots, density.density, VfdColors(main.toArgb(), led.toArgb(), Win98.LcdPeak.toArgb(), LcdBg.toArgb()))
    }
    SideEffect { engine.readout = readout; engine.settings = settings; engine.bands = equalizer }
    LaunchedEffect(engine, readout, settings, equalizer?.enabled, equalizer?.gains) { engine.wake.trySend(Unit) }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(engine, lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            AudioLevels.watched = true
            try {
                var last = 0L
                while (true) {
                    var wait = 0f
                    withFrameNanos { now ->
                        val elapsed = if (last == 0L) 33f else ((now - last) / 1e6f).coerceIn(1f, 200f)
                        last = now
                        wait = engine.step(elapsed)
                    }
                    // Sleeping between images, instead of counting every screen refresh, is what
                    // saves the battery. The margin keeps the delay from missing its refresh.
                    if (wait <= 50f) delay((wait - 6f).toLong())
                    else if (wait.isInfinite()) engine.wake.receive()
                    else withTimeoutOrNull(wait.toLong()) { engine.wake.receive() }
                }
            } finally {
                AudioLevels.watched = false
            }
        }
    }

    val place = remember(engine) { engine.placed() }
    val shape = RoundedCornerShape(6.dp)
    BoxWithConstraints(
        modifier
            .clip(shape)
            .background(LcdBg)
            .onSizeChanged { engine.light = GlassLight(it.width, it.height, (6 * density.density).roundToInt()); engine.wake.trySend(Unit) }
            .onGloballyPositioned { engine.glass = it }
            .drawWithContent {
                drawContent()
                engine.frame
                drawGlass(engine.light.takeIf { !settings.economy && settings.light > 0 })
            }
            .padding(horizontal = 12.dp, vertical = 11.dp),
    ) {
        val cover = min(min(maxWidth.value * 0.42f, maxHeight.value * 0.28f), 160f).coerceAtLeast(96f).dp
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(cover)) {
                Box(
                    Modifier.size(cover)
                        .onGloballyPositioned { c -> place(c) { engine.artworkAt = it; engine.artworkSize = c.size.width.toFloat() } }
                        .tappable(onArtwork)
                        .drawWithContent {
                            drawContent()
                            // The picture sits behind the same glass: slightly darker, with the filaments
                            // over it. Not over the segments, whose rows would no longer look alike.
                            drawRect(LcdBg.copy(alpha = 0.14f))
                            val step = max(2f, (2.5f * density.density).roundToInt().toFloat())
                            var y = 0f
                            while (y < size.height) {
                                drawRect(Color(0x26000000), Offset(0f, y), Size(size.width, step / 3))
                                y += step
                            }
                        },
                ) {
                    AsyncImage(
                        model = remember(readout.artworkUrl) {
                            // The colours of the cover are read back, which a hardware bitmap forbids.
                            ImageRequest.Builder(context).data(readout.artworkUrl).allowHardware(false).build()
                        },
                        contentDescription = stringResource(R.string.track_details),
                        contentScale = ContentScale.Crop,
                        placeholder = painterResource(R.drawable.default_cover),
                        error = painterResource(R.drawable.default_cover),
                        fallback = painterResource(R.drawable.default_cover),
                        onSuccess = { engine.artwork = averageColours(it.result.drawable); engine.wake.trySend(Unit) },
                        onError = { engine.artwork = null },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VfdText("▶ PLAY", led, lit = readout.playing)
                        VfdText("■ STOP", led, lit = !readout.playing)
                        VfdText("BUFFER", led, lit = readout.buffering, blink = true)
                    }
                    // The indicators line up with the bitrate below, unless a long timer pushes them.
                    val firstColumn = this@BoxWithConstraints.maxWidth - cover - 12.dp - INDICATORS_WIDTH
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.widthIn(min = firstColumn).padding(end = 6.dp)) {
                            VfdText("ELAPSED", main)
                            Spacer(Modifier.height(4.dp))
                            Row(verticalAlignment = Alignment.Bottom) {
                                SevenSegmentText(readout.elapsed ?: "_:__", main, 24.dp, description = readout.elapsed.orEmpty())
                                if (readout.duration != null) {
                                    Spacer(Modifier.width(4.dp))
                                    SevenSegmentText("/ ${readout.duration}", main, 14.dp)
                                }
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            // A long preset name goes to the next line rather than being cut.
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                VfdText("EQ", led, lit = readout.eq != null)
                                VfdText(readout.eq ?: "OFF", main)
                            }
                            Spacer(Modifier.height(1.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                VfdText("SLEEP", led, lit = readout.sleep != null)
                                readout.sleep?.let { VfdText(it, led) }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth()) {
                        Column(Modifier.width(firstColumn)) {
                            VfdText("LISTENERS", main)
                            Spacer(Modifier.height(4.dp))
                            SevenSegmentText(SevenSegment.padded(readout.listeners, 3), led, 18.dp, description = readout.listeners.toString())
                        }
                        Column {
                            VfdText("BITRATE", main)
                            Spacer(Modifier.height(4.dp))
                            SevenSegmentText(SevenSegment.padded(readout.bitrate, 3), led, 18.dp, description = "${readout.bitrate} kbps")
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            Column(
                Modifier.fillMaxWidth().tappable(onTrack)
                    .semantics(mergeDescendants = true) {
                        contentDescription = readout.voteNotice?.trimStart(HEART, BROKEN_HEART, ' ') ?: "${readout.artist}, ${readout.title}"
                        // Only the vote is read out: the volume slider already tells its own value.
                        if (readout.voteNotice != null) liveRegion = LiveRegionMode.Polite
                    },
            ) {
                Canvas(
                    Modifier.fillMaxWidth().height(41.dp).onSizeChanged { engine.layoutArtist(it.width, it.height) }
                        .onGloballyPositioned { c -> place(c) { engine.artistAt = it } },
                ) { engine.frame; engine.artist?.let { line -> drawIntoCanvas { line.grid.draw(it.nativeCanvas, line.x, line.y) } } }
                Spacer(Modifier.height(3.dp))
                Canvas(
                    Modifier.fillMaxWidth().height(31.dp).onSizeChanged { engine.layoutTitle(it.width, it.height) }
                        .onGloballyPositioned { c -> place(c) { engine.titleAt = it } },
                ) { engine.frame; engine.title?.let { line -> drawIntoCanvas { line.grid.draw(it.nativeCanvas, line.x, line.y) } } }
            }
            Spacer(Modifier.height(6.dp))
            ProgressLine(readout.progress, main, led)
            Spacer(Modifier.height(8.dp))

            if (equalizer != null) EqualizerPanel(equalizer, main, led, engine, place, Modifier.fillMaxWidth().weight(1f))
            else Column(
                Modifier.fillMaxWidth().weight(1f)
                    .clickable(remember { MutableInteractionSource() }, null, onClickLabel = stringResource(R.string.player_next_visualizer), role = Role.Button, onClick = onVisualizer),
            ) {
                VfdText(settings.visualizer.label, main)
                Spacer(Modifier.height(5.dp))
                var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
                LaunchedEffect(engine, settings.visualizer, size) {
                    if (size.width > 0 && size.height > 0) engine.layoutVisualizer(settings.visualizer, size.width, size.height)
                }
                Canvas(
                    Modifier.fillMaxWidth().weight(1f).onSizeChanged { size = it }
                        .onGloballyPositioned { c -> place(c) { engine.visualizerAt = it } },
                ) { engine.frame; engine.visualizer?.let { v -> drawIntoCanvas { v.draw(it.nativeCanvas) } } }
            }
            Spacer(Modifier.height(4.dp))
            VolumeRow(readout.volume, main, engine, place, onVolume)
            Spacer(Modifier.height(4.dp))

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                VfdText("ON AIR", led, lit = readout.program != null)
                Spacer(Modifier.width(8.dp))
                VfdText(readout.program.orEmpty(), main, Modifier.weight(1f))
                readout.programTime?.let { SevenSegmentText(it, main, 12.dp) }
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun EqualizerPanel(
    state: VfdEqualizer,
    color: Color,
    led: Color,
    engine: VfdEngine,
    place: (LayoutCoordinates, (Offset) -> Unit) -> Unit,
    modifier: Modifier,
) {
    Column(modifier) {
        Row(Modifier.fillMaxWidth().height(34.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            VfdKey(
                if (state.enabled) "EQ ON" else "EQ OFF", if (state.enabled) led else color, Modifier.width(62.dp),
                stringResource(R.string.eq_enable) + if (state.enabled) " ON" else " OFF", onClick = state.onToggle,
            )
            VfdKey("◀", color, Modifier.width(38.dp), stringResource(R.string.eq_previous_preset)) { state.onStep(-1) }
            VfdKey(state.presetName, color, Modifier.weight(1f), stringResource(R.string.eq_presets) + " " + state.presetName, onClick = state.onPresets)
            VfdKey("▶", color, Modifier.width(38.dp), stringResource(R.string.eq_next_preset)) { state.onStep(1) }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            for (gain in state.gains) BandText(if (gain > 0) "+$gain" else "$gain", if (gain == 0) color else led, state.enabled, Modifier.weight(1f))
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Canvas(
                Modifier.fillMaxSize().onSizeChanged { if (it.width > 0 && it.height > 0) engine.layoutEqualizer(it.width, it.height) }
                    .onGloballyPositioned { c -> place(c) { engine.visualizerAt = it } },
            ) { engine.frame; engine.equalizer?.let { v -> drawIntoCanvas { v.grid.draw(it.nativeCanvas, v.x, v.y) } } }
            // One strip per band, so a finger that drifts sideways keeps the band it started on.
            Row(Modifier.fillMaxSize()) {
                EqualizerSpec.BANDS.forEachIndexed { band, (hertz, _) ->
                    val gain by rememberUpdatedState(state.gains.getOrElse(band) { 0 })
                    val set by rememberUpdatedState(state.onBand)
                    var height by remember { mutableIntStateOf(1) }
                    fun move(y: Float) = EqualizerView.gainAt(y / height).let { if (it != gain) set(band, it) }
                    Box(
                        Modifier.weight(1f).fillMaxHeight().onSizeChanged { height = it.height.coerceAtLeast(1) }
                            .semantics {
                                contentDescription = "$hertz Hz"
                                progressBarRangeInfo = ProgressBarRangeInfo(
                                    gain.toFloat(), EqualizerSpec.MIN_DB.toFloat()..EqualizerSpec.MAX_DB.toFloat(),
                                    EqualizerSpec.MAX_DB - EqualizerSpec.MIN_DB - 1,
                                )
                                setProgress { set(band, it.roundToInt().coerceIn(EqualizerSpec.MIN_DB, EqualizerSpec.MAX_DB)); true }
                            }
                            .pointerInput(Unit) { detectTapGestures { move(it.y) } }
                            .pointerInput(Unit) { detectVerticalDragGestures { change, _ -> move(change.position.y) } },
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            for ((_, label) in EqualizerSpec.BANDS) BandText(label.uppercase(), color, true, Modifier.weight(1f))
        }
    }
}

@Composable
private fun BandText(text: String, color: Color, lit: Boolean, modifier: Modifier) =
    Box(modifier, contentAlignment = Alignment.Center) { VfdText(text, color, lit = lit) }

/** A key drawn on the glass itself: a lit outline around its lettering. */
@Composable
private fun VfdKey(text: String, color: Color, modifier: Modifier, description: String, onClick: () -> Unit) {
    Box(
        modifier.fillMaxHeight()
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(3.dp))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(3.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics { contentDescription = description; role = Role.Button; onClick { onClick(); true } }
            .padding(horizontal = 4.dp),
        contentAlignment = Alignment.Center,
    ) { VfdText(text, color) }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VolumeRow(
    volume: Float,
    color: Color,
    engine: VfdEngine,
    place: (LayoutCoordinates, (Offset) -> Unit) -> Unit,
    onVolume: (Float) -> Unit,
) {
    val percent = (volume * 100).roundToInt()
    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        VfdText("VOL", color)
        Spacer(Modifier.width(8.dp))
        var width by remember { mutableIntStateOf(1) }
        val set by rememberUpdatedState(onVolume)
        val label = stringResource(R.string.player_volume)
        // The whole row height answers to the finger; only its middle is lit.
        Box(
            Modifier.weight(1f).fillMaxHeight()
                .onSizeChanged { width = it.width.coerceAtLeast(1) }
                .semantics {
                    contentDescription = label
                    progressBarRangeInfo = ProgressBarRangeInfo(volume, 0f..1f, 19)
                    setProgress { set(it.coerceIn(0f, 1f)); true }
                }
                .pointerInput(Unit) { detectTapGestures { set((it.x / width).coerceIn(0f, 1f)) } }
                .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> set((change.position.x / width).coerceIn(0f, 1f)) } },
            contentAlignment = Alignment.CenterStart,
        ) {
            Canvas(
                Modifier.fillMaxWidth().height(12.dp).onSizeChanged { engine.layoutVolume(it.width, it.height) }
                    .onGloballyPositioned { c -> place(c) { engine.volumeAt = it } },
            ) { engine.frame; engine.volume?.let { grid -> drawIntoCanvas { grid.draw(it.nativeCanvas, 0, 0) } } }
        }
        Spacer(Modifier.width(8.dp))
        SevenSegmentText(SevenSegment.padded(percent, 3), color, 15.dp, description = "$percent %")
        Spacer(Modifier.width(3.dp))
        VfdText("%", color)
    }
}

/** Lettering on the glass: glowing when [lit], a dark trace of itself otherwise. */
@Composable
private fun VfdText(text: String, color: Color, modifier: Modifier = Modifier, lit: Boolean = true, blink: Boolean = false) {
    val alpha = if (lit && blink) {
        val transition = rememberInfiniteTransition(label = "vfd")
        val value by transition.animateFloat(
            1f, 0f, infiniteRepeatable(tween(600, easing = { if (it < 0.5f) 0f else 1f })), label = "vfd-blink",
        )
        value
    } else 1f
    val size: Dp = 11.dp
    with(LocalDensity.current) {
        Text(
            text, modifier, color = color.copy(alpha = if (lit) alpha.coerceAtLeast(0.2f) else 0.2f),
            fontFamily = W95FA, fontSize = size.toSp(), letterSpacing = 0.6.dp.toSp(), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = TextStyle(
                lineHeight = 14.dp.toSp(), lineHeightStyle = indicatorStyle.lineHeightStyle,
                shadow = if (lit) Shadow(color.copy(alpha = 0.8f * alpha), blurRadius = 5.dp.toPx()) else null,
            ),
        )
    }
}

@Composable
private fun ProgressLine(fraction: Float?, track: Color, fill: Color) {
    Canvas(Modifier.fillMaxWidth().height(3.dp)) {
        drawRect(track.copy(alpha = 0.14f))
        if (fraction != null) {
            val done = Size(size.width * fraction, size.height)
            for (spread in 1..3) {
                val r = spread * 1.2f * density
                drawRect(fill.copy(alpha = 0.10f), Offset(-r / 2, -r), Size(done.width + r, done.height + 2 * r))
            }
            drawRect(fill, size = done)
        }
    }
}

/** Light, frame and sheen, over everything behind the glass. */
internal fun DrawScope.drawGlass(light: GlassLight?) {
    if (light != null) drawIntoCanvas { light.draw(it.nativeCanvas) }

    // The rim of the display: dark moulding that picks up the light of the segments nearby.
    // Plain strips on purpose: a cut-out path here doubled the work of every image.
    val rim = 5.dp.toPx()
    val moulding = Brush.linearGradient(listOf(Color(0xFF1C242C), Color(0xFF0A0E12)), Offset.Zero, Offset(size.width, size.height))
    for (side in 0..3) {
        val left = if (side == 1) size.width - rim else 0f
        val top = if (side == 3) size.height - rim else 0f
        val right = if (side == 0) rim else size.width
        val bottom = if (side == 2) rim else size.height
        clipRect(left, top, right, bottom) {
            drawRect(moulding)
            if (light != null) drawIntoCanvas { c -> repeat(2) { light.draw(c.nativeCanvas) } }
        }
    }
    val edge = 1.dp.toPx()
    drawRect(Color(0xB0000000), Offset(rim, rim), Size(size.width - 2 * rim, size.height - 2 * rim), style = Stroke(edge))
    drawRoundRect(Color.Black, cornerRadius = CornerRadius(6.dp.toPx()), style = Stroke(2 * edge))

    // A faint sheen from the top left corner, ending on a sharp diagonal.
    drawRect(
        Brush.linearGradient(
            0f to Color(0x14FFFFFF), 0.999f to Color(0x05FFFFFF), 1f to Color.Transparent,
            start = Offset.Zero, end = Offset(size.width * 0.45f, size.width * 0.45f),
        ),
        Offset(rim, rim), Size(size.width - 2 * rim, size.height - 2 * rim),
    )
}
