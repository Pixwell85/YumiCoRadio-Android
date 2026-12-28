// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import net.yumicoradio.android.playback.EqualizerSpec
import net.yumicoradio.android.playback.VisualizerLevels

/*
 * The parts of the player's fluorescent display that move: dots, segments and the light they throw
 * on the glass. Everything is in whole pixels, or a regular pattern shows uneven lines.
 */

/**
 * A block of lit segments on a regular grid.
 *
 * The brightness of each segment is one pixel of a tiny bitmap, enlarged without smoothing; the gaps
 * are painted over it with a repeated tile. Thousands of dots then cost two draw calls per frame.
 */
class SegmentGrid(
    val columns: Int,
    val rows: Int,
    val pitchX: Int,
    val pitchY: Int,
    gapX: Int,
    gapY: Int,
    background: Int,
    private val unlit: Float,
    private val color: (column: Int, row: Int) -> Int,
) {
    val width = columns * pitchX
    val height = rows * pitchY
    val target = FloatArray(columns * rows)
    val level = FloatArray(columns * rows)
    private val colors = IntArray(columns * rows) { color(it % columns, it / columns) }
    private val pixels = IntArray(columns * rows)
    private val base = background
    private val bitmap = Bitmap.createBitmap(columns, rows, Bitmap.Config.ARGB_8888)
    private val area = Rect(0, 0, width, height)
    private val dots = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val gaps = Paint().apply {
        val tile = Bitmap.createBitmap(pitchX, pitchY, Bitmap.Config.ARGB_8888)
        for (y in 0 until pitchY) for (x in 0 until pitchX) {
            if (x >= pitchX - gapX || y >= pitchY - gapY) tile.setPixel(x, y, background)
        }
        shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        isFilterBitmap = false
    }

    init { paint() }

    /** Moves each segment towards its target. [rise] and [fall] are the shares done in this step. */
    fun step(rise: Float, fall: Float): Boolean {
        var changed = false
        for (i in level.indices) {
            val gap = target[i] - level[i]
            if (gap == 0f) continue
            level[i] = if (abs(gap) < 0.02f) target[i] else level[i] + gap * if (gap > 0) rise else fall
            changed = true
        }
        if (changed) paint()
        return changed
    }

    private fun paint() {
        for (i in level.indices) pixels[i] = mix(base, colors[i], unlit + (1 - unlit) * level[i])
        bitmap.setPixels(pixels, 0, columns, 0, 0, columns, rows)
    }

    fun draw(canvas: Canvas, x: Int, y: Int) {
        canvas.save()
        canvas.translate(x.toFloat(), y.toFloat())
        canvas.drawBitmap(bitmap, null, area, dots)
        canvas.drawRect(area, gaps)
        canvas.restore()
    }

    fun shine(light: GlassLight, x: Float, y: Float, strength: Float) {
        // A segment wider than a cell of light shines from several points, not only from its middle.
        val across = (pitchX + light.cell - 1) / light.cell
        val down = (pitchY + light.cell - 1) / light.cell
        val size = pitchX * pitchY * strength / (across * down)
        for (i in level.indices) {
            if (level[i] <= 0.05f) continue
            for (part in 0 until across * down) {
                light.add(
                    x + (i % columns + (part % across + 0.5f) / across) * pitchX,
                    y + (i / columns + (part / across + 0.5f) / down) * pitchY,
                    colors[i], level[i] * size,
                )
            }
        }
    }
}

internal fun mix(from: Int, to: Int, share: Float): Int {
    fun channel(shift: Int): Int {
        val a = from shr shift and 0xFF
        return (a + ((to shr shift and 0xFF) - a) * share).roundToInt().coerceIn(0, 255) shl shift
    }
    return 0xFF shl 24 or channel(16) or channel(8) or channel(0)
}

/**
 * The light every lit segment spreads around itself, worked out on a grid of coarse cells, blurred,
 * then added over the glass with smoothing: a halo in the middle and a reflection on the edges.
 */
class GlassLight(width: Int, height: Int, val cell: Int) {
    private val columns = width / cell + 1
    private val rows = height / cell + 1
    private val sum = FloatArray(columns * rows * 3)
    private val spare = FloatArray(columns * rows * 3)
    private val pixels = IntArray(columns * rows)
    private val bitmap = Bitmap.createBitmap(columns, rows, Bitmap.Config.ARGB_8888)
    private val area = Rect(0, 0, columns * cell, rows * cell)
    private val paint = Paint().apply {
        isFilterBitmap = true
        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
    }

