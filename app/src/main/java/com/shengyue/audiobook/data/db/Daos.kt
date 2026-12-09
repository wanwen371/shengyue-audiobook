package com.shengyue.audiobook.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY lastPlayedAt DESC, addedAt DESC")
    fun observeAll(): Flow<List<BookEntity>>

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

    @Query("SELECT * FROM sessions ORDER BY startedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<SessionEntity>>

    @Query("DELETE FROM sessions")
    suspend fun deleteAll()
}
