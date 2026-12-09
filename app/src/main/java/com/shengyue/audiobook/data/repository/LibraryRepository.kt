package com.shengyue.audiobook.data.repository

import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.shengyue.audiobook.data.db.AppDatabase
import com.shengyue.audiobook.data.db.BookDao
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookFileDao
import com.shengyue.audiobook.data.db.BookFileEntity
import com.shengyue.audiobook.data.db.ChapterDao
import com.shengyue.audiobook.data.db.ChapterEntity
import com.shengyue.audiobook.data.prefs.SettingsRepository
import com.shengyue.audiobook.util.AudioFormats
import com.shengyue.audiobook.util.CueParser
import com.shengyue.audiobook.util.NaturalSort
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class ImportPhase { DISCOVERING, READING, SAVING, DONE }

data class ScanProgress(
    val phase: ImportPhase = ImportPhase.DISCOVERING,
    val currentName: String = "",
    val booksFound: Int = 0,
    val filesFound: Int = 0,
    val processedFiles: Int = 0,
    val totalFiles: Int = 0,
    val bytesFound: Long = 0,
    val elapsedMs: Long = 0,
)

data class ScanResult(
    val books: Int,
    val files: Int,
    val elapsedMs: Long,
    val skippedFiles: Int,
    val errors: List<String>,
)

private data class DocEntry(
    val uri: Uri,
    val name: String,
    val size: Long,
    val mime: String,
    val isDir: Boolean,
)

private data class BookSeed(
    val folderUri: Uri,
    val folderName: String,
    val rootUri: String,
    val files: List<DocEntry>,
    val children: List<DocEntry>,
    val bytes: Long,
)

private data class BookDraft(
    val seed: BookSeed,
    val title: String,
    val author: String,
    val coverUri: String?,
    val totalDurationMs: Long,
    val durations: List<Long>,
    val chapters: List<ChapterEntity>,
)

/**
 * SAF importer with a strict performance contract.
 *
 * Key choices:
 *  - one DocumentsContract cursor per directory (no DocumentFile property storm);
 *  - file-level bounded concurrency (6 IO permits), so a single folder with
 *    3000 files does not collapse to one thread;
 *  - no audio payload is retained; only container headers and bounded artwork;
 *  - DB writes in batches of 50 books, each a Room transaction;
 *  - cancellation is checked between every directory and every file probe;
 *  - only roots that were successfully read participate in stale-book cleanup.
 */
