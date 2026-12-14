package com.shengyue.audiobook.ui.library

import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookState
import org.junit.Assert.assertEquals
import org.junit.Test

class BookProgressTest {

    private fun book(totalDurationMs: Long, currentPositionMs: Long, fileCount: Int = 2) = BookEntity(
        id = 1L,
        uri = "content://test/book",
        rootUri = "content://test",
        folderName = "Test",
        title = "Test",
        totalDurationMs = totalDurationMs,
        fileCount = fileCount,
        state = BookState.STARTED,
        currentPositionMs = currentPositionMs,
    )

    @Test
    fun `按已听前序集总时长与当前集位置计算比例`() {
        // 第 1 集 5 分钟（300_000ms），第 2 集 2 小时（7_200_000ms），总时长 7_500_000ms
        // 听到第 2 集一半（3_600_000ms），实际已听 3_900_000 / 7_500_000 = 0.52
        val b = book(totalDurationMs = 7_500_000L, currentPositionMs = 3_600_000L)
        assertEquals(0.52f, calculateBookProgress(b, playedBeforeMs = 300_000L), 0.001f)
    }

    @Test
    fun `总时长为 0 时返回 0`() {
        val b = book(totalDurationMs = 0L, currentPositionMs = 10_000L)
        assertEquals(0f, calculateBookProgress(b, playedBeforeMs = 0L), 0.0001f)
    }

    @Test
    fun `超出总时长时夹紧到 1`() {
        val b = book(totalDurationMs = 1_000L, currentPositionMs = 800L)
        assertEquals(1f, calculateBookProgress(b, playedBeforeMs = 500L), 0.0001f)
    }
}
