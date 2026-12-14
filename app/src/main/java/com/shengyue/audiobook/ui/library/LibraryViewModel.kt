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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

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
    /** 用户主动取消：面板要显示中性的「已取消」，不能复用成功态的绿勾。 */
    val cancelled: Boolean = false,
    val resultText: String? = null,
    val error: String? = null,
)

data class LibraryUiState(
    val books: List<BookEntity> = emptyList(),
    val roots: Set<String> = emptySet(),
    val query: String = "",
    /** 搜索/页签过滤前的总数，标题栏用它，避免搜索时显示成「3 本书」。 */
    val totalBooks: Int = 0,
    val progressByBookId: Map<Long, Float> = emptyMap(),
    /** 书名重复的书（同名文件夹）：列表里要额外给一条路径提示才能区分。 */
    val duplicateTitles: Set<String> = emptySet(),
    /** Room/DataStore 还没发出第一帧时为 false，避免「空书库」大标题闪一下。 */
    val loaded: Boolean = false,
    /** 导入进行中：列表先隐藏，扫描分批写库时列表会不停跳动。 */
    val scanning: Boolean = false,
)

/** 排序结果与同名书集合放在一起，只在书库数据变化时算一次。 */
private data class OrderedLibrary(
    val books: List<BookEntity>,
    val duplicateTitles: Set<String>,
)

class LibraryViewModel(private val container: AppContainer) : ViewModel() {
    private val query = MutableStateFlow("")
    private val _importState = MutableStateFlow(ImportUiState())
    val importState: StateFlow<ImportUiState> = _importState
    private var scanJob: Job? = null

    /**
     * 扫描代际号。cancelImport 会 +1，让仍在途的进度回调与收尾写入失效——
     * 底层取消是异步的，MediaExtractor/MediaMetadataRetriever 这些阻塞调用要等它返回才看得到取消，
     * 期间至少还有一次 onProgress 会把 isImporting 重新写回 true，面板就永远停在「导入中」。
     */
    private var scanGeneration = 0

    /**
     * 代际号与导入状态的写入必须在同一把锁里。
     *
     * 原实现是「回调里先比 token、再写状态」两步。中间存在一个窗口：
     * 回调刚通过 `token == scanGeneration` 的比较，cancelImport() 就执行了
     * `scanGeneration++` 并把 isImporting 置 false，随后回调带着旧的快照写回
     * `isImporting = true`。此时 Job 已经取消、不会再有下一次回调把它改回来，
     * 于是 isImporting 永久为 true → 列表永远走「导入中隐藏」分支 → 书库永久空白。
     * 这不是理论竞态：MediaExtractor / MediaMetadataRetriever 是阻塞调用，
     * 取消信号要等它们返回才生效，取消瞬间恰好有一次进度回调在途是常态。
     */
    private val stateLock = Any()

    /** 只有「当前代」的写入才允许落地；陈旧回调的写入直接丢弃。 */
    private inline fun writeIfCurrent(token: Int, update: (ImportUiState) -> ImportUiState) {
        synchronized(stateLock) {
            if (token == scanGeneration) _importState.value = update(_importState.value)
        }
    }

    /** 只想让「是否在导入」的变化触发书库重组，250ms 的进度数字不能流进来。 */
    private val scanning: Flow<Boolean> = _importState.map { it.isImporting }.distinctUntilChanged()

    /**
     * 全量排序只在书籍数据变化时做一次。
     *
     * 原实现把 filter+sort 放在 combine 里，搜索每敲一个字符就重排 3000 本书；
     * NaturalSort 是字符级比较，3000 本一次约几万次比较，而 combine 默认跑在主线程，
     * 直接造成输入掉帧。现在排序下沉到 Default 线程，查询/页签变化只做保序过滤（O(n)）。
     */
    private val ordered: Flow<OrderedLibrary> = container.library.books
        .map { books ->
            val sorted = books.sortedWith(
                compareByDescending<BookEntity> { it.lastPlayedAt }.thenBy(NaturalSort) { it.title },
            )
            // 书名 = 文件夹名，不同根目录下的同名文件夹会出现两本一模一样的书（README 已知限制）。
            // 这里预先算出重名集合，列表只对重名的书追加路径副标题，不打扰正常的书。
            val duplicates = sorted.groupingBy { it.title }.eachCount()
                .filterValues { it > 1 }
                .keys
            OrderedLibrary(sorted, duplicates)
        }
        .flowOn(Dispatchers.Default)

