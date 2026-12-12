package com.shengyue.audiobook.playback

import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import androidx.media3.exoplayer.ExoPlayer

/**
 * Five-band equalizer + loudness boost attached to ExoPlayer's audio session.
 * The original app used BASS_FX's built-in EQ; Media3 exposes the platform
 * AudioEffect API, which is sufficient for audiobook playback and keeps the
 * audio pipeline replaceable.
 */
class EqualizerManager(private val player: ExoPlayer) {
    private var equalizer: Equalizer? = null
    private var loudness: LoudnessEnhancer? = null
    private var sessionId: Int = -1

    fun ensureAttached() {
        val id = player.audioSessionId
        // id == 0 表示音频会话还没建立；已经挂在当前会话上时直接复用。
        // 注意第二个条件必须带上「effect 实例确实存在」：某些设备/模拟器不支持
        // LoudnessEnhancer 或 Equalizer，首次创建会失败（null）；旧实现在这种情况下也会把
        // sessionId 记住，之后的 applyBands / applyBoost 全部提前返回，
        // 表现为「设置页拖了均衡器永远没反应」且再也不会重试。
        if (id == 0 || (id == sessionId && (equalizer != null || loudness != null))) return
        // 会话变了（切音轨/音频输出重建）：先释放挂在旧会话上的 effect，
        // 否则旧实例会一直占着 AudioEffect 句柄，反复重建后达到系统上限就再也创建不出来。
        release()
        sessionId = id
        // 两个 effect 必须分开创建：部分设备/模拟器不支持 LoudnessEnhancer，之前共用一个
        // runCatching 会让 Equalizer 也一起被丢掉，表现为“均衡器整体静默失效”。
        equalizer = runCatching { Equalizer(0, id).apply { enabled = true } }.getOrNull()
        loudness = runCatching { LoudnessEnhancer(id).apply { enabled = true } }.getOrNull()
    }

    fun applyBands(dbValues: List<Int>) {
        ensureAttached()
        val eq = equalizer ?: return
        val count = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
        // 不同设备支持的增益范围不同（常见 ±15dB，即 ±1500mB）。越界时 setBandLevel 会抛
        // IllegalArgumentException，被 runCatching 吞掉后表现为“拖动均衡器没反应”，
        // 所以先按设备范围 clamp 再写。
        val range = runCatching { eq.bandLevelRange }.getOrNull()
        val rawMin = range?.getOrNull(0)?.toInt() ?: -1500
        val rawMax = range?.getOrNull(1)?.toInt() ?: 1500
        // 少数 HAL 会返回上下界颠倒的 bandLevelRange（或两者相等）。coerceIn(min, max) 在
        // min > max 时会抛 IllegalArgumentException —— 那是在主线程的设置收集里，
        // 直接崩 App，所以这里先归一到合法区间。
        val minLevel = minOf(rawMin, rawMax)
        val maxLevel = maxOf(rawMin, rawMax)
        for (uiIndex in 0 until 5) {
            val targetFreq = UI_BANDS[uiIndex]
            var best = -1
            var bestDistance = Float.MAX_VALUE
            for (band in 0 until count) {
                val center = runCatching { eq.getCenterFreq(band.toShort()).toFloat() / 1000f }.getOrDefault(0f)
                val distance = kotlin.math.abs(center - targetFreq)
                if (distance < bestDistance) {
                    bestDistance = distance
                    best = band
                }
            }
            if (best >= 0) {
                val level = (dbValues.getOrElse(uiIndex) { 0 } * 100).coerceIn(minLevel, maxLevel).toShort()
                runCatching { eq.setBandLevel(best.toShort(), level) }
            }
        }
    }

    /**
     * Platform Equalizer has no stereo balance API. Balance is kept as a
     * setting for future use; on Android it is better implemented with a
     * custom audio processor than with a fake band tweak.
     */
    fun applyBalance(balance: Float) {
        ensureAttached()
    }

    fun applyBoost(db: Int) {
        ensureAttached()
        runCatching {
            loudness?.setTargetGain(db.coerceIn(0, 15) * 100)
            loudness?.enabled = db > 0
        }
    }

    fun release() {
        // AudioEffect.release() 在会话已销毁时会抛异常，这里必须吞掉才能保证 onDestroy 走完；
        // 失败不会静默积累——因为 sessionId 也被重置，下次 ensureAttached 会重新创建。
        runCatching { equalizer?.release() }
        runCatching { loudness?.release() }
        equalizer = null
        loudness = null
        sessionId = -1
    }

    companion object {
        /** Frequencies shown by the original app's equalizer dialog. */
        val UI_BANDS = floatArrayOf(60f, 230f, 910f, 4000f, 14000f)
    }
}
