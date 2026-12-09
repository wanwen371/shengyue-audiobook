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
        if (id == 0 || id == sessionId) return
        release()
        sessionId = id
        runCatching {
            equalizer = Equalizer(0, id).apply { enabled = true }
            loudness = LoudnessEnhancer(id).apply { enabled = true }
        }
    }

    fun applyBands(dbValues: List<Int>) {
        ensureAttached()
        val eq = equalizer ?: return
        val count = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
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
                val level = (dbValues.getOrElse(uiIndex) { 0 } * 100).toShort()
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
