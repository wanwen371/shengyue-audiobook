package com.shengyue.audiobook.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** Playback state of a book, matching the original app's New / Started / Finished model. */
enum class BookState { NEW, STARTED, FINISHED }

@Entity(tableName = "books", indices = [Index(value = ["uri"], unique = true)])
data class BookEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val rootUri: String,
    val folderName: String,
    val title: String = "",
    val author: String = "",
    val description: String = "",
    val coverUri: String? = null,
    val totalDurationMs: Long = 0,
    val fileCount: Int = 0,
    val state: BookState = BookState.NEW,
    val addedAt: Long = System.currentTimeMillis(),
    val lastPlayedAt: Long = 0,
    val currentFileIndex: Int = 0,
    val currentPositionMs: Long = 0,
    val playbackSpeed: Float = 1.0f,
    val queuePosition: Int = 0,
)

@Entity(
    tableName = "book_files",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")]
)
data class BookFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val uri: String,
    val name: String,
    val index: Int,
    val durationMs: Long,
    val sizeBytes: Long,
)

@Entity(
    tableName = "chapters",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")]
)
data class ChapterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val fileIndex: Int,
    val title: String,
    val startMs: Long,
)

@Entity(
    tableName = "bookmarks",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")]
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val fileIndex: Int,
    val positionMs: Long,
    val title: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "characters",
    foreignKeys = [ForeignKey(entity = BookEntity::class, parentColumns = ["id"], childColumns = ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")]
)
data class CharacterEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val name: String,
    val description: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

/**
 * 听书会话。
 *
 * 刻意不加指向 `books` 的外键：书被删除后统计仍然要保留（「累计收听」不该因为删书而变小）。
 * 代价是 bookId 可能指向一本已经不存在的书，所以 UI 只能用聚合值，不能 join 回书名。
 */
@Entity(tableName = "sessions", indices = [Index("bookId"), Index("startedAt")])
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val startedAt: Long,
    val endedAt: Long,
    val listenedMs: Long,
    val speed: Float,
)
