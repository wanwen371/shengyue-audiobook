package com.shengyue.audiobook.util

import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class CueChapter(val title: String, val startMs: Long)
data class CueTrack(val fileName: String?, val title: String, val startMs: Long)

/**
 * Minimal but tolerant CUE-sheet parser covering the common audiobook layout:
 * one FILE with many TRACKs, or several FILEs with one TRACK each.
 */
object CueParser {
    // FILE 的文件名可能带引号（含空格）或不带引号，文件类型（MP3/WAVE）可省略
    private val fileRegex = Regex("""(?i)^\s*FILE\s+(?:"([^"]*)"|(\S+))(?:\s+\S+)?\s*$""")
    // TRACK 01 AUDIO / TRACK 01 —— 类型不是必须的
    private val trackRegex = Regex("""(?i)^\s*TRACK\s+\d+(?:\s+\S+)?\s*$""")
    private val titleRegex = Regex("""(?i)^\s*TITLE\s+"?([^"]*)"?\s*$""")
    // INDEX 01 mm:ss:ff，ff 是 1/75 秒的帧号
    private val indexRegex = Regex("""(?i)^\s*INDEX\s+0*1\s+(\d+):(\d{1,2}):(\d{1,3})\s*$""")

    fun parse(text: String): List<CueTrack> {
        val tracks = mutableListOf<CueTrack>()
        var currentFile: String? = null
        var currentTitle: String? = null
        var currentStart: Long? = null
        var inTrack = false
        var lastStart = 0L

        fun flush() {
            if (inTrack) {
                // 缺 INDEX 01 的 TRACK 沿用它之前的起点，
                // 否则多个缺失项会一起被锚到 0ms，章节列表整段失效
                val start = currentStart ?: lastStart
                lastStart = start
                tracks += CueTrack(
                    fileName = currentFile,
                    title = currentTitle?.takeIf { it.isNotBlank() } ?: "Track ${tracks.size + 1}",
                    startMs = start,
                )
            }
            currentTitle = null
            currentStart = null
            inTrack = false
        }

        text.removePrefix("\uFEFF").lineSequence().forEach { raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEach

            val fileMatch = fileRegex.find(line)
            if (fileMatch != null) {
                flush()
                currentFile = fileMatch.groupValues[1].ifBlank { fileMatch.groupValues[2] }.trim()
                lastStart = 0L
                return@forEach
            }
            if (trackRegex.matches(line)) {
                flush()
                inTrack = true
                return@forEach
            }
            // 专辑级 TITLE 出现在第一条 TRACK 之前，不能当成第一集的章节名
            if (!inTrack) return@forEach

            val titleMatch = titleRegex.find(line)
            if (titleMatch != null) {
                if (titleMatch.groupValues[1].isNotBlank()) currentTitle = titleMatch.groupValues[1].trim()
                return@forEach
            }
            val indexMatch = indexRegex.find(line)
            if (indexMatch != null) {
                val minutes = indexMatch.groupValues[1].toLongOrNull() ?: 0
                val seconds = indexMatch.groupValues[2].toLongOrNull() ?: 0
                val frames = indexMatch.groupValues[3].toLongOrNull() ?: 0
                currentStart = ((minutes * 60 + seconds) * 1000) + (frames * 1000 / 75)
            }
        }
        flush()
        return tracks
    }

    /** Group CUE tracks into per-file chapter lists using fuzzy file-name matching. */
    fun chaptersByFile(cueText: String, fileNames: List<String>): Map<Int, List<CueChapter>> {
        val tracks = parse(cueText)
        val result = LinkedHashMap<Int, MutableList<CueChapter>>()
        var lastIndex = 0
        tracks.forEach { track ->
            val matchedIndex = track.fileName?.let { matchFileIndex(it, fileNames) } ?: lastIndex
            lastIndex = matchedIndex
            result.getOrPut(matchedIndex) { mutableListOf() } += CueChapter(track.title, track.startMs)
        }
        return result
    }

    /**
     * CUE 的 FILE 名常常带相对路径（`../audio/part1.mp3`、`cd1\part1.mp3`），
     * 而 SAF 给到的只是显示名。先比完整文件名，再比去扩展名的文件名，
     * 不再用 contains（`1.mp3` 会误命中 `11.mp3`）。
     */
    private fun matchFileIndex(cueFile: String, fileNames: List<String>): Int {
        val target = basename(cueFile)
        if (target.isEmpty()) return 0
        fileNames.forEachIndexed { index, name ->
            if (basename(name).equals(target, ignoreCase = true)) return index
        }
        val targetStem = target.substringBeforeLast('.', target)
        fileNames.forEachIndexed { index, name ->
            val base = basename(name)
            if (base.substringBeforeLast('.', base).equals(targetStem, ignoreCase = true)) return index
        }
        return 0
    }

    private fun basename(path: String): String =
        path.trim().trim('"').replace('\\', '/').substringAfterLast('/')

    /**
     * CUE 的常见编码是 UTF-8（可能带 BOM）或 GBK/GB18030。
     * 调用方若直接 `bufferedReader()` 会一律按 UTF-8 解码，GBK 的中文标题会变乱码，
     * 所以在读取字节后先过这里。
     */
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        // 没有 BOM：先严格按 UTF-8 解，失败再回退 GB18030（GBK 的超集）
        val utf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        }.getOrNull()
        if (utf8 != null) return utf8
        return runCatching { String(bytes, Charset.forName("GB18030")) }
            .getOrDefault(String(bytes, Charsets.UTF_8))
    }
}
