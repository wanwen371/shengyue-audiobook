package com.shengyue.audiobook.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shengyue.audiobook.AppContainer
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.BookState
import com.shengyue.audiobook.data.db.SessionEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

data class DailyListeningBar(
    val date: LocalDate,
    val label: String,
    val minutes: Int,
    val isToday: Boolean,
)

data class RecentSessionItem(
    val id: Long,
    val bookId: Long,
    val bookTitle: String,
    val listenedMs: Long,
    val speed: Float,
    val startedAt: Long,
)

data class StatsUiState(
    val totalListenedMs: Long = 0L,
    val todayListenedMs: Long = 0L,
    val weekListenedMs: Long = 0L,
    val streakDays: Int = 0,
    val activeBooksCount: Int = 0,
    val finishedBooksCount: Int = 0,
    val weeklyBars: List<DailyListeningBar> = emptyList(),
    val recentItems: List<RecentSessionItem> = emptyList(),
    val loaded: Boolean = false,
)

class StatsViewModel(private val container: AppContainer) : ViewModel() {

    private val zone: ZoneId = ZoneId.systemDefault()

    private val clock: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000L)
        }
    }

    val state: StateFlow<StatsUiState> = combine(
        container.stats.totalListenedMs,
        clock,
        container.stats.allSessions,
        container.stats.recentSessions,
        container.library.books,
    ) { totalMs, nowMs, allSessions, recentSessions, books ->
        computeStatsState(
            totalMs = totalMs,
            nowMs = nowMs,
            allSessions = allSessions,
            recentSessions = recentSessions,
            books = books,
            zone = zone,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    fun clearStats() {
        viewModelScope.launch { container.stats.clear() }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = StatsViewModel(container) as T
    }
}

internal fun computeStatsState(
    totalMs: Long,
    nowMs: Long,
    allSessions: List<SessionEntity>,
    recentSessions: List<SessionEntity>,
    books: List<BookEntity>,
    zone: ZoneId = ZoneId.systemDefault(),
): StatsUiState {
    val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
    val bookTitles = books.associateBy({ it.id }, { it.title })

    val msByDay = mutableMapOf<LocalDate, Long>()
    allSessions.forEach { s ->
        val day = Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate()
        msByDay[day] = (msByDay[day] ?: 0L) + s.listenedMs
    }

    val todayMs = msByDay[today] ?: 0L

    val bars = (6 downTo 0).map { offset ->
        val date = today.minusDays(offset.toLong())
        val ms = msByDay[date] ?: 0L
        val label = if (offset == 0) "今" else date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.CHINESE)
        DailyListeningBar(
            date = date,
            label = label,
            minutes = (ms / 60_000L).toInt(),
            isToday = offset == 0,
        )
    }

    val weekMs = (0L..6L).sumOf { offset ->
        msByDay[today.minusDays(offset)] ?: 0L
    }

    var streak = 0
    var cursor = today
    if ((msByDay[cursor] ?: 0L) <= 0L) {
        cursor = cursor.minusDays(1)
    }
    while ((msByDay[cursor] ?: 0L) > 0L) {
        streak++
        cursor = cursor.minusDays(1)
    }

    val recentItems = recentSessions.take(15).map { s ->
        RecentSessionItem(
            id = s.id,
            bookId = s.bookId,
            bookTitle = bookTitles[s.bookId] ?: "已移除的书",
            listenedMs = s.listenedMs,
            speed = s.speed,
            startedAt = s.startedAt,
        )
    }

    val activeCount = books.count { it.state != BookState.NEW }
    val finishedCount = books.count { it.state == BookState.FINISHED }

    return StatsUiState(
        totalListenedMs = totalMs,
        todayListenedMs = todayMs,
        weekListenedMs = weekMs,
        streakDays = streak,
        activeBooksCount = activeCount,
        finishedBooksCount = finishedCount,
        weeklyBars = bars,
        recentItems = recentItems,
        loaded = true,
    )
}
