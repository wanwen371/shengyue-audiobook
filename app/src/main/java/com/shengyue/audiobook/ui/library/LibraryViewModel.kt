package com.shengyue.audiobook.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shengyue.audiobook.AppContainer
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.data.repository.ImportPhase
import com.shengyue.audiobook.data.repository.ScanProgress
import com.shengyue.audiobook.util.NaturalSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class LibraryTab { ALL, NEW, STARTED, FINISHED }

data class ImportUiState(
    val visible: Boolean = false,
    val isImporting: Boolean = false,
    val phase: ImportPhase = ImportPhase.DISCOVERING,
    val currentName: String = "",
    val booksFound: Int = 0,
    val filesFound: Int = 0,
    val processedFiles: Int = 0,
    val totalFiles: Int = 0,
    val bytesFound: Long = 0,
    val elapsedMs: Long = 0,
    val resultText: String? = null,
    val error: String? = null,
)

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val roots: Set<String> = emptySet(),
    val query: String = "",
    val tab: LibraryTab = LibraryTab.ALL,
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    private val query = MutableStateFlow("")
    private val tab = MutableStateFlow(LibraryTab.ALL)
    private val showBooks = MutableStateFlow(true)
    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState
    private var scanJob: Job? = null

    val state: StateFlow<LibraryUiState> = combine(
        container.library.books,
        container.settings.roots,
        query,
        tab,
        showBooks,
    ) { books, roots, q, selectedTab, visible ->
        val filtered = if (!visible) emptyList() else books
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
            .sortedWith(compareByDescending<BookEntity> { it.lastPlayedAt }.thenBy(NaturalSort) { it.title })
            .toList()
        LibraryUiState(filtered, roots, q, selectedTab)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun setQuery(value: String) { query.value = value }
    fun setTab(value: LibraryTab) { tab.value = value }

    fun openImport() {
        _importState.value = _importState.value.copy(visible = true, error = null)
    }

    fun closeImport() {
        if (_importState.value.isImporting) return
        showBooks.value = true
        _importState.value = _importState.value.copy(visible = false)
    }

    fun importRoot(uri: Uri) {
        viewModelScope.launch {
            val ok = container.library.importRoot(uri)
            if (!ok) {
                _importState.value = _importState.value.copy(visible = true, error = "无法获取文件夹访问权限")
                return@launch
            }
            scan()
        }
    }

    fun removeRoot(uri: String) {
        viewModelScope.launch {
            container.library.removeRoot(uri)
            scan()
        }
    }

    fun scan() {
        if (_importState.value.isImporting) return
        scanJob?.cancel()
        showBooks.value = false
        _importState.value = ImportUiState(visible = true, isImporting = true, phase = ImportPhase.DISCOVERING)
        scanJob = viewModelScope.launch {
            try {
                val result = container.library.scanAll(onProgress = { p: ScanProgress ->
                    _importState.value = _importState.value.copy(
                        visible = true,
                        isImporting = true,
                        phase = p.phase,
                        currentName = p.currentName,
                        booksFound = p.booksFound,
                        filesFound = p.filesFound,
                        processedFiles = p.processedFiles,
                        totalFiles = p.totalFiles,
                        bytesFound = p.bytesFound,
                        elapsedMs = p.elapsedMs,
                    )
                })
                val seconds = String.format("%.1f", result.elapsedMs / 1000.0)
                _importState.value = _importState.value.copy(
                    isImporting = false,
                    phase = ImportPhase.DONE,
                    booksFound = result.books,
                    filesFound = result.files,
                    processedFiles = result.files,
                    totalFiles = result.files,
                    elapsedMs = result.elapsedMs,
                    resultText = "导入完成：${result.books} 本书 · ${result.files} 个文件 · ${seconds} 秒" +
                        if (result.skippedFiles > 0) " · 跳过 ${result.skippedFiles} 个超大文件" else "",
                    error = result.errors.firstOrNull(),
                )
            } catch (cancelled: CancellationException) {
                _importState.value = _importState.value.copy(isImporting = false, resultText = "已取消导入")
                throw cancelled
            } catch (error: Exception) {
                _importState.value = _importState.value.copy(
                    isImporting = false,
                    error = error.message ?: "导入失败",
                )
            }
        }
    }

    fun cancelImport() {
        scanJob?.cancel()
        scanJob = null
    }

    fun markState(book: BookEntity, state: BookState) {
        viewModelScope.launch { container.database.bookDao().updateState(book.id, state) }
    }

    fun deleteBook(book: BookEntity) {
        viewModelScope.launch { container.database.bookDao().delete(book.id) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LibraryViewModel(container) as T
    }
}
