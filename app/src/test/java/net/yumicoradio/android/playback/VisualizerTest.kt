// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.playback

import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VisualizerTest {
    private fun sine(hz: Float, rate: Int) = FloatArray(Spectrum.SIZE) { sin(2 * PI * hz * it / rate).toFloat() }

    @Test
    fun `a tone lights the bar that covers its frequency`() {
        for (rate in listOf(44_100, 48_000)) {
            val spectrum = FloatArray(Spectrum.SIZE / 2)
            Spectrum().analyze(sine(1_000f, rate), spectrum)
            val strongest = spectrum.indices.maxBy { spectrum[it] }
            assertEquals(1_000f, strongest * rate.toFloat() / Spectrum.SIZE, 25f)

            val edges = Spectrum.edges(rate, VisualizerLevels.BARS)
            val levels = VisualizerLevels()
            levels.step(33f, spectrum, edges, 0.7f, 0.7f)
            val bar = levels.bars.indices.maxBy { levels.bars[it] }
            assertTrue(strongest in edges[bar] until edges[bar + 1], "bar $bar at $rate Hz")
        }
    }

    @Test
    fun `bar edges climb and stay inside the spectrum, even for a low sample rate`() {
        for (rate in listOf(22_050, 44_100, 48_000)) {
            val edges = Spectrum.edges(rate, VisualizerLevels.BARS)
            assertEquals(VisualizerLevels.BARS + 1, edges.size)
            assertTrue(edges.toList().zipWithNext().all { (a, b) -> a <= b })
            assertTrue(edges.last() <= Spectrum.SIZE / 2)
        }
    }

    @Test
    fun `everything returns to rest once the sound stops`() {
        val levels = VisualizerLevels()
        val edges = Spectrum.edges(44_100, VisualizerLevels.BARS)
        levels.step(33f, FloatArray(Spectrum.SIZE / 2) { -20f }, edges, 0.5f, 0.5f)
        assertTrue(!levels.resting)
        repeat(300) { levels.step(33f, null, edges, 0f, 0f) }
        assertTrue(levels.resting)
    }

    @Test
    fun `the level meter puts each mark at its place and reaches the red on a strong beat`() {
        assertEquals(0f, VisualizerLevels.vuPosition(-60f))
        assertEquals(0.5f, VisualizerLevels.vuPosition(-10f))
        assertEquals(0.8f, VisualizerLevels.vuPosition(0f))
        assertEquals(1f, VisualizerLevels.vuPosition(20f))

        val levels = VisualizerLevels()
        val edges = Spectrum.edges(44_100, VisualizerLevels.BARS)
        repeat(20) { levels.step(33f, FloatArray(Spectrum.SIZE / 2) { -20f }, edges, 0.3f, 0.3f) }
        assertTrue(levels.meter(levels.vu[0]) > 0.9f)
    }
}
