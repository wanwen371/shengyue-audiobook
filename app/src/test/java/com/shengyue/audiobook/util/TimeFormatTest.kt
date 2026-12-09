package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormatTest {
    @Test fun `formats minutes and hours`() {
        assertEquals("0:00", TimeFormat.format(0))
        assertEquals("0:05", TimeFormat.format(5_000))
        assertEquals("12:34", TimeFormat.format(754_000))
        assertEquals("1:02:03", TimeFormat.format(3_723_000))
    }
}
