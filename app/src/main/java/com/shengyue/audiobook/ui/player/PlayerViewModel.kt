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
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import android.net.Uri
import androidx.documentfile.provider.DocumentFile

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
            container.library.observeBook(bookId).collect { book ->
                if (book == null) return@collect
                val current = container.player.state.value
                if (current.bookId != book.id) {
                    val files = container.library.files(book.id)
                    container.player.playBook(book, files)
                }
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
            val files = container.library.files(bookId)
            val file = files.getOrNull(fileIndex) ?: return@launch
            val book = container.library.book(bookId) ?: return@launch
            val base = file.name.substringBeforeLast('.')
            val folder = runCatching { DocumentFile.fromTreeUri(container.application, Uri.parse(book.uri)) }.getOrNull() ?: return@launch
            val srt = runCatching {
                folder.listFiles().firstOrNull {
                    it.isFile && it.name?.endsWith(".srt", true) == true &&
                        it.name.orEmpty().substringBeforeLast('.').contains(base, true)
                }
            }.getOrNull() ?: return@launch
            val text = runCatching {
                container.application.contentResolver.openInputStream(srt.uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull() ?: return@launch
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