class LibraryRepository(
    private val context: Context,
    private val database: AppDatabase,
    private val bookDao: BookDao,
    private val bookFileDao: BookFileDao,
    private val chapterDao: ChapterDao,
    private val settings: SettingsRepository,
) {
    val books: Flow<List<BookEntity>> = bookDao.observeAll()
    private val importMutex = Mutex()

    fun observeBook(id: Long): Flow<BookEntity?> = bookDao.observeById(id)

    suspend fun book(id: Long): BookEntity? = bookDao.getById(id)

    fun observeFiles(bookId: Long): Flow<List<BookFileEntity>> = bookFileDao.observeForBook(bookId)

    suspend fun files(bookId: Long): List<BookFileEntity> = bookFileDao.getForBook(bookId)

    suspend fun importRoot(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            settings.addRoot(uri.toString())
            true
        }.getOrDefault(false)
    }

    suspend fun removeRoot(uri: String) = settings.removeRoot(uri)

    suspend fun scanAll(
        onProgress: (ScanProgress) -> Unit = {},
        maxParallelism: Int = DEFAULT_PARALLELISM,
    ): ScanResult = importMutex.withLock {
        withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        val roots = settings.roots.first().toList()
        val errors = mutableListOf<String>()
        val seeds = mutableListOf<BookSeed>()
        val readableRoots = mutableSetOf<String>()
        val seenByRoot = mutableMapOf<String, MutableSet<String>>()
        var skipped = 0
        var totalFiles = 0
        var totalBytes = 0L
        var exceededLimit = false
        var lastDiscoveryEmit = 0L

        // Phase 1 — one cursor per directory.
        for (rootUri in roots) {
            currentCoroutineContext().ensureActive()
            val root = runCatching { Uri.parse(rootUri) }.getOrNull() ?: continue
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(root) }.getOrNull()
            if (rootDocId == null) {
                errors += "无法访问根目录：$rootUri"
                continue
            }
            val before = seeds.size
            // 根目录自身若直接含音频，也需要真实文件夹名：反查根 documentId 的 display name。
            val rootDisplayName = queryDisplayName(root, rootDocId)
            val discovered = runCatching { discover(root, rootDocId, rootUri, seeds, rootDisplayName, isRoot = true) }
            if (discovered.isFailure) {
                errors += "根目录读取失败：${rootUri}"
                // Discard partially discovered books for an unreadable root.
                while (seeds.size > before) seeds.removeAt(seeds.size - 1)
                continue
            }
            readableRoots += rootUri
            val rootSeen = mutableSetOf<String>()
            seeds.drop(before).forEach { seed ->
                rootSeen += seed.folderUri.toString()
                skipped += seed.children.count { it.mime.startsWith("audio/") } - seed.files.size
                totalFiles += seed.files.size
                totalBytes += seed.bytes
                if (totalFiles > MAX_FILES || totalBytes > MAX_TOTAL_BYTES) exceededLimit = true
                val now = System.currentTimeMillis()
                if (now - lastDiscoveryEmit >= 200 || seeds.size == 1) {
                    lastDiscoveryEmit = now
                    onProgress(
                        ScanProgress(
                            phase = ImportPhase.DISCOVERING,
                            currentName = seed.folderName,
                            booksFound = seeds.size,
                            filesFound = totalFiles,
                            totalFiles = totalFiles,
                            bytesFound = totalBytes,
                            elapsedMs = now - startedAt,
                        )
                    )
                }
            }
            seenByRoot[rootUri] = rootSeen
        }

        if (exceededLimit) {
            return@withContext ScanResult(
                books = 0,
                files = 0,
                elapsedMs = System.currentTimeMillis() - startedAt,
                skippedFiles = skipped,
                errors = listOf("本次导入超过上限（$MAX_FILES 个文件 / ${MAX_TOTAL_BYTES / 1024 / 1024 / 1024} GB），请分批导入。"),
            )
        }

        // Phase 2 — file-level bounded concurrency.
        val processed = AtomicInteger(0)
        val lastEmit = AtomicLong(0L)
        val semaphore = Semaphore(maxParallelism.coerceAtLeast(1))
        fun emitReading(name: String, done: Int, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastEmit.get() < 250) return
            lastEmit.set(now)
            onProgress(
                ScanProgress(
                    phase = ImportPhase.READING,
                    currentName = name,
                    booksFound = seeds.size,
                    filesFound = totalFiles,
                    processedFiles = done,
                    totalFiles = totalFiles,
                    bytesFound = totalBytes,
                    elapsedMs = now - startedAt,
                )
            )
        }
        val drafts = coroutineScope {
            seeds.map { seed ->
                async(Dispatchers.IO) {
                    val draft = readBook(seed, semaphore) { fileDone ->
                        emitReading(seed.folderName, processed.addAndGet(fileDone))
                    }
                    emitReading(seed.folderName, processed.get(), force = true)
                    draft
                }
            }.awaitAll()
        }

        // Phase 3 — batched transactions; progress advances per chunk.
        val saved = AtomicInteger(0)
        drafts.chunked(SAVE_BATCH_SIZE).forEach { chunk ->
            currentCoroutineContext().ensureActive()
            database.runInTransaction { chunk.forEach { writeBook(it) } }
            saved.addAndGet(chunk.size)
            onProgress(
                ScanProgress(
                    phase = ImportPhase.SAVING,
                    booksFound = saved.get(),
                    filesFound = totalFiles,
                    processedFiles = (saved.get().toFloat() / drafts.size * totalFiles).toInt(),
                    totalFiles = totalFiles,
                    bytesFound = totalBytes,
                    elapsedMs = System.currentTimeMillis() - startedAt,
                )
            )
        }

        // Phase 4 — root-scoped stale cleanup. Never delete from unreadable roots.
        database.runInTransaction {
            readableRoots.forEach { rootUri ->
                val seen = seenByRoot[rootUri] ?: return@forEach
                bookDao.getAllBlocking()
                    .filter { it.rootUri == rootUri && it.uri !in seen }
                    .forEach { bookDao.deleteBlocking(it.id) }
            }
        }

        val elapsed = System.currentTimeMillis() - startedAt
        Log.i("ShengYueImport", "import finished: books=${drafts.size} files=$totalFiles skipped=$skipped elapsedMs=$elapsed")
        onProgress(
            ScanProgress(
                phase = ImportPhase.DONE,
                booksFound = drafts.size,
                filesFound = totalFiles,
                processedFiles = totalFiles,
                totalFiles = totalFiles,
                bytesFound = totalBytes,
                elapsedMs = elapsed,
            )
        )
        ScanResult(drafts.size, totalFiles, elapsed, skipped, errors)
    }
    }

    /** One DocumentsContract query per directory; returns in-memory descriptors. */
    private fun listChildren(treeUri: Uri, parentDocumentId: String): List<DocEntry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
        )
        val out = ArrayList<DocEntry>()
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c: Cursor ->
            val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            val sizeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
            while (c.moveToNext()) {
                val id = c.getString(idIdx)
                val mime = c.getString(mimeIdx).orEmpty()
                val size = if (c.isNull(sizeIdx)) -1L else c.getLong(sizeIdx)
                out += DocEntry(
                    uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id),
                    name = c.getString(nameIdx).orEmpty(),
                    size = size,
                    mime = mime,
                    isDir = mime == DocumentsContract.Document.MIME_TYPE_DIR,
                )
            }
        }
        return out
    }

    /**
     * 查询某个 documentId 的真实显示名（文件夹名）。
     * parentDocumentId 本身不带名字信息，只能通过 DocumentsContract 反查 display name；
     * 失败时返回 null，由调用方回退到 documentId 片段。
     */
    private fun queryDisplayName(treeUri: Uri, documentId: String): String? = runCatching {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId)
        context.contentResolver.query(
            docUri,
            arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
            null, null, null,
        )?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0)?.takeIf { it.isNotBlank() } else null
        }
    }.getOrNull()

    private suspend fun discover(
        treeUri: Uri,
        parentDocumentId: String,
        rootUri: String,
        out: MutableList<BookSeed>,
        folderDisplayName: String?,
        isRoot: Boolean = false,
    ) {
        currentCoroutineContext().ensureActive()
        val children = listChildren(treeUri, parentDocumentId)
        val audio = children.filter { !it.isDir && AudioFormats.isAudio(it.name) }
        val subDirs = children.filter { it.isDir }
        // 用户选的导入根目录通常只是“书架”，即使混了几个散落音频也不应把整个书架并成一本书；
        // 只有根目录里没有任何子目录时，才把它本身当成一本书。
        val treatAsBook = audio.isNotEmpty() && (!isRoot || subDirs.isEmpty())
        if (treatAsBook) {
            val accepted = audio.filter { it.size <= 0 || it.size in 1..MAX_FILE_BYTES }
            if (accepted.isNotEmpty()) {
                // “文件夹即书”：本级含音频时，把子目录（多碟 disc1/、番外/）的音频并入同一本书，
                // 而不是让父目录和子目录各生成一本书——否则书库会凭空多出 disc1 这类碎片书。
                val allFiles = ArrayList(accepted)
                val allChildren = ArrayList(children)
                collectNestedAudio(treeUri, children, allFiles, allChildren)
                val sorted = allFiles.sortedWith(compareBy(NaturalSort) { it.name })
                out += BookSeed(
                    folderUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocumentId),
                    // 书名取真实文件夹名；documentId 片段（如 primary:Music/xxx）不是用户可见名称。
                    folderName = folderDisplayName?.takeIf { it.isNotBlank() }
                        ?: parentDocumentId.substringAfterLast('/').substringAfterLast(':').ifBlank { "未命名书籍" },
                    rootUri = rootUri,
                    files = sorted,
                    children = allChildren,
                    bytes = sorted.sumOf { if (it.size > 0) it.size else 0L },
                )
            }
            // 已成为一本书，不再把子目录单独成书（其音频已并入上面）。
            return
        }
        subDirs.forEach { child ->
            val childId = runCatching { DocumentsContract.getDocumentId(child.uri) }.getOrNull() ?: return@forEach
            // 子目录递归时直接使用 listChildren 已返回的 display name。
            discover(treeUri, childId, rootUri, out, child.name)
        }
    }

    /**
     * 递归收集子目录里的音频，并入当前这本书。
     *
     * 只用于“本级已经是书”的场景（多碟/番外放在子文件夹），不会改变
     * “有音频即书、无音频则下钻”的顶层发现规则。
     */
    private fun collectNestedAudio(
        treeUri: Uri,
        children: List<DocEntry>,
        files: MutableList<DocEntry>,
        allChildren: MutableList<DocEntry>,
    ) {
        children.filter { it.isDir }.forEach { dir ->
            val dirId = runCatching { DocumentsContract.getDocumentId(dir.uri) }.getOrNull() ?: return@forEach
            val nested = runCatching { listChildren(treeUri, dirId) }.getOrNull() ?: return@forEach
            allChildren += nested
            files += nested.filter { !it.isDir && AudioFormats.isAudio(it.name) && (it.size <= 0 || it.size in 1..MAX_FILE_BYTES) }
            // 继续下钻，覆盖“多碟/第一卷/disc1”这类再深一层布局。
            collectNestedAudio(treeUri, nested, files, allChildren)
        }
    }

    private suspend fun readBook(
        seed: BookSeed,
        semaphore: Semaphore,
        onFileDone: (Int) -> Unit,
    ): BookDraft = coroutineScope {
        currentCoroutineContext().ensureActive()
        val first = seed.files.first()
        val firstInfo = readFirstFileInfo(first)
        val durations = seed.files.map { file ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    currentCoroutineContext().ensureActive()
                    val duration = readDuration(file)
                    onFileDone(1)
                    duration
                }
            }
        }.awaitAll()
        val cueText = seed.children.firstOrNull { !it.isDir && it.name.endsWith(".cue", true) }?.let { readText(it) }
        val chapters = mutableListOf<ChapterEntity>()
        if (cueText != null) {
            CueParser.chaptersByFile(cueText, seed.files.map { it.name }).forEach { (fileIndex, cueChapters) ->
                cueChapters.forEach { chapter ->
                    chapters += ChapterEntity(bookId = 0, fileIndex = fileIndex, title = chapter.title, startMs = chapter.startMs)
                }
            }
        }
        if (chapters.isEmpty()) {
            seed.files.forEachIndexed { index, file ->
                chapters += ChapterEntity(bookId = 0, fileIndex = index, title = file.name, startMs = 0)
            }
        }
        BookDraft(
            seed = seed,
            // 书名一律用文件夹名：首文件内嵌标题常是单集/章节名，会把整本书显示错。
            title = seed.folderName,
            author = firstInfo.author?.takeIf { it.isNotBlank() } ?: "",
            coverUri = firstInfo.coverUri,
            totalDurationMs = durations.sum(),
            durations = durations,
            chapters = chapters,
        )
    }

    private fun writeBook(draft: BookDraft) {
        val folderUri = draft.seed.folderUri.toString()
        val existing = bookDao.getByUriBlocking(folderUri)
        val book = (existing ?: BookEntity(
            uri = folderUri,
            rootUri = draft.seed.rootUri,
            folderName = draft.seed.folderName,
        )).copy(
            rootUri = draft.seed.rootUri,
            folderName = draft.seed.folderName,
            // 重扫时同样以文件夹名覆盖 title，纠正历史数据里被首文件元数据覆盖的书名。
            title = draft.seed.folderName,
            author = draft.author,
            coverUri = draft.coverUri,
            totalDurationMs = draft.totalDurationMs,
            fileCount = draft.seed.files.size,
        )
        val bookId = if (existing == null) bookDao.insertBlocking(book) else {
            bookDao.updateBlocking(book)
            existing.id
        }
        bookFileDao.deleteForBookBlocking(bookId)
        bookFileDao.insertAllBlocking(
            draft.seed.files.mapIndexed { index, file ->
                BookFileEntity(
                    bookId = bookId,
                    uri = file.uri.toString(),
                    name = file.name,
                    index = index,
                    durationMs = draft.durations[index],
                    sizeBytes = if (file.size > 0) file.size else 0L,
                )
            }
        )
        chapterDao.deleteForBookBlocking(bookId)
        chapterDao.insertAllBlocking(draft.chapters.map { it.copy(bookId = bookId) })
    }

    private data class FirstFileInfo(val title: String?, val author: String?, val coverUri: String?)

    /** One retriever per book: title + artist + bounded embedded artwork. */
    private fun readFirstFileInfo(file: DocEntry): FirstFileInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, file.uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            val author = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
            var coverUri: String? = null
            val bytes = retriever.embeddedPicture
            if (bytes != null && bytes.size <= MAX_EMBEDDED_COVER_BYTES) {
                val dir = File(context.filesDir, "covers").apply { mkdirs() }
                val out = File(dir, sha256(file.uri.toString()) + ".jpg")
                FileOutputStream(out).use { it.write(bytes) }
                coverUri = out.toURI().toString()
            }
            FirstFileInfo(title, author, coverUri)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            FirstFileInfo(null, null, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readDuration(file: DocEntry): Long {
        val extractor = MediaExtractor()
        return try {
            context.contentResolver.openFileDescriptor(file.uri, "r")?.use { pfd ->
                extractor.setDataSource(pfd.fileDescriptor)
                var duration = 0L
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    if (format.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("audio/")) {
                        if (format.containsKey(MediaFormat.KEY_DURATION)) duration = format.getLong(MediaFormat.KEY_DURATION) / 1000
                        break
                    }
                }
                duration
            } ?: 0L
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun readText(file: DocEntry): String? {
        if (file.size > MAX_CUE_BYTES) return null
        return runCatching {
            context.contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    companion object {
        const val DEFAULT_PARALLELISM = 10
        const val MAX_FILE_BYTES = 500L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 100L * 1024 * 1024 * 1024
        const val MAX_FILES = 10_000
        const val SAVE_BATCH_SIZE = 50
        private const val MAX_EMBEDDED_COVER_BYTES = 8 * 1024 * 1024
        private const val MAX_CUE_BYTES = 1 * 1024 * 1024
    }
}

