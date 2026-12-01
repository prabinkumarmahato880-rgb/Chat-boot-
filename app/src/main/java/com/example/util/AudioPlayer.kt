package com.example.util

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class PcmAudioPlayer {
    @Volatile
    private var currentTrack: AudioTrack? = null

    suspend fun playPcm24kMono(
        pcmBytes: ByteArray,
        onFinished: () -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        stop()
        if (pcmBytes.isEmpty()) {
            onFinished()
            return@withContext
        }
        try {
            val sampleRate = 24000
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val bufferSize = maxOf(minBuf, pcmBytes.size)
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(bufferSize)
                .build()

            currentTrack = track
            track.write(pcmBytes, 0, pcmBytes.size)
            track.play()

            // Wait roughly for playback duration (~2 bytes per sample at 24kHz)
            val durationMs = (pcmBytes.size.toLong() * 1000L) / (sampleRate * 2L)
            kotlinx.coroutines.delay(durationMs + 250L)
        } catch (_: Exception) {
            // Playback cleanup handled in finally
        } finally {
            stop()
            onFinished()
        }
    }

    fun stop() {
        try {
            currentTrack?.let { track ->
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.stop()
                }
                track.release()
            }
        } catch (_: Exception) {
        } finally {
            currentTrack = null
        }
    }
}
