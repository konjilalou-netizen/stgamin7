package com.example.hardware

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import androidx.annotation.Keep

/**
 * Real low-latency Android AudioTrack sink invoked directly from `chiaki_jni.cpp` when
 * `libchiaki`'s `ChiakiAudioSink` delivers decoded 16-bit PCM audio frames (Opus -> PCM).
 *
 * Works across minSdk 24 through API 36 without requiring external native audio libraries,
 * and supports instant per-station mute/unmute plus clean hardware resource teardown.
 */
@Keep
class ChiakiAudioOutput {
    private val lock = Any()
    private var audioTrack: AudioTrack? = null
    @Volatile
    private var muted: Boolean = false
    @Volatile
    private var activeSampleRate: Int = 0
    @Volatile
    private var activeChannels: Int = 0

    val isConfigured: Boolean
        get() = activeSampleRate > 0 && activeChannels > 0

    /**
     * Called from JNI (`ChiakiAudioSink.settings_cb`) when the PS4/PS5 stream negotiates audio parameters.
     */
    @Keep
    fun configure(channels: Int, sampleRate: Int) {
        synchronized(lock) {
            releaseLocked()
            val safeChannels = if (channels <= 1) 1 else 2
            val safeRate = sampleRate.coerceIn(8000, 96000)
            val channelMask = if (safeChannels == 1) {
                AudioFormat.CHANNEL_OUT_MONO
            } else {
                AudioFormat.CHANNEL_OUT_STEREO
            }
            val minBuffer = AudioTrack.getMinBufferSize(
                safeRate,
                channelMask,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) {
                Log.e(TAG, "Invalid AudioTrack minBuffer=$minBuffer for ${safeRate}Hz/${safeChannels}ch")
                return
            }
            val bufferBytes = (minBuffer * 2).coerceAtLeast(4096)
            try {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
                val format = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(safeRate)
                    .setChannelMask(channelMask)
                    .build()
                val builder = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(bufferBytes)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                }
                val track = builder.build()
                track.setVolume(if (muted) 0f else 1f)
                track.play()
                audioTrack = track
                activeSampleRate = safeRate
                activeChannels = safeChannels
                Log.i(TAG, "Chiaki AudioTrack started: ${safeRate}Hz, ${safeChannels}ch, buf=${bufferBytes}B")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize Chiaki AudioTrack: ${e.message}")
                releaseLocked()
            }
        }
    }

    /**
     * Called from JNI (`ChiakiAudioSink.frame_cb`) with decoded interleaved PCM16 samples.
     */
    @Keep
    fun writePcm16(samples: ShortArray, sampleCount: Int) {
        if (sampleCount <= 0 || samples.isEmpty()) return
        val count = sampleCount.coerceAtMost(samples.size)
        synchronized(lock) {
            val track = audioTrack ?: return
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) return
            if (muted) return
            track.write(samples, 0, count, AudioTrack.WRITE_NON_BLOCKING)
        }
    }

    fun setMuted(isMuted: Boolean) {
        muted = isMuted
        synchronized(lock) {
            audioTrack?.setVolume(if (isMuted) 0f else 1f)
        }
    }

    fun release() {
        synchronized(lock) {
            releaseLocked()
        }
    }

    private fun releaseLocked() {
        audioTrack?.let { track ->
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
            } catch (_: Exception) {
            }
            try {
                track.release()
            } catch (_: Exception) {
            }
        }
        audioTrack = null
        activeSampleRate = 0
        activeChannels = 0
    }

    companion object {
        private const val TAG = "ChiakiAudioOutput"
    }
}
