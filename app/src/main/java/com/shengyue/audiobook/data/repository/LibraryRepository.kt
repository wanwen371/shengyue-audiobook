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
import androidx.core.net.toUri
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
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
    /**
     * 因超过 [LibraryRepository.MAX_FILE_BYTES] 被丢弃的音频数量。
     *
     * 之前是拿「children 里 mime 以 audio 开头的数量 − files.size」估算的：provider
     * 经常把 mp3/m4b 报成 application/octet-stream 或视频类型，这个差值会变成负数，
     * 界面上的「跳过 N 个超大文件」就会错乱。改成在发现阶段精确计数。
     */
    val skippedFiles: Int = 0,
)

/** 多碟合并的结果：跳过的超大文件数 + 是否完整读取（有子目录读失败时为 false）。 */
private data class NestedAudio(
    val skipped: Int,
    val complete: Boolean,
)

private data class BookDraft(
    val seed: BookSeed,
    val title: String,
    val author: String,
    val coverUri: String?,
    // 总时长不在这里算：写入时要和「旧记录里可复用的时长」合并后再求和（见 writeBook）。
    val durations: List<Long>,
    val chapters: List<ChapterEntity>,
)

/**
 * SAF importer with a strict performance contract.
 *
 * Key choices:
 *  - one DocumentsContract cursor per directory (no DocumentFile property storm);
 *  - file-level bounded concurrency ([DEFAULT_PARALLELISM] IO permits), so a single folder
 *    with 3000 files does not collapse to one thread, and 300 books do not open 300 native
 *    decoders at once;
 *  - no audio payload is retained; only container headers and bounded artwork;
 *  - DB writes in batches of 50 books, each a Room transaction;
 *  - cancellation is checked between every directory and every file probe;
 *  - only roots that were read *completely* participate in stale-book cleanup.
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

    /**
     * 封面/作者解析的隔离线程池。
     *
     * MediaMetadataRetriever 的原生解析没有超时接口，个别损坏文件会让 setDataSource /
     * embeddedPicture 永久阻塞（docs/04 里「某些文件会卡几十秒」说的就是它）。阻塞中的
     * 原生调用无法被中断，所以只能放到独立线程里「等一段时间然后放弃」。
     * 用缓存线程池而不是单线程：一个卡死的线程不能把后续所有书都堵住。
     */
    private val coverProbeExecutor = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "shengyue-cover-probe").apply { isDaemon = true }
    }

    /** 本次扫描里已经超时放弃的封面解析次数；超过上限就不再尝试，避免泄漏线程。 */
    private val coverProbeHangs = AtomicInteger(0)

    fun observeBook(id: Long): Flow<BookEntity?> = bookDao.observeById(id)

    /** 手动选取封面图片：复制到应用私有 covers 目录并更新数据库记录。 */
    suspend fun setCustomCover(bookId: Long, sourceUri: Uri): String? = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "covers").apply { mkdirs() }
        val out = File(dir, "custom_${bookId}_${System.currentTimeMillis()}.jpg")
        val copied = runCatching {
            context.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(out).use { output -> input.copyTo(output) }
                true
            } ?: false
        }.getOrDefault(false)
        if (!copied || !out.exists() || out.length() == 0L) {
            runCatching { out.delete() }
            return@withContext null
        }
        val uriStr = Uri.fromFile(out).toString()
        bookDao.updateCover(bookId, uriStr)
        // 清理同一本书旧的手动封面文件，避免堆积
        dir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.startsWith("custom_${bookId}_") && file.name != out.name) {
                runCatching { file.delete() }
            }
        }
        uriStr
    }

    suspend fun book(id: Long): BookEntity? = bookDao.getById(id)

    fun observeFiles(bookId: Long): Flow<List<BookFileEntity>> = bookFileDao.observeForBook(bookId)

    suspend fun files(bookId: Long): List<BookFileEntity> = bookFileDao.getForBook(bookId)

    suspend fun importRoot(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        // 授权与持久化分两步处理，失败时把已经拿到的授权还回去：
        // 旧实现把两步塞进同一个 try，addRoot（DataStore 写入）失败时权限已经被 take 走
        // 却没人释放，应用会永久持有一份自己都不记得的目录读权限；错误日志也会误报成
        // 「授权失败」，把 DataStore 写失败掩盖成权限问题。
        // 两个 catch 都必须先重抛 CancellationException：addRoot 是挂起函数，
        // 用 runCatching 会把取消当成失败吞掉（docs/05 §2.4）。
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w("ShengYueImport", "takePersistableUriPermission failed: $uri", error)
            return@withContext false
        }
        try {
            settings.addRoot(uri.toString())
            true
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w("ShengYueImport", "persist import root failed: $uri", error)
            releaseUriPermission(uri.toString())
            false
        }
    }

    /**
     * 移除导入根目录：删掉归属该根目录的书籍记录，并释放 SAF 持久化读权限。
     *
     * 旧实现只删 DataStore 里的 uri，留下两个后果：
     *  - 书籍仍留在库里，而 [scanAll] 的残留清理只处理「本次可读的根目录」，
     *    被移除的根目录永远不在此列，这些书会永久留在书架上，点开即播放失败；
     *  - SAF 权限不释放，系统一直替应用保留这个目录的读授权。
     * 顺序刻意是「先删记录再还权限」：反过来会有一小段时间书还在、URI 已无权访问。
     * 子表由 CASCADE 清理；sessions 表刻意不删，历史收听时长不因移除目录而缩水。
     */
    suspend fun removeRoot(uri: String) = withContext(Dispatchers.IO) {
        try {
            // 先算出「移除后仍然被配置」的根目录 documentId。父子目录同时被添加为根时，
            // 一本书可能挂在被移除的那个根下，但它的文件夹本身仍能经另一个根访问——
            // 这种书删掉就是白丢进度（下次扫描会把它重新导进来，但进度/书签回不来）。
            val remainingRootDocIds = settings.roots.first()
                .filter { it != uri }
                .mapNotNull { remaining -> runCatching { DocumentsContract.getTreeDocumentId(remaining.toUri()) }.getOrNull() }
            for (book in bookDao.getAll()) {
                if (book.rootUri != uri) continue
                if (remainingRootDocIds.any { coversFolder(it, book.uri) }) continue
                bookDao.delete(book.id)
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            // 删记录失败不应阻止释放权限与移除设置，否则根目录会卡在「移不掉」的状态。
            Log.w("ShengYueImport", "delete books of removed root failed: $uri", error)
        }
        // 每一步都单独兜底：这是 ViewModel 里 launch 直接调用的挂起函数，
        // 任何一步抛出去都会变成未捕获异常（应用崩溃），而移除根目录本身是「能降级完成」的操作。
        try {
            settings.removeRoot(uri)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            // 设置没删掉：下次扫描会重新导入这个根目录，只是这次先按用户意图清掉记录。
            Log.w("ShengYueImport", "persist root removal failed: $uri", error)
        }
        try {
            pruneOrphanCovers()
        } catch (error: Exception) {
            Log.w("ShengYueImport", "prune orphan covers failed", error)
        }
        releaseUriPermission(uri)
    }

    /**
     * 判断某个根目录的 documentId 是否覆盖 [bookUri] 指向的文件夹。
     *
     * 只对「路径型 documentId」成立（本地存储形如 `primary:Music/书架/三体`，层级体现在
     * docId 的 `/` 前缀上）。云盘等 provider 的 docId 是哈希串，无法判断层级，此时返回
     * false，调用方按「不覆盖」处理——宁可删掉可重新导入的记录，也不留下点不开的书。
     */
    private fun coversFolder(rootDocumentId: String, bookUri: String): Boolean {
        if (rootDocumentId.isBlank()) return false
        val bookDocumentId = runCatching { DocumentsContract.getDocumentId(bookUri.toUri()) }.getOrNull()
            ?: return false
        return bookDocumentId == rootDocumentId || bookDocumentId.startsWith("$rootDocumentId/")
    }

    /**
     * 删除一本（书架记录）并立刻回收它的封面文件。
     *
     * 只删父行即可：book_files / chapters / bookmarks / characters 都是 ON DELETE CASCADE。
     * 封面是 filesDir/covers 下的普通文件，数据库删不掉，旧实现要等下一次 [scanAll] 才回收；
     * 书架删除书籍时应当走这个方法，而不是直接 `bookDao().delete()`。
     */
    suspend fun deleteBook(id: Long) = withContext(Dispatchers.IO) {
        bookDao.delete(id)
        // 封面回收是附带清理：失败不该让「删除书籍」这件事在 UI 上报错。
        try {
            pruneOrphanCovers()
        } catch (error: Exception) {
            Log.w("ShengYueImport", "prune orphan covers failed", error)
        }
    }

    suspend fun scanAll(
        onProgress: (ScanProgress) -> Unit = {},
        maxParallelism: Int = DEFAULT_PARALLELISM,
    ): ScanResult = importMutex.withLock {
        withContext(Dispatchers.IO) {
        val startedAt = System.currentTimeMillis()
        // 按长度排序后再扫：DataStore 返回的是 Set，迭代顺序取决于哈希，而
        // 「父目录 + 子目录都被添加为根」时由谁收录这本书会决定 book.uri（folderUri 里带 treeUri）。
        // 顺序一旦变化，同一本书就会以新 uri 重新插入、旧行被当成残留删掉——进度和书签全丢。
        // 让更短的（也就是祖先）根目录优先，结果就与哈希顺序无关了。
        val roots = settings.roots.first().sortedWith(compareBy({ it.length }, { it }))
        // 进度回调会从 Phase 2 的多个 IO 线程并发进来（LibraryViewModel 里是
        // `_importState.value.copy(...)` 的读-改-写），用同步列表保证诊断信息不丢。
        val errors = java.util.Collections.synchronizedList(mutableListOf<String>())
        val seeds = mutableListOf<BookSeed>()
        val readableRoots = mutableSetOf<String>()
        val seenByRoot = mutableMapOf<String, MutableSet<String>>()
        // 跨根目录共享的 documentId 集合：父/子目录同时被添加为根时去重，避免重复书。
        val claimedDocIds = mutableSetOf<String>()
        var skipped = 0
        var totalFiles = 0
        var totalBytes = 0L
        var exceededLimit = false
        var lastDiscoveryEmit = 0L
        coverProbeHangs.set(0)

        // Phase 1 — one cursor per directory.
        for (rootUri in roots) {
            currentCoroutineContext().ensureActive()
            val root = runCatching { rootUri.toUri() }.getOrNull() ?: continue
            val rootDocId = runCatching { DocumentsContract.getTreeDocumentId(root) }.getOrNull()
            if (rootDocId == null) {
                errors += "无法访问根目录：$rootUri"
                continue
            }
            val before = seeds.size
            // 根目录自身若直接含音频，也需要真实文件夹名：反查根 documentId 的 display name。
            val rootDisplayName = queryDisplayName(root, rootDocId)
            val ctx = DiscoveryContext(root, rootUri, seeds, mutableListOf(), claimedDocIds)
            // discover 是挂起函数且内部会 ensureActive()，所以这里不能用 runCatching：
            // 它会把 CancellationException 当成「根目录读取失败」，取消信号就此丢失。
            val complete = try {
                discover(ctx, rootDocId, rootDisplayName, isRoot = true)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.w("ShengYueImport", "root discovery failed: $rootUri", error)
                errors += "根目录读取失败：$rootUri"
                // 该根目录下已发现的书全部丢弃，避免半截结果覆盖旧数据。
                while (seeds.size > before) seeds.removeAt(seeds.size - 1)
                continue
            }
            // 只有「完整读完」的根目录才允许参与 Phase 4 的残留清理：某个子目录读失败时，
            // 它下面的书不会出现在 seen 里，清理会把它们当成已删除——那才是真正的数据丢失。
            if (complete) {
                readableRoots += rootUri
            } else {
                errors += "部分子目录读取失败，本次不清理该根目录下的旧记录：$rootUri"
            }
            errors += ctx.warnings.take(MAX_WARNINGS_PER_ROOT)
            if (ctx.warnings.size > MAX_WARNINGS_PER_ROOT) {
                errors += "…另有 ${ctx.warnings.size - MAX_WARNINGS_PER_ROOT} 条目录读取告警"
            }
            val rootSeen = mutableSetOf<String>()
            for (index in before until seeds.size) {
                val seed = seeds[index]
                rootSeen += seed.folderUri.toString()
                skipped += seed.skippedFiles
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
            if (seeds.size == before) {
                // 可读但一个音频都没有：明确告诉用户，否则界面只显示「导入完成：0 本书」。
                errors += "根目录中没有找到音频文件：${rootDisplayName ?: rootUri}"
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
        val progressLock = Any()
        val semaphore = Semaphore(maxParallelism.coerceAtLeast(1))
        fun emitReading(name: String, done: Int, force: Boolean = false) {
            val now = System.currentTimeMillis()
            if (!force && now - lastEmit.get() < 250) return
            lastEmit.set(now)
            // 多个 IO 线程会同时回调；串行化后 UI 侧「读-改-写 StateFlow」才不会丢进度。
            synchronized(progressLock) {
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
        }
        val drafts = coroutineScope {
            seeds.map { seed ->
                async(Dispatchers.IO) {
                    val draft = try {
                        readBook(seed, semaphore) { fileDone ->
                            emitReading(seed.folderName, processed.addAndGet(fileDone))
                        }
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Exception) {
                        // 单本书解析失败不该让整批导入失败（旧实现会让 awaitAll 直接抛出，
                        // 300 本书里有一本坏文件就一本都存不进去）。
                        Log.w("ShengYueImport", "book read failed: ${seed.folderName}", error)
                        errors += "书籍解析失败：${seed.folderName}（${error.javaClass.simpleName}）"
                        null
                    }
                    emitReading(seed.folderName, processed.get(), force = true)
                    draft
                }
            }.awaitAll().filterNotNull()
        }

        // Phase 3 — batched transactions; progress advances per chunk.
        val saved = AtomicInteger(0)
        for (chunk in drafts.chunked(SAVE_BATCH_SIZE)) {
            currentCoroutineContext().ensureActive()
            // 书籍身份索引（authority + documentId → 已有行），用于「同一文件夹、不同 treeUri」的迁移。
            // folderUri 里带 treeUri：用户先加子目录、后加父目录时，同一个文件夹会得到两个不同的 uri，
            // 旧实现只按 uri 找旧行，于是插一条新书，再在 Phase 4 把旧行当残留删掉——播放进度、
            // 书签、人物表全部丢失。这里按 documentId 认领旧行，命中时把 uri/rootUri 迁到新值。
            // 每批重建一次（books 表通常只有几百行）：上一批若整体回滚，内存中的 id 会指向不存在的行，
            // 拿它做 update 会静默影响 0 行，比多一次全表查询危险得多。
            val booksByDocId: MutableMap<String, BookEntity> = bookDao.getAllBlocking()
                .mapNotNull { book -> bookFolderKey(book.uri)?.let { key -> key to book } }
                .toMap()
                .toMutableMap()
            val written = try {
                // writeBook 里的 delete+insert 靠这个事务保证原子性：insertAll 失败会整体回滚，
                // 不会出现「文件记录被删掉、新记录没写进去」的中间态。
                database.runInTransaction { chunk.forEach { writeBook(it, booksByDocId) } }
                true
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                // 一批失败只丢这一批（事务已回滚），已经提交的批次和数据库保持一致。
                Log.w("ShengYueImport", "batch write failed", error)
                errors += "写入书库失败（本批 ${chunk.size} 本已回滚）：${error.message ?: error.javaClass.simpleName}"
                false
            }
            if (written) saved.addAndGet(chunk.size)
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
        // 一次全表查询后在内存里按根目录分组：旧实现是每个根目录各查一次全表（N 个根 N 次全表扫）。
        // 残留清理是「收尾」而非导入本身：它失败（库被占用、磁盘满）不该把已经写成功的书
        // 整体报成导入失败，所以只记录告警，继续返回本次导入结果。
        try {
            database.runInTransaction {
                val allBooks = bookDao.getAllBlocking()
                for (rootUri in readableRoots) {
                    val seen = seenByRoot[rootUri] ?: continue
                    for (book in allBooks) {
                        if (book.rootUri == rootUri && book.uri !in seen) bookDao.deleteBlocking(book.id)
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w("ShengYueImport", "stale book cleanup failed", error)
            errors += "残留记录清理失败：${error.message ?: error.javaClass.simpleName}"
        }
        // 书被删掉后 filesDir/covers 里的图片不会自己消失，按「仍被引用的封面」回收一次。
        // 回收失败同样不该让整次导入失败（这里没有挂起点，不存在吞取消信号的问题）。
        try {
            pruneOrphanCovers()
        } catch (error: Exception) {
            Log.w("ShengYueImport", "prune orphan covers failed", error)
        }

        val elapsed = System.currentTimeMillis() - startedAt
        // 上报「真正写成功」的本数而不是 drafts.size：某一批事务回滚时，旧口径会把失败的那批
        // 也算进「导入完成 N 本书」，界面结果与实际书库不一致。
        val savedBooks = saved.get()
        Log.i("ShengYueImport", "import finished: books=$savedBooks/${drafts.size} files=$totalFiles skipped=$skipped elapsedMs=$elapsed")
        onProgress(
            ScanProgress(
                phase = ImportPhase.DONE,
                booksFound = savedBooks,
                filesFound = totalFiles,
                processedFiles = totalFiles,
                totalFiles = totalFiles,
                bytesFound = totalBytes,
                elapsedMs = elapsed,
            )
        )
        ScanResult(savedBooks, totalFiles, elapsed, skipped, errors)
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
        // query 返回 null 表示 provider 这次没给出结果（掉线、超时、被回收），
        // 绝不能当成「空目录」：空目录会让 Phase 4 把该根目录下的书当成已删除全部清掉。
        // 抛出去由调用方按「这个目录读失败」处理，从而跳过残留清理。
        val cursor: Cursor = context.contentResolver.query(childrenUri, projection, null, null, null)
            ?: throw IllegalStateException("SAF cursor unavailable: $parentDocumentId")
        cursor.use { c ->
            val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
            // 部分 provider 不返回 COLUMN_SIZE，getColumnIndexOrThrow 会直接抛，让整本书读不到。
            // 取不到时按「大小未知」处理（-1），后续尺寸过滤会放行。
            val sizeIdx = c.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
            while (c.moveToNext()) {
                val id = c.getString(idIdx)
                val mime = c.getString(mimeIdx).orEmpty()
                val size = if (sizeIdx < 0 || c.isNull(sizeIdx)) -1L else c.getLong(sizeIdx)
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

    /**
     * 一次根目录扫描的发现上下文。
     *
     * 把 treeUri / 输出列表 / 告警打包，避免递归函数挂一长串参数。
     * [claimedDocIds] 跨根目录共享：同一物理文件夹被「父目录 + 子目录」两个根同时发现时，
     * 它们的 treeUri 不同 → folderUri 不同 → 会变成书架上两本同名书，用 documentId 去重。
     */
    private class DiscoveryContext(
        val treeUri: Uri,
        val rootUri: String,
        val out: MutableList<BookSeed>,
        val warnings: MutableList<String>,
        val claimedDocIds: MutableSet<String>,
    ) {
        /** 本次根目录扫描里已经展开过的 documentId，用来阻断 provider 返回的环。 */
        val visited: MutableSet<String> = mutableSetOf()
    }

    /**
     * 递归发现书籍。
     *
     * @return true 表示这棵子树完整读完了。任一子目录读取失败都会返回 false——调用方
     * 据此把该根目录排除在「残留清理」之外，否则读失败目录下的书会被当成已删除。
     */
    private suspend fun discover(
        ctx: DiscoveryContext,
        parentDocumentId: String,
        folderDisplayName: String?,
        isRoot: Boolean = false,
        depth: Int = 0,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        // 深度与环路保护：SAF 目录树在异常 provider 上可能自引用或极深嵌套，
        // 无界递归会 StackOverflowError（那是 Error，普通 catch 也救不回来）。
        if (depth > MAX_SCAN_DEPTH) {
            ctx.warnings += "目录层级过深，已跳过：${folderDisplayName ?: parentDocumentId}"
            return false
        }
        if (!ctx.visited.add(parentDocumentId)) {
            ctx.warnings += "检测到循环目录，已跳过：${folderDisplayName ?: parentDocumentId}"
            return false
        }
        val children = listChildren(ctx.treeUri, parentDocumentId)
        // 双参数版本同时看扩展名与 MIME：`AudioFormats.isAudio(name, mime)` 早就写好了，
        // 但全项目一直只调单参数版本，等于「扩展名缺失/写错」的音频（provider 常见：
        // 无扩展名、`.bin`、MIME 报成 audio/*）在发现阶段直接被漏掉，导不进来。
        val audio = children.filter { !it.isDir && AudioFormats.isAudio(it.name, it.mime) }
        val subDirs = children.filter { it.isDir }
        // 用户选的导入根目录通常只是“书架”，即使混了几个散落音频也不应把整个书架并成一本书；
        // 只有根目录里没有任何子目录时，才把它本身当成一本书。
        val treatAsBook = audio.isNotEmpty() && (!isRoot || subDirs.isEmpty())
        if (treatAsBook) {
            val accepted = audio.filter { it.size <= 0 || it.size in 1..MAX_FILE_BYTES }
            if (accepted.isNotEmpty()) {
                if (!ctx.claimedDocIds.add(parentDocumentId)) {
                    // 同一物理文件夹已被另一个根目录收录：跳过，避免书架出现两本同名书。
                    ctx.warnings += "同一文件夹被多个根目录覆盖，已跳过：${folderDisplayName ?: parentDocumentId}"
                    return true
                }
                // “文件夹即书”：本级含音频时，把子目录（多碟 disc1/、番外/）的音频并入同一本书，
                // 而不是让父目录和子目录各生成一本书——否则书库会凭空多出 disc1 这类碎片书。
                val allFiles = ArrayList(accepted)
                val allChildren = ArrayList(children)
                val nested = collectNestedAudio(ctx, children, allFiles, allChildren, depth)
                val sorted = allFiles.sortedWith(compareBy(NaturalSort) { it.name })
                ctx.out += BookSeed(
                    folderUri = DocumentsContract.buildDocumentUriUsingTree(ctx.treeUri, parentDocumentId),
                    // 书名取真实文件夹名；documentId 片段（如 primary:Music/xxx）不是用户可见名称。
                    folderName = folderDisplayName?.takeIf { it.isNotBlank() }
                        ?: parentDocumentId.substringAfterLast('/').substringAfterLast(':').ifBlank { "未命名书籍" },
                    rootUri = ctx.rootUri,
                    files = sorted,
                    children = allChildren,
                    bytes = sorted.sumOf { if (it.size > 0) it.size else 0L },
                    // 精确统计「因超过单文件上限被丢弃」的音频，不再用 mime 数量做差（会为负）。
                    skippedFiles = (audio.size - accepted.size) + nested.skipped,
                )
                return nested.complete
            }
            // 本级音频全部超过单文件上限：不能把它当一本书，但必须继续下钻，
            // 否则这个目录下所有子目录里的书都会被一起吞掉（旧实现在这里直接 return 了）。
        }
        var complete = true
        for (child in subDirs) {
            val childId = runCatching { DocumentsContract.getDocumentId(child.uri) }.getOrNull()
            if (childId == null) {
                ctx.warnings += "无法读取目录标识：${child.name}"
                complete = false
                continue
            }
            // 单个子目录读失败不应该让整个根目录导入失败（旧实现会让整批书一起消失）。
            val childComplete = try {
                discover(ctx, childId, child.name, isRoot = false, depth = depth + 1)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.w("ShengYueImport", "directory read failed: ${child.name}", error)
                ctx.warnings += "目录读取失败：${child.name}"
                false
            }
            if (!childComplete) complete = false
        }
        return complete
    }

    /**
     * 递归收集子目录里的音频，并入当前这本书。
     *
     * 只用于“本级已经是书”的场景（多碟/番外放在子文件夹），不会改变
     * “有音频即书、无音频则下钻”的顶层发现规则。
     */
    private suspend fun collectNestedAudio(
        ctx: DiscoveryContext,
        children: List<DocEntry>,
        files: MutableList<DocEntry>,
        allChildren: MutableList<DocEntry>,
        depth: Int,
    ): NestedAudio {
        if (depth >= MAX_SCAN_DEPTH + MAX_NESTED_DEPTH) {
            ctx.warnings += "多碟目录层级过深，已跳过剩余子目录"
            return NestedAudio(skipped = 0, complete = false)
        }
        var skipped = 0
        var complete = true
        for (dir in children) {
            if (!dir.isDir) continue
            val dirId = runCatching { DocumentsContract.getDocumentId(dir.uri) }.getOrNull()
            if (dirId == null) {
                complete = false
                continue
            }
            // provider 把祖先目录当成自己的子项时会无限递归，用 visited 直接剪掉。
            if (!ctx.visited.add(dirId)) {
                ctx.warnings += "检测到循环目录，已跳过：${dir.name}"
                continue
            }
            currentCoroutineContext().ensureActive()
            val nested = try {
                listChildren(ctx.treeUri, dirId)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                // 读不到某个碟目录只影响这本书的文件完整性，不能让整个扫描失败。
                Log.w("ShengYueImport", "nested directory read failed: ${dir.name}", error)
                ctx.warnings += "子目录读取失败：${dir.name}"
                complete = false
                continue
            }
            allChildren += nested
            // 这些子目录已经被并进当前这本书，登记成「已认领」：否则当用户把某个碟目录
            // 也单独添加为根目录时，discover 会把它再识别成一本书，同一批文件出现在两本书里
            // （书架上凭空多出「卷一」这种碎片书，播放进度也会分裂）。
            ctx.claimedDocIds.add(dirId)
            for (entry in nested) {
                if (entry.isDir || !AudioFormats.isAudio(entry.name, entry.mime)) continue
                if (entry.size <= 0 || entry.size in 1..MAX_FILE_BYTES) files += entry else skipped++
            }
            // 继续下钻，覆盖“多碟/第一卷/disc1”这类再深一层布局。
            val deeper = collectNestedAudio(ctx, nested, files, allChildren, depth + 1)
            skipped += deeper.skipped
            if (!deeper.complete) complete = false
        }
        return NestedAudio(skipped = skipped, complete = complete)
    }

    private suspend fun readBook(
        seed: BookSeed,
        semaphore: Semaphore,
        onFileDone: (Int) -> Unit,
    ): BookDraft? = coroutineScope {
        currentCoroutineContext().ensureActive()
        // discover 保证 files 非空（accepted.isNotEmpty() 才会建 seed）。这里仍然做防御：
        // 一次 NoSuchElementException 会让整批导入失败，代价太大。
        val first = seed.files.firstOrNull() ?: return@coroutineScope null
        // 封面/作者解析同样是 SAF + 原生解码，必须一起受全局并发上限约束：
        // 旧实现每本书直接开一个 MediaMetadataRetriever，300 本书就是 300 个并发原生解析。
        val firstInfo = semaphore.withPermit { readFirstFileInfoBounded(first) }
        // 分块提交：单本书 3000 个文件时不再一次性创建 3000 个协程。
        // awaitAll 保序，所以 durations 下标仍然和 seed.files 一一对应。
        val durations = ArrayList<Long>(seed.files.size)
        for (chunk in seed.files.chunked(FILE_PROBE_CHUNK)) {
            durations += chunk.map { file ->
                async(Dispatchers.IO) {
                    semaphore.withPermit {
                        currentCoroutineContext().ensureActive()
                        val duration = readDuration(file)
                        onFileDone(1)
                        duration
                    }
                }
            }.awaitAll()
        }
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
        } else {
            // CUE 只覆盖部分文件时（常见：只有第一卷带 cue 表），未覆盖的集会完全没有章节条目，
            // 播放页的章节列表就会缺集。给这些集补一条「文件名 + 0ms」的兜底章节。
            val covered = chapters.mapTo(HashSet()) { it.fileIndex }
            seed.files.forEachIndexed { index, file ->
                if (index !in covered) {
                    chapters += ChapterEntity(bookId = 0, fileIndex = index, title = file.name, startMs = 0)
                }
            }
            chapters.sortWith(compareBy<ChapterEntity>({ it.fileIndex }, { it.startMs }))
        }
        BookDraft(
            seed = seed,
            // 书名一律用文件夹名：首文件内嵌标题常是单集/章节名，会把整本书显示错。
            title = seed.folderName,
            author = firstInfo.author?.takeIf { it.isNotBlank() } ?: "",
            coverUri = firstInfo.coverUri,
            durations = durations,
            chapters = chapters,
        )
    }

    /**
     * 写一本书（必须在 Room 事务内调用）。
     *
     * [booksByDocId] 是本次扫描已建好的「authority + documentId → 已有行」索引，供
     * 「同一文件夹换了 treeUri」时迁移身份用；详见 `scanAll` Phase 3 的注释。
     */
    private fun writeBook(draft: BookDraft, booksByDocId: MutableMap<String, BookEntity>) {
        val folderUri = draft.seed.folderUri.toString()
        val folderKey = bookFolderKey(folderUri)
        // 先按 uri 精确匹配；找不到再按 documentId 认领——后者覆盖「同一物理文件夹
        // 因为换了一个 treeUri（先加子目录后加父目录）而 uri 变掉」的情况，
        // 认领后沿用旧行主键，进度/书签/人物表得以保留。
        val existing = bookDao.getByUriBlocking(folderUri)
            ?: folderKey?.let { booksByDocId[it] }
        val fileCount = draft.seed.files.size
        // 时长兜底：MediaExtractor 打不开文件（云盘离线、provider 抖动、文件被替换）时
        // readDuration 返回 0。旧实现原样写入，一次重扫就把已有集数时长和总时长清零，
        // 书库进度条按 0 计算、播放页总时长变 0。这里对「同一集号」沿用旧记录的时长，
        // 只有新值 > 0 才认为文件真的变了。
        val previousDurations: Map<Int, Long> = existing
            ?.takeIf { it.id != 0L }
            ?.let { bookFileDao.getForBookBlocking(it.id).associate { old -> old.index to old.durationMs } }
            ?: emptyMap()
        val durations = draft.durations.mapIndexed { index, duration ->
            if (duration > 0L) duration else previousDurations[index] ?: 0L
        }
        val totalDurationMs = durations.sum().takeIf { it > 0L } ?: (existing?.totalDurationMs ?: 0L)
        val base = existing ?: BookEntity(
            uri = folderUri,
            rootUri = draft.seed.rootUri,
            folderName = draft.seed.folderName,
        )
        val book = base.copy(
            // 认领旧的 documentId 行时，uri 会从旧 treeUri 迁到本次扫描的 treeUri。
            uri = folderUri,
            rootUri = draft.seed.rootUri,
            folderName = draft.seed.folderName,
            // 重扫时同样以文件夹名覆盖 title，纠正历史数据里被首文件元数据覆盖的书名。
            title = draft.seed.folderName,
            // 首文件解析失败时不要清掉已有的作者/封面：重扫不该让信息变少。
            author = draft.author.ifBlank { existing?.author ?: "" },
            coverUri = draft.coverUri ?: existing?.coverUri,
            totalDurationMs = totalDurationMs,
            fileCount = fileCount,
            // 文件变少（用户删了若干集）时把断点索引夹回合法范围，
            // 否则恢复播放会指向一个已经不存在的文件。
            currentFileIndex = base.currentFileIndex.coerceIn(0, (fileCount - 1).coerceAtLeast(0)),
        )
        val bookId = if (existing == null) {
            // 同一 folderUri 在本批里出现两次（父子根目录都覆盖到它）会撞 uri 唯一索引，
            // 直接抛 SQLiteConstraintException 会把整批事务回滚。冲突时退化成更新。
            try {
                bookDao.insertBlocking(book)
            } catch (conflict: Exception) {
                val winner = bookDao.getByUriBlocking(folderUri) ?: throw conflict
                bookDao.updateBlocking(book.copy(id = winner.id))
                winner.id
            }
        } else {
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
                    durationMs = durations[index],
                    sizeBytes = if (file.size > 0) file.size else 0L,
                )
            }
        )
        chapterDao.deleteForBookBlocking(bookId)
        chapterDao.insertAllBlocking(draft.chapters.map { it.copy(bookId = bookId) })
        // 同一批里再遇到这个文件夹时（理论上已被 claimedDocIds 挡住）应当走更新而不是插入。
        if (folderKey != null) booksByDocId[folderKey] = book.copy(id = bookId)
    }

    /**
     * 书籍身份键：`authority + documentId`。
     *
     * `folderUri` 里带 treeUri，同一文件夹在不同根目录下会得到不同字符串，不能当身份；
     * documentId 才是 provider 侧的稳定标识。解析失败（非 SAF uri）返回 null，
     * 调用方退化为原来的按 uri 匹配。
     */
    private fun bookFolderKey(uriString: String): String? = runCatching {
        val uri = uriString.toUri()
        "${uri.authority}|${DocumentsContract.getDocumentId(uri)}"
    }.getOrNull()

    /** 释放 SAF 持久化读权限；未持有该授权时系统抛 SecurityException，忽略即可。 */
    private fun releaseUriPermission(uri: String) {
        try {
            context.contentResolver.releasePersistableUriPermission(
                uri.toUri(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (error: Exception) {
            Log.i("ShengYueImport", "releasePersistableUriPermission no-op: $uri (${error.javaClass.simpleName})")
        }
    }

    /**
     * 回收不再被任何书引用的封面文件。
     *
     * 封面按 sha256(首文件 uri) 命名，重扫只会覆盖同名文件；但书被删除之后
     * （重扫清理 / 用户手动删除 / 移除根目录）对应文件会永久留在 filesDir 里。
     * 这里每次扫描结束按「当前所有书的 coverUri」对账一次，顺带自愈历史遗留的孤儿文件。
     */
    private fun pruneOrphanCovers() {
        val dir = File(context.filesDir, "covers")
        val files = dir.listFiles() ?: return
        if (files.isEmpty()) return
        val referenced = HashSet<String>(files.size)
        for (book in bookDao.getAllBlocking()) {
            val uri = book.coverUri ?: continue
            uri.toUri().lastPathSegment?.let { referenced += it }
        }
        var removed = 0
        for (file in files) {
            if (file.isFile && file.name !in referenced && runCatching { file.delete() }.getOrDefault(false)) {
                removed++
            }
        }
        if (removed > 0) Log.i("ShengYueImport", "pruned $removed orphan cover(s)")
    }

    private data class FirstFileInfo(val title: String?, val author: String?, val coverUri: String?)

    /**
     * 带超时的封面/作者解析。
     *
     * MediaMetadataRetriever 的原生解析没有超时接口，个别损坏文件会让 setDataSource /
     * embeddedPicture 永久阻塞（docs/04 里「某些文件会卡几十秒」说的就是它）。阻塞中的
     * 原生调用无法被中断，所以只能放到独立线程里限时等待：超时就放弃这一本的封面与作者，
     * 保证扫描能继续。代价是每次超时会留下一个卡住的线程，因此限制单次扫描最多容忍
     * [MAX_COVER_PROBE_HANGS] 次，超过后本次扫描不再解析封面。
     */
    private suspend fun readFirstFileInfoBounded(file: DocEntry): FirstFileInfo {
        if (coverProbeHangs.get() >= MAX_COVER_PROBE_HANGS) return FirstFileInfo(null, null, null)
        val task = coverProbeExecutor.submit(Callable { readFirstFileInfo(file) })
        val deadline = System.currentTimeMillis() + COVER_PROBE_TIMEOUT_MS
        try {
            while (true) {
                currentCoroutineContext().ensureActive()
                val remaining = deadline - System.currentTimeMillis()
                if (remaining <= 0) break
                try {
                    // 每 200ms 回一次，保证取消能在 200ms 内生效，而不是等满整个超时。
                    return task.get(remaining.coerceAtMost(200L), TimeUnit.MILLISECONDS)
                } catch (_: TimeoutException) {
                    // 还没到总超时，继续等
                }
            }
        } catch (cancel: CancellationException) {
            task.cancel(true)
            throw cancel
        } catch (interrupted: InterruptedException) {
            Thread.currentThread().interrupt()
            task.cancel(true)
            return FirstFileInfo(null, null, null)
        } catch (_: Exception) {
            return FirstFileInfo(null, null, null)
        }
        task.cancel(true)
        val hangs = coverProbeHangs.incrementAndGet()
        Log.w("ShengYueImport", "封面/作者解析超时（第 $hangs 次），跳过：${file.name}")
        return FirstFileInfo(null, null, null)
    }

    /** 一次 retriever 读取：标题 + 作者 + 有上限的内嵌封面。运行在 [coverProbeExecutor] 线程上。 */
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
                // 同名同长度说明内容没变（文件名就是首文件 uri 的哈希），
                // 重扫时不必把同样的几百 KB 再写一遍。
                if (!out.exists() || out.length() != bytes.size.toLong()) {
                    FileOutputStream(out).use { it.write(bytes) }
                }
                // Uri.fromFile 给出规范的 file:///data/... 三斜杠形式；File.toURI() 会得到
                // file:/D:/... 这种带盘符/单斜杠的歧义写法，Coil 解析 file scheme 只认 path，
                // 一旦路径形态变化就会静默加载失败。
                coverUri = Uri.fromFile(out).toString()
            }
            FirstFileInfo(title, author, coverUri)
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

    /**
     * 读取 `.cue` 文本。
     *
     * 必须按字节读、再交给 [CueParser.decode]：`bufferedReader()` 默认 UTF-8，
     * 而中文 CUE 大量是 GBK/GB18030 编码，按字符直读会让全部章节标题变乱码
     * （`CueParser.decode` 早就实现了 BOM 探测 + GB18030 回退，但一直没有接入）。
     * 上限按字节计：size 未知（-1）时也要按字节截断，避免伪装成 .cue 的大文件整块进内存。
     */
    private fun readText(file: DocEntry): String? {
        if (file.size > MAX_CUE_BYTES) return null
        return try {
            context.contentResolver.openInputStream(file.uri)?.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8 * 1024)
                while (out.size() < MAX_CUE_BYTES) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                }
                // 这里没有任何挂起点，CancellationException 不会被抛出来，所以不需要单独重抛。
                CueParser.decode(out.toByteArray())
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    companion object {
        const val DEFAULT_PARALLELISM = 10
        const val MAX_FILE_BYTES = 500L * 1024 * 1024
        const val MAX_TOTAL_BYTES = 100L * 1024 * 1024 * 1024
        const val MAX_FILES = 10_000
        const val SAVE_BATCH_SIZE = 50
        private const val MAX_EMBEDDED_COVER_BYTES = 8 * 1024 * 1024
        private const val MAX_CUE_BYTES = 1 * 1024 * 1024

        /** 发现阶段的目录深度上限（书架/作者/系列/卷/碟 已经用掉 4~5 层）。 */
        private const val MAX_SCAN_DEPTH = 8

        /** 一本书内部继续下钻收集多碟音频的额外深度。 */
        private const val MAX_NESTED_DEPTH = 4

        /** 单本书一次提交给 Dispatchers.IO 的文件探测数量，避免 3000 个文件一次建 3000 个协程。 */
        private const val FILE_PROBE_CHUNK = 128

        /** 封面/作者解析的单次等待上限；超时就放弃这一本的元数据。 */
        private const val COVER_PROBE_TIMEOUT_MS = 8_000L

        /** 单次扫描最多容忍几次封面解析超时（每次超时会留下一个无法中断的原生线程）。 */
        private const val MAX_COVER_PROBE_HANGS = 3

        /** 单个根目录最多上报几条目录级告警，避免错误列表爆炸。 */
        private const val MAX_WARNINGS_PER_ROOT = 3
    }
}

