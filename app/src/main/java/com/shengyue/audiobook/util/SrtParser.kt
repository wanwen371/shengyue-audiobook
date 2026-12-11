package com.shengyue.audiobook.util

data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

/** Parser for the SRT subtitle format used by the original app's "Show subtitles" feature. */
object SrtParser {
    // 允许 `-->` 前后无空格/多空格，毫秒分隔符兼容 , 和 .
    private val timeRegex = Regex("""(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})""")
    private val htmlTagRegex = Regex("""<[^>]*>""")
    // 收尾的 `}` 必须转义。Android 的 ICU 正则引擎不接受裸 `}`（JDK 的 java.util.regex
    // 会宽容放行，所以单元测试全绿、真机却在类初始化时抛 PatternSyntaxException，
    // 表现为打开播放页直接 ExceptionInInitializerError 崩溃）。
    private val assTagRegex = Regex("""\{[^}]*\}""")
    private val indexLineRegex = Regex("""^\s*\d+\s*$""")

    fun parse(content: String): List<SubtitleCue> {
        val normalized = content.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF")
        val lines = normalized.split('\n')
        val cues = mutableListOf<SubtitleCue>()
        var index = 0
        while (index < lines.size) {
            val match = timeRegex.find(lines[index])
            if (match == null) {
                index++
                continue
            }
            val g = match.groupValues
            val start = toMs(g[1], g[2], g[3], g[4])
            val end = toMs(g[5], g[6], g[7], g[8])

            // 逐行收集正文：遇到空行、下一条时间轴，或「序号行 + 下一段时间轴」时结束。
            // 最后一种情况是为了容忍缺少空行分隔的 SRT（老工具导出很常见）。
            val textLines = mutableListOf<String>()
            var cursor = index + 1
            while (cursor < lines.size) {
                val line = lines[cursor]
                if (line.isBlank()) break
                if (timeRegex.containsMatchIn(line)) break
                if (indexLineRegex.matches(line) &&
                    cursor + 1 < lines.size &&
                    timeRegex.containsMatchIn(lines[cursor + 1])
                ) {
                    break
                }
                textLines += line
                cursor++
            }
            val text = cleanText(textLines.joinToString("\n"))
            if (text.isNotEmpty()) {
                cues += SubtitleCue(start, end.coerceAtLeast(start), text)
            }
            index = if (cursor > index) cursor else index + 1
        }
        // 排序后即使文件里的时间轴是倒序的，cueAt 也能正常工作
        return cues.sortedBy { it.startMs }
    }

    /**
     * 取当前时刻的字幕。区间是闭区间（`start..end`），交界处不闪断。
     * 字幕重叠时返回「开始得更早」的那条：它才是这一段的主字幕，
     * 后一条通常是同句的补充（音效说明等），换掉会让上一条提前消失。
     */
    fun cueAt(cues: List<SubtitleCue>, positionMs: Long): SubtitleCue? =
        cues.firstOrNull { positionMs >= it.startMs && positionMs <= it.endMs }

    private fun cleanText(raw: String): String {
        var text = raw.replace(assTagRegex, "")       // 去掉 {\an8}、{\i1} 这类 ASS 样式
        text = text.replace(htmlTagRegex, "")          // 去掉 <i>、<font color=...> 这类 HTML 标签
        text = text
            .replace("&nbsp;", " ")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
        return text.lines().joinToString("\n") { it.trim() }.trim()
    }

    private fun toMs(h: String, m: String, s: String, ms: String): Long {
        // SRT 的毫秒位可能是 1~3 位：`,5` 视为 500ms，`,05` 视为 50ms
        val millis = ms.padEnd(3, '0').take(3).toLongOrNull() ?: 0
        return ((h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000 + millis
    }
}
