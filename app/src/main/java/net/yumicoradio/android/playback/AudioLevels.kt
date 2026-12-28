// SPDX-FileCopyrightText: 2026 Yumi Co. Radio
// SPDX-License-Identifier: GPL-3.0-or-later

package net.yumicoradio.android.playback

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * The last moments of the playing stream, read straight off the decoded audio for the visualisers.
 *
 * **Why not `android.media.audiofx.Visualizer`:** that API requires `RECORD_AUDIO`. A radio player
 * asking for the microphone would be a permission flag on F-Droid and an entirely reasonable reason
 * to distrust the app, for a decoration. Media3's [TeeAudioProcessor] sits inside our own playback
 * chain instead, sees the PCM we are already decoding, and needs no permission at all.
 *
 * `TeeAudioProcessor` rather than a hand-written `AudioProcessor`: it is Media3's own passthrough,
 * so the audio itself cannot be altered by a mistake here. The worst a bug in this file can do is
 * show a wrong number.
 *
 * Written from the playback thread and read from the UI's frame loop, without locks: a frame that
 * catches a few samples being replaced draws one slightly wrong bar for 33 ms.
 */
@UnstableApi
object AudioLevels {
    private const val FRAMES = 1 shl 16 // over a second, left and right interleaved
    private val ring = ShortArray(FRAMES * 2)

    @Volatile private var written = 0L
    @Volatile private var measurable = false
    @Volatile private var channelCount = 0

    @Volatile
    var sampleRate = 44_100
        private set

    /** True while a visualiser is on screen; otherwise the sound is not even copied. */
    @Volatile
    var watched = false

    /** The sink handed to [TeeAudioProcessor]. It only copies, and never retains the buffer. */
    val sink: TeeAudioProcessor.AudioBufferSink = object : TeeAudioProcessor.AudioBufferSink {

        override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
            this@AudioLevels.channelCount = channelCount
            sampleRate = sampleRateHz
            // Only 16-bit PCM is read. Anything else (a float pipeline, a passthrough bitstream)
            // leaves the display idle rather than showing misread bytes.
            measurable = encoding == C.ENCODING_PCM_16BIT
            written = 0L
        }

        override fun handleBuffer(buffer: ByteBuffer) {
            val channels = channelCount
            if (!watched || !measurable || channels <= 0) return
            val view = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            var at = written
            var i = 0
            while (i + channels <= view.limit()) {
                val slot = (at % FRAMES).toInt() * 2
                ring[slot] = view.get(i)
                ring[slot + 1] = view.get(if (channels > 1) i + 1 else i)
                at++
                i += channels
            }
            written = at
        }
    }

    /**
     * Follows the sound at the speed it is heard. The decoder delivers it in bursts and ahead of the
     * speaker, whose own buffer holds at least a quarter of a second: reading the newest samples
     * would show jerky bars that move before the beat.
     */
    class Reader {
        private var position = 0L
        val mono = FloatArray(Spectrum.SIZE)
        var left = 0f
            private set
        var right = 0f
            private set

        /** Moves on by [elapsed] milliseconds. False while there is nothing to read yet. */
        fun read(elapsed: Float): Boolean {
            val end = written
            val rate = sampleRate
            position += (elapsed * rate / 1000f).toLong()
            if (position > end || position < end - rate) position = end - rate * LAG_MS / 1000
            if (position < Spectrum.SIZE) return false
            var sumLeft = 0.0
            var sumRight = 0.0
            for (i in mono.indices) {
                val slot = ((position - mono.size + i) % FRAMES).toInt() * 2
                val l = ring[slot] / 32768f
                val r = ring[slot + 1] / 32768f
                mono[i] = (l + r) / 2
                sumLeft += l * l
                sumRight += r * r
            }
            left = sqrt(sumLeft / mono.size).toFloat()
            right = sqrt(sumRight / mono.size).toFloat()
            return true
        }
    }

    private const val LAG_MS = 300
}
