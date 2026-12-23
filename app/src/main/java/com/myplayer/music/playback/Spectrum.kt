package com.myplayer.music.playback

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*

/** Short history of decoded audio, so the visualiser can read what is being heard now. */
class Spectrum {
    private val ring = FloatArray(1 shl 17)
    private var written = 0L
    private var channels = 2
    private var rate = 44100
    @Volatile var baseMs = 0L

    @Synchronized fun reset(sampleRate: Int, channelCount: Int) {
        rate = sampleRate
        channels = max(1, channelCount)
        written = 0
    }

    @Synchronized fun write(buffer: ByteBuffer) {
        val data = buffer.duplicate().order(ByteOrder.nativeOrder())
        while (data.remaining() >= channels * 2) {
            var sum = 0f
            repeat(channels) { sum += data.short / 32768f }
            ring[(written++ % ring.size).toInt()] = sum / channels
        }
    }

    /** Levels 0..1 at log-spaced frequencies, bass first (Goertzel). */
    @Synchronized fun levels(positionMs: Long, out: FloatArray) {
        val n = 1024
        val end = ((positionMs - baseMs) * rate / 1000)
            .coerceIn(max(0L, written - ring.size + n), written)
        for (band in out.indices) {
            val position = band / (out.size - 1f)
            val coefficient = 2 * cos(2 * PI * 60.0 * 200.0.pow(position.toDouble()) / rate)
            var a = 0.0
            var b = 0.0
            for (i in 0 until n) {
                val index = end - n + i
                val sample = if (index < 0) 0f else ring[(index % ring.size).toInt()]
                val next = sample * (0.5 - 0.5 * cos(2 * PI * i / n)) + coefficient * a - b
                b = a
                a = next
            }
            val amplitude = sqrt(max(0.0, a * a + b * b - coefficient * a * b)) * 4 / n
            val db = 20 * log10(amplitude + 1e-9) + 15 * position
            out[band] = ((db + 55) / 45).toFloat().coerceIn(0f, 1f)
        }
    }
}
