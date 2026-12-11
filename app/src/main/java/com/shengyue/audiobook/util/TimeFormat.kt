package com.shengyue.audiobook.util

import java.util.Locale

object TimeFormat {
    /**
     * 时长/进度统一格式：不足 1 小时用 `m:ss`，否则 `h:mm:ss`。
     * 毫秒位一律向下取整（播放器惯例：1.9s 仍显示 0:01，不会提前跳秒），
     * 因此 999ms 显示 0:00，59.999s 显示 0:59。
     * 用 Locale.US：某些地区（如 ar-EG、fa-IR）默认数字是本地数字，
     * String.format 会输出「٠:٠٥」这种非 ASCII 数字，播放页时间轴直接乱码。
     */
    fun format(ms: Long): String {
        if (ms <= 0) return "0:00"
        val totalSeconds = ms / 1000
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatWithLeft(positionMs: Long, durationMs: Long): String {
        // 剩余时间必须夹到 0：ExoPlayer 的 duration 是估算值，播到末尾时
        // position 会略大于 duration，不夹会显示「-(-0:03)」这种双重负号。
        // 注意只夹「剩余」，不夹 position 本身——position 越界时用户仍应看到真实进度。
        val left = (durationMs - positionMs).coerceAtLeast(0L)
        return "${format(positionMs)} / ${format(durationMs)}  (-${format(left)})"
    }
}
