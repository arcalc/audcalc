package com.arcalc.audcalc.player

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.arcalc.audcalc.model.NatureSoundType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Generates strictly non-musical ambient nature sounds (Rain, Wind, Birds, Night Crickets)
 * using procedural audio synthesis on a low-volume AudioTrack loop.
 */
class NatureSoundEngine(private val scope: CoroutineScope) {
    private var job: Job? = null
    @Volatile private var currentType: NatureSoundType = NatureSoundType.OFF
    @Volatile private var currentVolume: Float = 0.35f

    fun update(type: NatureSoundType, volume: Float) {
        currentVolume = volume.coerceIn(0f, 1f)
        if (type == currentType && job?.isActive == true) return
        currentType = type
        job?.cancel()
        if (type == NatureSoundType.OFF) return

        job = scope.launch(Dispatchers.Default) {
            val sr = 22050
            val bufSamples = sr / 2
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(bufSamples * 2)

            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            val pcm = ShortArray(bufSamples)
            var lp = 0f
            var phase = 0.0
            val rng = Random(42)
            runCatching {
                track.play()
                while (isActive && currentType != NatureSoundType.OFF) {
                    val vol = currentVolume * 0.25f
                    for (i in 0 until bufSamples) {
                        val w = rng.nextFloat() * 2f - 1f
                        val sample = when (currentType) {
                            NatureSoundType.RAIN -> {
                                lp = lp * 0.86f + w * 0.14f
                                lp * 0.9f + w * 0.12f
                            }
                            NatureSoundType.WIND -> {
                                phase += 2.0 * PI * 0.18 / sr
                                val gust = (0.55 + 0.45 * sin(phase)).toFloat()
                                lp = lp * 0.96f + w * 0.04f
                                lp * gust * 1.4f
                            }
                            NatureSoundType.BIRDS -> {
                                lp = lp * 0.92f + w * 0.08f
                                val chirpGate = if ((i % 9000) < 1200) sin(PI * (i % 1200) / 1200.0).toFloat() else 0f
                                phase += 2.0 * PI * (2400.0 + 450.0 * sin(i * 0.01)) / sr
                                lp * 0.35f + (sin(phase).toFloat() * chirpGate * 0.18f)
                            }
                            NatureSoundType.CRICKETS -> {
                                lp = lp * 0.94f + w * 0.06f
                                val pulse = if ((i % 7200) < 900) 1f else 0f
                                phase += 2.0 * PI * 4100.0 / sr
                                lp * 0.25f + (sin(phase).toFloat() * pulse * 0.14f)
                            }
                            NatureSoundType.OFF -> 0f
                        }
                        val v = (sample * vol * 32767f).toInt().coerceIn(-32767, 32767)
                        pcm[i] = v.toShort()
                    }
                    track.write(pcm, 0, pcm.size)
                }
            }
            runCatching {
                track.stop()
                track.release()
            }
        }
    }

    fun release() {
        currentType = NatureSoundType.OFF
        job?.cancel()
    }
}
