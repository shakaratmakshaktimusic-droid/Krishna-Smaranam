package com.example.companion

import com.example.data.local.CompanionMemoryEntity
import com.example.data.local.DailyBehavioralSummaryEntity
import com.example.data.local.FreedomDao
import kotlinx.coroutines.flow.Flow
import java.util.Calendar
import java.util.Locale

/**
 * Selective, bounded, strictly local memory & rolling behavioral aggregate repository.
 *
 * Guarantees:
 *  - Hard cap of [MAX_MEMORIES] (120) items; oldest unpinned auto-learned items prune cleanly.
 *  - Hard cap of 30 calendar days for anonymous daily behavioral counts.
 *  - Full user inspection, editing/correction, pinning, and one-tap deletion.
 *  - Never stores raw URLs, typed queries, notifications, or screenshots.
 */
class CompanionMemoryRepository(
    private val dao: FreedomDao
) {
    val memoriesFlow: Flow<List<CompanionMemoryEntity>> = dao.observeCompanionMemories()
    val dailySummariesFlow: Flow<List<DailyBehavioralSummaryEntity>> = dao.observeDailyBehavioralSummaries()

    suspend fun getAllMemories(): List<CompanionMemoryEntity> = dao.getAllCompanionMemories()

    suspend fun getRecentDailySummaries(): List<DailyBehavioralSummaryEntity> =
        dao.getRecentDailyBehavioralSummaries()

    suspend fun saveUserMemory(
        id: Long = 0L,
        category: MemoryCategory,
        title: String,
        content: String,
        pinned: Boolean = true,
        source: String = "USER"
    ): Long {
        val cleanTitle = sanitizeText(title, maxLen = 72)
        val cleanContent = sanitizeText(content, maxLen = 280)
        if (cleanTitle.isBlank() || cleanContent.isBlank()) return -1L
        val now = System.currentTimeMillis()
        val insertedId = dao.upsertCompanionMemory(
            CompanionMemoryEntity(
                id = id,
                category = category.id,
                title = cleanTitle,
                content = cleanContent,
                source = source,
                pinned = pinned,
                createdAtMs = now,
                updatedAtMs = now
            )
        )
        enforceMemoryBound()
        return insertedId
    }

    suspend fun recordLearnedPatternIfSelective(
        category: MemoryCategory,
        title: String,
        content: String,
        helpfulDelta: Int = 0
    ) {
        val cleanTitle = sanitizeText(title, maxLen = 72)
        val cleanContent = sanitizeText(content, maxLen = 240)
        if (cleanTitle.isBlank() || cleanContent.isBlank()) return

        val existing = dao.getCompanionMemoriesByCategory(category.id)
            .firstOrNull { it.title.equals(cleanTitle, ignoreCase = true) }
        val now = System.currentTimeMillis()
        if (existing != null) {
            // Never overwrite a user-corrected/pinned memory automatically
            if (existing.source == "USER" && existing.pinned) return
            dao.upsertCompanionMemory(
                existing.copy(
                    content = cleanContent,
                    helpfulScore = (existing.helpfulScore + helpfulDelta).coerceIn(-10, 50),
                    updatedAtMs = now
                )
            )
        } else {
            dao.upsertCompanionMemory(
                CompanionMemoryEntity(
                    category = category.id,
                    title = cleanTitle,
                    content = cleanContent,
                    source = "ADAPTIVE_LOCAL",
                    pinned = false,
                    helpfulScore = helpfulDelta,
                    createdAtMs = now,
                    updatedAtMs = now
                )
            )
            enforceMemoryBound()
        }
    }

    suspend fun deleteMemory(id: Long) {
        dao.deleteCompanionMemory(id)
    }

    suspend fun clearAllMemories() {
        dao.clearAllCompanionMemories()
    }

    suspend fun updateTodayBehavioralCounts(
        dateKey: String = todayIsoDateKey(),
        addFocusMinutes: Int = 0,
        addCompletedSessions: Int = 0,
        addDistractionPauses: Int = 0,
        addRapidScrollBursts: Int = 0,
        addStudyMinutes: Int = 0,
        setSadhanaCompleted: Int? = null,
        setSadhanaTotal: Int? = null,
        addHelpfulNudges: Int = 0,
        addDismissedNudges: Int = 0
    ) {
        val current = dao.getDailyBehavioralSummary(dateKey) ?: DailyBehavioralSummaryEntity(dateKey = dateKey)
        val updated = current.copy(
            focusMinutes = (current.focusMinutes + addFocusMinutes).coerceAtLeast(0),
            completedSessions = (current.completedSessions + addCompletedSessions).coerceAtLeast(0),
            distractionPauses = (current.distractionPauses + addDistractionPauses).coerceAtLeast(0),
            rapidScrollBursts = (current.rapidScrollBursts + addRapidScrollBursts).coerceAtLeast(0),
            studyMinutes = (current.studyMinutes + addStudyMinutes).coerceAtLeast(0),
            sadhanaCompletedCount = setSadhanaCompleted?.coerceAtLeast(0) ?: current.sadhanaCompletedCount,
            sadhanaTotalCount = setSadhanaTotal?.coerceAtLeast(1) ?: current.sadhanaTotalCount,
            helpfulNudges = (current.helpfulNudges + addHelpfulNudges).coerceAtLeast(0),
            dismissedNudges = (current.dismissedNudges + addDismissedNudges).coerceAtLeast(0),
            updatedAtMs = System.currentTimeMillis()
        )
        dao.upsertDailyBehavioralSummary(updated)
        dao.pruneOldDailyBehavioralSummaries()
    }

    private suspend fun enforceMemoryBound() {
        val total = dao.countCompanionMemories()
        if (total > MAX_MEMORIES) {
            dao.pruneOldestUnpinnedMemories(total - MAX_MEMORIES)
        }
    }

    private fun sanitizeText(raw: String, maxLen: Int): String {
        return raw.replace(Regex("[\\r\\n]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLen)
    }

    companion object {
        const val MAX_MEMORIES = 120

        fun todayIsoDateKey(cal: Calendar = Calendar.getInstance()): String {
            return String.format(
                Locale.US,
                "%04d-%02d-%02d",
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH)
            )
        }
    }
}
