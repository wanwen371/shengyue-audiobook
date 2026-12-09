package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
