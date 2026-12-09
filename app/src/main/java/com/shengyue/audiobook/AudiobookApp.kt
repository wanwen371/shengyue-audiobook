package com.shengyue.audiobook

import android.app.Application
import androidx.room.Room
import com.shengyue.audiobook.data.db.AppDatabase
import com.shengyue.audiobook.data.prefs.SettingsRepository
import com.shengyue.audiobook.data.repository.LibraryRepository
import com.shengyue.audiobook.data.repository.StatsRepository
import com.shengyue.audiobook.playback.PlayerController

class AudiobookApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(app: Application) {
    val application: Application = app
    val database: AppDatabase = Room.databaseBuilder(app, AppDatabase::class.java, "shengyue.db").build()
    val settings = SettingsRepository(app)
    val library = LibraryRepository(app, database.bookDao(), database.bookFileDao(), database.chapterDao(), settings)
    val stats = StatsRepository(database.sessionDao())
    val player = PlayerController(app)
}