    fun clear() = sum.fill(0f)

    fun add(x: Float, y: Float, color: Int, area: Float) {
        val column = (x / cell).toInt()
        val row = (y / cell).toInt()
        if (column !in 0 until columns || row !in 0 until rows) return
        val at = (row * columns + column) * 3
        val share = area / (cell * cell)
        sum[at] += (color shr 16 and 0xFF) * share
        sum[at + 1] += (color shr 8 and 0xFF) * share
        sum[at + 2] += (color and 0xFF) * share
    }

    fun finish(gain: Float) {
        repeat(2) { blur(sum, spare, columns, rows, 3, columns * 3); blur(spare, sum, rows, columns, columns * 3, 3) }
        for (i in pixels.indices) {
            // Large lit areas level off, or the light would bleach the segments under it.
            fun channel(c: Int) = (sum[i * 3 + c] * gain).let { it / (1 + it / 110f) }.toInt().coerceIn(0, 255)
            pixels[i] = 0xFF shl 24 or (channel(0) shl 16) or (channel(1) shl 8) or channel(2)
        }
        bitmap.setPixels(pixels, 0, columns, 0, 0, columns, rows)
    }

    /** A running average over 5 cells along lines of [length] cells, [step] apart. */
    private fun blur(from: FloatArray, to: FloatArray, length: Int, lines: Int, step: Int, lineStep: Int) {
        for (line in 0 until lines) for (c in 0..2) {
            val start = line * lineStep + c
            var total = 0f
            for (i in 0..min(RADIUS, length - 1)) total += from[start + i * step]
            for (i in 0 until length) {
                to[start + i * step] = total / (2 * RADIUS + 1)
                if (i + RADIUS + 1 < length) total += from[start + (i + RADIUS + 1) * step]
                if (i - RADIUS >= 0) total -= from[start + (i - RADIUS) * step]
            }
        }
    }

    fun draw(canvas: Canvas) = canvas.drawBitmap(bitmap, null, area, paint)

    private companion object { const val RADIUS = 2 }
}

/** Hearts at the start of a line, drawn here in dots: Ark Pixel has no broken one. */
internal const val HEART = '\u2665'
internal const val BROKEN_HEART = '\uE000' // private use, so that no font draws a colour emoji
private val ICONS = mapOf(
    HEART to listOf(
        "..##...##..",
        ".####.####.",
        "###########",
        "###########",
        ".#########.",
        "..#######..",
        "...#####...",
        "....###....",
        ".....#.....",
    ),
    BROKEN_HEART to listOf(
        "..##....##..",
        ".####..####.",
        "####..######",
        "#####..#####",
        "######..####",
        ".####..####.",
        "..##..####..",
        "...##..##...",
        "....#..#....",
    ),
)

/**
 * One line of text written in dots. [face] must be drawn on a 12 dot grid, as Ark Pixel is: any other
 * size falls between the dots and comes out deformed. A text wider than the line waits, then scrolls round.
 */
class DotLine(width: Int, height: Int, color: Int, background: Int, private val face: Typeface) {
    private val pitch = max(2, height / ROWS)
    private val columns = width / pitch
    val grid = SegmentGrid(columns, ROWS, pitch, pitch, gap(pitch), gap(pitch), background, 0.06f) { _, _ -> color }
    val x = (width - grid.width) / 2
    val y = (height - grid.height) / 2

    private var text = ""
    private var dots = BooleanArray(0)
    private var textWidth = 0
    private var position = 0
    private var hold = 0f
    private var pending = 0f
    private var wipe = 0f

