package com.shengyue.audiobook.util

object AudioFormats {
    val extensions = setOf(
        "mp3", "ogg", "oga", "aac", "mp4", "m4a", "m4b", "opus", "wav", "flac",
        "amr", "awb", "mpga", "aiff", "aif", "wv", "3gp", "3gpp", "mka", "mkv",
        "avi", "m4v", "weba", "webm", "mp2",
    )

    val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp")

    fun isAudio(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in extensions
    fun isImage(name: String): Boolean = name.substringAfterLast('.', "").lowercase() in imageExtensions
}
