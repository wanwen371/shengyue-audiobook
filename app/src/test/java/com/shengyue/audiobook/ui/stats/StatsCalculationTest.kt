package com.shengyue.audiobook.ui.stats

import com.shengyue.audiobook.data.db.SessionEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class StatsCalculationTest {

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    private fun sessionAt(id: Long, date: LocalDate, hour: Int, listenedMs: Long): SessionEntity {
        val ts = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()
        return SessionEntity(
            id = id,
            bookId = 1L,
            startedAt = ts,
            endedAt = ts + listenedMs,
            listenedMs = listenedMs,
            speed = 1.0f,
        )
    }

    @Test
    fun `超过 50 条会话时本周与连续天数仍准确统计`() {
        val today = LocalDate.of(2026, 12, 14)
        val nowMs = today.atTime(20, 0).atZone(zone).toInstant().toEpochMilli()
        // 今天 60 条短会话 + 3 天前 1 条会话 + 连续 3 天
        val all = buildList {
            for (i in 1..60) {
                add(sessionAt(i.toLong(), today, 10, 60_000L))
            }
            add(sessionAt(61L, today.minusDays(1), 12, 120_000L))
            add(sessionAt(62L, today.minusDays(2), 12, 180_000L))
        }
        val state = computeStatsState(
            totalMs = all.sumOf { it.listenedMs },
            nowMs = nowMs,
            allSessions = all,
            recentSessions = all.take(15),
            books = emptyList(),
            zone = zone,
        )
        assertEquals(60 * 60_000L, state.todayListenedMs)
        assertEquals(60 * 60_000L + 300_000L, state.weekListenedMs)
        assertEquals(3, state.streakDays)
        assertEquals(15, state.recentItems.size)
    }

    @Test
    fun `跨零点后今日收听随 nowMs 自动归零`() {
        val yesterday = LocalDate.of(2026, 12, 13)
        val today = LocalDate.of(2026, 12, 14)
        val all = listOf(sessionAt(1L, yesterday, 23, 600_000L))
        val afterMidnightMs = today.atTime(0, 5).atZone(zone).toInstant().toEpochMilli()

        val state = computeStatsState(
            totalMs = 600_000L,
            nowMs = afterMidnightMs,
            allSessions = all,
            recentSessions = all,
            books = emptyList(),
            zone = zone,
        )
        assertEquals(0L, state.todayListenedMs)
        assertEquals(600_000L, state.weekListenedMs)
        assertEquals(1, state.streakDays)
    }
}
