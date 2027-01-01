package com.example.export

import com.example.core.model.TranscriptSegment
import java.util.Locale

object TranscriptExporter {

    fun toPlainText(
        segments: List<TranscriptSegment>,
        includeTranslations: Boolean = true,
        includeTimestamps: Boolean = true
    ): String {
        if (segments.isEmpty()) return ""
        return buildString {
            segments.forEachIndexed { index, seg ->
                if (index > 0) append("\n\n")
                if (includeTimestamps) {
                    append('[')
                    append(formatDisplayTimestamp(seg.startMs))
                    append(" -> ")
                    append(formatDisplayTimestamp(seg.endMs))
                    append("] (")
                    append(seg.detectedLanguageCode.uppercase(Locale.US))
                    append(")\n")
                }
                append(seg.originalText.trim())
                if (includeTranslations && seg.translatedText.isNotBlank()) {
                    append("\n-> [")
                    append(seg.targetLanguageCode.uppercase(Locale.US))
                    append("] ")
                    append(seg.translatedText.trim())
                }
            }
        }
    }

    fun toSrt(
        segments: List<TranscriptSegment>,
        includeTranslations: Boolean = true
    ): String {
        if (segments.isEmpty()) return ""
        return buildString {
            segments.forEachIndexed { index, seg ->
                val start = seg.startMs.coerceAtLeast(0L)
                val end = seg.endMs.coerceAtLeast(start + 500L)
                append(index + 1)
                append('\n')
                append(formatSrtTimestamp(start))
                append(" --> ")
                append(formatSrtTimestamp(end))
                append('\n')
                append(seg.originalText.trim())
                if (includeTranslations && seg.translatedText.isNotBlank()) {
                    append('\n')
                    append(seg.translatedText.trim())
                }
                append("\n\n")
            }
        }
    }

    fun formatSrtTimestamp(millis: Long): String {
        val safe = millis.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val ms = safe % 1_000L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, ms)
    }

    fun formatDisplayTimestamp(millis: Long): String {
        val safe = millis.coerceAtLeast(0L)
        val minutes = safe / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val tenths = (safe % 1_000L) / 100L
        return String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
    }
}