    /** A new text is written from left to right over the old one, or [atOnce] when it follows the finger. */
    fun show(value: String, atOnce: Boolean = false) {
        if (value == text) return
        text = value
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = face
            textSize = TEXT_SIZE
            this.color = android.graphics.Color.WHITE
        }
        val icon = ICONS[value.firstOrNull()]
        val words = if (icon == null) value else value.drop(1)
        val left = icon?.first()?.length ?: 0
        textWidth = left + pen.measureText(words).toInt().coerceIn(1, 4000) + 1
        val picture = Bitmap.createBitmap(textWidth, ROWS, Bitmap.Config.ARGB_8888)
        Canvas(picture).drawText(words, left.toFloat(), BASELINE, pen)
        val pixels = IntArray(textWidth * ROWS)
        picture.getPixels(pixels, 0, textWidth, 0, 0, textWidth, ROWS)
        picture.recycle()
        dots = BooleanArray(pixels.size) { pixels[it] ushr 24 > 110 }
        icon?.forEachIndexed { row, line -> line.forEachIndexed { column, dot -> if (dot == '#') dots[(row + 2) * textWidth + column] = true } }
        position = 0
        hold = HOLD_MS
        pending = 0f
        wipe = if (atOnce) columns.toFloat() else 0f
    }

    val scrolls: Boolean get() = textWidth > columns

    /** Returns how long the line stays still from now, 0 while it moves. */
    fun step(elapsed: Float, trails: Boolean): Pair<Boolean, Float> {
        val span = textWidth + SPACE
        if (scrolls) {
            if (hold > 0) hold -= elapsed else {
                pending += elapsed
                while (pending >= STEP_MS) {
                    pending -= STEP_MS
                    if (++position >= span) { position = 0; hold = HOLD_MS; pending = 0f }
                }
            }
        }
        val writing = wipe < columns
        if (writing) wipe += elapsed * 0.16f
        for (column in 0 until columns) {
            val source = if (scrolls) (column + position) % span else column
            val visible = source < textWidth && column < wipe
            val head = writing && abs(column - wipe) < 1.5f
            for (row in 0 until ROWS) {
                grid.target[row * columns + column] = if (head || visible && dots[row * textWidth + source]) 1f else 0f
            }
        }
        val changed = if (trails) grid.step(1f, 1 - 0.5f.pow(elapsed / 46f)) else grid.step(1f, 1f)
        return changed to when {
            changed || writing -> 0f
            !scrolls -> Float.POSITIVE_INFINITY
            else -> max(0f, hold)
        }
    }

    companion object {
        const val ROWS = 14
        private const val TEXT_SIZE = 12f
        private const val BASELINE = 11f
        private const val SPACE = 24
        private const val HOLD_MS = 2500f
        private const val STEP_MS = 33f
        fun gap(pitch: Int) = max(1, (pitch * 0.22f).roundToInt())
    }
}

/** The styles of the site's player, in the order a tap goes through them. */
enum class VisualizerMode(val id: String, val label: String) {
    SPECTRUM("bars", "SPECTRUM ANALYZER"),
    LEVEL("vumeter", "LEVEL METER"),
    SCOPE("oscilloscope", "OSCILLOSCOPE"),
    MATRIX("dotmatrix", "DOT MATRIX");

    fun next(): VisualizerMode = entries[(ordinal + 1) % entries.size]

    companion object {
        fun fromId(id: String?): VisualizerMode = entries.firstOrNull { it.id == id } ?: SPECTRUM
    }
}

data class VfdColors(val main: Int, val warn: Int, val peak: Int, val background: Int)

/** The ten bands of the equalizer: one segment per decibel, lit from the 0 dB line to the band's gain. */
class EqualizerView(val width: Int, height: Int, colors: VfdColors) {
    private val bands = EqualizerSpec.BAND_COUNT
    private val rows = EqualizerSpec.MAX_DB - EqualizerSpec.MIN_DB + 1
    private val middle = EqualizerSpec.MAX_DB
    private val pitchX = max(2, width / bands)
    private val pitchY = max(2, height / rows)
    private val gap = max(1, pitchX / 4)
    val grid = SegmentGrid(bands, rows, pitchX, pitchY, gap, max(1, (pitchY * 0.28f).roundToInt()), colors.background, 0.1f) { _, row ->
        val gain = abs(row - middle)
        if (gain >= 11) colors.peak else if (gain >= 8) colors.warn else colors.main
    }
    /** Half a gap to the right: the bars stand in the middle of their column, under their number. */
    val x = (width - grid.width + gap) / 2
    val y = (height - grid.height) / 2

    /** While [enabled] is false the curve stays readable, but dim. */
    fun step(elapsed: Float, gains: List<Int>, enabled: Boolean, trails: Boolean): Boolean {
        for (band in 0 until bands) for (row in 0 until rows) {
            grid.target[row * bands + band] = if (!lit(row, gains.getOrElse(band) { 0 })) 0f else if (enabled) 1f else 0.25f
        }
        return if (trails) grid.step(1f, 1 - 0.5f.pow(elapsed / 46f)) else grid.step(1f, 1f)
    }

