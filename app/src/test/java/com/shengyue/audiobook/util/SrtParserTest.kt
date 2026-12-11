package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
}
