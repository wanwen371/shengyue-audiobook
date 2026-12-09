package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Test

class AutoRewindTest {
    @Test fun `off always rewinds one second`() {
        assertEquals(1, AutoRewind.secondsFor(0, "off"))
        assertEquals(1, AutoRewind.secondsFor(10_000, "off"))
    }

    @Test fun `medium follows pause ladder`() {
        assertEquals(1, AutoRewind.secondsFor(0, "medium"))
        assertEquals(2, AutoRewind.secondsFor(5, "medium"))
        assertEquals(5, AutoRewind.secondsFor(30, "medium"))
        assertEquals(10, AutoRewind.secondsFor(90, "medium"))
        assertEquals(15, AutoRewind.secondsFor(200, "medium"))
        assertEquals(20, AutoRewind.secondsFor(500, "medium"))
        assertEquals(25, AutoRewind.secondsFor(900, "medium"))
        assertEquals(30, AutoRewind.secondsFor(2000, "medium"))
    }

    @Test fun `small ladder is shorter`() {
        assertEquals(1, AutoRewind.secondsFor(5, "small"))
        assertEquals(2, AutoRewind.secondsFor(30, "small"))
        assertEquals(7, AutoRewind.secondsFor(200, "small"))
        assertEquals(15, AutoRewind.secondsFor(2000, "small"))
    }
}
