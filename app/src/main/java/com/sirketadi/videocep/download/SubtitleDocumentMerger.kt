package com.sirketadi.videocep.download

import java.util.Locale
import kotlin.math.roundToLong

internal object SubtitleDocumentMerger {
    fun mergeWebVtt(documents: List<String>): String {
        val maps = documents.map(::timestampMap)
        val baseMap = maps.firstOrNull { it != null }
        val emittedBlocks = linkedSetOf<String>()

        documents.forEachIndexed { index, document ->
            val adjustmentSeconds = adjustmentSeconds(baseMap, maps[index])
            cueBlocks(document).forEach { block ->
                val adjusted = block.lineSequence().joinToString("\n") { line ->
                    adjustTimingLine(line, adjustmentSeconds)
                }.trim()
                if (adjusted.isNotBlank()) emittedBlocks += adjusted
            }
        }

        return buildString {
            append("WEBVTT\n\n")
            emittedBlocks.forEach { block ->
                append(block)
                append("\n\n")
            }
        }
    }

    private fun cueBlocks(document: String): List<String> {
        val normalized = document.removePrefix("\uFEFF").replace("\r\n", "\n")
        val body = if (normalized.lineSequence().firstOrNull()?.trim() == "WEBVTT") {
            val afterHeader = normalized.substringAfter("\n", "").trimStart()
            if (afterHeader.startsWith("X-TIMESTAMP-MAP", ignoreCase = true)) {
                afterHeader.substringAfter("\n\n", "")
            } else {
                afterHeader
            }
        } else {
            normalized
        }
        return body.split(Regex("\n[ \t]*\n"))
            .map(String::trim)
            .filter { block ->
                block.isNotBlank() &&
                    !block.startsWith("X-TIMESTAMP-MAP", ignoreCase = true) &&
                    !block.startsWith("STYLE", ignoreCase = true) &&
                    !block.startsWith("REGION", ignoreCase = true)
            }
    }

    private fun timestampMap(document: String): TimestampMap? {
        val match = TIMESTAMP_MAP.find(document) ?: return null
        return TimestampMap(
            localSeconds = parseTimestamp(match.groupValues[1]) ?: return null,
            mpegTs = match.groupValues[2].toLongOrNull() ?: return null
        )
    }

    private fun adjustmentSeconds(base: TimestampMap?, current: TimestampMap?): Double {
        if (base == null || current == null) return 0.0
        var ticks = current.mpegTs - base.mpegTs
        if (ticks < -MPEG_TS_HALF_WRAP) ticks += MPEG_TS_WRAP
        if (ticks > MPEG_TS_HALF_WRAP) ticks -= MPEG_TS_WRAP
        return ticks.toDouble() / MPEG_TS_CLOCK - (current.localSeconds - base.localSeconds)
    }

    private fun adjustTimingLine(line: String, adjustmentSeconds: Double): String {
        val match = TIMING_LINE.matchEntire(line) ?: return line
        val start = parseTimestamp(match.groupValues[2]) ?: return line
        val end = parseTimestamp(match.groupValues[4]) ?: return line
        return match.groupValues[1] +
            formatTimestamp(start + adjustmentSeconds) +
            match.groupValues[3] +
            formatTimestamp(end + adjustmentSeconds) +
            match.groupValues[5]
    }

    private fun parseTimestamp(value: String): Double? {
        val parts = value.split(':')
        return when (parts.size) {
            2 -> (parts[0].toDoubleOrNull() ?: return null) * 60 +
                (parts[1].toDoubleOrNull() ?: return null)
            3 -> (parts[0].toDoubleOrNull() ?: return null) * 3600 +
                (parts[1].toDoubleOrNull() ?: return null) * 60 +
                (parts[2].toDoubleOrNull() ?: return null)
            else -> null
        }
    }

    private fun formatTimestamp(seconds: Double): String {
        val totalMillis = (seconds.coerceAtLeast(0.0) * 1000).roundToLong()
        val hours = totalMillis / 3_600_000
        val minutes = totalMillis / 60_000 % 60
        val remainingSeconds = totalMillis / 1_000 % 60
        val millis = totalMillis % 1_000
        return String.format(
            Locale.US,
            "%02d:%02d:%02d.%03d",
            hours,
            minutes,
            remainingSeconds,
            millis
        )
    }

    private data class TimestampMap(
        val localSeconds: Double,
        val mpegTs: Long
    )

    private val TIMESTAMP_MAP = Regex(
        """X-TIMESTAMP-MAP\s*=\s*LOCAL:([^,\s]+)\s*,\s*MPEGTS:(\d+)""",
        RegexOption.IGNORE_CASE
    )
    private val TIMING_LINE = Regex(
        """^(\s*)(\d{2,}:\d{2}:\d{2}\.\d{3}|\d{2}:\d{2}\.\d{3})(\s+-->\s+)(\d{2,}:\d{2}:\d{2}\.\d{3}|\d{2}:\d{2}\.\d{3})(.*)$"""
    )
    private const val MPEG_TS_CLOCK = 90_000.0
    private const val MPEG_TS_WRAP = 8_589_934_592L
    private const val MPEG_TS_HALF_WRAP = 4_294_967_296L
}
