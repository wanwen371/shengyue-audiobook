package com.shengyue.audiobook.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class BookDurationBefore(
    val bookId: Long,
    val playedBeforeMs: Long,
)

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY lastPlayedAt DESC, addedAt DESC")
    fun observeAll(): Flow<List<BookEntity>>

    @Query(
        """SELECT b.id AS bookId, COALESCE(SUM(f.durationMs), 0) AS playedBeforeMs
           FROM books b
           LEFT JOIN book_files f ON f.bookId = b.id AND f.`index` < b.currentFileIndex
           WHERE b.state = 'STARTED'
           GROUP BY b.id"""
    )
    fun observeStartedDurationBefore(): Flow<List<BookDurationBefore>>

    @Query("SELECT * FROM books WHERE id = :id")
    fun observeById(id: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :id")
    suspend fun getById(id: Long): BookEntity?

    @Query("SELECT * FROM books WHERE uri = :uri")
    suspend fun getByUri(uri: String): BookEntity?

    @Query("SELECT * FROM books")
    suspend fun getAll(): List<BookEntity>

    /** Blocking variants are only called from the repository's Dispatchers.IO scan worker. */
    @Query("SELECT * FROM books WHERE uri = :uri")
    fun getByUriBlocking(uri: String): BookEntity?

    @Query("SELECT * FROM books")
    fun getAllBlocking(): List<BookEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    fun insertBlocking(book: BookEntity): Long

    @Update
    fun updateBlocking(book: BookEntity)

    /**
     * 注意：`books` 上有 `uri` 唯一索引，而 `book_files` / `chapters` / `bookmarks` / `characters`
     * 都以 `ON DELETE CASCADE` 指向它。REPLACE 的语义是「先删旧行再插入新行」——一旦真的撞上
     * uri 冲突，旧行被删时会连带级联删掉这本书的全部文件记录和书签，然后插入一条 id 变化的新行。
     * 目前没有任何调用方用它做「已存在则更新」，重扫走的是 [getByUriBlocking] + [updateBlocking]。
     * 如果将来要用，请改成 ABORT + 显式 update，不要直接依赖 REPLACE。
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(book: BookEntity): Long

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(book: BookEntity): Long

    @Update
    suspend fun update(book: BookEntity)

    @Query("UPDATE books SET state = :state WHERE id = :id")
    suspend fun updateState(id: Long, state: BookState)

    @Query(
        """UPDATE books SET currentFileIndex = :fileIndex, currentPositionMs = :positionMs,
           lastPlayedAt = :playedAt, state = CASE WHEN state = 'NEW' THEN 'STARTED' ELSE state END
           WHERE id = :id"""
    )
    suspend fun updateProgress(id: Long, fileIndex: Int, positionMs: Long, playedAt: Long = System.currentTimeMillis())

    @Query("UPDATE books SET playbackSpeed = :speed WHERE id = :id")
    suspend fun updateSpeed(id: Long, speed: Float)

    @Query("UPDATE books SET coverUri = :coverUri WHERE id = :id")
    suspend fun updateCoverUri(id: Long, coverUri: String?)

    @Query("DELETE FROM books WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM books WHERE id = :id")
    fun deleteBlocking(id: Long)

    @Query("DELETE FROM books")
    suspend fun deleteAll()
}

@Dao
interface BookFileDao {
    @Query("SELECT * FROM book_files WHERE bookId = :bookId ORDER BY `index` ASC")
    fun observeForBook(bookId: Long): Flow<List<BookFileEntity>>

    @Query("SELECT * FROM book_files WHERE bookId = :bookId ORDER BY `index` ASC")
    suspend fun getForBook(bookId: Long): List<BookFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(files: List<BookFileEntity>)

    /** 阻塞版本：供导入事务内复用旧时长（见 `LibraryRepository.writeBook`），不可与挂起版本混用。 */
    @Query("SELECT * FROM book_files WHERE bookId = :bookId ORDER BY `index` ASC")
    fun getForBookBlocking(bookId: Long): List<BookFileEntity>

    @Query("DELETE FROM book_files WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllBlocking(files: List<BookFileEntity>)

    @Query("DELETE FROM book_files WHERE bookId = :bookId")
    fun deleteForBookBlocking(bookId: Long)
}

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY fileIndex ASC, startMs ASC")
    fun observeForBook(bookId: Long): Flow<List<ChapterEntity>>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY fileIndex ASC, startMs ASC")
    suspend fun getForBook(bookId: Long): List<ChapterEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteForBook(bookId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAllBlocking(chapters: List<ChapterEntity>)

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    fun deleteForBookBlocking(bookId: Long)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY fileIndex ASC, positionMs ASC")
    fun observeForBook(bookId: Long): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY fileIndex ASC, positionMs ASC")
    suspend fun getForBook(bookId: Long): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(bookmark: BookmarkEntity): Long

    @Delete
    suspend fun delete(bookmark: BookmarkEntity)
}

@Dao
interface CharacterDao {
    @Query("SELECT * FROM characters WHERE bookId = :bookId ORDER BY name COLLATE NOCASE ASC")
    fun observeForBook(bookId: Long): Flow<List<CharacterEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(character: CharacterEntity): Long

    @Delete
    suspend fun delete(character: CharacterEntity)
}

@Dao
interface SessionDao {
    @Insert
    suspend fun insert(session: SessionEntity)

    @Query("SELECT COALESCE(SUM(listenedMs), 0) FROM sessions")
    fun observeTotalListenedMs(): Flow<Long>

    @Query("SELECT COALESCE(SUM(listenedMs), 0) FROM sessions WHERE startedAt >= :since")
    fun observeListenedSince(since: Long): Flow<Long>

    @Query("SELECT * FROM sessions ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 15): Flow<List<SessionEntity>>

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()
}
