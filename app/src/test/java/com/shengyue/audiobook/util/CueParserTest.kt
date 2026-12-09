package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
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
        assertTrue(map[0]!!.first().title == "A")
        assertTrue(map[1]!!.first().title == "B")
    }
}
