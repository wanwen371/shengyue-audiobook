package com.shengyue.audiobook.util

data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

/** Parser for the SRT subtitle format used by the original app's "Show subtitles" feature. */
object SrtParser {
    private val timeRegex = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")

    fun parse(content: String): List<SubtitleCue> {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF")
        val blocks = normalized.split(Regex("\n{2,}"))
        val cues = mutableListOf<SubtitleCue>()
        for (block in blocks) {
            val lines = block.trim().lines()
            if (lines.isEmpty()) continue
            val timeLineIndex = lines.indexOfFirst { timeRegex.containsMatchIn(it) }
            if (timeLineIndex < 0) continue
            val match = timeRegex.find(lines[timeLineIndex]) ?: continue
            val g = match.groupValues
            val start = toMs(g[1], g[2], g[3], g[4])
            val end = toMs(g[5], g[6], g[7], g[8])
            val text = lines.drop(timeLineIndex + 1).joinToString("\n").trim()
            if (text.isNotEmpty()) cues += SubtitleCue(start, end, text)
        }
        return cues.sortedBy { it.startMs }
    }

    fun cueAt(cues: List<SubtitleCue>, positionMs: Long): SubtitleCue? =
        cues.firstOrNull { positionMs in it.startMs..it.endMs }

    private fun toMs(h: String, m: String, s: String, ms: String): Long {
        val millis = ms.padEnd(3, '0').take(3).toLongOrNull() ?: 0
        return ((h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000 + millis
    }
}
