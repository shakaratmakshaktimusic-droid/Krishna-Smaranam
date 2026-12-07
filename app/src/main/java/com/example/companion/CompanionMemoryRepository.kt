package com.example.companion

import com.example.data.local.AgentTaskExecutionEntity
import com.example.data.local.CompanionConversationTurnEntity
import com.example.data.local.CompanionLearnedPreferenceEntity
import com.example.data.local.CompanionMemoryEntity
import com.example.data.local.DailyBehavioralSummaryEntity
import com.example.data.local.FreedomDao
import com.example.data.local.HourlyBehaviorProfileEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar
import java.util.Locale

/**
 * Selective, bounded, strictly local memory, persistent conversation, agent task history,
 * learned preferences, and 24-hour behavioral rhythm repository.
 *
 * Guarantees:
 *  - Hard caps: 120 memories, 200 conversation turns, 100 agent tasks, 80 preferences, 48 hour slots.
 *  - Hard cap of 30 calendar days for anonymous daily behavioral counts.
 *  - Full user inspection, editing/correction, pinning, export, and one-tap deletion.
 *  - Excluded from Android cloud backup & device transfer.
 */
class CompanionMemoryRepository(
    private val dao: FreedomDao
) {
    val memoriesFlow: Flow<List<CompanionMemoryEntity>> =
        dao.observeCompanionMemories().map { rows ->
            rows.filterNot { containsSensitivePersonalSecrets("${it.title} ${it.content}") }
        }
    val dailySummariesFlow: Flow<List<DailyBehavioralSummaryEntity>> = dao.observeDailyBehavioralSummaries()
    val conversationTurnsFlow: Flow<List<CompanionConversationTurnEntity>> =
        dao.observeConversationTurns().map { rows ->
            rows.map { turn ->
                if (containsSensitivePersonalSecrets(turn.text)) {
                    turn.copy(text = SENSITIVE_HISTORY_PLACEHOLDER)
                } else turn
            }
        }
    val agentTasksFlow: Flow<List<AgentTaskExecutionEntity>> =
        dao.observeAgentTaskExecutions().map { rows -> rows.map(::sanitizeAgentTask) }
    val learnedPreferencesFlow: Flow<List<CompanionLearnedPreferenceEntity>> =
        dao.observeLearnedPreferences().map { rows ->
            rows.filterNot { containsSensitivePersonalSecrets("${it.prefKey} ${it.label} ${it.valueText}") }
        }
    val hourlyBehaviorFlow: Flow<List<HourlyBehaviorProfileEntity>> =
        dao.observeHourlyBehaviorProfiles().map { profiles ->
            profiles.map { it.copy(triggerChainCountsCsv = sanitizeTriggerChainCsv(it.triggerChainCountsCsv)) }
        }

    suspend fun getAllMemories(): List<CompanionMemoryEntity> {
        val rows = dao.getAllCompanionMemories()
        val safe = ArrayList<CompanionMemoryEntity>(rows.size)
        for (memory in rows) {
            if (containsSensitivePersonalSecrets("${memory.title} ${memory.content}")) {
                dao.deleteCompanionMemory(memory.id)
            } else {
                safe += memory
            }
        }
        return safe
    }

    suspend fun getRecentDailySummaries(): List<DailyBehavioralSummaryEntity> =
        dao.getRecentDailyBehavioralSummaries()

    suspend fun getRecentConversationTurns(): List<CompanionConversationTurnEntity> {
        val rows = dao.getRecentConversationTurns()
        val safe = ArrayList<CompanionConversationTurnEntity>(rows.size)
        for (turn in rows) {
            if (containsSensitivePersonalSecrets(turn.text)) {
                val redacted = turn.copy(text = SENSITIVE_HISTORY_PLACEHOLDER)
                dao.insertConversationTurn(redacted)
                safe += redacted
            } else {
                safe += turn
            }
        }
        return safe
    }

    suspend fun getRecentAgentTasks(): List<AgentTaskExecutionEntity> {
        val rows = dao.getRecentAgentTaskExecutions()
        val safe = ArrayList<AgentTaskExecutionEntity>(rows.size)
        for (row in rows) {
            val sanitized = sanitizeAgentTask(row)
            if (sanitized != row) dao.upsertAgentTaskExecution(sanitized)
            safe += sanitized
        }
        return safe
    }

    suspend fun getAllLearnedPreferences(): List<CompanionLearnedPreferenceEntity> {
        val rows = dao.getAllLearnedPreferences()
        val safe = ArrayList<CompanionLearnedPreferenceEntity>(rows.size)
        for (preference in rows) {
            if (containsSensitivePersonalSecrets("${preference.prefKey} ${preference.label} ${preference.valueText}")) {
                dao.deleteLearnedPreference(preference.prefKey)
            } else {
                safe += preference
            }
        }
        return safe
    }

    /** One-time scrub of legacy rows written before the local privacy firewall was enforced. */
    suspend fun purgeSensitiveStoredData() {
        getAllMemories()
        getRecentConversationTurns()
        getRecentAgentTasks()
        getAllLearnedPreferences()
        getAllHourlyBehaviorProfiles()
    }

    suspend fun getAllHourlyBehaviorProfiles(): List<HourlyBehaviorProfileEntity> {
        val profiles = dao.getAllHourlyBehaviorProfiles()
        val sanitized = ArrayList<HourlyBehaviorProfileEntity>(profiles.size)
        for (profile in profiles) {
            val safeCsv = sanitizeTriggerChainCsv(profile.triggerChainCountsCsv)
            if (safeCsv != profile.triggerChainCountsCsv) {
                val updated = profile.copy(triggerChainCountsCsv = safeCsv)
                dao.upsertHourlyBehaviorProfile(updated)
                sanitized += updated
            } else {
                sanitized += profile
            }
        }
        return sanitized
    }

    suspend fun saveUserMemory(
        id: Long = 0L,
        category: MemoryCategory,
        title: String,
        content: String,
        pinned: Boolean = true,
        source: String = "USER"
    ): Long {
        if (containsSensitivePersonalSecrets("$title $content")) return -1L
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

    suspend fun toggleMemoryPinned(memory: CompanionMemoryEntity) {
        dao.upsertCompanionMemory(
            memory.copy(
                pinned = !memory.pinned,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun recordLearnedPatternIfSelective(
        category: MemoryCategory,
        title: String,
        content: String,
        helpfulDelta: Int = 0
    ) {
        if (containsSensitivePersonalSecrets("$title $content")) return
        val cleanTitle = sanitizeText(title, maxLen = 72)
        val cleanContent = sanitizeText(content, maxLen = 240)
        if (cleanTitle.isBlank() || cleanContent.isBlank()) return

        val existing = dao.getCompanionMemoriesByCategory(category.id)
            .firstOrNull { it.title.equals(cleanTitle, ignoreCase = true) }
        val now = System.currentTimeMillis()
        if (existing != null) {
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

    // --- Persistent Conversation History ---

    suspend fun appendConversationTurn(
        turnUid: String,
        isUser: Boolean,
        text: String,
        backendLabel: String,
        entryPoint: String = "COMPANION_TAB",
        scriptureCitation: String = "",
        timestampMs: Long = System.currentTimeMillis()
    ) {
        val clean = sanitizeForLocalHistory(text, maxLen = 900)
        if (clean.isBlank()) return
        dao.insertConversationTurn(
            CompanionConversationTurnEntity(
                turnUid = turnUid,
                isUser = isUser,
                text = clean,
                backendLabel = sanitizeText(backendLabel, maxLen = 64),
                entryPoint = sanitizeText(entryPoint, maxLen = 32),
                scriptureCitation = sanitizeText(scriptureCitation, maxLen = 80),
                timestampMs = timestampMs
            )
        )
        dao.pruneExcessConversationTurns()
    }

    suspend fun clearConversationHistory() {
        dao.clearConversationTurns()
    }

    // --- Agentic Task Execution History ---

    suspend fun recordAgentTaskExecution(entity: AgentTaskExecutionEntity) {
        dao.upsertAgentTaskExecution(
            entity.copy(
                commandText = sanitizeForLocalHistory(entity.commandText, maxLen = 220),
                intentSummary = sanitizeForLocalHistory(entity.intentSummary, maxLen = 140),
                verificationSummary = sanitizeForLocalHistory(entity.verificationSummary, maxLen = 260),
                updatedAtMs = System.currentTimeMillis()
            )
        )
        dao.pruneExcessAgentTaskExecutions()
    }

    suspend fun clearAgentTaskHistory() {
        dao.clearAgentTaskExecutions()
    }

    // --- Learned Preferences ---

    suspend fun saveLearnedPreference(
        prefKey: String,
        label: String,
        valueText: String,
        confidence: Float = 1.0f,
        source: String = "USER"
    ) {
        if (containsSensitivePersonalSecrets("$prefKey $label $valueText")) return
        val key = sanitizeText(prefKey, maxLen = 48).lowercase(Locale.ROOT).replace(' ', '_')
        if (key.isBlank()) return
        dao.upsertLearnedPreference(
            CompanionLearnedPreferenceEntity(
                prefKey = key,
                label = sanitizeText(label, maxLen = 64),
                valueText = sanitizeText(valueText, maxLen = 180),
                confidence = confidence.coerceIn(0f, 1f),
                source = source,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteLearnedPreference(prefKey: String) {
        dao.deleteLearnedPreference(prefKey)
    }

    // --- 24-Hour Behavioral Rhythm Profile ---

    suspend fun upsertHourlyBehaviorSlot(
        hourSlotKey: String,
        isWeekend: Boolean,
        hourOfDay: Int,
        addActiveUsageMinutes: Int = 0,
        addFocusMinutes: Int = 0,
        addDistractionPauses: Int = 0,
        addRapidScrollBursts: Int = 0,
        addPreLoadBlocks: Int = 0,
        addAttachmentAlerts: Int = 0,
        triggerChainKey: String? = null
    ) {
        val current = dao.getHourlyBehaviorProfile(hourSlotKey) ?: HourlyBehaviorProfileEntity(
            hourSlotKey = hourSlotKey,
            isWeekend = isWeekend,
            hourOfDay = hourOfDay.coerceIn(0, 23)
        )
        val updatedChains = if (triggerChainKey.isNullOrBlank()) {
            current.triggerChainCountsCsv
        } else {
            incrementTriggerChainCsv(current.triggerChainCountsCsv, triggerChainKey)
        }
        dao.upsertHourlyBehaviorProfile(
            current.copy(
                activeUsageMinutes = (current.activeUsageMinutes + addActiveUsageMinutes).coerceAtLeast(0),
                focusMinutes = (current.focusMinutes + addFocusMinutes).coerceAtLeast(0),
                distractionPauses = (current.distractionPauses + addDistractionPauses).coerceAtLeast(0),
                rapidScrollBursts = (current.rapidScrollBursts + addRapidScrollBursts).coerceAtLeast(0),
                preLoadBlocks = (current.preLoadBlocks + addPreLoadBlocks).coerceAtLeast(0),
                attachmentAlerts = (current.attachmentAlerts + addAttachmentAlerts).coerceAtLeast(0),
                triggerChainCountsCsv = updatedChains,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun clearHourlyBehaviorProfiles() {
        dao.clearHourlyBehaviorProfiles()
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

    /**
     * Generates a clean, readable local export summary of memories & learned preferences
     * suitable for the Android Share Sheet without exposing sensitive device internals.
     */
    suspend fun buildExportText(): String {
        val memories = getAllMemories()
        val prefs = getAllLearnedPreferences()
        val sb = StringBuilder()
        sb.appendLine("Krishna Smaranam — Local Companion Memory Export")
        sb.appendLine("Generated: ${todayIsoDateKey()}")
        sb.appendLine()
        sb.appendLine("=== Saved Memories (${memories.size}) ===")
        if (memories.isEmpty()) {
            sb.appendLine("(No saved memories yet)")
        } else {
            memories.forEach { m ->
                val pinMark = if (m.pinned) "[Pinned] " else ""
                sb.appendLine("- $pinMark[${m.category}] ${m.title}: ${m.content}")
            }
        }
        sb.appendLine()
        sb.appendLine("=== Learned Preferences (${prefs.size}) ===")
        if (prefs.isEmpty()) {
            sb.appendLine("(No preferences recorded yet)")
        } else {
            prefs.forEach { p ->
                sb.appendLine("- ${p.label}: ${p.valueText} (${p.source})")
            }
        }
        return sb.toString().trim()
    }

    private suspend fun enforceMemoryBound() {
        val total = dao.countCompanionMemories()
        if (total > MAX_MEMORIES) {
            dao.pruneOldestUnpinnedMemories(total - MAX_MEMORIES)
        }
    }

    private fun incrementTriggerChainCsv(existingCsv: String, chainKey: String): String {
        val normalized = chainKey.trim().uppercase(Locale.ROOT)
        val cleanKey = if (normalized.matches(Regex("[A-Z][A-Z0-9_]{0,39}"))) {
            normalized
        } else {
            "OTHER_PROTECTION_EVENT"
        }
        val map = parseSafeTriggerCounts(existingCsv)
        map[cleanKey] = (map[cleanKey] ?: 0) + 1
        return map.entries
            .sortedByDescending { it.value }
            .take(8)
            .joinToString(",") { "${it.key}=${it.value}" }
    }

    private fun sanitizeTriggerChainCsv(csv: String): String =
        parseSafeTriggerCounts(csv).entries
            .sortedByDescending { it.value }
            .take(8)
            .joinToString(",") { "${it.key}=${it.value}" }

    private fun parseSafeTriggerCounts(csv: String): LinkedHashMap<String, Int> {
        val map = LinkedHashMap<String, Int>()
        csv.split(',').forEach { token ->
            val eq = token.indexOf('=')
            if (eq > 0 && eq < token.lastIndex) {
                val rawKey = token.substring(0, eq).trim().uppercase(Locale.ROOT)
                val safeKey = if (rawKey.matches(Regex("[A-Z][A-Z0-9_]{0,39}"))) {
                    rawKey
                } else {
                    "OTHER_PROTECTION_EVENT"
                }
                val count = token.substring(eq + 1).trim().toIntOrNull() ?: 0
                if (count > 0) map[safeKey] = (map[safeKey] ?: 0) + count
            }
        }
        return map
    }

    private fun sanitizeAgentTask(task: AgentTaskExecutionEntity): AgentTaskExecutionEntity =
        task.copy(
            commandText = sanitizeForLocalHistory(task.commandText, maxLen = 220),
            intentSummary = sanitizeForLocalHistory(task.intentSummary, maxLen = 140),
            verificationSummary = sanitizeForLocalHistory(task.verificationSummary, maxLen = 260)
        )

    private fun sanitizeForLocalHistory(raw: String, maxLen: Int): String =
        if (containsSensitivePersonalSecrets(raw)) SENSITIVE_HISTORY_PLACEHOLDER else sanitizeText(raw, maxLen)

    private fun containsSensitivePersonalSecrets(raw: String): Boolean =
        FirebaseAiLogicSpecialist.containsSensitivePersonalSecrets(raw)

    private fun sanitizeText(raw: String, maxLen: Int): String {
        return raw.replace(Regex("[\\r\\n]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(maxLen)
    }

    companion object {
        const val MAX_MEMORIES = 120
        private const val SENSITIVE_HISTORY_PLACEHOLDER = "[Sensitive content omitted]"

        fun todayIsoDateKey(cal: Calendar = Calendar.getInstance()): String {
            return String.format(
                Locale.US,
                "%04d-%02d-%02d",
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun currentHourSlotKey(cal: Calendar = Calendar.getInstance()): Triple<String, Boolean, Int> {
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            val isWeekend = dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
            val hour = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
            val prefix = if (isWeekend) "WE" else "WD"
            val key = String.format(Locale.US, "%s_%02d", prefix, hour)
            return Triple(key, isWeekend, hour)
        }
    }
}

