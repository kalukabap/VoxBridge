package com.example

import com.example.core.engine.AudioDecoder
import com.example.core.model.InstalledModelPack
import com.example.core.model.SupportedLanguages
import com.example.core.model.TranscriptSegment
import com.example.engine.tinyasr.TinyAsrManifestRepository
import com.example.export.TranscriptExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class TinyAsrManifestAndExportTest {

    @Test
    fun `manifest parser respects tinyasr version ceiling and picks highest compatible version`() {
        val json = """
            [
              {"languages": ["en"], "model": "models/en_v9.tzf.gz", "version": 9},
              {"languages": ["en"], "model": "models/en_v10.tzf.gz", "version": 10},
              {"languages": ["en"], "model": "models/en_v12.tzf.gz", "version": 12},
              {"languages": ["hi", "mr", "ur"], "model": "models/hi-mr-ur.tzf.gz", "version": 10},
              {"languages": ["bn"], "model": "models/bn.tzf.gz", "version": 10},
              {"languages": ["ja"], "model": "models/ja.tzf.gz", "version": 10},
              {"languages": ["zh"], "model": "models/zh.tzf.gz", "version": 10}
            ]
        """.trimIndent()

        val repo = TinyAsrManifestRepository()
        val parsed = repo.parseModelsJson(json, maxSupportedVersion = 10)
        val speechOnly = parsed.filter { !it.isHelper }

        assertEquals(5, speechOnly.size)
        val enPack = speechOnly.first { "en" in it.languages }
        assertEquals(10, enPack.version)
        assertTrue(enPack.downloadUrl.endsWith("en_v10.tzf.gz"))
        assertFalse(speechOnly.any { it.version > 10 })
    }

    @Test
    fun `input and target languages derive independently with no 10 language cap`() {
        val repo = TinyAsrManifestRepository()
        val catalog = repo.defaultCatalog(maxSupportedVersion = 10)
        val customInstalled = listOf(
            InstalledModelPack(
                packId = "custom_ne",
                name = "Nepali Custom",
                languages = listOf("ne"),
                localFilePath = "/tmp/custom_ne.tzf",
                sizeBytes = 4096L,
                version = 10,
                sha256 = "abc",
                installedAtMillis = 1L,
                isHelper = false,
                helperRole = null,
                isValid = true
            )
        )

        val derivedInputs = SupportedLanguages.deriveInputLanguages(catalog, customInstalled)
        val inputCodes = derivedInputs.map { it.code }.toSet()
        assertTrue("Expected > 20 TinyASR input languages without cap, got ${inputCodes.size}", inputCodes.size > 20)
        assertTrue(listOf("bn", "zh", "ja", "hi", "ur", "mr", "en", "ne").all { it in inputCodes })

        val mlKitTargets = SupportedLanguages.deriveTargetLanguages(
            listOf("en", "zh", "bn", "ja", "hi", "ur", "mr", "es", "fr", "de", "ar", "ko", "sw", "tl")
        )
        val targetCodes = mlKitTargets.map { it.code }.toSet()
        assertEquals(14, targetCodes.size)
        assertTrue(listOf("zh", "bn", "ja", "hi", "ur", "mr", "en", "sw").all { it in targetCodes })
    }

    @Test
    fun `exporter preserves sequential multilingual segments into fixed chinese srt and txt`() {
        val segments = listOf(
            TranscriptSegment(
                id = "1",
                startMs = 0L,
                endMs = 1500L,
                detectedLanguageCode = "bn",
                languageConfidence = 0.91f,
                isLanguageUncertain = false,
                originalText = "কেমন আছেন",
                translatedText = "你好吗",
                targetLanguageCode = "zh"
            ),
            TranscriptSegment(
                id = "2",
                startMs = 1700L,
                endMs = 3400L,
                detectedLanguageCode = "hi",
                languageConfidence = 0.88f,
                isLanguageUncertain = false,
                originalText = "मैं ठीक हूँ",
                translatedText = "我很好",
                targetLanguageCode = "zh"
            ),
            TranscriptSegment(
                id = "3",
                startMs = 3600L,
                endMs = 5000L,
                detectedLanguageCode = "en",
                languageConfidence = 0.95f,
                isLanguageUncertain = false,
                originalText = "Thank you",
                translatedText = "谢谢",
                targetLanguageCode = "zh"
            )
        )

        val srt = TranscriptExporter.toSrt(segments, includeTranslations = true)
        assertTrue(srt.contains("00:00:00,000 --> 00:00:01,500"))
        assertTrue(srt.contains("কেমন আছেন\n你好吗"))
        assertTrue(srt.contains("मैं ठीक हूँ\n我很好"))
        assertTrue(srt.contains("Thank you\n谢谢"))

        val txt = TranscriptExporter.toPlainText(segments, includeTranslations = true, includeTimestamps = true)
        val bnIndex = txt.indexOf("你好吗")
        val hiIndex = txt.indexOf("我很好")
        val enIndex = txt.indexOf("谢谢")
        assertTrue(bnIndex in 0 until hiIndex)
        assertTrue(hiIndex < enIndex)
    }

    @Test
    fun `pcm16 stereo 32k downsamples to 16k mono float`() {
        val frames = 320 // 10 ms at 32 kHz
        val bb = ByteBuffer.allocate(frames * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until frames) {
            bb.putShort(16384) // left ~0.5
            bb.putShort(16384) // right ~0.5
        }
        val out = AudioDecoder.pcm16BytesTo16kMonoFloat(bb.array(), sampleRate = 32_000, channels = 2)
        assertEquals(160, out.size)
        assertTrue(out[10] in 0.48f..0.52f)
    }
}
