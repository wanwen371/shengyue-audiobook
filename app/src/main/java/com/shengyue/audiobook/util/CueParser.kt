package com.shengyue.audiobook.util

data class CueChapter(val title: String, val startMs: Long)
data class CueTrack(val fileName: String?, val title: String, val startMs: Long)

/**
 * Minimal but tolerant CUE-sheet parser covering the common audiobook layout:
 * one FILE with many TRACKs, or several FILEs with one TRACK each.
 */
object CueParser {
    private val fileRegex = Regex("""(?i)^\s*FILE\s+"?([^"]+)"?\s+\S+""")
    private val trackRegex = Regex("""(?i)^\s*TRACK\s+\d+\s+\S+""")
    private val titleRegex = Regex("""(?i)^\s*TITLE\s+"?([^"]*)"?\s*$""")
    private val indexRegex = Regex("""(?i)^\s*INDEX\s+0?1\s+(\d+):(\d+):(\d+)\s*$""")

    fun parse(text: String): List<CueTrack> {
        val tracks = mutableListOf<CueTrack>()
        var currentFile: String? = null
        var currentTitle: String? = null
        var currentStart: Long? = null
        var inTrack = false

        fun flush() {
            if (inTrack) {
                val start = currentStart ?: 0L
                tracks += CueTrack(currentFile, currentTitle?.takeIf { it.isNotBlank() } ?: "Track ${tracks.size + 1}", start)
            }
            currentTitle = null
            currentStart = null
            inTrack = false
        }

        text.lineSequence().forEach { raw ->
            val line = raw.trim()
            fileRegex.find(line)?.let { m ->
                flush()
                currentFile = m.groupValues[1]
            }
            if (trackRegex.matches(line)) {
                flush()
                inTrack = true
            }
            titleRegex.find(line)?.let { m ->
                if (m.groupValues[1].isNotBlank()) currentTitle = m.groupValues[1].trim()
            }
            indexRegex.find(line)?.let { m ->
                val minutes = m.groupValues[1].toLongOrNull() ?: 0
                val seconds = m.groupValues[2].toLongOrNull() ?: 0
                val frames = m.groupValues[3].toLongOrNull() ?: 0
                currentStart = ((minutes * 60 + seconds) * 1000) + (frames * 1000 / 75)
            }
        }
        flush()
        return tracks
    }

    /** Group CUE tracks into per-file chapter lists using fuzzy file-name matching. */
    fun chaptersByFile(cueText: String, fileNames: List<String>): Map<Int, List<CueChapter>> {
        val tracks = parse(cueText)
        val result = mutableMapOf<Int, MutableList<CueChapter>>()
        tracks.forEach { track ->
            val matchedIndex = fileNames.indexOfFirst { name ->
                val cueFile = track.fileName ?: return@indexOfFirst false
                name.equals(cueFile, ignoreCase = true) || name.contains(cueFile, ignoreCase = true) || cueFile.contains(name, ignoreCase = true)
            }.takeIf { it >= 0 } ?: 0
            result.getOrPut(matchedIndex) { mutableListOf() } += CueChapter(track.title, track.startMs)
        }
        return result
    }
}
