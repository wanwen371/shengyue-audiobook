package com.shengyue.audiobook.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.shengyue.audiobook.AppContainer
import com.shengyue.audiobook.data.db.BookEntity
import com.shengyue.audiobook.data.db.SessionEntity
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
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
    private val todayStartMs: Long
        get() = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()

    val state: StateFlow<StatsUiState> = combine(
        container.stats.totalListenedMs,
        container.stats.listenedSince(todayStartMs),
        container.stats.recentSessions,
        container.library.books,
    ) { totalMs, todayMs, sessions, books ->
        buildState(totalMs, todayMs, sessions, books)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsUiState())

    fun clearStats() {
        viewModelScope.launch { container.stats.clear() }
    }

    private fun buildState(
        totalMs: Long,
        todayMs: Long,
        sessions: List<SessionEntity>,
        books: List<BookEntity>,
    ): StatsUiState {
        val today = LocalDate.now(zone)
        val bookTitles = books.associateBy({ it.id }, { it.title })

        val minutesByDay = mutableMapOf<LocalDate, Long>()
        sessions.forEach { s ->
            val day = Instant.ofEpochMilli(s.startedAt).atZone(zone).toLocalDate()
            minutesByDay[day] = (minutesByDay[day] ?: 0L) + s.listenedMs
        }

        val bars = (6 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong())
            val ms = minutesByDay[date] ?: 0L
            val label = if (offset == 0) "今" else date.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.CHINESE)
            DailyListeningBar(
                date = date,
                label = label,
                minutes = (ms / 60_000L).toInt(),
                isToday = offset == 0,
            )
        }

        val weekMs = (0L..6L).sumOf { offset ->
            minutesByDay[today.minusDays(offset)] ?: 0L
        }

        var streak = 0
        var cursor = today
        if ((minutesByDay[cursor] ?: 0L) <= 0L) {
            cursor = cursor.minusDays(1)
        }
        while ((minutesByDay[cursor] ?: 0L) > 0L) {
            streak++
            cursor = cursor.minusDays(1)
        }

        val recentItems = sessions.take(15).map { s ->
            RecentSessionItem(
                id = s.id,
                bookId = s.bookId,
                bookTitle = bookTitles[s.bookId] ?: "已移除的书",
                listenedMs = s.listenedMs,
                speed = s.speed,
                startedAt = s.startedAt,
            )
        }

        val activeCount = books.count { it.state != com.shengyue.audiobook.data.db.BookState.NEW }
        val finishedCount = books.count { it.state == com.shengyue.audiobook.data.db.BookState.FINISHED }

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

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = StatsViewModel(container) as T
    }
}
