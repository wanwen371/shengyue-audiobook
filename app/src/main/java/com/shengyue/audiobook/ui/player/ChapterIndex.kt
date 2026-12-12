package com.shengyue.audiobook.ui.player

import com.shengyue.audiobook.data.db.ChapterEntity
import com.shengyue.audiobook.util.AudioFormats

/**
 * 当前章节定位（纯函数，便于单测）。
 *
 * 为什么单独抽出来：章节弹层的「自动定位到当前章节」完全依赖这个下标，一旦算错，
 * 表现为列表滚到错的章节、或者高亮了整集所有章节。它是纯逻辑、无 Android 依赖，
 * 放在这里可以被 `ChapterIndexTest` 直接覆盖（Compose 函数本身没法在 JVM 单测里跑）。
 *
 * 输入 [chapters] 必须与 DAO 的排序一致：`ORDER BY fileIndex ASC, startMs ASC`。
 * 判定「当前章节」必须同时看文件和位置：
 *  - 只看 fileIndex：CUE 把一集切成几十章时，这些章节会被全部判成当前章节；
 *  - 只看 startMs：多文件书里每一集的章节 startMs 都可能为 0，会错误命中第一集。
 *
 * 位置还没走到当前文件第一个章节时（CUE 首章起点可能 > 0，或刚 seek 到集首），
 * 返回当前文件的第一个章节 —— 那是「即将播放」的章节，比返回 -1（无高亮）更符合预期。
 *
 * @return 下标；[chapters] 为空时返回 -1。
 */
internal fun currentChapterIndex(chapters: List<ChapterEntity>, fileIndex: Int, positionMs: Long): Int {
    if (chapters.isEmpty()) return -1
    var index = -1
    chapters.forEachIndexed { i, chapter ->
        val started = chapter.fileIndex < fileIndex ||
            (chapter.fileIndex == fileIndex && chapter.startMs <= positionMs)
        if (started) index = i
    }
    if (index < 0) index = chapters.indexOfFirst { it.fileIndex >= fileIndex }
    return index
}

/**
 * 剔除指向已不存在文件的章节行。
 *
 * 重扫后文件数可能变少（用户删掉了某一集），`chapters` 表里仍留着越界的 fileIndex。
 * 点下去 `seekToItem` 会把越界集号夹到最后一集，表现为「点第 30 章却跳到第 10 集」。
 * [fileCount] 为 0（文件表还没加载完）时不过滤，否则章节会被整片隐藏。
 */
internal fun visibleChapters(chapters: List<ChapterEntity>, fileCount: Int): List<ChapterEntity> =
    if (fileCount <= 0) chapters else chapters.filter { it.fileIndex in 0 until fileCount }

/**
 * 章节长度（毫秒），用于章节列表里显示「本章 8:21」。
 *
 * 有声书用户选章的主要依据是「这章还有多久」，而不是「这章从第几秒开始」；
 * 原来列表只在 `startMs > 0` 时显示起点时间，同一列表里还混着不显示时间的行。
 *
 * 计算方式：下一章仍在同一文件 → 两章起点之差；本章是该文件最后一章 → 用文件时长兜底；
 * 时长未知（导入时探测失败）→ 返回 0，由调用方隐藏该段文案，不显示一个假的 0:00。
 */
internal fun chapterLengthMs(chapters: List<ChapterEntity>, index: Int, fileDurationMs: Long): Long {
    val chapter = chapters.getOrNull(index) ?: return 0
    val next = chapters.getOrNull(index + 1)
    val end = when {
        next != null && next.fileIndex == chapter.fileIndex -> next.startMs
        fileDurationMs > 0 -> fileDurationMs
        else -> return 0
    }
    return (end - chapter.startMs).coerceAtLeast(0)
}

/**
 * 章节展示标题：把「文件名当章节名」的情形去掉扩展名。
 *
 * 无 CUE 时 `LibraryRepository` 用 `file.name` 当章节标题，播放页副标题因此出现
 * `第10集.wav` 这种把文件名当文案暴露给用户的写法（截图已证）。
 * 只去掉**音频扩展名**：CUE 里的真实章节标题可能本身就带点（如「第 3 章 1.5 倍」），
 * 不能无条件 `substringBeforeLast('.')`。
 */
internal fun chapterDisplayTitle(title: String): String = AudioFormats.displayName(title)
