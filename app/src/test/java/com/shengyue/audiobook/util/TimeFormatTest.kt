package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class TimeFormatTest {
    @Test fun `formats minutes and hours`() {
        assertEquals("0:00", TimeFormat.format(0))
        assertEquals("0:05", TimeFormat.format(5_000))
        assertEquals("12:34", TimeFormat.format(754_000))
        assertEquals("1:02:03", TimeFormat.format(3_723_000))
    }

    @Test fun `sub-second remainder is truncated not rounded`() {
        // 进度条每 400ms 刷新一次，如果四舍五入会出现「显示 0:01 但只过了 0.5 秒」的跳变，
        // 也可能在 59.6s 处显示 1:00 而实际未满一分钟。必须是向下取整。
        assertEquals("0:00", TimeFormat.format(1))
        assertEquals("0:00", TimeFormat.format(999))
        assertEquals("0:01", TimeFormat.format(1_000))
        assertEquals("0:01", TimeFormat.format(1_999))
        assertEquals("0:59", TimeFormat.format(59_999))
        assertEquals("1:00", TimeFormat.format(60_000))
    }

    @Test fun `zero and negative positions clamp to zero`() {
        // ExoPlayer 在 IDLE/未 prepare 时 currentPosition 可能是 0 甚至负数（seek 越界），
        // 直接格式化会得到 "-1:-1" 这类脏字符串。
        assertEquals("0:00", TimeFormat.format(0))
        assertEquals("0:00", TimeFormat.format(-1))
        assertEquals("0:00", TimeFormat.format(-60_000))
        assertEquals("0:00", TimeFormat.format(Long.MIN_VALUE))
    }

    @Test fun `hour boundary switches format`() {
        // 1 小时是格式切换点：59:59 用 mm:ss，1:00:00 用 h:mm:ss
        assertEquals("59:59", TimeFormat.format(3_599_999))
        assertEquals("1:00:00", TimeFormat.format(3_600_000))
        assertEquals("1:00:01", TimeFormat.format(3_601_000))
        // 有声书常见 10 小时以上
        assertEquals("10:00:00", TimeFormat.format(36_000_000))
        // 超过 24 小时不折叠成天，小时数继续累加
        assertEquals("25:00:00", TimeFormat.format(90_000_000))
    }

    @Test fun `formatWithLeft renders position duration and remaining`() {
        assertEquals("0:30 / 1:00  (-0:30)", TimeFormat.formatWithLeft(30_000, 60_000))
        assertEquals("0:00 / 1:00  (-1:00)", TimeFormat.formatWithLeft(0, 60_000))
        assertEquals("1:00 / 1:00  (-0:00)", TimeFormat.formatWithLeft(60_000, 60_000))
    }

    @Test fun `remaining never goes negative when position overshoots duration`() {
        // 播放到末尾时 position 可能略大于 duration（ExoPlayer 的 duration 是估算值），
        // 剩余时间必须被夹到 0，不能显示 "-(-0:03)" 这种双重负号。
        assertEquals("1:10 / 1:00  (-0:00)", TimeFormat.formatWithLeft(70_000, 60_000))
    }

    @Test fun `remaining is also capped at the duration`() {
        // 这条旧断言是 "0:00 / 1:00  (-1:01)" —— 总时长 1 分钟、剩余 1 分 1 秒，
        // 自相矛盾（剩余比总时长还长），属于「测试把缺陷固化」。
        // 负 position（未 prepare / seek 越界）下剩余时间上界只能到总时长。
        assertEquals("0:00 / 1:00  (-1:00)", TimeFormat.formatWithLeft(-1_000, 60_000))
        // 极端越界（time-unset 量级的负 duration / position）也不能给出负剩余或负时长
        assertEquals("0:00 / 0:00  (-0:00)", TimeFormat.formatWithLeft(0, -9_223_372_036_854_775_807L))
        assertEquals("0:00 / 1:00  (-0:00)", TimeFormat.formatWithLeft(Long.MIN_VALUE, 60_000))
    }

    @Test fun `formatting is independent of the default locale`() {
        // ar-EG / fa-IR 的默认数字是本地数字，String.format 不带 Locale.US 会把 "0:05"
        // 输出成「٠:٠٥」。播放页时间轴、书库时长都会变成非 ASCII 数字（字体缺字时是方框）。
        val original = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals("0:05", TimeFormat.format(5_000))
            assertEquals("1:02:03", TimeFormat.format(3_723_000))
            Locale.setDefault(Locale.forLanguageTag("fa-IR"))
            assertEquals("12:34", TimeFormat.format(754_000))
            assertEquals("0:30 / 1:00  (-0:30)", TimeFormat.formatWithLeft(30_000, 60_000))
        } finally {
            Locale.setDefault(original)
        }
    }
}
