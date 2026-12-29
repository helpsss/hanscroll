package com.hanzhi.data.repository

import com.hanzhi.data.local.DailyStatsDao
import com.hanzhi.data.local.DailyStatsEntity
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DailyStatsTracker(
    private val dailyStatsDao: DailyStatsDao
) {
    val recentStats: Flow<List<DailyStatsEntity>> = dailyStatsDao.observeRecent()

    suspend fun incrementToday(
        charactersRead: Int = 0,
        wordsSaved: Int = 0,
        reviewsCompleted: Int = 0,
        minutesRead: Int = 0
    ) {
        val dayKey = todayKey()
        val existing = dailyStatsDao.getDay(dayKey) ?: DailyStatsEntity(dayKey = dayKey)
        dailyStatsDao.upsert(
            existing.copy(
                charactersRead = existing.charactersRead + charactersRead,
                wordsSaved = existing.wordsSaved + wordsSaved,
                reviewsCompleted = existing.reviewsCompleted + reviewsCompleted,
                minutesRead = existing.minutesRead + minutesRead
            )
        )
    }

    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
}
