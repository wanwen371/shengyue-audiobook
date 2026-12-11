package com.shengyue.audiobook.util

object AudioFormats {
    val extensions = setOf(
        "mp3", "ogg", "oga", "aac", "mp4", "m4a", "m4b", "m4p", "opus", "wav", "flac",
        "amr", "awb", "mpga", "aiff", "aif", "aifc", "wv", "wma", "ape", "tta", "mpc",
        "ac3", "dts", "3gp", "3gpp", "mka", "mkv", "avi", "m4v", "weba", "webm", "mp2",
    )

    val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")

    fun isAudio(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in extensions

    /**
     * SAF 给的 MIME 不可靠（opus/m4b 常被报成 application/ogg、video/mp4），
     * 但扩展名缺失或错误时 MIME 是唯一线索，所以两条都看。
     * 现有的 [isAudio] 调用点只有文件名，保留单参数版本不动。
     */
    fun isAudio(name: String, mimeType: String?): Boolean {
        if (isAudio(name)) return true
        if (mimeType.isNullOrBlank()) return false
        val mime = mimeType.lowercase()
        return mime.startsWith("audio/") || mime == "application/ogg" || mime == "application/x-ogg"
    }

    fun isImage(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in imageExtensions
}
