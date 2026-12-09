package com.shengyue.audiobook.data.repository

import com.shengyue.audiobook.data.db.SessionDao
import com.shengyue.audiobook.data.db.SessionEntity
import kotlinx.coroutines.flow.Flow

class StatsRepository(private val sessionDao: SessionDao) {
    val totalListenedMs: Flow<Long> = sessionDao.observeTotalListenedMs()
    val recentSessions: Flow<List<SessionEntity>> = sessionDao.observeRecent()

    fun listenedSince(since: Long): Flow<Long> = sessionDao.observeListenedSince(since)

    suspend fun record(bookId: Long, startedAt: Long, endedAt: Long, listenedMs: Long, speed: Float) {
        if (listenedMs < 1_000) return
        sessionDao.insert(
            SessionEntity(
                bookId = bookId,
                startedAt = startedAt,
                endedAt = endedAt,
                listenedMs = listenedMs,
                speed = speed,
            )
        )
    }

    suspend fun clear() = sessionDao.deleteAll()
}
