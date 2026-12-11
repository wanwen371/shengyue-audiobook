package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CueParserTest {
    @Test fun `parses tracks with mm ss ff indexes`() {
        val cue = """
            FILE "book01.mp3" MP3
              TRACK 01 AUDIO
                TITLE "Chapter One"
                INDEX 01 00:00:00
              TRACK 02 AUDIO
                TITLE "Chapter Two"
                INDEX 01 12:34:56
        """.trimIndent()
        val tracks = CueParser.parse(cue)
        assertEquals(2, tracks.size)
        assertEquals("Chapter One", tracks[0].title)
        assertEquals(0, tracks[0].startMs)
        assertEquals("Chapter Two", tracks[1].title)
        assertEquals(((12 * 60 + 34) * 1000) + (56 * 1000 / 75), tracks[1].startMs)
    }

    @Test fun `groups chapters by matching file name`() {
        val cue = """
            FILE "part1.mp3" MP3
              TRACK 01 AUDIO
                TITLE "A"
                INDEX 01 00:00:00
            FILE "part2.mp3" MP3
              TRACK 01 AUDIO
                TITLE "B"
                INDEX 01 00:00:00
        """.trimIndent()
        val map = CueParser.chaptersByFile(cue, listOf("part1.mp3", "part2.mp3"))
        assertEquals(2, map.size)
        // 原来用 assertTrue(map[0]!!.first().title == "A")，失败时不打印实际值；改用 assertEquals。
        assertEquals("A", map[0]!!.first().title)
        assertEquals("B", map[1]!!.first().title)
    }

    // ---- 75 帧换算（本次补充）---------------------------------------------
    // CUE 的时间格式是 MM:SS:FF，FF 是「帧」，1 秒 = 75 帧。
    // 实现是 frames * 1000 / 75 的整数除法，因此有 0~1ms 的截断误差，边界值容易算错。

    @Test fun `frame to millisecond conversion truncates at 75 frames per second`() {
        fun startOf(frames: Int): Long = CueParser.parse(
            """
                FILE "a.mp3" MP3
                  TRACK 01 AUDIO
                    TITLE "T"
                    INDEX 01 00:00:${frames.toString().padStart(2, '0')}
            """.trimIndent()
        ).single().startMs

        assertEquals(0L, startOf(0))      // 0 帧
        assertEquals(13L, startOf(1))     // 1000/75 = 13.33 → 13
        assertEquals(493L, startOf(37))   // 37000/75 = 493.33 → 493（半秒处）
        assertEquals(986L, startOf(74))   // 最后一帧；986 而不是 1000，说明存在截断
        assertEquals(1_000L, startOf(75)) // 75 帧 = 整 1 秒（非法但解析器容忍）
    }

    @Test fun `index line accepts both zero-padded and bare track numbers`() {
        // 正则写的是 INDEX 0?1，两种写法都必须命中；漏掉任何一种都会让该章节回落到 0ms，
        // 表现为「所有章节都从 0 开始」。
        val padded = CueParser.parse(
            "FILE \"a.mp3\" MP3\nTRACK 01 AUDIO\nTITLE \"A\"\nINDEX 01 01:02:03"
        ).single()
        val bare = CueParser.parse(
            "FILE \"a.mp3\" MP3\nTRACK 01 AUDIO\nTITLE \"A\"\nINDEX 1 01:02:03"
        ).single()
        val expected = (1 * 60 + 2) * 1000L + (3 * 1000 / 75)
        assertEquals(expected, padded.startMs)
        assertEquals(expected, bare.startMs)
    }

    @Test fun `index at hour scale keeps accumulating minutes`() {
        // 有声书单文件常见 10 小时以上，分钟数会超过 600，不能被当成「分钟 % 60」。
        val track = CueParser.parse(
            "FILE \"a.mp3\" MP3\nTRACK 01 AUDIO\nTITLE \"Long\"\nINDEX 01 600:00:00"
        ).single()
        assertEquals(600 * 60 * 1000L, track.startMs)
    }

    @Test fun `missing title falls back to a stable placeholder`() {
        // 没有 TITLE 的 TRACK 不能得到空标题，否则书库/播放页会出现一行空白。
        val tracks = CueParser.parse(
            """
                FILE "a.mp3" MP3
                  TRACK 01 AUDIO
                    INDEX 01 00:00:00
                  TRACK 02 AUDIO
                    INDEX 01 00:01:00
            """.trimIndent()
        )
        assertEquals(2, tracks.size)
        assertEquals("Track 1", tracks[0].title)
        assertEquals("Track 2", tracks[1].title)
    }

    @Test fun `blank title falls back to placeholder`() {
        // TITLE "" 会被 titleRegex 匹配到空串，实现里用 takeIf { isNotBlank() } 兜住。
        val track = CueParser.parse(
            "FILE \"a.mp3\" MP3\nTRACK 01 AUDIO\nTITLE \"\"\nINDEX 01 00:00:00"
        ).single()
        assertEquals("Track 1", track.title)
    }

    @Test fun `track without index defaults to zero`() {
        // INDEX 缺失时 startMs 必须是 0 而不是 null 崩溃 / -1。
        val track = CueParser.parse(
            "FILE \"a.mp3\" MP3\nTRACK 01 AUDIO\nTITLE \"No index\""
        ).single()
        assertEquals(0L, track.startMs)
    }

    @Test fun `multiple tracks under one file share the same file name`() {
        val tracks = CueParser.parse(
            """
                FILE "single.mp3" MP3
                  TRACK 01 AUDIO
                    TITLE "One"
                    INDEX 01 00:00:00
                  TRACK 02 AUDIO
                    TITLE "Two"
                    INDEX 01 10:00:00
                  TRACK 03 AUDIO
                    TITLE "Three"
                    INDEX 01 20:00:00
            """.trimIndent()
        )
        assertEquals(3, tracks.size)
        assertTrue(tracks.all { it.fileName == "single.mp3" })
        assertEquals(listOf(0L, 600_000L, 1_200_000L), tracks.map { it.startMs })
    }

    @Test fun `empty or garbage input yields no tracks instead of throwing`() {
        // 导入流程会对每个 .cue 都跑一遍解析，遇到空文件/乱码不能抛异常中断整次导入。
        assertTrue(CueParser.parse("").isEmpty())
        assertTrue(CueParser.parse("   \n\n  ").isEmpty())
        assertTrue(CueParser.parse("REM 这是一张没有 TRACK 的 cue").isEmpty())
    }

    @Test fun `file names are matched case insensitively`() {
        val map = CueParser.chaptersByFile(
            "FILE \"PART1.MP3\" MP3\nTRACK 01 AUDIO\nTITLE \"A\"\nINDEX 01 00:00:00",
            listOf("part1.mp3"),
        )
        assertEquals("A", map[0]!!.single().title)
    }

    @Test fun `unmatched cue file falls back to index zero`() {
        // 匹配不上时实现刻意回落到第 0 个文件，保证章节不会凭空消失（宁可挂错也不丢）。
        val map = CueParser.chaptersByFile(
            "FILE \"unknown.mp3\" MP3\nTRACK 01 AUDIO\nTITLE \"Orphan\"\nINDEX 01 00:00:00",
            listOf("part1.mp3", "part2.mp3"),
        )
        assertEquals(setOf(0), map.keys)
        assertEquals("Orphan", map[0]!!.single().title)
    }

    @Test fun `cue without FILE assigns every track to index zero`() {
        // 有些 cue 省略 FILE（整张碟一个文件），此时 fileName 为 null，全部归到第 0 个文件。
        val map = CueParser.chaptersByFile(
            """
                TRACK 01 AUDIO
                  TITLE "A"
                  INDEX 01 00:00:00
                TRACK 02 AUDIO
                  TITLE "B"
                  INDEX 01 00:05:00
            """.trimIndent(),
            listOf("a.mp3"),
        )
        assertEquals(setOf(0), map.keys)
        assertEquals(listOf("A", "B"), map[0]!!.map { it.title })
        assertNull(CueParser.parse("TRACK 01 AUDIO\nTITLE \"A\"\nINDEX 01 00:00:00").single().fileName)
    }
}
