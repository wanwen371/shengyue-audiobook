package com.shengyue.audiobook.ui.player

import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import java.io.File
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shengyue.audiobook.AppContainer
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookFileEntity
import com.shengyue.audiobook.data.db.BookmarkEntity
import com.shengyue.audiobook.data.db.ChapterEntity
import com.shengyue.audiobook.data.db.CharacterEntity
import com.shengyue.audiobook.util.CueParser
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
    /**
     * 设置页「默认睡眠时长」（`SettingsRepository.sleepMinutes`，负数表示「本章结束」）。
     * 睡眠弹层用它把默认档位标成选中项/置顶——之前这个设置项可改可存，
     * 播放页却硬编码 5/10/…/90 档，等于改了没反应。
     */
    val sleepMinutes: Int = 15,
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

    // 游标必须声明在 init 之前。Kotlin 按源码顺序执行属性初始化与 init 块，
    // viewModelScope 又是 Main.immediate：init 里 `state.collect{}` 对 StateFlow 的首帧
    // 可能同步执行并写下 lastSubtitleFile；字段若声明在 init 之后，随后执行的
    // `= -1` 会把它覆盖回初值，表现为同一集字幕被反复解析。
    private var lastSubtitleFile = -1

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
        container.settings.sleepMinutes,
    ) { core, bands, boost, subtitles, sleepMinutes ->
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
            sleepMinutes = sleepMinutes,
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
                // 设置页「默认播放速度」真正落地的地方（此前该设置项没有任何消费方）。
                // book.playbackSpeed 恒为 1.0 时视为「这本书没单独调过速」，套用默认值；
                // 调过速的书（0.5–3.0 且 ≠ 1.0）保留自己的值，不被设置页覆盖。
                val defaultSpeed = container.settings.defaultSpeed.first()
                val speed = if (kotlin.math.abs(book.playbackSpeed - 1.0f) < 0.01f) defaultSpeed else book.playbackSpeed
                // 只有真正起播成功（playBook 返回 true）才置门闩：失败时门闩保持打开，
                // 下次重新进入本页（新 ViewModel）还会再试一次，不会永久卡在"不起播"。
                if (container.player.playBook(book, files, startSpeed = speed)) {
                    autoStarted = true
                }
            } else {
                // 已经在这本书上（例如从 MiniPlayer 再次进入）：不需要重复 setMediaItems，
                // 但门闩必须落下，否则之后任何一次 state 变化都可能再触发一次起播。
                autoStarted = true
            }
        }
        viewModelScope.launch {
            container.player.state.collect { player ->
                if (player.bookId == bookId) {
                    // 这里**不再**写 books.currentPositionMs。播放进度由 PlaybackService 独占落盘
                    // （每 5 秒、暂停、换集、onDestroy 各写一次），UI 层曾经额外每 3 秒写一遍，
                    // 两条写入没有共同序列化点：服务侧刚写下的集号可能被 UI 侧更旧的 positionMs
                    // 覆盖，表现为「切集后重开又从上一集开始」。UI 只负责订阅状态与加载字幕。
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
                val entries = buildList {
                    while (c.moveToNext()) {
                        add(c.getString(0) to c.getString(1).orEmpty())
                    }
                }
                val found = pickMatchingSubtitleId(entries, base)
                found?.let { DocumentsContract.buildDocumentUriUsingTree(bookTree, it) }
            }
        }.getOrNull() ?: return emptyList()
        // 必须按字节读再交给 CueParser.decode 做编码探测。
        // 之前用 bufferedReader()（固定 UTF-8）：国内字幕多为 GBK/Big5，整片乱码，
        // 表现为「字幕开关是开的、但播放页从不显示字幕」，而且不会报错。
        val text = runCatching {
            container.application.contentResolver.openInputStream(srtUri)?.use { input ->
                // 字幕文件正常只有几十 KB；设上限是为了防止选中一个巨大的文本文件时把内存打满
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                while (buffer.size() < MAX_SUBTITLE_BYTES) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    buffer.write(chunk, 0, read)
                }
                CueParser.decode(buffer.toByteArray())
            }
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

    fun setCover(uri: Uri) {
        viewModelScope.launch {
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
            } ?: return@launch
            container.database.bookDao().updateCoverUri(bookId, savedUri)
            container.player.updateArtworkUri(bookId, savedUri)
        }
    }

    fun clearCover() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val coversDir = File(container.application.filesDir, "covers")
                val prefix = "book_${bookId}_"
                coversDir.listFiles { f -> f.name.startsWith(prefix) }?.forEach { it.delete() }
            }
            container.database.bookDao().updateCoverUri(bookId, null)
            container.player.updateArtworkUri(bookId, null)
        }
    }

    private companion object {
        /** 字幕文件大小上限（4 MB）：异常大的文本文件不应把整个字节数组读进内存。 */
        const val MAX_SUBTITLE_BYTES = 4 * 1024 * 1024
    }

    class Factory(private val container: AppContainer, private val bookId: Long) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PlayerViewModel(container, bookId) as T
    }
}

internal fun pickMatchingSubtitleId(entries: List<Pair<String, String>>, base: String): String? {
    if (base.isBlank()) return null
    val srtEntries = entries.filter { (_, name) -> name.endsWith(".srt", ignoreCase = true) }
    srtEntries.firstOrNull { (_, name) ->
        name.substringBeforeLast('.').equals(base, ignoreCase = true)
    }?.let { return it.first }

    return srtEntries.firstOrNull { (_, name) ->
        val stem = name.substringBeforeLast('.')
        startsWithBoundary(stem, base) || startsWithBoundary(base, stem)
    }?.first
}

private fun startsWithBoundary(text: String, prefix: String): Boolean {
    if (text.length <= prefix.length || !text.startsWith(prefix, ignoreCase = true)) return false
    val next = text[prefix.length]
    return !next.isLetterOrDigit()
}
