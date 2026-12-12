package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    // ---- 分档边界（本次补充）-----------------------------------------------
    // 分档用 < 而不是 <=，边界值落在哪一档最容易被后续改动改错，这里把每个断点两侧都钉住。

    @Test fun `ladder breakpoints are exclusive on the upper side`() {
        // medium: <1 / <10 / <60 / <120 / <300 / <600 / <1200 / else
        assertEquals(1, AutoRewind.secondsFor(0, "medium"))
        assertEquals(2, AutoRewind.secondsFor(9, "medium"))
        assertEquals(5, AutoRewind.secondsFor(10, "medium"))
        assertEquals(5, AutoRewind.secondsFor(59, "medium"))
        assertEquals(10, AutoRewind.secondsFor(60, "medium"))
        assertEquals(10, AutoRewind.secondsFor(119, "medium"))
        assertEquals(15, AutoRewind.secondsFor(120, "medium"))
        assertEquals(15, AutoRewind.secondsFor(299, "medium"))
        assertEquals(20, AutoRewind.secondsFor(300, "medium"))
        assertEquals(20, AutoRewind.secondsFor(599, "medium"))
        assertEquals(25, AutoRewind.secondsFor(600, "medium"))
        assertEquals(25, AutoRewind.secondsFor(1199, "medium"))
        assertEquals(30, AutoRewind.secondsFor(1200, "medium"))
    }

    @Test fun `small ladder breakpoints match medium boundaries`() {
        assertEquals(1, AutoRewind.secondsFor(0, "small"))
        assertEquals(1, AutoRewind.secondsFor(9, "small"))
        assertEquals(2, AutoRewind.secondsFor(10, "small"))
        assertEquals(2, AutoRewind.secondsFor(59, "small"))
        assertEquals(5, AutoRewind.secondsFor(60, "small"))
        assertEquals(5, AutoRewind.secondsFor(119, "small"))
        assertEquals(7, AutoRewind.secondsFor(120, "small"))
        assertEquals(7, AutoRewind.secondsFor(299, "small"))
        assertEquals(10, AutoRewind.secondsFor(300, "small"))
        assertEquals(10, AutoRewind.secondsFor(599, "small"))
        assertEquals(12, AutoRewind.secondsFor(600, "small"))
        assertEquals(12, AutoRewind.secondsFor(1199, "small"))
        assertEquals(15, AutoRewind.secondsFor(1200, "small"))
    }

    @Test fun `rewind is monotonically non decreasing along the ladder`() {
        // 暂停越久回退越多是这套策略的核心承诺；任何一次改动让某档变短都是回归。
        for (mode in listOf("small", "medium")) {
            var previous = 0
            for (pauseSeconds in listOf(0L, 9L, 10L, 59L, 60L, 119L, 120L, 299L, 300L, 599L, 600L, 1199L, 1200L, 86_400L)) {
                val current = AutoRewind.secondsFor(pauseSeconds, mode)
                assertTrue(
                    "rewind must not shrink for mode=$mode at ${pauseSeconds}s",
                    current >= previous,
                )
                previous = current
            }
        }
    }

    @Test fun `mode string is case insensitive and unknown modes fall back to medium`() {
        // 设置值来自 DataStore，历史版本可能存过 "OFF" / "Small"；大小写不该改变行为。
        assertEquals(1, AutoRewind.secondsFor(0, "OFF"))
        assertEquals(1, AutoRewind.secondsFor(0, "Off"))
        assertEquals(1, AutoRewind.secondsFor(0, "sMaLL"))
        // small 档在 5 秒处仍然是 1 秒（<10 且 small），medium 档才是 2 秒
        assertEquals(1, AutoRewind.secondsFor(5, "small"))
        assertEquals(2, AutoRewind.secondsFor(5, "medium"))
        assertEquals(1, AutoRewind.secondsFor(5, "SMALL"))
        // 未知模式（含空串）走 medium 阶梯，而不是崩溃或返回 0
        assertEquals(2, AutoRewind.secondsFor(5, ""))
        assertEquals(2, AutoRewind.secondsFor(5, "unknown"))
        assertEquals(30, AutoRewind.secondsFor(5000, "unknown"))
    }

    @Test fun `negative pause seconds behave like a very short pause`() {
        // System.currentTimeMillis() 可能被用户改系统时间而回拨，导致算出的 pauseSeconds 为负。
        // 此时必须退化成"几乎没暂停"，而不是命中 else 分支回退 30 秒。
        assertEquals(1, AutoRewind.secondsFor(-1, "medium"))
        assertEquals(1, AutoRewind.secondsFor(-100, "small"))
    }
}