    companion object {
        /** Whether the segment at [row], counted from the top, belongs to a band set to [gain]. */
        fun lit(row: Int, gain: Int): Boolean {
            val at = EqualizerSpec.MAX_DB - row
            return at in min(0, gain)..max(0, gain)
        }

        /** The gain under a finger at [fraction] of the height, from the top. */
        fun gainAt(fraction: Float): Int {
            val rows = EqualizerSpec.MAX_DB - EqualizerSpec.MIN_DB + 1
            return EqualizerSpec.MAX_DB - (fraction * rows).toInt().coerceIn(0, rows - 1)
        }
    }
}

/** One visualiser laid out for one size: its segments, and how the sound lights them. */
class VisualizerView(
    val mode: VisualizerMode,
    val width: Int,
    height: Int,
    private val dp: Float,
    private val colors: VfdColors,
    face: Typeface,
) {
    class Placed(val grid: SegmentGrid, val x: Int, val y: Int)

    val grids: List<Placed>
    private val fall: Float
    private val fill: (VisualizerLevels, FloatArray?) -> Unit
    private val texts = mutableListOf<Triple<String, Float, Pair<Float, Int>>>()
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 11 * dp }

    init {
        when (mode) {
            VisualizerMode.SPECTRUM -> {
                val bars = VisualizerLevels.BARS
                val pitch = max(3, width / bars)
                val step = max(3, (5 * dp).roundToInt())
                val rows = max(6, height / step)
                val red = rows - max(1, (rows * 0.1f).roundToInt())
                val amber = red - max(1, (rows * 0.12f).roundToInt())
                val grid = SegmentGrid(bars, rows, pitch, step, max(1, pitch / 5), max(1, (step * 0.3f).roundToInt()), colors.background, 0.09f) { _, row ->
                    scale(rows - 1 - row, amber, red)
                }
                grids = listOf(centred(grid, height))
                fall = 0.3f
                fill = { levels, _ ->
                    for (bar in 0 until bars) {
                        val lit = (levels.bars[bar] * rows).roundToInt().coerceIn(1, rows)
                        val peak = (levels.peaks[bar] * rows).roundToInt().coerceAtMost(rows - 1)
                        for (row in 0 until rows) {
                            grid.target[(rows - 1 - row) * bars + bar] = if (row < lit || row == peak) 1f else 0f
                        }
                    }
                }
            }

            VisualizerMode.LEVEL -> {
                // Two columns with the scale between them; the thin strips outside hold the peaks.
                val foot = (18 * dp).roundToInt()
                val pitch = max(4, (6 * dp).roundToInt())
                val count = max(10, (height - foot) / pitch)
                val top = height - foot - count * pitch
                val amber = (0.8f * count).roundToInt()
                val red = (0.9f * count).roundToInt()
                val gap = max(1, (pitch * 0.3f).roundToInt())
                val strip = max(3, (width * 0.04f).roundToInt())
                val space = max(2, (3 * dp).roundToInt())
                val scaleWidth = (44 * dp).roundToInt()
                val bar = (width - scaleWidth) / 2 - strip - space
                fun column(wide: Int) = SegmentGrid(1, count, wide, pitch, 0, gap, colors.background, 0.1f) { _, row ->
                    scale(count - 1 - row, amber, red)
                }
                grids = listOf(
                    Placed(column(bar), strip + space, top), Placed(column(strip), 0, top),
                    Placed(column(bar), width - strip - space - bar, top), Placed(column(strip), width - strip, top),
                )
                fall = 0.22f
                fill = { levels, _ ->
                    for (side in 0..1) {
                        val lit = (levels.meter(levels.vu[side]) * count).roundToInt()
                        val peak = (levels.meter(levels.vuPeaks[side]) * count).roundToInt().coerceAtMost(count - 1)
                        for (i in 0 until count) {
                            grids[side * 2].grid.target[count - 1 - i] = if (i < lit) 1f else 0f
                            grids[side * 2 + 1].grid.target[count - 1 - i] = if (peak > 0 && i == peak) 1f else if (i < peak) 0.22f else 0f
                        }
                    }
                }
                fun write(text: String, centre: Float, y: Float, ink: Int) {
                    texts += Triple(text, centre - pen.measureText(text) / 2, y to ink)
                }
                val bottom = height - 3 * dp
                write("L", strip + space + bar / 2f, bottom, colors.main)
                write("R", width - strip - space - bar / 2f, bottom, colors.main)
                write("dB", width / 2f, bottom, colors.main)
                for ((mark, at) in VisualizerLevels.VU_MARKS.drop(1).dropLast(1)) {
                    val text = if (mark > 0) "+${mark.toInt()}" else abs(mark.toInt()).toString()
                    write(text, width / 2f, top + (1 - at) * count * pitch - pitch / 2f + 4 * dp, if (mark >= 0) colors.warn else colors.main)
                }
            }

            VisualizerMode.SCOPE -> {
                val pitch = max(3, (height / 34f).roundToInt())
                val columns = width / pitch
                val rows = (height / pitch).let { if (it % 2 == 0) it - 1 else it }
                val middle = rows / 2
                val gap = max(1, (pitch * 0.3f).roundToInt())
                val grid = SegmentGrid(columns, rows, pitch, pitch, gap, gap, colors.background, 0.08f) { _, _ -> colors.main }
                grids = listOf(centred(grid, height))
                fall = 0.38f
                fill = { _, sound ->
                    grid.target.fill(0f)
                    if (sound == null) {
                        for (column in 0 until columns) grid.target[middle * columns + column] = 1f
                    } else {
                        // Starting where the wave crosses zero upwards keeps the picture still.
                        var start = 0
                        while (start < 900 && !(sound[start] < 0 && sound[start + 1] >= 0)) start++
                        val loudest = max(0.016f, sound.maxOf { abs(it) })
                        var previous = -1
                        for (column in 0 until columns) {
                            val value = sound[start + column * 1000 / columns]
                            val row = (middle - value / loudest * (middle - 1)).roundToInt().coerceIn(0, rows - 1)
                            val from = if (previous < 0) row else previous
                            for (i in min(from, row)..max(from, row)) grid.target[i * columns + column] = 1f
                            previous = row
                        }
                    }
                }
            }

            VisualizerMode.MATRIX -> {
                val pitch = max(4, (height / 25f).roundToInt())
                val columns = width / pitch
                val rows = (height / pitch).let { if (it % 2 == 0) it - 1 else it }
                val middle = rows / 2
                val gap = max(1, (pitch * 0.28f).roundToInt())
                val grid = SegmentGrid(columns, rows, pitch, pitch, gap, gap, colors.background, 0.08f) { _, row ->
                    scale(abs(row - middle), (middle * 0.78f).roundToInt(), Int.MAX_VALUE)
                }
                grids = listOf(centred(grid, height))
                fall = 0.24f
                fill = { levels, _ ->
                    for (column in 0 until columns) {
                        val place = abs(column - (columns - 1) / 2f) / (columns / 2f) * (VisualizerLevels.BARS - 1)
                        val bar = place.toInt()
                        val after = levels.bars[min(VisualizerLevels.BARS - 1, bar + 1)]
                        val value = levels.bars[bar] + (after - levels.bars[bar]) * (place - bar)
                        val reach = min(middle, (value * middle).roundToInt())
                        for (row in 0 until rows) grid.target[row * columns + column] = if (abs(row - middle) <= reach) 1f else 0f
                    }
                }
            }
        }
    }

    private fun scale(step: Int, amber: Int, red: Int) = if (step >= red) colors.peak else if (step >= amber) colors.warn else colors.main

    private fun centred(grid: SegmentGrid, height: Int) = Placed(grid, (width - grid.width) / 2, (height - grid.height) / 2)

    /** [sound] is null while nothing plays. */
    fun step(elapsed: Float, levels: VisualizerLevels, sound: FloatArray?, trails: Boolean): Boolean {
        fill(levels, sound)
        val share = if (trails) 1 - (1 - fall).pow(elapsed / (1000f / 60)) else 1f
        return grids.map { it.grid.step(1f, share) }.any { it }
    }

    fun draw(canvas: Canvas) {
        grids.forEach { it.grid.draw(canvas, it.x, it.y) }
        for ((text, x, place) in texts) {
            pen.color = place.second
            pen.setShadowLayer(5 * dp, 0f, 0f, place.second)
            canvas.drawText(text, x, place.first, pen)
        }
    }
}
