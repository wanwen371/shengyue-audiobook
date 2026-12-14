package com.shengyue.audiobook.data.repository

import com.shengyue.audiobook.data.db.SessionDao
import com.shengyue.audiobook.data.db.SessionEntity
import kotlinx.coroutines.flow.Flow

/**
 * 听书统计。
 *
 * 时间单位统一是 epoch 毫秒（和 `System.currentTimeMillis()` 一致），[listenedMs] 为
 * 实际收听时长（不乘倍速），[SessionEntity.speed] 仅记录当时倍速用于展示。
 */
class StatsRepository(private val sessionDao: SessionDao) {
    val totalListenedMs: Flow<Long> = sessionDao.observeTotalListenedMs()
    val allSessions: Flow<List<SessionEntity>> = sessionDao.observeAll()
    val recentSessions: Flow<List<SessionEntity>> = sessionDao.observeRecent(15)

    fun listenedSince(since: Long): Flow<Long> = sessionDao.observeListenedSince(since)

    suspend fun record(bookId: Long, startedAt: Long, endedAt: Long, listenedMs: Long, speed: Float) {
        // 太短的会话不记账：暂停/恢复来回抖动会制造大量 0.x 秒的碎片记录。
        if (listenedMs < MIN_SESSION_MS) return
        // 系统时间被回拨时 endedAt 可能早于 startedAt，直接落库会让区间统计出现负时长。
        val safeStart = startedAt.coerceAtLeast(0L)
        val safeEnd = endedAt.coerceAtLeast(safeStart)
        sessionDao.insert(
            SessionEntity(
                bookId = bookId,
                startedAt = safeStart,
                endedAt = safeEnd,
                listenedMs = listenedMs,
                speed = speed,
            )
        )
    }

    suspend fun clear() = sessionDao.deleteAll()

    private companion object {
        const val MIN_SESSION_MS = 1_000L
    }
}
