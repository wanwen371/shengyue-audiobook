package com.shengyue.audiobook.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shengyue.audiobook.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

    /**
     * 一次性提示（Snackbar）。
     *
     * 「添加根文件夹」与「移除根文件夹」都是异步且可能失败的操作，此前完全没有反馈：
     * 添加时 SAF 授权失败会被静默吞掉，用户看到的是点了没反应；移除后书库不刷新，
     * 同样没有任何提示。这里给出统一出口，由 SettingsScreen 用 Snackbar 展示后清空。
     */
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    val theme = state(container.settings.theme, "system")
    val dynamicColor = state(container.settings.dynamicColor, false)
    val defaultSpeed = state(container.settings.defaultSpeed, 1.0f)
    val skipSilence = state(container.settings.skipSilence, false)
    val autoRewind = state(container.settings.autoRewind, "medium")
    val volumeBoost = state(container.settings.volumeBoostDb, 0)
    val sleepMinutes = state(container.settings.sleepMinutes, 15)
    val fadeOut = state(container.settings.fadeOut, true)
    // shakeToReset 不在本层暴露：功能未实现（README「后续计划」未勾选，全项目无传感器监听），
    // 设置页已移除对应开关。SettingsRepository 的字段与 setter 保留，避免动跨模块 API。
    val keepScreenOn = state(container.settings.keepScreenOn, false)
    val roots = state(container.settings.roots, emptySet())
    val totalListenedMs = state(container.stats.totalListenedMs, 0L)
    val books = state(container.library.books, emptyList())
    val bookCount = state(container.library.books.map { it.size }, 0)

    fun setTheme(value: String) = viewModelScope.launch { container.settings.setTheme(value) }

    fun setDynamicColor(value: Boolean) = viewModelScope.launch { container.settings.setDynamicColor(value) }

    fun setDefaultSpeed(value: Float) = viewModelScope.launch { container.settings.setDefaultSpeed(value) }

    fun setSkipSilence(value: Boolean) = viewModelScope.launch { container.settings.setSkipSilence(value) }

    fun setAutoRewind(value: String) = viewModelScope.launch { container.settings.setAutoRewind(value) }

    fun setVolumeBoost(value: Int) = viewModelScope.launch { container.settings.setVolumeBoostDb(value) }

    fun setSleepMinutes(value: Int) = viewModelScope.launch { container.settings.setSleepMinutes(value) }

    fun setFadeOut(value: Boolean) = viewModelScope.launch { container.settings.setFadeOut(value) }

    fun setKeepScreenOn(value: Boolean) = viewModelScope.launch { container.settings.setKeepScreenOn(value) }

    fun consumeMessage() {
        _message.value = null
    }

    /**
     * 移除根文件夹。
     *
     * 清理职责在 LibraryRepository.removeRoot（删除归属该根目录的书籍、回收封面、释放 SAF 权限），
     * 书库列表由 Room 的 books Flow 自动刷新，所以这里不再触发全量重扫：重扫等于把「移除」
     * 变成一次耗时数分钟的 IO（大书库尤甚），而结果与刚删掉的记录完全一致。
     * 本层只补上原来完全没有的反馈——旧实现只有 settings.removeRoot(uri)，
     * 失败、成功、书库是否变化，用户都无从判断。
     */
    fun removeRoot(uri: String) = viewModelScope.launch {
        container.library.removeRoot(uri)
        _message.value = "已移除根文件夹"
    }

    /**
     * 添加根文件夹并立即索引。
     *
     * importRoot 返回 false 表示 SAF 授权或持久化写入失败（例如用户在系统选择器里撤销了授权）。
     * 原实现直接忽略返回值，用户点了「添加根文件夹」后既没有书也没有提示。
     *
     * 索引跑在 [AppContainer.applicationScope] 上：原来挂在 viewModelScope，
     * 用户点完「添加文件夹」立刻返回设置页（或被系统回收页面）时，VM 清空会连带取消扫描，
     * 结果是「文件夹加上了、书只导了一半、而且没有任何提示」。
     */
    fun addRoot(uri: Uri) = container.applicationScope.launch {
        _message.value = "正在索引所选文件夹…"
        if (!container.library.importRoot(uri)) {
            _message.value = "无法获取该文件夹的访问权限"
            return@launch
        }
        val result = container.library.scanAll()
        _message.value = if (result.books > 0) {
            "导入完成：${result.books} 本书 · ${result.files} 个文件"
        } else {
            "该文件夹中没有可导入的音频文件"
        }
    }

    fun clearStats() = viewModelScope.launch { container.stats.clear() }

    fun setBookCover(bookId: Long, uri: Uri) = viewModelScope.launch {
        val savedUri = withContext(Dispatchers.IO) {
            runCatching {
                val coversDir = File(container.application.filesDir, "covers").apply { mkdirs() }
                val prefix = "book_${bookId}_"
                coversDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
                val dest = File(coversDir, "${prefix}${System.currentTimeMillis()}.jpg")
                container.application.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } ?: return@runCatching null
                Uri.fromFile(dest).toString()
            }.getOrNull()
        } ?: run {
            _message.value = "读取所选图片失败"
            return@launch
        }
        container.database.bookDao().updateCoverUri(bookId, savedUri)
        container.player.updateArtworkUri(bookId, savedUri)
        _message.value = "已更新书籍封面"
    }

    fun clearBookCover(bookId: Long) = viewModelScope.launch {
        withContext(Dispatchers.IO) {
            val coversDir = File(container.application.filesDir, "covers")
            val prefix = "book_${bookId}_"
            coversDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
        }
        container.database.bookDao().updateCoverUri(bookId, null)
        container.player.updateArtworkUri(bookId, null)
        _message.value = "已恢复默认封面"
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(container) as T
    }
}