    val state: StateFlow<LibraryUiState> = combine(
        ordered,
        container.settings.roots,
        query,
        scanning,
        container.database.bookDao().observeStartedDurationBefore(),
    ) { orderedBooks, roots, q, importing, startedDurations ->
        val filtered = if (importing) {
            emptyList()
        } else {
            orderedBooks.books
                .filter { book ->
                    q.isBlank() || book.title.contains(q, true) || book.author.contains(q, true) || book.folderName.contains(q, true)
                }
        }
        val beforeMap = startedDurations.associate { it.bookId to it.playedBeforeMs }
        val progressMap = orderedBooks.books
            .asSequence()
            .filter { it.state == BookState.STARTED }
            .associate { book -> book.id to calculateBookProgress(book, beforeMap[book.id] ?: 0L) }
        LibraryUiState(
            books = filtered,
            roots = roots,
            query = q,
            totalBooks = orderedBooks.books.size,
            progressByBookId = progressMap,
            duplicateTitles = orderedBooks.duplicateTitles,
            loaded = true,
            scanning = importing,
        )
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LibraryUiState())

    fun setQuery(value: String) { query.value = value }

    fun openImport() {
        val current = _importState.value
        // 扫描中只把面板叫回前台；否则整份重置。
        // 不重置的话，再次打开会直接看到上次的「导入完成：300 本书…」或半截进度条，
        // 用户以为新一次导入已经跑完了。
        _importState.value = if (current.isImporting) {
            current.copy(visible = true, error = null)
        } else {
            ImportUiState(visible = true)
        }
    }

    fun closeImport() {
        if (_importState.value.isImporting) return
        // 关闭即清空：下次打开一定是干净的「开始扫描」状态。
        _importState.value = ImportUiState(visible = false)
    }

    fun importRoot(uri: Uri) {
        viewModelScope.launch {
            val ok = container.library.importRoot(uri)
            if (!ok) {
                // 取权限失败时只有在「没有扫描在跑」的前提下才整份重置面板；
                // 若已有扫描在跑，整份替换会把 isImporting 抹成 false —— 列表会在扫描中途
                // 重新露出来并跟着分批写库跳动，且「取消导入」按钮消失，用户失去出口。
                synchronized(stateLock) {
                    _importState.value = if (_importState.value.isImporting) {
                        _importState.value.copy(visible = true, error = "无法获取文件夹访问权限")
                    } else {
                        ImportUiState(visible = true, error = "无法获取文件夹访问权限")
                    }
                }
                return@launch
            }
            scan()
        }
    }

    fun removeRoot(uri: String) {
        viewModelScope.launch {
            container.library.removeRoot(uri)
            val remaining = container.settings.roots.first()
            if (remaining.isEmpty()) {
                // 根目录清空后再扫一遍只会得到「导入完成：0 本书」的假成功；
                // 而且仓库的清理阶段只处理「本次可读的根目录」，已导入的书不会因此消失。
                // 所以这里只重置面板，不启动一次没有意义的扫描。
                _importState.value = ImportUiState(visible = true)
            } else {
                scan()
            }
        }
    }

