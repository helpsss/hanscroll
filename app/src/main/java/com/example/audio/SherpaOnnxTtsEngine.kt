package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Pure on-device Mandarin neural TTS engine powered by Sherpa-ONNX Piper VITS INT8.
 * Streams synthesized audio frames directly into Android AudioTrack with instant cancellation.
 */
class SherpaOnnxTtsEngine {

    private val lock = Any()
    private var loadedPackId: String? = null
    private var offlineTts: OfflineTts? = null
    private var sampleRateHz: Int = 22050
    private val cancelled = AtomicBoolean(false)
    @Volatile
    private var activeTrack: AudioTrack? = null

    fun ensureLoaded(pack: NeuralVoicePack, packDir: File): Boolean {
        synchronized(lock) {
            if (loadedPackId == pack.id && offlineTts != null) return true
            releaseLocked()

            val modelFile = File(packDir, pack.onnxFileName)
            val lexiconFile = File(packDir, "lexicon.txt")
            val tokensFile = File(packDir, "tokens.txt")
            if (!modelFile.isFile || !lexiconFile.isFile || !tokensFile.isFile) return false

            val ruleFsts = listOf("phone.fst", "date.fst", "number.fst")
                .map { File(packDir, it) }
                .filter { it.isFile }
                .joinToString(",") { it.absolutePath }

            return try {
                val vitsConfig = OfflineTtsVitsModelConfig(
                    model = modelFile.absolutePath,
                    lexicon = lexiconFile.absolutePath,
                    tokens = tokensFile.absolutePath
                )
                val modelConfig = OfflineTtsModelConfig(
                    vits = vitsConfig,
                    numThreads = 2,
                    debug = false,
                    provider = "cpu"
                )
                val config = OfflineTtsConfig(
                    model = modelConfig,
                    ruleFsts = ruleFsts
                )
                val engine = OfflineTts(assetManager = null, config = config)
                offlineTts = engine
                sampleRateHz = engine.sampleRate().coerceIn(8000, 48000)
                loadedPackId = pack.id
                true
            } catch (_: Throwable) {
                releaseLocked()
                false
            }
        }
    }

    /**
     * Synthesizes and plays [text] synchronously on Dispatchers.IO.
     * Returns true if playback completed naturally, false if cancelled or unavailable.
     */
    suspend fun speakBlocking(
        pack: NeuralVoicePack,
        packDir: File,
        text: String,
        speed: Float
    ): Boolean = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext true
        cancelled.set(false)
        if (!ensureLoaded(pack, packDir)) return@withContext false

        val tts = synchronized(lock) { offlineTts } ?: return@withContext false
        val rate = synchronized(lock) { sampleRateHz }

        val minBuf = AudioTrack.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)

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
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        activeTrack = track
        return@withContext try {
            track.play()
            val clampedSpeed = speed.coerceIn(0.55f, 1.8f)
            tts.generateWithCallback(
                text = text,
                sid = 0,
                speed = clampedSpeed
            ) { samples: FloatArray ->
                if (cancelled.get()) {
                    0
                } else {
                    if (samples.isNotEmpty()) {
                        val pcm = ShortArray(samples.size)
                        for (i in samples.indices) {
                            val clamped = samples[i].coerceIn(-1f, 1f)
                            pcm[i] = (clamped * 32767f).roundToInt().toShort()
                        }
                        if (!cancelled.get()) {
                            track.write(pcm, 0, pcm.size)
                        }
                    }
                    if (cancelled.get()) 0 else 1
                }
            }
            if (!cancelled.get()) {
                try {
                    track.stop()
                } catch (_: IllegalStateException) {
                }
            }
            !cancelled.get()
        } catch (_: Throwable) {
            false
        } finally {
            if (activeTrack === track) {
                activeTrack = null
            }
            try {
                track.release()
            } catch (_: Throwable) {
            }
        }
    }

    fun stopCurrentPlayback() {
        cancelled.set(true)
        val track = activeTrack
        if (track != null) {
            try {
                track.pause()
                track.flush()
                track.stop()
            } catch (_: Throwable) {
            }
        }
    }

    fun unloadIfMatches(packId: String) {
        stopCurrentPlayback()
        synchronized(lock) {
            if (loadedPackId == packId) {
                releaseLocked()
            }
        }
    }

    fun release() {
        stopCurrentPlayback()
        synchronized(lock) {
            releaseLocked()
        }
    }

    private fun releaseLocked() {
        try {
            offlineTts?.release()
        } catch (_: Throwable) {
        }
        offlineTts = null
        loadedPackId = null
    }
}
