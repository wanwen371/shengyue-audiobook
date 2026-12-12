package com.shengyue.audiobook.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverter
import androidx.room.TypeConverters

class Converters {
    @TypeConverter
    fun fromBookState(value: BookState): String = value.name

    @TypeConverter
    fun toBookState(value: String): BookState = runCatching { BookState.valueOf(value) }.getOrDefault(BookState.NEW)
}

@Database(
    entities = [
        BookEntity::class,
        BookFileEntity::class,
        ChapterEntity::class,
        BookmarkEntity::class,
        CharacterEntity::class,
        SessionEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookDao(): BookDao
    abstract fun bookFileDao(): BookFileDao
    abstract fun chapterDao(): ChapterDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun characterDao(): CharacterDao
    abstract fun sessionDao(): SessionDao
}
