package com.castlebattle.time.game

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Fully offline procedural SFX synthesizer replacing Web Audio API.
 */
object SoundManager {
    private const val SAMPLE_RATE = 22050
    private val scope = CoroutineScope(Dispatchers.Default)
    @Volatile
    var muted: Boolean = false

    fun click() = playTone(520f, 340f, 0.055f, 0.22f)
    fun dispatch() = playTone(280f, 440f, 0.08f, 0.18f)
    fun upgrade() = playChord(listOf(440f, 554f, 659f), 0.22f, 0.20f)
    fun laser() = playTone(980f, 260f, 0.09f, 0.14f)
    fun capture() = playChord(listOf(330f, 440f, 523f, 659f), 0.28f, 0.24f)
    fun countdown(finalGo: Boolean) =
        if (finalGo) playChord(listOf(523f, 659f, 784f), 0.35f, 0.28f)
        else playTone(440f, 440f, 0.14f, 0.22f)
    fun victory() = playChord(listOf(392f, 523f, 659f, 784f), 0.65f, 0.28f)
    fun defeat() = playTone(240f, 110f, 0.55f, 0.25f)

    private fun playTone(freqStart: Float, freqEnd: Float, durationSec: Float, volume: Float) {
        if (muted) return
        scope.launch {
            val count = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
            val samples = ShortArray(count)
            var phase = 0.0
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val freq = freqStart + (freqEnd - freqStart) * t
                val env = exp(-t * 4.5f) * (1f - t * 0.2f)
                phase += 2.0 * PI * freq / SAMPLE_RATE
                val v = sin(phase) * env * volume
                samples[i] = (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            writePcm(samples)
        }
    }

    private fun playChord(freqs: List<Float>, durationSec: Float, volume: Float) {
        if (muted) return
        scope.launch {
            val count = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
            val samples = ShortArray(count)
            for (i in 0 until count) {
                val t = i.toFloat() / count
                val env = exp(-t * 3.2f)
                var sum = 0.0
                for (f in freqs) {
                    sum += sin(2.0 * PI * f * i / SAMPLE_RATE)
                }
                val v = (sum / freqs.size) * env * volume
                samples[i] = (v * Short.MAX_VALUE).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
            writePcm(samples)
        }
    }

    private fun writePcm(samples: ShortArray) {
        try {
            val bytes = samples.size * 2
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep((samples.size * 1000L / SAMPLE_RATE) + 40L)
            track.stop()
            track.release()
        } catch (_: Exception) {
        }
    }
}
