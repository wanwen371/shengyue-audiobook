package com.shengyue.audiobook

import android.app.Application
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.room.Room
import androidx.room.RoomDatabase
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

    /**
     * 数据库。
     *
     * 显式指定 WAL：Room 的 AUTOMATIC 在低内存设备上会退回 TRUNCATE，而导入是
     * 「一个长写事务 + 播放侧并发读」，TRUNCATE 下读会被写事务整段挡住。
     *
     * 迁移策略：schema 一旦改动，必须同时 bump [AppDatabase] 的 version 并补 Migration。
     * 这里刻意不加 fallbackToDestructiveMigration()——那会在版本升级时静默清空用户的
     * 播放进度 / 书签 / 人物表 / 听书统计，而这些数据重扫是恢复不回来的。
     */
    val database: AppDatabase = Room.databaseBuilder(app, AppDatabase::class.java, "shengyue.db")
        .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
        .build()

    // 构造顺序有依赖：database → settings → library（依赖前两者）→ stats → player。
    val settings = SettingsRepository(app)
    val library = LibraryRepository(app, database, database.bookDao(), database.bookFileDao(), database.chapterDao(), settings)
    val stats = StatsRepository(database.sessionDao())
    val player = PlayerController(app)
}
