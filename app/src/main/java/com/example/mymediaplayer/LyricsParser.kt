package com.example.mymediaplayer

data class LyricLine(
    val timeMs: Long,
    val text: String
)

object LyricsParser {
    private val lineRegex = Regex("""\[(\d{2}):(\d{2})\.(\d{2,3})](.*)""")

    fun parse(lrcContent: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        lrcContent.lines().forEach { rawLine ->
            val match = lineRegex.find(rawLine.trim())
            if (match != null) {
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val millisPart = match.groupValues[3]
                val millis = if (millisPart.length == 2) {
                    (millisPart.toLongOrNull() ?: 0L) * 10L
                } else {
                    millisPart.toLongOrNull() ?: 0L
                }
                val totalTime = (minutes * 60_000L) + (seconds * 1_000L) + millis
                val text = match.groupValues[4].trim()
                if (text.isNotEmpty()) {
                    result.add(LyricLine(totalTime, text))
                }
            }
        }
        return result.sortedBy { it.timeMs }
    }

    fun getCurrentLineIndex(lyrics: List<LyricLine>, currentPositionMs: Long): Int {
        if (lyrics.isEmpty()) return -1
        var activeIndex = -1
        for (i in lyrics.indices) {
            if (currentPositionMs >= lyrics[i].timeMs) {
                activeIndex = i
            } else {
                break
            }
        }
        return activeIndex
    }
}
