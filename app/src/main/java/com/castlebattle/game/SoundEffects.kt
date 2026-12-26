package com.castlebattle.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Lightweight programmatic sound effects (no external audio files).
 */
class SoundEffects {
    @Volatile
    var muted: Boolean = false

    private val sampleRate = 22050
    private val audioAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    fun playSpawn() = playToneAsync(freqStart = 390f, freqEnd = 590f, durationMs = 75, gain = 0.2f)
    fun playSwordHit() = playNoiseBurstAsync(durationMs = 45, gain = 0.12f, freqHint = 900f)
    fun playArrowFire() = playToneAsync(freqStart = 680f, freqEnd = 280f, durationMs = 55, gain = 0.12f)
    fun playCastleHit() = playToneAsync(freqStart = 145f, freqEnd = 65f, durationMs = 110, gain = 0.24f)
    fun playCountdownTick() = playToneAsync(freqStart = 520f, freqEnd = 520f, durationMs = 95, gain = 0.22f)
    fun playGo() = playToneAsync(freqStart = 523f, freqEnd = 784f, durationMs = 200, gain = 0.25f)

    fun playVictory() {
        if (muted) return
        Thread {
            playToneBlocking(523f, 523f, 110, 0.22f)
            playToneBlocking(659f, 659f, 110, 0.22f)
            playToneBlocking(784f, 1046f, 240, 0.25f)
        }.start()
    }

    fun playDefeat() {
        if (muted) return
        Thread {
            playToneBlocking(392f, 349f, 140, 0.2f)
            playToneBlocking(311f, 220f, 260, 0.22f)
        }.start()
    }

    private fun playToneAsync(freqStart: Float, freqEnd: Float, durationMs: Int, gain: Float) {
        if (muted) return
        Thread { playToneBlocking(freqStart, freqEnd, durationMs, gain) }.start()
    }

    private fun playNoiseBurstAsync(durationMs: Int, gain: Float, freqHint: Float) {
        if (muted) return
        Thread {
            try {
                val samples = (sampleRate * durationMs) / 1000
                val buffer = ShortArray(samples)
                var phase = 0.0
                for (i in 0 until samples) {
                    val env = 1f - (i.toFloat() / samples)
                    phase += 2.0 * PI * freqHint / sampleRate
                    val v = (Random.nextFloat() * 2f - 1f) * 0.55f + sin(phase).toFloat() * 0.45f
                    buffer[i] = (v * env * env * gain * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
                }
                writePcm(buffer)
            } catch (_: Exception) {
            }
        }.start()
    }

    private fun playToneBlocking(freqStart: Float, freqEnd: Float, durationMs: Int, gain: Float) {
        if (muted) return
        try {
            val samples = (sampleRate * durationMs) / 1000
            val buffer = ShortArray(samples)
            var phase = 0.0
            for (i in 0 until samples) {
                val t = i.toFloat() / samples
                val freq = freqStart + (freqEnd - freqStart) * t
                val env = when {
                    t < 0.08f -> t / 0.08f
                    else -> 1f - ((t - 0.08f) / 0.92f)
                }
                phase += 2.0 * PI * freq / sampleRate
                buffer[i] = (sin(phase) * env * gain * Short.MAX_VALUE).toInt().coerceIn(-32768, 32767).toShort()
            }
            writePcm(buffer)
        } catch (_: Exception) {
        }
    }

    private fun writePcm(buffer: ShortArray) {
        val byteSize = buffer.size * 2
        val track = AudioTrack.Builder()
            .setAudioAttributes(audioAttrs)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(byteSize.coerceAtLeast(1024))
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(buffer, 0, buffer.size)
        track.play()
        Thread.sleep((buffer.size * 1000L) / sampleRate + 25L)
        track.stop()
        track.release()
    }
}
