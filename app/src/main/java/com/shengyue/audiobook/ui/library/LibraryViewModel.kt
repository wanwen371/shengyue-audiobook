package com.shengyue.audiobook.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shengyue.audiobook.AppContainer
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.data.repository.ScanProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab { ALL, NEW, STARTED, FINISHED }

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val roots: Set<String> = emptySet(),
    val query: String = "",
    val tab: LibraryTab = LibraryTab.ALL,
    val scanning: Boolean = false,
    val progress: ScanProgress? = null,
    val message: String? = null,
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    private val query = MutableStateFlow("")
    private val tab = MutableStateFlow(LibraryTab.ALL)
    private val scanning = MutableStateFlow(false)
    private val progress = MutableStateFlow<ScanProgress?>(null)
    private val message = MutableStateFlow<String?>(null)

    val state: StateFlow<LibraryUiState> = combine(
        container.library.books,
        container.settings.roots,
        query,
        tab,
        scanning,
        progress,
        message,
    ) { values ->
        val books = values[0] as List<BookEntity>
        @Suppress("UNCHECKED_CAST")
        val roots = values[1] as Set<String>
        val q = values[2] as String
        val selectedTab = values[3] as LibraryTab
        val isScanning = values[4] as Boolean
        val scanProgress = values[5] as ScanProgress?
        val msg = values[6] as String?
        val filtered = books
            .asSequence()
            .filter { book ->
                q.isBlank() || book.title.contains(q, true) || book.author.contains(q, true) || book.folderName.contains(q, true)
            }
            .filter { book ->
                when (selectedTab) {
                    LibraryTab.ALL -> true
                    LibraryTab.NEW -> book.state == BookState.NEW
                    LibraryTab.STARTED -> book.state == BookState.STARTED
                    LibraryTab.FINISHED -> book.state == BookState.FINISHED
                }
            }
            .sortedWith(compareByDescending<BookEntity> { it.lastPlayedAt }.thenByDescending { it.addedAt })
            .toList()
        LibraryUiState(filtered, roots, q, selectedTab, isScanning, scanProgress, msg)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun setQuery(value: String) { query.value = value }
    fun setTab(value: LibraryTab) { tab.value = value }
    fun clearMessage() { message.value = null }

    fun importRoot(uri: Uri) {
        viewModelScope.launch {
            val ok = container.library.importRoot(uri)
            message.value = if (ok) "书库文件夹已添加，开始扫描…" else "无法获取文件夹访问权限"
            if (ok) scan()
        }
    }

    fun removeRoot(uri: String) {
        viewModelScope.launch {
            container.library.removeRoot(uri)
            scan()
        }
    }

    fun scan() {
        if (scanning.value) return
        viewModelScope.launch {
            scanning.value = true
            message.value = null
            val result = container.library.scanAll { progress.value = it }
            scanning.value = false
            progress.value = null
            message.value = if (result.errors.isEmpty()) {
                "扫描完成：${result.books} 本书，${result.files} 个音频文件"
            } else {
                "扫描完成，但有 ${result.errors.size} 个问题：${result.errors.first()}"
            }
        }
    }

    fun markState(book: BookEntity, state: BookState) {
        viewModelScope.launch {
            container.database.bookDao().updateState(book.id, state)
        }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch { container.database.bookDao().delete(book.id) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LibraryViewModel(container) as T
    }
}
