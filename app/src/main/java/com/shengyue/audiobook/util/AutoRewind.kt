package com.shengyue.audiobook.util

/**
 * Auto-rewind policy reproduced from the original app's measured behaviour:
 * the longer the pause, the farther playback rewinds when resuming.
 *
 * 分档与 PlaybackService 的配合约定：
 *  - `pauseSeconds` 由 `pausedAt` 与当前时间差算出，调用方已保证 >= 1；
 *  - "off" 在原版里表示「固定回退 1 秒」，不是「不回退」，与现有单元测试一致；
 *  - 入参是 Long，极大值（Long.MAX_VALUE）会落到最后一档，极小时走 `< 1`，
 *    全程没有算术溢出风险。
 */
object AutoRewind {
    fun secondsFor(pauseSeconds: Long, mode: String): Int {
        if (mode.equals("off", ignoreCase = true)) return 1
        val small = mode.equals("small", ignoreCase = true)
        return when {
            pauseSeconds < 1 -> 1
            pauseSeconds < 10 -> if (small) 1 else 2
            pauseSeconds < 60 -> if (small) 2 else 5
            pauseSeconds < 120 -> if (small) 5 else 10
            pauseSeconds < 300 -> if (small) 7 else 15
            pauseSeconds < 600 -> if (small) 10 else 20
            pauseSeconds < 1200 -> if (small) 12 else 25
            else -> if (small) 15 else 30
        }
    }
}
