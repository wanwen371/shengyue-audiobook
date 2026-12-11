package com.shengyue.audiobook.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shengyue.audiobook.AppContainer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 设置页的读写入口。
 *
 * 关于滑杆防抖：DataStore 的写入是「每调一次 edit 就落一次盘并让所有偏好流重新发射」，
 * 如果在 Slider.onValueChange 里直接调用 setDefaultSpeed，拖动 1 秒会写几十次。
 * 因此滑杆的落盘放在 SettingsScreen 的 onValueChangeFinished（松手时一次），
 * 这里的 setter 保持即时写入——不在 ViewModel 里加 delay 防抖，
 * 否则用户拖完立刻返回会把还没执行的写入随 viewModelScope 一起取消，设置丢失。
 */
class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    private fun <T> state(flow: Flow<T>, initial: T): StateFlow<T> =
        flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    val theme = state(container.settings.theme, "system")
    val dynamicColor = state(container.settings.dynamicColor, false)
    val defaultSpeed = state(container.settings.defaultSpeed, 1.0f)
    val skipSilence = state(container.settings.skipSilence, false)
    val autoRewind = state(container.settings.autoRewind, "medium")
    val volumeBoost = state(container.settings.volumeBoostDb, 0)
    val sleepMinutes = state(container.settings.sleepMinutes, 15)
    val fadeOut = state(container.settings.fadeOut, true)
    val shakeToReset = state(container.settings.shakeToReset, false)
    val keepScreenOn = state(container.settings.keepScreenOn, false)
    val roots = state(container.settings.roots, emptySet())
    val totalListenedMs = state(container.stats.totalListenedMs, 0L)
    val bookCount = state(container.library.books.map { it.size }, 0)

    fun setTheme(value: String) = viewModelScope.launch { container.settings.setTheme(value) }

    fun setDynamicColor(value: Boolean) = viewModelScope.launch { container.settings.setDynamicColor(value) }

    fun setDefaultSpeed(value: Float) = viewModelScope.launch { container.settings.setDefaultSpeed(value) }

    fun setSkipSilence(value: Boolean) = viewModelScope.launch { container.settings.setSkipSilence(value) }

    fun setAutoRewind(value: String) = viewModelScope.launch { container.settings.setAutoRewind(value) }

    fun setVolumeBoost(value: Int) = viewModelScope.launch { container.settings.setVolumeBoostDb(value) }

    fun setSleepMinutes(value: Int) = viewModelScope.launch { container.settings.setSleepMinutes(value) }

    fun setFadeOut(value: Boolean) = viewModelScope.launch { container.settings.setFadeOut(value) }

    fun setShakeToReset(value: Boolean) = viewModelScope.launch { container.settings.setShakeToReset(value) }

    fun setKeepScreenOn(value: Boolean) = viewModelScope.launch { container.settings.setKeepScreenOn(value) }

    fun removeRoot(uri: String) = viewModelScope.launch { container.settings.removeRoot(uri) }

    fun addRoot(uri: Uri) = viewModelScope.launch {
        container.library.importRoot(uri)
        container.library.scanAll()
    }

    fun clearStats() = viewModelScope.launch { container.stats.clear() }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(container) as T
    }
}
