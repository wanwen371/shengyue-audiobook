package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class SrtParserTest {
    @Test fun `parses cues and picks the active one`() {
        val srt = """
            1
            00:00:01,000 --> 00:00:03,500
            Hello world

            2
            00:00:04,000 --> 00:00:06,000
            Second line
            with wrap
        """.trimIndent()
        val cues = SrtParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals(1_000, cues[0].startMs)
        assertEquals(3_500, cues[0].endMs)
        assertEquals("Hello world", cues[0].text)
        assertEquals("Second line\nwith wrap", cues[1].text)
        assertEquals("Second line\nwith wrap", SrtParser.cueAt(cues, 4_500)?.text)
        assertNull(SrtParser.cueAt(cues, 10_000))
    }

    // ---- 时间戳边界（本次补充）---------------------------------------------

    @Test fun `millisecond field accepts 1 to 3 digits`() {
        // 有的工具导出 "0:00:01,5"（1 位）或 "00:00:01,05"（2 位）。实现用 padEnd(3,'0') 补零，
        // 于是 ",5" 表示 500ms 而不是 5ms —— 这是 SRT 的实际语义，必须锁死。
        val cues = SrtParser.parse(
            """
                1
                00:00:01,5 --> 00:00:02,50
                A

                2
                00:00:03,123 --> 00:00:04,456
                B
            """.trimIndent()
        )
        assertEquals(2, cues.size)
        assertEquals(1_500L, cues[0].startMs)
        assertEquals(2_500L, cues[0].endMs)
        assertEquals(3_123L, cues[1].startMs)
        assertEquals(4_456L, cues[1].endMs)
    }

    @Test fun `dot separator is accepted alongside comma`() {
        // 部分字幕站用 "00:00:01.000"，正则里的 [,.] 就是为此准备的。
        val cues = SrtParser.parse(
            """
                1
                00:00:01.000 --> 00:00:03.000
                Dot separated
            """.trimIndent()
        )
        assertEquals(1, cues.size)
        assertEquals(1_000L, cues[0].startMs)
        assertEquals(3_000L, cues[0].endMs)
    }

    @Test fun `hour field may be one or two digits`() {
        val cues = SrtParser.parse(
            """
                1
                1:00:00,000 --> 1:00:05,000
                One hour in
            """.trimIndent()
        )
        assertEquals(3_600_000L, cues.single().startMs)
    }

    @Test fun `empty and blank input return no cues`() {
        assertTrue(SrtParser.parse("").isEmpty())
        assertTrue(SrtParser.parse("   \n\n  ").isEmpty())
        // 只有序号没有时间轴的块必须被跳过，而不是抛异常
        assertTrue(SrtParser.parse("1\nHello\n\n2\nWorld").isEmpty())
    }

    @Test fun `blocks without text are dropped`() {
        // 时间轴存在但正文为空：播放器不应该切到一条"空字幕"把上一条挤掉。
        val cues = SrtParser.parse(
            """
                1
                00:00:01,000 --> 00:00:02,000

                2
                00:00:03,000 --> 00:00:04,000
                Real text
            """.trimIndent()
        )
        assertEquals(1, cues.size)
        assertEquals("Real text", cues.single().text)
    }

    @Test fun `crlf and BOM are normalized`() {
        // Windows 导出的 srt 是 CRLF，记事本另存为 UTF-8 还会带 BOM。
        // 不处理的话 BOM 会粘在第一条序号上，CRLF 会让 block 切分失效。
        val srt = "\uFEFF1\r\n00:00:01,000 --> 00:00:02,000\r\nLine one\r\n\r\n" +
            "2\r\n00:00:03,000 --> 00:00:04,000\r\nLine two\r\n"
        val cues = SrtParser.parse(srt)
        assertEquals(2, cues.size)
        assertEquals("Line one", cues[0].text)
        assertEquals("Line two", cues[1].text)
    }

    @Test fun `cues are sorted by start time regardless of file order`() {
        // 播放器用 firstOrNull { positionMs in start..end } 取当前字幕，
        // 若列表未排序，乱序文件会取到错误的一条。
        val cues = SrtParser.parse(
            """
                1
                00:00:10,000 --> 00:00:12,000
                Later

                2
                00:00:01,000 --> 00:00:02,000
                Earlier
            """.trimIndent()
        )
        assertEquals(listOf("Earlier", "Later"), cues.map { it.text })
        assertEquals("Earlier", SrtParser.cueAt(cues, 1_500)?.text)
    }

    @Test fun `cueAt boundaries are inclusive`() {
        // positionMs in startMs..endMs 是闭区间；边界值必须能取到，否则字幕会在交界处闪一下。
        val cues = listOf(SubtitleCue(1_000, 2_000, "X"), SubtitleCue(2_000, 3_000, "Y"))
        assertEquals("X", SrtParser.cueAt(cues, 1_000)?.text)
        assertEquals("X", SrtParser.cueAt(cues, 2_000)?.text)
        assertEquals("Y", SrtParser.cueAt(cues, 3_000)?.text)
        assertNull(SrtParser.cueAt(cues, 999))
        assertNull(SrtParser.cueAt(cues, 3_001))
        assertNull(SrtParser.cueAt(emptyList(), 1_000))
    }

    // ---- 跨引擎正则差异（本次补充）-----------------------------------------
    // docs/09 记录的 P0 是「ICU 拒绝裸 `}`、JDK 放行」，说明 util 层的正则必须在两端行为一致。
    // 同一类风险还有 \d 与 \s：Android 的 ICU 里 \d 匹配全部 Unicode 数字（全角「０」也算），
    // \s 还额外匹配 NBSP 与全角空格；桌面 JDK 只匹配 ASCII。实现已改成显式 [0-9] 与显式空白集合，
    // 下面这两条用例把「两端一致」的行为钉住。

    @Test fun `full width digits are not accepted as a timecode`() {
        // 全角时间轴已经不是合法 SRT。若实现退回 \d，Android 上会把这一块解析成
        // 00:00:00 的字幕（真机与单测结果不同，且给出错误时刻），这里锁死"整块跳过"。
        val cues = SrtParser.parse(
            "１\n" +
                "００:００:０１,０００ --> ００:００:０２,０００\n" +
                "全角时间轴\n" +
                "\n" +
                "2\n" +
                "00:00:03,000 --> 00:00:04,000\n" +
                "ASCII 时间轴",
        )
        assertEquals(1, cues.size)
        assertEquals("ASCII 时间轴", cues.single().text)
    }

    @Test fun `full width and nbsp separators around the arrow are accepted`() {
        // 中文工具导出的 srt 常用全角空格或 NBSP 当分隔符。显式空白集合让两端都能解析。
        val cues = SrtParser.parse("1\n00:00:01,000\u3000-->\u00A000:00:02,000\nX")
        assertEquals(1_000L, cues.single().startMs)
        assertEquals(2_000L, cues.single().endMs)
    }

    @Test fun `timecode must start the line so out of range hours are not silently truncated`() {
        // 不锚定行首时，find() 会从「1000:00:00,000」中间截出「000:00:00,000」，
        // 于是 1000 小时的整轨字幕被静默挪到 0 点。锚定后这类越界行整块跳过；
        // 三位小时（100~999）则被正常解析，不会溢出。
        assertTrue(SrtParser.parse("1\n1000:00:00,000 --> 1000:00:05,000\nX").isEmpty())
        val hundred = SrtParser.parse("1\n100:00:00,000 --> 100:00:05,000\nX")
        assertEquals((100L * 3600) * 1000, hundred.single().startMs)
    }

    @Test fun `largest representable timecode does not overflow`() {
        val cues = SrtParser.parse("1\n999:59:59,999 --> 999:59:59,999\nLong")
        val expected = ((999L * 3600 + 59 * 60 + 59) * 1000) + 999
        assertEquals(expected, cues.single().startMs)
        assertTrue(cues.single().startMs > 0)
    }

    // ---- 编码（本次补充）---------------------------------------------------

    @Test fun `gbk bytes are decoded instead of turning into garbage`() {
        // 字幕文件同样有 GBK/GB18030 编码。parse(ByteArray) 复用 CueParser.decode 的探测逻辑，
        // 覆盖「调用方用 bufferedReader() 一律按 UTF-8 解」的整片乱码问题。
        val bytes = "1\n00:00:01,000 --> 00:00:02,000\n中文台词\n".toByteArray(Charset.forName("GB18030"))
        assertEquals("中文台词", SrtParser.parse(bytes).single().text)
    }

    @Test fun `utf8 bom and utf16 bytes are decoded`() {
        val text = "1\n00:00:01,000 --> 00:00:02,000\n字幕\n"
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) +
            text.toByteArray(Charsets.UTF_8)
        assertEquals("字幕", SrtParser.parse(utf8Bom).single().text)
        val utf16Le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        assertEquals("字幕", SrtParser.parse(utf16Le).single().text)
    }

    // ---- 重叠 cue（本次补充）-----------------------------------------------

    @Test fun `overlapping cues keep the earliest starting one`() {
        // 重叠时返回「开始得更早」的那条：后一条通常是同句的音效说明，
        // 一旦换成后一条，上一条主字幕会提前消失（实现注释里的设计约定）。
        val cues = SrtParser.parse(
            """
                1
                00:00:01,000 --> 00:00:10,000
                主字幕

                2
                00:00:03,000 --> 00:00:05,000
                补充说明
            """.trimIndent()
        )
        assertEquals(2, cues.size)
        assertEquals("主字幕", SrtParser.cueAt(cues, 3_500)?.text)
        assertEquals("主字幕", SrtParser.cueAt(cues, 5_000)?.text)
        assertEquals("主字幕", SrtParser.cueAt(cues, 10_000)?.text)
        assertNull(SrtParser.cueAt(cues, 10_001))
    }
}
