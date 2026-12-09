package com.shengyue.audiobook.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shengyue.audiobook.AppContainer
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookFileEntity
import com.shengyue.audiobook.data.db.BookmarkEntity
import com.shengyue.audiobook.data.db.ChapterEntity
import com.shengyue.audiobook.data.db.CharacterEntity
import com.shengyue.audiobook.util.SrtParser
import com.shengyue.audiobook.util.SubtitleCue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import android.net.Uri
import android.provider.DocumentsContract

data class PlayerScreenState(
    val book: BookEntity? = null,
    val files: List<BookFileEntity> = emptyList(),
    val chapters: List<ChapterEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val characters: List<CharacterEntity> = emptyList(),
    val subtitles: List<SubtitleCue> = emptyList(),
    val equalizerBands: List<Int> = listOf(0, 0, 0, 0, 0),
    val volumeBoostDb: Int = 0,
    val autoRewind: String = "medium",
    val skipSilence: Boolean = false,
)

class PlayerViewModel(
    private val container: AppContainer,
    private val bookId: Long,
) : ViewModel() {
    private val subtitles = MutableStateFlow<List<SubtitleCue>>(emptyList())

    /** 自动起播一次性门闩：必须在 init 之前初始化，防止回调把门闩重置。 */
    private var autoStarted = false

    val state: StateFlow<PlayerScreenState> = combine(
        container.library.observeBook(bookId),
        container.library.observeFiles(bookId),
        container.database.chapterDao().observeForBook(bookId),
        container.database.bookmarkDao().observeForBook(bookId),
        container.database.characterDao().observeForBook(bookId),
        container.settings.equalizerBands,
        container.settings.volumeBoostDb,
    ) { values ->
        PlayerScreenState(
            book = values[0] as BookEntity?,
            files = values[1] as List<BookFileEntity>,
            chapters = values[2] as List<ChapterEntity>,
            bookmarks = values[3] as List<BookmarkEntity>,
            characters = values[4] as List<CharacterEntity>,
            subtitles = subtitles.value,
            equalizerBands = values[5] as List<Int>,
            volumeBoostDb = values[6] as Int,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerScreenState())

    init {
        viewModelScope.launch {
            // 等 MediaController 连接完成再起播：connect() 未完成时 playBook 会因 controller==null
            // 直接返回，若此时已置门闩，该页将永远不自动起播（冷启动空转）。
            container.player.state.first { it.connected }
            val book = container.library.observeBook(bookId).first { true } ?: return@launch
            // 一次性门闩：state 首帧更新滞后会让 current.bookId 仍为旧值，
            // 导致重复触发 playBook 从开头重启播放。自动起播只允许发生一次。
            if (autoStarted) return@launch
            if (container.player.state.value.bookId != book.id) {
                val files = withContext(Dispatchers.IO) { container.library.files(book.id) }
                // 只有真正起播成功（playBook 返回 true）才置门闩；失败（如空文件/无 controller）允许下次重试。
                if (container.player.playBook(book, files)) autoStarted = true
            }
        }
        viewModelScope.launch {
            container.player.state.collect { player ->
                if (player.bookId == bookId) {
                    container.library.book(bookId) ?: return@collect
                    val now = System.currentTimeMillis()
                    if (player.positionMs > 0 && (now - lastSavedAt > 3_000 || player.fileIndex != lastSavedIndex)) {
                        lastSavedAt = now
                        lastSavedIndex = player.fileIndex
                        container.database.bookDao().updateProgress(bookId, player.fileIndex, player.positionMs)
                    }
                    loadSubtitlesFor(player.fileIndex)
                }
            }
        }
    }

    private var lastSubtitleFile = -1
    private var lastSavedAt = 0L
    private var lastSavedIndex = -1

    private fun loadSubtitlesFor(fileIndex: Int) {
        if (fileIndex == lastSubtitleFile) return
        lastSubtitleFile = fileIndex
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) { container.library.files(bookId) }
            val file = files.getOrNull(fileIndex) ?: return@launch
            val book = withContext(Dispatchers.IO) { container.library.book(bookId) } ?: return@launch
            val base = file.name.substringBeforeLast('.')
            // book.uri 是 buildDocumentUriUsingTree 产出的 document URI（指向本书文件夹本身），
            // 用 DocumentFile.fromTreeUri 解析它会被当成 tree root，实际列到的是导入根目录，
            // 于是永远找不到同目录的 .srt。改为用 DocumentsContract 直接列该 document 的子项。
            val bookTree = withContext(Dispatchers.IO) { runCatching { Uri.parse(book.rootUri) }.getOrNull() } ?: return@launch
            val bookDocId = withContext(Dispatchers.IO) {
                runCatching { DocumentsContract.getDocumentId(Uri.parse(book.uri)) }.getOrNull()
            } ?: return@launch
            val srtUri = withContext(Dispatchers.IO) {
                runCatching {
                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(bookTree, bookDocId)
                    container.application.contentResolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                        ), null, null, null,
                    )?.use { c ->
                        var found: String? = null
                        while (c.moveToNext()) {
                            val name = c.getString(1).orEmpty()
                            if (name.endsWith(".srt", true) && name.substringBeforeLast('.').contains(base, true)) {
                                found = c.getString(0)
                                break
                            }
                        }
                        found?.let { DocumentsContract.buildDocumentUriUsingTree(bookTree, it) }
                    }
                }.getOrNull()
            } ?: return@launch
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    container.application.contentResolver.openInputStream(srtUri)?.bufferedReader()?.use { it.readText() }
                }.getOrNull()
            } ?: return@launch
            subtitles.value = SrtParser.parse(text)
        }
    }

    fun addBookmark(title: String, note: String) {
        val player = container.player.state.value
        viewModelScope.launch {
            container.database.bookmarkDao().upsert(
                BookmarkEntity(
                    bookId = bookId,
                    fileIndex = player.fileIndex,
                    positionMs = player.positionMs,
                    title = title.ifBlank { "书签 ${player.fileIndex + 1}" },
                    note = note,
                )
            )
        }
    }

    fun deleteBookmark(bookmark: BookmarkEntity) {
        viewModelScope.launch { container.database.bookmarkDao().delete(bookmark) }
    }

    fun addCharacter(name: String, description: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            container.database.characterDao().upsert(CharacterEntity(bookId = bookId, name = name.trim(), description = description.trim()))
        }
    }

    fun deleteCharacter(character: CharacterEntity) {
        viewModelScope.launch { container.database.characterDao().delete(character) }
    }

    fun setSpeed(speed: Float) {
        container.player.setSpeed(speed)
        viewModelScope.launch { container.database.bookDao().updateSpeed(bookId, speed) }
    }

    fun setEqualizerBand(index: Int, value: Int) {
        viewModelScope.launch {
            val current = state.value.equalizerBands.toMutableList()
            current[index] = value.coerceIn(-15, 15)
            container.settings.setEqualizerBands(current)
        }
    }

    fun setVolumeBoost(db: Int) = viewModelScope.launch { container.settings.setVolumeBoostDb(db.coerceIn(0, 15)) }

    fun markFinished() {
        viewModelScope.launch { container.database.bookDao().updateState(bookId, com.shengyue.audiobook.data.db.BookState.FINISHED) }
    }

    class Factory(private val container: AppContainer, private val bookId: Long) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PlayerViewModel(container, bookId) as T
    }
}
