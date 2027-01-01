package com.example.core.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.min

/**
 * Decodes user-selected audio files (WAV/MP3/M4A/AAC/OGG/FLAC) into 16 kHz mono float PCM
 * suitable for TinyASR file recognition.
 */
object AudioDecoder {
    private const val TARGET_SAMPLE_RATE = 16_000
    private const val MAX_SAMPLES = TARGET_SAMPLE_RATE * 60 * 15 // Bound to 15 minutes max

    suspend fun decodeTo16kMonoFloat(context: Context, uri: Uri): Result<FloatArray> =
        withContext(Dispatchers.IO) {
            runCatching {
                val extractor = MediaExtractor()
                extractor.setDataSource(context, uri, null)
                try {
                    var audioTrack = -1
                    var format: MediaFormat? = null
                    for (i in 0 until extractor.trackCount) {
                        val f = extractor.getTrackFormat(i)
                        val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                        if (mime.startsWith("audio/")) {
                            audioTrack = i
                            format = f
                            break
                        }
                    }
                    require(audioTrack >= 0 && format != null) { "No audio track found in selected file." }
                    extractor.selectTrack(audioTrack)

                    val mime = format.getString(MediaFormat.KEY_MIME)!!
                    val sourceRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    } else 1

                    val codec = MediaCodec.createDecoderByType(mime)
                    codec.configure(format, null, null, 0)
                    codec.start()

                    val pcmBytesOut = ByteArrayOutputStream()
                    val bufferInfo = MediaCodec.BufferInfo()
                    var inputDone = false
                    var outputDone = false
                    var currentRate = sourceRate
                    var currentChannels = channels

                    try {
                        while (!outputDone) {
                            if (!inputDone) {
                                val inIdx = codec.dequeueInputBuffer(10_000)
                                if (inIdx >= 0) {
                                    val inBuf = codec.getInputBuffer(inIdx)!!
                                    val sampleSize = extractor.readSampleData(inBuf, 0)
                                    if (sampleSize < 0) {
                                        codec.queueInputBuffer(
                                            inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                        )
                                        inputDone = true
                                    } else {
                                        codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                        extractor.advance()
                                    }
                                }
                            }

                            val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                            when {
                                outIdx >= 0 -> {
                                    val outBuf = codec.getOutputBuffer(outIdx)!!
                                    if (bufferInfo.size > 0) {
                                        val chunk = ByteArray(bufferInfo.size)
                                        outBuf.position(bufferInfo.offset)
                                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                        outBuf.get(chunk)
                                        pcmBytesOut.write(chunk)
                                    }
                                    codec.releaseOutputBuffer(outIdx, false)
                                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                        outputDone = true
                                    }
                                    val approxSamples = pcmBytesOut.size() / (2 * maxOf(1, currentChannels))
                                    if (approxSamples * TARGET_SAMPLE_RATE / maxOf(1, currentRate) >= MAX_SAMPLES) {
                                        outputDone = true
                                    }
                                }
                                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                    val outFmt = codec.outputFormat
                                    if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                        currentRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                    }
                                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                        currentChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                    }
                                }
                            }
                        }
                    } finally {
                        runCatching { codec.stop() }
                        codec.release()
                    }

                    pcm16BytesTo16kMonoFloat(pcmBytesOut.toByteArray(), currentRate, currentChannels)
                } finally {
                    extractor.release()
                }
            }
        }

    fun pcm16BytesTo16kMonoFloat(bytes: ByteArray, sampleRate: Int, channels: Int): FloatArray {
        val ch = maxOf(1, channels)
        val totalFrames = bytes.size / (2 * ch)
        if (totalFrames == 0) return FloatArray(0)

        val sb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        val mono = FloatArray(totalFrames)
        for (i in 0 until totalFrames) {
            var acc = 0f
            for (c in 0 until ch) {
                acc += sb.get() / 32768f
            }
            mono[i] = acc / ch
        }

        if (sampleRate == TARGET_SAMPLE_RATE) {
            return if (mono.size > MAX_SAMPLES) mono.copyOf(MAX_SAMPLES) else mono
        }

        val ratio = sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        val outLen = min(MAX_SAMPLES, (mono.size / ratio).toInt())
        if (outLen <= 0) return FloatArray(0)
        val resampled = FloatArray(outLen)
        for (i in 0 until outLen) {
            val srcPos = i * ratio
            val idx0 = srcPos.toInt().coerceIn(0, mono.lastIndex)
            val idx1 = (idx0 + 1).coerceIn(0, mono.lastIndex)
            val frac = (srcPos - idx0).toFloat()
            resampled[i] = mono[idx0] * (1f - frac) + mono[idx1] * frac
        }
        return resampled
    }
}
