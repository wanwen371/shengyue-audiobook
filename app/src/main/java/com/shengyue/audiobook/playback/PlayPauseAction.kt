package com.shengyue.audiobook.playback

import androidx.media3.common.Player

/**
 * 播放/暂停的唯一裁决点。
 *
 * 为什么单独抽出来：
 *  - App 内按钮走 [PlayerController]，桌面小组件走 [PlaybackService.onStartCommand]，
 *    两条路径曾经各写一份判断，先按 isPlaying 分叉、后又按 playWhenReady 分叉，
 *    每次只改其中一处就会留下不一致（表现为“点了没反应/点一次播两次”）。
 *  - 判定必须覆盖三种边界：STATE_ENDED（播完了但 playWhenReady 仍为 true）、
 *    STATE_IDLE（stop/prepare 失败后）、以及正常的 playWhenReady 意图翻转。
 */
object PlayPauseAction {

    /**
     * 切换播放/暂停。
     *
     * @return true 表示本次真正改变了播放状态；false 表示被丢弃（无播放器）或无需处理。
     */
    fun toggle(player: Player): Boolean = when {
        // 空队列必须先挡掉：STATE_IDLE 分支的 prepare()/play() 是空转（返回 true 会骗调用方），
        // STATE_ENDED 分支的 seekTo(currentMediaItemIndex = -1, 0) 会直接抛
        // IllegalSeekPositionException（进程被回收后从小组件点播放就能触发）。
        player.mediaItemCount == 0 -> false
        // 播放结束后 playWhenReady 仍为 true：直接 pause 会让“播放”键变成哑火，
        // 正确语义是从当前项开头重播。
        player.playbackState == Player.STATE_ENDED -> {
            player.seekTo(player.currentMediaItemIndex, 0L)
            player.play()
            true
        }
        // stop() 或 prepare 失败后处于 IDLE：必须先 prepare，否则 play() 不生效。
        player.playbackState == Player.STATE_IDLE -> {
            player.prepare()
            player.play()
            true
        }
        // 其余情况按“播放意图”判断，而不是瞬时 isPlaying：
        // 缓冲期 isPlaying 为 false，用 isPlaying 会把“暂停”点击又变成 play()。
        player.playWhenReady -> {
            player.pause()
            true
        }
        else -> {
            player.play()
            true
        }
    }

    /**
     * UI 是否应显示“暂停”图标（即当前处于播放意图中）。
     *
     * 排除 ENDED 与 IDLE：这两种状态 playWhenReady 可能仍为 true，但实际没有在出声，
     * 显示“暂停”会诱导用户反复点击。
     *
     * 排除音频焦点被暂时抢占（来电/导航播报）：此时 playWhenReady 仍为 true 但已静音，
     * 系统通知栏在这一刻显示的是“播放”，App 内若显示“暂停”就会两处不一致，
     * 用户再点一下会把 playWhenReady 置 false，播报结束后就不会自动续播。
     */
    fun isPlayIntentActive(player: Player): Boolean =
        player.playWhenReady &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE &&
            player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
}