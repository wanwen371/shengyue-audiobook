package com.shengyue.audiobook.util

/**
 * Auto-rewind policy reproduced from the original app's measured behaviour:
 * the longer the pause, the farther playback rewinds when resuming.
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
