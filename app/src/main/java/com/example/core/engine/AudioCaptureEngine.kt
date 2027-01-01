package com.example.core.engine

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.core.model.AudioLevelFrame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

data class CapturedUtterance(
    val pcm16k: FloatArray,
    val startMs: Long,
    val endMs: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CapturedUtterance) return false
        return startMs == other.startMs && endMs == other.endMs && pcm16k.contentEquals(other.pcm16k)
    }

    override fun hashCode(): Int {
        var result = pcm16k.contentHashCode()
        result = 31 * result + startMs.hashCode()
        result = 31 * result + endMs.hashCode()
        return result
    }
}

interface AudioCaptureEngine {
    val isCapturing: StateFlow<Boolean>
    val audioLevel: StateFlow<AudioLevelFrame>
    val utterances: SharedFlow<CapturedUtterance>

    fun startCapture(scope: CoroutineScope, vadSilenceMs: Long = 600L): Result<Unit>
    fun stopCapture()
}

/**
 * 16 kHz mono PCM capture with bounded ring/utterance buffers and energy-based
 * pause segmentation so sentence-level chunks are passed to VAD/TinyLID/TinyASR.
 */
class AndroidAudioRecordEngine : AudioCaptureEngine {
    companion object {
        const val SAMPLE_RATE = 16_000
        private const val CHUNK_SAMPLES = 1600 // 100 ms
        private const val MAX_UTTERANCE_SAMPLES = SAMPLE_RATE * 25 // Bounded 25s buffer
        private const val MIN_UTTERANCE_SAMPLES = SAMPLE_RATE / 4 // 250 ms
        private const val SPEECH_RMS_THRESHOLD = 0.018f
    }

    private val _isCapturing = MutableStateFlow(false)
    override val isCapturing: StateFlow<Boolean> = _isCapturing.asStateFlow()

    private val _audioLevel = MutableStateFlow(AudioLevelFrame())
    override val audioLevel: StateFlow<AudioLevelFrame> = _audioLevel.asStateFlow()

    private val _utterances = MutableSharedFlow<CapturedUtterance>(extraBufferCapacity = 16)
    override val utterances: SharedFlow<CapturedUtterance> = _utterances.asSharedFlow()

    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null

    private val utteranceBuffer = FloatArray(MAX_UTTERANCE_SAMPLES)
    private var bufferLen = 0
    private var inSpeech = false
    private var silenceElapsedMs = 0L
    private var sessionStartMs = 0L
    private var utteranceStartMs = 0L

    @SuppressLint("MissingPermission")
    override fun startCapture(scope: CoroutineScope, vadSilenceMs: Long): Result<Unit> {
        if (_isCapturing.value) return Result.success(Unit)
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            return Result.failure(IllegalStateException("AudioRecord unavailable on this device"))
        }

        val record = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                max(minBuf * 2, CHUNK_SAMPLES * 4)
            )
        } catch (se: SecurityException) {
            return Result.failure(se)
        }

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            return Result.failure(IllegalStateException("Microphone initialization failed"))
        }

        audioRecord = record
        bufferLen = 0
        inSpeech = false
        silenceElapsedMs = 0L
        sessionStartMs = System.currentTimeMillis()
        utteranceStartMs = 0L
        _isCapturing.value = true

        captureJob = scope.launch(Dispatchers.IO) {
            val shortChunk = ShortArray(CHUNK_SAMPLES)
            val floatChunk = FloatArray(CHUNK_SAMPLES)
            try {
                record.startRecording()
                while (isActive && _isCapturing.value) {
                    val read = record.read(shortChunk, 0, shortChunk.size)
                    if (read <= 0) continue

                    var sumSq = 0.0
                    var peak = 0f
                    for (i in 0 until read) {
                        val s = shortChunk[i] / 32768f
                        floatChunk[i] = s
                        sumSq += (s * s).toDouble()
                        val a = abs(s)
                        if (a > peak) peak = a
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    val nowMs = System.currentTimeMillis() - sessionStartMs
                    val chunkMs = (read * 1000L) / SAMPLE_RATE
                    val active = rms >= SPEECH_RMS_THRESHOLD

                    _audioLevel.value = AudioLevelFrame(
                        rms = rms,
                        peak = peak,
                        isSpeechActive = active || inSpeech,
                        elapsedMs = nowMs
                    )

                    if (active) {
                        if (!inSpeech) {
                            inSpeech = true
                            utteranceStartMs = max(0L, nowMs - chunkMs)
                        }
                        silenceElapsedMs = 0L
                        appendBounded(floatChunk, read)
                        if (bufferLen >= MAX_UTTERANCE_SAMPLES) {
                            flushUtterance(nowMs)
                        }
                    } else if (inSpeech) {
                        appendBounded(floatChunk, read)
                        silenceElapsedMs += chunkMs
                        if (silenceElapsedMs >= vadSilenceMs) {
                            flushUtterance(nowMs)
                        }
                    }
                }
            } finally {
                val endMs = System.currentTimeMillis() - sessionStartMs
                if (bufferLen >= MIN_UTTERANCE_SAMPLES) {
                    flushUtterance(endMs)
                } else {
                    bufferLen = 0
                }
                runCatching { record.stop() }
                record.release()
                audioRecord = null
                _isCapturing.value = false
                _audioLevel.value = AudioLevelFrame()
            }
        }
        return Result.success(Unit)
    }

    private fun appendBounded(chunk: FloatArray, count: Int) {
        val available = MAX_UTTERANCE_SAMPLES - bufferLen
        val toCopy = minOf(count, available)
        if (toCopy > 0) {
            System.arraycopy(chunk, 0, utteranceBuffer, bufferLen, toCopy)
            bufferLen += toCopy
        }
    }

    private fun flushUtterance(endMs: Long) {
        if (bufferLen >= MIN_UTTERANCE_SAMPLES) {
            val copy = utteranceBuffer.copyOf(bufferLen)
            _utterances.tryEmit(
                CapturedUtterance(
                    pcm16k = copy,
                    startMs = utteranceStartMs,
                    endMs = max(utteranceStartMs + 250L, endMs)
                )
            )
        }
        bufferLen = 0
        inSpeech = false
        silenceElapsedMs = 0L
    }

    override fun stopCapture() {
        _isCapturing.value = false
        captureJob?.cancel()
        captureJob = null
    }
}
