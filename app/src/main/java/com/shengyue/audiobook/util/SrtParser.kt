package com.shengyue.audiobook.util

data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)

/** Parser for the SRT subtitle format used by the original app's "Show subtitles" feature. */
object SrtParser {
    // 显式字符类，而不是 \d / \s：
    // Android 的 java.util.regex 由 ICU 实现，\d 等价于 Unicode 的 Nd 类——全角「０」、
    // 阿拉伯-印度数字都算数字，\s 还会额外匹配 NBSP 与全角空格；而桌面 JDK 上 \d 只匹配
    // [0-9]、\s 只匹配 ASCII 空白。同一条正则在单测（JVM）与真机（ICU）上解析结果不同，
    // 属于 docs/09 里 ICU 花括号崩溃的同类风险，只是表现更隐蔽：不崩，但结果两套。
    // 这里统一写成 [0-9]，空白集合显式列出（空格 / 制表 / NBSP / 全角空格），
    // 两端行为完全一致，并且比原来多容纳中文工具常导出的全角空格分隔。
    private const val NUM = "[0-9]"
    private const val WS = "[ \\t\\u00A0\\u3000\\uFEFF]"

    // 时间轴必须锚定行首（只允许前导空白）。不锚定的话 find() 会从非法时间轴中间截出
    // 一段合法子串：「100:00:00,000」会被读成「00:00:00,000」，100 小时的整轨字幕
    // 静默挪到 0 点；锚定后这类越界时间码整块跳过，不会给出错误时刻。
    // 小时段放宽到 1~3 位（部分工具导出的整轨字幕确实超过 99 小时），
    // 毫秒分隔符兼容 , 和 .，`-->` 前后允许无空格/多空格。
    private val timeRegex = Regex(
        "^${WS}*(${NUM}{1,3}):(${NUM}{2}):(${NUM}{2})[,.](${NUM}{1,3})" +
            "${WS}*-->${WS}*(${NUM}{1,3}):(${NUM}{2}):(${NUM}{2})[,.](${NUM}{1,3})",
    )
    private val htmlTagRegex = Regex("<[^>]*>")
    // 收尾的 `}` 必须转义。Android 的 ICU 正则引擎不接受裸 `}`（JDK 的 java.util.regex
    // 会宽容放行，所以单元测试全绿、真机却在类初始化时抛 PatternSyntaxException，
    // 表现为打开播放页直接 ExceptionInInitializerError 崩溃）。
    private val assTagRegex = Regex("""\{[^}]*\}""")
    private val indexLineRegex = Regex("^${WS}*${NUM}+${WS}*\$")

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
     * 直接从字节解析。
     *
     * 字幕文件与 .cue 一样存在编码问题：GBK/GB18030 与带 BOM 的 UTF-8/UTF-16 都很常见。
     * 调用方若用 `bufferedReader()` 会一律按 UTF-8 解，GBK 字幕整片变成乱码（不崩，但功能全废）。
     * 解码复用 [CueParser.decode] 的探测逻辑，避免两处各写一套、日后只修一处。
     */
    fun parse(bytes: ByteArray): List<SubtitleCue> = parse(CueParser.decode(bytes))

    /**
     * 取当前时刻的字幕。区间是闭区间（`start..end`），交界处不闪断。
     * 字幕重叠时返回「开始得更早」的那条：它才是这一段的主字幕，
     * 后一条通常是同句的补充（音效说明等），换掉会让上一条提前消失。
     *
     * 这里刻意保持线性扫描而不是二分：cue 允许重叠，二分只能定位「最后一条 start <= position」，
     * 再回溯挑「开始最早且覆盖 position」的那条，边界条件比线性扫描更容易写错；
     * 而字幕文件通常几百到几千条、调用方每 400ms 查一次，线性扫描的开销可以忽略。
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
        // 小时段最多 3 位（999h），三段相加后最大约 3.6e9，再乘 1000 也不会超出 Long，
        // 而且三位段已被正则限长，这里不存在溢出路径。
        return ((h.toLongOrNull() ?: 0) * 3600 + (m.toLongOrNull() ?: 0) * 60 + (s.toLongOrNull() ?: 0)) * 1000 + millis
    }
}
