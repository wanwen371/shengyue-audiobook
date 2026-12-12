package com.shengyue.audiobook.ui.player

import com.shengyue.audiobook.data.db.ChapterEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「点击章节后自动定位到当前章节」的定位算法回归测试。
 *
 * 这个下标一旦算错，用户看到的就是弹层滚到错的章节、或者一整集所有章节都被标成正在播放。
 * Compose 函数本身没法在 JVM 单测里渲染，因此把纯逻辑抽到 [currentChapterIndex] 单独覆盖。
 */
class ChapterIndexTest {

    private fun chapter(fileIndex: Int, startMs: Long, title: String = "c$fileIndex-$startMs"): ChapterEntity =
        ChapterEntity(bookId = 1, fileIndex = fileIndex, title = title, startMs = startMs)

    @Test
    fun `空章节表返回 -1`() {
        assertEquals(-1, currentChapterIndex(emptyList(), 0, 0))
    }

    @Test
    fun `单文件单章节始终命中第 0 项`() {
        val chapters = listOf(chapter(0, 0))
        assertEquals(0, currentChapterIndex(chapters, 0, 0))
        assertEquals(0, currentChapterIndex(chapters, 0, 3_600_000))
    }

    @Test
    fun `多文件每集一章时按文件定位`() {
        // 与 DAO 的 ORDER BY fileIndex, startMs 一致
        val chapters = listOf(chapter(0, 0), chapter(1, 0), chapter(2, 0))
        assertEquals(0, currentChapterIndex(chapters, 0, 500))
        assertEquals(1, currentChapterIndex(chapters, 1, 0))
        assertEquals(2, currentChapterIndex(chapters, 2, 999_999))
    }

    @Test
    fun `同一文件被 CUE 切成多章时按位置推进`() {
        val chapters = listOf(
            chapter(0, 0, "第一章"),
            chapter(0, 60_000, "第二章"),
            chapter(0, 120_000, "第三章"),
            chapter(1, 0, "第四章"),
        )
        assertEquals(0, currentChapterIndex(chapters, 0, 0))
        assertEquals(0, currentChapterIndex(chapters, 0, 59_999))
        assertEquals(1, currentChapterIndex(chapters, 0, 60_000))
        assertEquals(2, currentChapterIndex(chapters, 0, 121_000))
        assertEquals(3, currentChapterIndex(chapters, 1, 0))
    }

    @Test
    fun `位置在首个章节起点之前时命中即将播放的那一章`() {
        // CUE 首章起点可能大于 0（前置片头），此时应高亮首章而不是没有任何高亮
        val chapters = listOf(chapter(0, 5_000), chapter(0, 65_000))
        assertEquals(0, currentChapterIndex(chapters, 0, 0))
    }

    @Test
    fun `当前文件没有章节时落到后面最近的一章`() {
        // 章节表从第 1 集开始（第 0 集没有 CUE 条目）：停在 0 号集时高亮第一条可用章节
        val chapters = listOf(chapter(1, 0), chapter(2, 0))
        assertEquals(0, currentChapterIndex(chapters, 0, 0))
        assertEquals(1, currentChapterIndex(chapters, 2, 0))
    }

    @Test
    fun `越界章节被过滤后不再指向不存在的文件`() {
        val chapters = listOf(chapter(0, 0), chapter(1, 0), chapter(2, 0), chapter(5, 0))
        val visible = visibleChapters(chapters, fileCount = 3)
        assertEquals(listOf(0, 1, 2), visible.map { it.fileIndex })
    }

    @Test
    fun `章长取下一章起点与文件时长兜底`() {
        val chapters = listOf(
            chapter(0, 0),
            chapter(0, 60_000),
            chapter(1, 0),
        )
        // 同文件内：下一章起点 - 本章起点
        assertEquals(60_000, chapterLengthMs(chapters, 0, fileDurationMs = 600_000))
        // 本文件最后一章：用文件时长兜底（600_000 - 60_000）
        assertEquals(540_000, chapterLengthMs(chapters, 1, fileDurationMs = 600_000))
        // 时长未知时不编造数字
        assertEquals(0, chapterLengthMs(chapters, 1, fileDurationMs = 0))
        assertEquals(0, chapterLengthMs(chapters, 99, fileDurationMs = 600_000))
    }

    @Test
    fun `章节标题是文件名时去掉音频扩展名`() {
        // 无 CUE 的书：LibraryRepository 用 file.name 当章节标题
        assertEquals("第10集", chapterDisplayTitle("第10集.mp3"))
        assertEquals("Chapter 1", chapterDisplayTitle("Chapter 1.M4B"))
        // CUE 里的真实章节标题带点也不能被截断
        assertEquals("第 3 章 1.5 倍速", chapterDisplayTitle("第 3 章 1.5 倍速"))
        assertEquals("part09", chapterDisplayTitle("part09.wav "))
    }

    @Test
    fun `文件表尚未加载时不过滤章节`() {
        val chapters = listOf(chapter(0, 0), chapter(9, 0))
        assertEquals(2, visibleChapters(chapters, fileCount = 0).size)
    }
}