    fun scan() {
        // 用 Job 是否真的在跑来判断，而不是只看 isImporting 标志位：
        // cancelImport() 只是投递取消信号，MediaExtractor / MediaMetadataRetriever 这些
        // 阻塞调用要跑完当前这一轮才看得到取消，期间在途回调可能把 isImporting 又写回 true。
        // 只看标志位的话，用户点「重新扫描」会被静默拒绝（按钮没反应、也没有提示）。
        if (scanJob?.isActive == true) return
        scanJob?.cancel()
        // 代际号自增与初始状态写入同样放进锁里：否则 cancelImport 可能刚好插在
        // 「++scanGeneration」和「写 isImporting = true」之间，把这次新扫描直接盖掉。
        val token = synchronized(stateLock) {
            val next = ++scanGeneration
            _importState.value = ImportUiState(visible = true, isImporting = true, phase = ImportPhase.DISCOVERING)
            next
        }
        scanJob = viewModelScope.launch {
            try {
                val result = container.library.scanAll(onProgress = { p: ScanProgress ->
                    // 旧任务（已被取消/被新任务顶替）的在途回调必须丢弃，
                    // 否则它会把 isImporting 写回 true，新任务结束后面板也关不掉。
                    writeIfCurrent(token) { current ->
                        current.copy(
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
                    }
                })
                if (token != scanGeneration) return@launch
                val seconds = String.format(Locale.US, "%.1f", result.elapsedMs / 1000.0)
                // 仓库现在按「audio.size - accepted.size + nested.skipped」精确统计跳过数，
                // 不会再用 mime 数量做差（旧算法会算出负数，界面上出现「跳过 -3 个超大文件」）。
                // 这里仍 clamp 到 0：UI 不该把一个可能为负的计数直接拼进文案，代价只是一次比较。
                val skipped = result.skippedFiles.coerceAtLeast(0)
                writeIfCurrent(token) { current ->
                    current.copy(
                        isImporting = false,
                        cancelled = false,
                        phase = ImportPhase.DONE,
                        booksFound = result.books,
                        filesFound = result.files,
                        processedFiles = result.files,
                        totalFiles = result.files,
                        elapsedMs = result.elapsedMs,
                        resultText = "导入完成：${result.books} 本书 · ${result.files} 个文件 · ${seconds} 秒" +
                            if (skipped > 0) " · 跳过 $skipped 个超大文件" else "",
                        error = result.errors.firstOrNull(),
                    )
                }
            } catch (cancelled: CancellationException) {
                // 正常取消由 cancelImport 直接写状态；这里只在「非主动取消」（例如 ViewModel 清理）时兜底。
                // 无论走哪条路径，isImporting 都必须回到 false——它是书库列表唯一的显示开关，
                // 留在 true 就等于书库永久空白（P1-1）。
                writeIfCurrent(token) { current ->
                    current.copy(
                        isImporting = false,
                        cancelled = true,
                        phase = ImportPhase.DONE,
                        resultText = "已取消导入",
                    )
                }
                throw cancelled
            } catch (error: Exception) {
                writeIfCurrent(token) { current ->
                    current.copy(
                        isImporting = false,
                        cancelled = false,
                        resultText = null,
                        error = error.message ?: "导入失败",
                    )
                }
            }
        }
    }

    fun cancelImport() {
        // 先同步把 UI 从「导入中」摘出来，再取消 Job：
        // Job.cancel() 只是投递取消信号，协程要跑到下一个检查点才会退出，
        // 若等 catch 块回写状态，用户会看到「点了取消但进度条还在动」。
        //
        // 代际号自增和状态写入必须在同一把锁内完成（见 stateLock 注释）：
        // 否则「回调通过代际校验」与「cancelImport 改代际」之间留出的窗口，
        // 会让陈旧回调把 isImporting 写回 true，之后再也没有回调能纠正它。
        synchronized(stateLock) {
            scanGeneration++
            _importState.value = _importState.value.copy(
                // 取消后必须把书库列表放回来：isImporting 是「导入中隐藏列表」的开关，
                // 只取消 Job 而不复位它，用户看到的就是一个永久空白的书库（P1-1）。
                isImporting = false,
                cancelled = true,
                phase = ImportPhase.DONE,
                resultText = "已取消导入",
                error = null,
            )
        }
        scanJob?.cancel()
        scanJob = null
    }

    fun markState(book: BookEntity, state: BookState) {
        viewModelScope.launch { container.database.bookDao().updateState(book.id, state) }
    }

    /**
     * 删除书架记录。
     *
     * book_files / chapters / bookmarks / characters 在 Entities.kt 里都声明了
     * `onDelete = CASCADE`，Room 建表时也会 `PRAGMA foreign_keys = ON`，
     * 所以父行删除后子行由 SQLite 自动清理，不需要（也不应该）在 ViewModel 里再删一遍。
     * 但 sessions 表**没有**外键（只索引了 bookId），它保存的是历史收听时长——
     * 统计页的「累计收听」按 session 求和，删书时不能连历史时长一起抹掉，因此也保持不动。
     * 注意：这里只删数据库记录，绝不触碰用户手机上的音频文件（README / FAQ 的承诺）。
     */
    fun deleteBook(book: BookEntity) {
        // 走仓库而不是直接 delete DAO 行：仓库会在删除后回收孤儿封面文件
        // （导入时把封面复制进应用私有目录，直接删行会让这些文件永久残留）。
        if (container.player.state.value.bookId == book.id) {
            container.player.stopAndClear()
        }
        viewModelScope.launch { container.library.deleteBook(book.id) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LibraryViewModel(container) as T
    }
}

internal fun calculateBookProgress(book: BookEntity, playedBeforeMs: Long): Float {
    if (book.totalDurationMs <= 0L) return 0f
    val elapsedMs = (playedBeforeMs.coerceAtLeast(0L) + book.currentPositionMs.coerceAtLeast(0L))
    return (elapsedMs.toDouble() / book.totalDurationMs.toDouble()).toFloat().coerceIn(0f, 1f)
}
