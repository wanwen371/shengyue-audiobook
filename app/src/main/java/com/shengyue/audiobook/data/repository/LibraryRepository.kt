package com.shengyue.audiobook.data.repository

import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

data class ScanProgress(val currentFolder: String, val booksFound: Int, val filesFound: Int)

data class ScanResult(val books: Int, val files: Int, val errors: List<String>)

/**
 * Scans SAF folder trees and maintains the Room-backed library index.
 *
 * Design note: unlike the original app (which serialises BookData into
 * BooksDatabase_v6 and position.sabp.dat), books live in Room and progress is
 * written transactionally. The folder-on-disk contract is preserved so an
 * existing audiobook collection works without migration.
 */
class LibraryRepository(
    private val context: Context,
    private val bookDao: BookDao,
    private val bookFileDao: BookFileDao,
    private val chapterDao: ChapterDao,
    private val settings: SettingsRepository,
) {
    val books: Flow<List<BookEntity>> = bookDao.observeAll()

    fun observeBook(id: Long): Flow<BookEntity?> = bookDao.observeById(id)

    suspend fun book(id: Long): BookEntity? = bookDao.getById(id)

    fun observeFiles(bookId: Long): Flow<List<BookFileEntity>> = bookFileDao.observeForBook(bookId)

    suspend fun files(bookId: Long): List<BookFileEntity> = bookFileDao.getForBook(bookId)

    suspend fun importRoot(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            settings.addRoot(uri.toString())
            true
        }.getOrDefault(false)
    }

    suspend fun removeRoot(uri: String) = settings.removeRoot(uri)

    suspend fun scanAll(onProgress: (ScanProgress) -> Unit = {}): ScanResult = withContext(Dispatchers.IO) {
        val roots = settings.roots.first().toList()
        val seenUris = mutableSetOf<String>()
        var books = 0
        var files = 0
        val errors = mutableListOf<String>()
        var anyRootReadable = false

        for (rootUri in roots) {
            val root = runCatching { DocumentFile.fromTreeUri(context, Uri.parse(rootUri)) }.getOrNull()
            if (root == null || !root.exists()) {
                errors += "无法访问根目录：$rootUri"
                continue
            }
            anyRootReadable = true
            scanDirectory(root, seenUris) { folder, bookFiles ->
                books++
                files += bookFiles.size
                runCatching { indexBook(folder, rootUri, bookFiles) }
                    .onFailure {
                        errors += "${folder.name}: ${it.message}"
                    }
                onProgress(ScanProgress(folder.name ?: "", books, files))
            }
        }

        if (anyRootReadable) {
            bookDao.getAllBlocking().filter { it.uri !in seenUris }.forEach { bookDao.delete(it.id) }
        }
        ScanResult(books, files, errors)
    }

    private suspend fun scanDirectory(
        dir: DocumentFile,
        seen: MutableSet<String>,
        onBook: suspend (DocumentFile, List<DocumentFile>) -> Unit,
    ) {
        val children = runCatching { dir.listFiles().toList() }.getOrDefault(emptyList())
        val audioFiles = children.filter { AudioFormats.isAudio(it.name.orEmpty()) }
        if (audioFiles.isNotEmpty()) {
            seen += dir.uri.toString()
            onBook(dir, audioFiles.sortedWith(compareBy(NaturalSort) { it.name.orEmpty() }))
            return
        }
        children.filter { it.isDirectory }.forEach { child ->
            runCatching { scanDirectory(child, seen, onBook) }
        }
    }

    private suspend fun indexBook(folder: DocumentFile, rootUri: String, audioFiles: List<DocumentFile>) {
        val folderUri = folder.uri.toString()
        val existing = bookDao.getByUriBlocking(folderUri)
        val first = audioFiles.first()
        val metadata = readMetadata(first)
        val cover = findCover(folder, first)
        val durations = audioFiles.map { file ->
            val d = readDuration(file)
            d
        }
        val totalDuration = durations.sum()
        val title = metadata.title?.takeIf { it.isNotBlank() } ?: folder.name.orEmpty().ifBlank { "未命名书籍" }
        val author = metadata.author?.takeIf { it.isNotBlank() } ?: ""

        val book = (existing ?: BookEntity(uri = folderUri, rootUri = rootUri, folderName = folder.name.orEmpty()))
            .copy(
                rootUri = rootUri,
                folderName = folder.name.orEmpty(),
                title = title,
                author = author,
                coverUri = cover,
                totalDurationMs = totalDuration,
                fileCount = audioFiles.size,
            )
        val bookId = if (existing == null) {
            val id = bookDao.insertBlocking(book)
            id
        } else {
            bookDao.updateBlocking(book)
            existing.id
        }
        bookFileDao.deleteForBookBlocking(bookId)
        bookFileDao.insertAllBlocking(
            audioFiles.mapIndexed { index, file ->
                BookFileEntity(
                    bookId = bookId,
                    uri = file.uri.toString(),
                    name = file.name.orEmpty(),
                    index = index,
                    durationMs = durations[index],
                    sizeBytes = file.length(),
                )
            }
        )
        chapterDao.deleteForBookBlocking(bookId)
        val cueText = folder.listFiles()
            .firstOrNull { it.isFile && it.name?.endsWith(".cue", ignoreCase = true) == true }
            ?.let { readText(it) }
        val chapters = mutableListOf<ChapterEntity>()
        if (cueText != null) {
            val names = audioFiles.map { it.name.orEmpty() }
            CueParser.chaptersByFile(cueText, names).forEach { (fileIndex, cueChapters) ->
                cueChapters.forEach { chapter ->
                    chapters += ChapterEntity(bookId = bookId, fileIndex = fileIndex, title = chapter.title, startMs = chapter.startMs)
                }
            }
        }
        if (chapters.isEmpty()) {
            audioFiles.forEachIndexed { index, file ->
                chapters += ChapterEntity(bookId = bookId, fileIndex = index, title = file.name.orEmpty(), startMs = 0)
            }
        }
        chapterDao.insertAllBlocking(chapters)
    }

    private data class AudioMetadata(val title: String?, val author: String?)

    private fun readMetadata(file: DocumentFile): AudioMetadata {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, file.uri)
            AudioMetadata(
                title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                author = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST),
            )
        } catch (_: Exception) {
            AudioMetadata(null, null)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun readDuration(file: DocumentFile): Long {
        return try {
            val extractor = MediaExtractor()
            context.contentResolver.openFileDescriptor(file.uri, "r")?.use { pfd ->
                extractor.setDataSource(pfd.fileDescriptor)
                var duration = 0L
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        if (format.containsKey(MediaFormat.KEY_DURATION)) {
                            duration = format.getLong(MediaFormat.KEY_DURATION) / 1000
                        }
                        break
                    }
                }
                extractor.release()
                duration
            } ?: 0L
        } catch (_: Exception) {
            0L
        }
    }

    private fun readText(file: DocumentFile): String? = runCatching {
        context.contentResolver.openInputStream(file.uri)?.bufferedReader()?.use { it.readText() }
    }.getOrNull()

    /** Prefer a folder image; otherwise extract embedded artwork into the app cache. */
    private fun findCover(folder: DocumentFile, firstAudio: DocumentFile): String? {
        val image = runCatching {
            folder.listFiles().firstOrNull { it.isFile && AudioFormats.isImage(it.name.orEmpty()) }
        }.getOrNull()
        if (image != null) return image.uri.toString()

        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, firstAudio.uri)
            val bytes = retriever.embeddedPicture ?: return null
            val dir = File(context.cacheDir, "covers").apply { mkdirs() }
            val out = File(dir, sha256(firstAudio.uri.toString()) + ".jpg")
            FileOutputStream(out).use { it.write(bytes) }
            out.toURI().toString()
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }
}


