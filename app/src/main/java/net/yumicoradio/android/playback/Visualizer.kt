// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.playback

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

fun decibels(value: Float): Float = 20f * log10(max(value, 1e-5f))

/** Strength of each frequency of [SIZE] samples, in dBFS, windowed and scaled as Web Audio does for the site. */
class Spectrum {
    private val window = FloatArray(SIZE) {
        val x = 2 * PI * it / SIZE
        (0.42 - 0.5 * cos(x) + 0.08 * cos(2 * x)).toFloat()
    }
    private val cosines = FloatArray(SIZE / 2) { cos(2 * PI * it / SIZE).toFloat() }
    private val sines = FloatArray(SIZE / 2) { -sin(2 * PI * it / SIZE).toFloat() }
    private val re = FloatArray(SIZE)
    private val im = FloatArray(SIZE)

    /** Reads [SIZE] samples and writes `SIZE / 2` values to [out]. */
    fun analyze(samples: FloatArray, out: FloatArray) {
        val shift = 32 - LOG2
        for (i in 0 until SIZE) {
            val j = Integer.reverse(i) ushr shift
            re[j] = samples[i] * window[i]
            im[j] = 0f
        }
        var half = 1
        while (half < SIZE) {
            val stride = SIZE / (2 * half)
            for (start in 0 until SIZE step 2 * half) {
                for (k in 0 until half) {
                    val a = start + k
                    val b = a + half
                    val c = cosines[k * stride]
                    val s = sines[k * stride]
                    val x = re[b] * c - im[b] * s
                    val y = re[b] * s + im[b] * c
                    re[b] = re[a] - x; im[b] = im[a] - y
                    re[a] += x; im[a] += y
                }
            }
            half *= 2
        }
        for (i in out.indices) out[i] = decibels(sqrt(re[i] * re[i] + im[i] * im[i]) / SIZE)
    }

    companion object {
        const val LOG2 = 11
        const val SIZE = 1 shl LOG2

        /** First bin of each bar, from 60 Hz to 15 kHz with equal steps to the ear; one more closes the last bar. */
        fun edges(sampleRate: Int, bars: Int): IntArray {
            val binHz = sampleRate.toDouble() / SIZE
            val end = min(15_000.0, sampleRate / 2.0)
            return IntArray(bars + 1) {
                min(SIZE / 2, ceil(60 * (end / 60).pow(it.toDouble() / bars) / binHz).toInt())
            }
        }
    }
}

/**
 * What the visualisers show, moved forward by elapsed time so that every screen rate gives the same
 * speed. Both scales follow the loudest recent sound, as on the site: quiet and loud songs both use
 * the whole display, whatever the volume slider says.
 */
class VisualizerLevels {
    val bars = FloatArray(BARS)
    val peaks = FloatArray(BARS)
    private val holds = FloatArray(BARS)
    private var ceiling = 200f

    /** Left then right. */
    val vu = FloatArray(2)
    val vuPeaks = FloatArray(2)
    private val vuHolds = FloatArray(2)
    private var loudest = -12f

    val resting: Boolean get() = bars.all { it == 0f } && peaks.all { it == 0f } && vu.all { it == 0f } && vuPeaks.all { it == 0f }

    /** [spectrum] is null while nothing plays: everything then falls back to rest. */
    fun step(elapsed: Float, spectrum: FloatArray?, edges: IntArray, left: Float, right: Float) {
        val raw = FloatArray(BARS)
        if (spectrum != null) {
            for (i in 0 until BARS) {
                var strongest = -100f
                for (bin in edges[i] until max(edges[i] + 1, edges[i + 1]).coerceAtMost(spectrum.size)) {
                    strongest = max(strongest, spectrum[bin])
                }
                raw[i] = max(0f, strongest + 100f) / 70f * 255f
            }
            ceiling = max(raw.max(), max(90f, ceiling - elapsed * 0.004f))
        }
        for (i in 0 until BARS) {
            // The power opens up the gaps between bars: broadcast music is loud in every band.
            bars[i] = max((raw[i] / (ceiling * 1.04f)).pow(1.6f), max(0f, bars[i] - elapsed * 0.0019f))
            if (bars[i] >= peaks[i]) {
                peaks[i] = bars[i]
                holds[i] = PEAK_HOLD_MS
            } else {
                holds[i] -= elapsed
                if (holds[i] < 0) peaks[i] = max(0f, peaks[i] - elapsed * 0.0006f)
            }
        }
        for (side in 0..1) {
            val value = if (spectrum == null) 0f else (if (side == 0) left else right) * 1.4f
            vu[side] += (value - vu[side]) * min(1f, elapsed / if (value > vu[side]) 60f else 220f)
            if (vu[side] < 0.0005f) vu[side] = 0f
            if (vu[side] >= vuPeaks[side]) {
                vuPeaks[side] = vu[side]
                vuHolds[side] = PEAK_HOLD_MS
            } else {
                vuHolds[side] -= elapsed
                if (vuHolds[side] < 0) vuPeaks[side] *= 0.5f.pow(elapsed / 300f)
                if (vuPeaks[side] < 0.0005f) vuPeaks[side] = 0f
            }
        }
        if (spectrum != null) loudest = max(decibels(max(vu[0], vu[1])), max(-32f, loudest - elapsed * 0.0004f))
    }

    /** Position, 0 to 1, of [value] on the level meter: strong beats of any song reach the red. */
    fun meter(value: Float): Float = vuPosition(decibels(value) + 4f - loudest)

    companion object {
        const val BARS = 24
        private const val PEAK_HOLD_MS = 900f

        /** Marks of the level meter in dB and where they sit; they are not evenly spaced. */
        val VU_MARKS = listOf(-40f to 0f, -20f to 0.25f, -10f to 0.5f, -5f to 0.66f, 0f to 0.8f, 3f to 0.9f, 6f to 1f)

        fun vuPosition(db: Float): Float {
            if (db <= VU_MARKS.first().first) return 0f
            for ((from, to) in VU_MARKS.zipWithNext()) {
                if (db <= to.first) return from.second + (to.second - from.second) * (db - from.first) / (to.first - from.first)
            }
            return 1f
        }
    }
}
