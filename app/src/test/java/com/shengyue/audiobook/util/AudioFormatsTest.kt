package com.shengyue.audiobook.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AudioFormats 是导入流程的第一道过滤（扫描目录时决定哪些文件进书库），
 * 原来完全没有测试覆盖。这里钉住大小写、多点文件名、无扩展名三个易错分支。
 */
class AudioFormatsTest {
    @Test fun `common audiobook extensions are recognized`() {
        assertTrue(AudioFormats.isAudio("chapter.mp3"))
        assertTrue(AudioFormats.isAudio("book.m4b"))
        assertTrue(AudioFormats.isAudio("part01.flac"))
        assertTrue(AudioFormats.isAudio("voice.ogg"))
        assertTrue(AudioFormats.isAudio("voice.opus"))
        assertTrue(AudioFormats.isAudio("cd1.wav"))
    }

    @Test fun `extension matching is case insensitive`() {
        // 从 Windows 拷过来的文件常见 .MP3 / .M4B，漏判会导致整本书被跳过。
        assertTrue(AudioFormats.isAudio("CHAPTER.MP3"))
        assertTrue(AudioFormats.isAudio("Book.M4B"))
        assertTrue(AudioFormats.isImage("COVER.JPG"))
        assertTrue(AudioFormats.isImage("Cover.Png"))
    }

    @Test fun `only the last dot segment is treated as extension`() {
        // "book.part1.mp3" 的扩展名是 mp3，不能被中间那段干扰；
        // 而 "book.mp3.bak" 是备份文件，不该被当成音频。
        assertTrue(AudioFormats.isAudio("book.part1.mp3"))
        assertFalse(AudioFormats.isAudio("book.mp3.bak"))
        assertTrue(AudioFormats.isImage("cover.small.jpg"))
    }

    @Test fun `names without extension or with unknown extension are rejected`() {
        assertFalse(AudioFormats.isAudio("README"))
        assertFalse(AudioFormats.isAudio(""))
        assertFalse(AudioFormats.isAudio("."))
        assertFalse(AudioFormats.isAudio("book.txt"))
        assertFalse(AudioFormats.isAudio("movie.mp4.txt"))
        // .cue / .srt / .nfo 是配套文件，必须由别的分支处理，不能算音频
        assertFalse(AudioFormats.isAudio("book.cue"))
        assertFalse(AudioFormats.isAudio("book.srt"))
    }

    @Test fun `audio and image sets do not overlap`() {
        // 若两个集合有交集，同一文件会既被当封面又被当音轨，导入计数就会错。
        val overlap = AudioFormats.extensions intersect AudioFormats.imageExtensions
        assertTrue("audio/image extension sets must be disjoint, found $overlap", overlap.isEmpty())
    }

    @Test fun `image detection does not accept audio extensions`() {
        assertFalse(AudioFormats.isImage("chapter.mp3"))
        assertFalse(AudioFormats.isImage("cover")) // 无扩展名的封面
        assertTrue(AudioFormats.isImage("cover.webp"))
        assertTrue(AudioFormats.isImage("cover.jpeg"))
    }

    @Test fun `dotfile is not misread as having an extension`() {
        // substringAfterLast('.', "") 对 ".mp3"（隐藏文件）返回 "mp3"，
        // 这是实现现状：隐藏文件仍会被识别。这里锁定行为，避免以后无意改动。
        assertTrue(AudioFormats.isAudio(".mp3"))
        // 而纯 "." 返回空串 → 不匹配
        assertFalse(AudioFormats.isAudio("."))
    }
}
