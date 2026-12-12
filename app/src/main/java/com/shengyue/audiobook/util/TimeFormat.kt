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
        // 剩余时间必须同时夹在 [0, 总时长] 之内：
        //  * 下界：ExoPlayer 的 duration 是估算值，播到末尾时 position 会略大于 duration，
        //    不夹下界会显示「-(-0:03)」这种双重负号；
        //  * 上界：position 为负（未 prepare、seek 越界）时 duration - position 会大于总时长，
        //    旧实现只夹下界，于是出现「0:00 / 1:00  (-1:01)」——剩余时间比总时长还多，
        //    自相矛盾。只夹「剩余」，不夹 position 本身，用户仍要看到真实进度。
        val duration = durationMs.coerceAtLeast(0L)
        val left = (duration - positionMs).coerceIn(0L, duration)
        return "${format(positionMs)} / ${format(durationMs)}  (-${format(left)})"
    }
}
