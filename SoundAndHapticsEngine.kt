package com.mikebear.hyperturbo

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin

class SoundAndHapticsEngine(private val context: Context) {

    private val scope = CoroutineScope(Dispatchers.Default)

    fun playPreset(preset: SoundPreset, enabled: Boolean = true) {
        if (!enabled) return
        vibratePulse(if (preset == SoundPreset.TURBINE_IGNITION) 45L else 22L)
        scope.launch {
            try {
                val sampleRate = 22050
                val numSamples = (sampleRate * (preset.durationMs / 1000.0)).toInt().coerceAtLeast(512)
                val samples = ShortArray(numSamples)
                for (i in 0 until numSamples) {
                    val progress = i.toDouble() / numSamples
                    val freq = preset.freqStart + (preset.freqEnd - preset.freqStart) * progress
                    val envelope = sin(PI * progress)
                    val wave = sin(2.0 * PI * freq * i / sampleRate)
                    samples[i] = (wave * envelope * Short.MAX_VALUE * 0.35).toInt().toShort()
                }

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(samples.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                Thread.sleep((preset.durationMs + 40).toLong())
                track.stop()
                track.release()
            } catch (_: Exception) {
                // Evita bloqueos si el hardware de audio está ocupado
            }
        }
    }

    private fun vibratePulse(durationMs: Long) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                manager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            if (vibrator.hasVibrator()) {
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (_: Exception) {
            // Ignora si el dispositivo no expone vibrador
        }
    }
}
