package com.shengyue.audiobook.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleMatchTest {

    @Test
    fun `精确同名优先且不会把 01 错配到 010`() {
        val entries = listOf(
            "id_010" to "010.srt",
            "id_01" to "01.srt",
        )
        assertEquals("id_01", pickMatchingSubtitleId(entries, "01"))
    }

    @Test
    fun `缺少 01 字幕时不会串台到 010`() {
        val entries = listOf("id_010" to "010.srt")
        assertNull(pickMatchingSubtitleId(entries, "01"))
    }

    @Test
    fun `带语言后缀或分隔符的字幕可作为兜底命中`() {
        val entries = listOf("id_chs" to "第1集.chs.srt")
        assertEquals("id_chs", pickMatchingSubtitleId(entries, "第1集"))
    }
}
