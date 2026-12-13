package com.shengyue.audiobook.util

object AudioFormats {
    val extensions = setOf(
        "mp3", "ogg", "oga", "aac", "mp4", "m4a", "m4b", "m4p", "opus", "wav", "flac",
        "amr", "awb", "mpga", "aiff", "aif", "aifc", "wv", "wma", "ape", "tta", "mpc",
        "ac3", "dts", "3gp", "3gpp", "mka", "mkv", "avi", "m4v", "weba", "webm", "mp2",
    )

    val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")

    fun isAudio(name: String): Boolean = extensionOf(name) in extensions

    /**
     * SAF 给的 MIME 不可靠（opus/m4b 常被报成 application/ogg、video/mp4），
     * 但扩展名缺失或错误时 MIME 是唯一线索，所以两条都看。
     * 现有的 [isAudio] 调用点只有文件名，保留单参数版本不动。
     *
     * 取舍：MIME 与扩展名冲突时「两者其一成立即算音频」——宁可多导入一个文件，
     * 也不要因为提供方把 .m4b 报成 application/octet-stream 而整本书消失。
     */
    fun isAudio(name: String, mimeType: String?): Boolean {
        if (isAudio(name)) return true
        if (mimeType.isNullOrBlank()) return false
        val mime = mimeType.trim().lowercase()
        return mime.startsWith("audio/") || mime == "application/ogg" || mime == "application/x-ogg"
    }

    fun isImage(name: String): Boolean = extensionOf(name) in imageExtensions

    /**
     * 取扩展名。
     *
     * 先 trim：exFAT/NTFS 上真实存在「Chapter 1.MP3 」这种尾随空格的显示名，
     * 不裁掉会让整章被判定成非音频文件、从导入结果里静默消失
     * （连带「跳过 N 个超大文件」的计数也对不上）。
     * 只用最后一段，因此 `book.part1.mp3` 仍识别为 mp3、`book.mp3.bak` 不算音频。
     */
    private fun extensionOf(name: String): String =
        name.trim().substringAfterLast('.', "").trim().lowercase()

    /**
     * 展示用文件名：去掉音频扩展名。
     *
     * 章节标题、通知栏曲目名、迷你播放器副标题都直接取文件名，而用户不该在界面/通知里
     * 看到 `第10集.mp3`。只删**音频**扩展名：CUE 章节标题可能本身就带点
     * （如「第 3 章 1.5 倍速」），无条件 substringBeforeLast('.') 会误伤。
     */
    fun displayName(name: String): String {
        val trimmed = name.trim()
        if (!isAudio(trimmed)) return trimmed
        return trimmed.substringBeforeLast('.').ifBlank { trimmed }
    }
}
