package com.shengyue.audiobook

import android.app.Application
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.Log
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
        if (BuildConfig.DEBUG) {
            var dispatchStart = 0L
            Looper.getMainLooper().setMessageLogging { line ->
                if (line.startsWith(">>>>> Dispatching")) {
                    dispatchStart = SystemClock.uptimeMillis()
                } else if (line.startsWith("<<<<< Finished") && dispatchStart > 0) {
                    val duration = SystemClock.uptimeMillis() - dispatchStart
                    if (duration > 50) Log.w("ShengYueMainThread", "main-thread message blocked ${duration}ms")
                    dispatchStart = 0
                }
            }
        }
        container = AppContainer(this)
    }
}

class AppContainer(app: Application) {
    val application: Application = app
    val database: AppDatabase = Room.databaseBuilder(app, AppDatabase::class.java, "shengyue.db").build()
    val settings = SettingsRepository(app)
    val library = LibraryRepository(app, database, database.bookDao(), database.bookFileDao(), database.chapterDao(), settings)
    val stats = StatsRepository(database.sessionDao())
    val player = PlayerController(app)
}
