package com.shengyue.audiobook.ui.player

import android.provider.DocumentsContract
import androidx.core.net.toUri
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PlayerScreenState(
    val book: BookEntity? = null,
    val files: List<BookFileEntity> = emptyList(),
    val chapters: List<ChapterEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val characters: List<CharacterEntity> = emptyList(),
    val subtitles: List<SubtitleCue> = emptyList(),
    /** 是否已经尝试加载过字幕：用于区分「还在加载」和「确实没有字幕」，避免空提示闪烁。 */
    val subtitlesLoaded: Boolean = false,
    val equalizerBands: List<Int> = listOf(0, 0, 0, 0, 0),
    val volumeBoostDb: Int = 0,
    val autoRewind: String = "medium",
    val skipSilence: Boolean = false,
)

/**
 * 5 个数据库流的强类型组合。
 *
 * 原来 7 个流直接进 `combine`：Kotlin 的 typed overload 最多只有 5 个参数，7 个会退化到
 * `combine(vararg flows: Flow<T>)` 并把 T 推断成 `Any?`，lambda 收到的是 `Array<Any?>`；
 * 只能靠 `values[0] as BookEntity?` 这类 unchecked cast 取值（5 条编译警告）。
 * 运行时虽然顺序正确、暂时安全，但类型系统完全失效——任意一个流的类型改了编译器都不会报错。
 * 先归并成 5 个流以内的强类型中间态，再和设置项合并，彻底消除 cast。
 */
private data class PlayerCoreState(
    val book: BookEntity?,
    val files: List<BookFileEntity>,
    val chapters: List<ChapterEntity>,
    val bookmarks: List<BookmarkEntity>,
    val characters: List<CharacterEntity>,
)

/** 字幕加载结果：cues 为空且 loaded=true 表示「确认没有字幕」。 */
private data class SubtitleLoad(
    val cues: List<SubtitleCue> = emptyList(),
    val loaded: Boolean = false,
)

class PlayerViewModel(
    private val container: AppContainer,
    private val bookId: Long,
) : ViewModel() {
    private val subtitleLoad = MutableStateFlow(SubtitleLoad())

    /** 自动起播一次性门闩：必须在 init 之前初始化，防止回调把门闩重置。 */
    private var autoStarted = false

    // 这三个游标必须声明在 init 之前。Kotlin 按源码顺序执行属性初始化与 init 块，
    // viewModelScope 又是 Main.immediate：init 里 `state.collect{}` 对 StateFlow 的首帧
    // 可能同步执行，写下 lastSavedAt/lastSubtitleFile；如果字段声明在 init 之后，
    // 随后执行的 `= -1 / = 0L` 会把这些值覆盖回初值，表现为进度重复写、字幕重复解析。
    private var lastSubtitleFile = -1
    private var lastSavedAt = 0L
    private var lastSavedIndex = -1

    val state: StateFlow<PlayerScreenState> = combine(
        combine(
            container.library.observeBook(bookId),
            container.library.observeFiles(bookId),
            container.database.chapterDao().observeForBook(bookId),
            container.database.bookmarkDao().observeForBook(bookId),
            container.database.characterDao().observeForBook(bookId),
        ) { book, files, chapters, bookmarks, characters ->
            PlayerCoreState(book, files, chapters, bookmarks, characters)
        },
        container.settings.equalizerBands,
        container.settings.volumeBoostDb,
        subtitleLoad,
    ) { core, bands, boost, subtitles ->
        PlayerScreenState(
            book = core.book,
            files = core.files,
            chapters = core.chapters,
            bookmarks = core.bookmarks,
            characters = core.characters,
            subtitles = subtitles.cues,
            subtitlesLoaded = subtitles.loaded,
            equalizerBands = bands,
            volumeBoostDb = boost,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlayerScreenState())

    init {
        viewModelScope.launch {
            // 等 MediaController 连接完成再起播：connect() 未完成时 playBook 会因 controller==null
            // 直接返回，若此时已置门闩，该页将永远不自动起播（冷启动空转）。
            container.player.state.first { it.connected }
            val book = container.library.observeBook(bookId).first() ?: return@launch
            // 一次性门闩：state 首帧更新滞后会让 current.bookId 仍为旧值，
            // 导致重复触发 playBook 从开头重启播放。自动起播只允许发生一次。
            if (autoStarted) return@launch
            if (container.player.state.value.bookId != book.id) {
                val files = withContext(Dispatchers.IO) { container.library.files(book.id) }
                // 只有真正起播成功（playBook 返回 true）才置门闩：失败时门闩保持打开，
                // 下次重新进入本页（新 ViewModel）还会再试一次，不会永久卡在"不起播"。
                if (container.player.playBook(book, files)) autoStarted = true
            } else {
                // 已经在这本书上（例如从 MiniPlayer 再次进入）：不需要重复 setMediaItems，
                // 但门闩必须落下，否则之后任何一次 state 变化都可能再触发一次起播。
                autoStarted = true
            }
        }
        viewModelScope.launch {
            container.player.state.collect { player ->
                if (player.bookId == bookId) {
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

    /**
     * 字幕按「当前文件」懒加载。
     *
     * 注意：字幕结果不能再作为 `subtitles.value` 在 combine 的 transform 里被读取——
     * 那样它不是一个被观察的流，字幕加载完成后 combine 不会重新发射，UI 永远看不到字幕
     * （除非恰好有别的事件让数据库/设置流再发射一次）。所以这里用 [subtitleLoad] 作为
     * 第 4 个流参与合并。
     */
    private fun loadSubtitlesFor(fileIndex: Int) {
        if (fileIndex == lastSubtitleFile) return
        lastSubtitleFile = fileIndex
        // 切文件先清空并标记为「加载中」，避免上一集的字幕残留到新文件上
        subtitleLoad.value = SubtitleLoad()
        viewModelScope.launch {
            val cues = withContext(Dispatchers.IO) {
                runCatching { readSubtitles(fileIndex) }.getOrNull()
            }
            // 连续切集时旧任务可能后返回：只接受仍对应当前文件的结果
            if (fileIndex == lastSubtitleFile) {
                subtitleLoad.value = SubtitleLoad(cues.orEmpty(), loaded = true)
            }
        }
    }

    /** 在书籍目录里找同名 .srt。整段都是 SAF 查询，必须在 IO 线程调用。 */
    private suspend fun readSubtitles(fileIndex: Int): List<SubtitleCue> {
        val files = container.library.files(bookId)
        val file = files.getOrNull(fileIndex) ?: return emptyList()
        val book = container.library.book(bookId) ?: return emptyList()
        val base = file.name.substringBeforeLast('.')
        // book.uri 是 buildDocumentUriUsingTree 产出的 document URI（指向本书文件夹本身），
        // 用 DocumentFile.fromTreeUri 解析它会被当成 tree root，实际列到的是导入根目录，
        // 于是永远找不到同目录的 .srt。改为用 DocumentsContract 直接列该 document 的子项。
        val bookTree = runCatching { book.rootUri.toUri() }.getOrNull() ?: return emptyList()
        val bookDocId = runCatching { DocumentsContract.getDocumentId(book.uri.toUri()) }.getOrNull()
            ?: return emptyList()
        val srtUri = runCatching {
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
        }.getOrNull() ?: return emptyList()
        val text = runCatching {
            container.application.contentResolver.openInputStream(srtUri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull() ?: return emptyList()
        return SrtParser.parse(text)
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
