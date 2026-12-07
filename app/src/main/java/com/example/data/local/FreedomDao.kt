package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FreedomDao {

    // --- Reusable Blocklist Profiles ---
    @Query("SELECT * FROM blocklists ORDER BY id ASC")
    fun observeBlocklists(): Flow<List<BlocklistProfileEntity>>

    @Query("SELECT * FROM blocklists ORDER BY id ASC")
    suspend fun getAllBlocklists(): List<BlocklistProfileEntity>

    @Query("SELECT * FROM blocklists WHERE id = :id")
    suspend fun getBlocklistById(id: Long): BlocklistProfileEntity?

    @Query("SELECT COUNT(*) FROM blocklists")
    suspend fun countBlocklists(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlocklist(profile: BlocklistProfileEntity): Long

    @Update
    suspend fun updateBlocklist(profile: BlocklistProfileEntity)

    @Query("DELETE FROM blocklists WHERE id = :id")
    suspend fun deleteBlocklist(id: Long)

    // --- Allowed Apps per Blocklist (Allowlist Mode) ---
    @Query("SELECT * FROM blocklist_allowed_apps ORDER BY appLabel COLLATE NOCASE ASC")
    fun observeAllBlocklistAllowedApps(): Flow<List<BlocklistAllowedAppEntity>>

    @Query("SELECT packageName FROM blocklist_allowed_apps WHERE blocklistId = :blocklistId")
    suspend fun getAllowedPackagesForBlocklist(blocklistId: Long): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlocklistAllowedApp(app: BlocklistAllowedAppEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBlocklistAllowedApps(apps: List<BlocklistAllowedAppEntity>)

    @Query("DELETE FROM blocklist_allowed_apps WHERE blocklistId = :blocklistId AND packageName = :packageName")
    suspend fun deleteBlocklistAllowedApp(blocklistId: Long, packageName: String)

    @Query("DELETE FROM blocklist_allowed_apps WHERE blocklistId = :blocklistId")
    suspend fun clearBlocklistAllowedApps(blocklistId: Long)

    // --- Website Allowlist (Explicit User URL Exceptions) ---
    @Query("SELECT * FROM allowed_websites ORDER BY addedAtMs DESC")
    fun observeAllowedWebsites(): Flow<List<AllowedWebsiteEntity>>

    @Query("SELECT pattern FROM allowed_websites")
    suspend fun getAllowedWebsitePatterns(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllowedWebsite(entry: AllowedWebsiteEntity)

    @Query("DELETE FROM allowed_websites WHERE pattern = :pattern")
    suspend fun deleteAllowedWebsite(pattern: String)

    // --- Optional Custom Blocked Websites ---
    @Query("SELECT * FROM custom_blocked_websites ORDER BY addedAtMs DESC")
    fun observeCustomBlockedWebsites(): Flow<List<CustomBlockedWebsiteEntity>>

    @Query("SELECT domain FROM custom_blocked_websites")
    suspend fun getCustomBlockedDomains(): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomBlockedWebsite(entry: CustomBlockedWebsiteEntity)

    @Query("DELETE FROM custom_blocked_websites WHERE domain = :domain")
    suspend fun deleteCustomBlockedWebsite(domain: String)

    // --- Hidden Auto-Learned Hashes ---
    @Query("SELECT * FROM auto_learned_hashes")
    suspend fun getAllAutoLearnedHashes(): List<AutoLearnedHashEntity>

    @Query("SELECT COUNT(*) FROM auto_learned_hashes")
    fun observeAutoLearnedCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAutoLearnedHash(entry: AutoLearnedHashEntity)

    @Query("DELETE FROM auto_learned_hashes")
    suspend fun clearAutoLearnedHashes()

    // --- Filter Feed Status ---
    @Query("SELECT * FROM filter_feed_status ORDER BY feedId ASC")
    fun observeFilterFeedStatuses(): Flow<List<FilterFeedStatusEntity>>

    @Query("SELECT * FROM filter_feed_status")
    suspend fun getFilterFeedStatuses(): List<FilterFeedStatusEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertFilterFeedStatus(status: FilterFeedStatusEntity)

    // --- Schedules (Later & Recurring) ---
    @Query("SELECT * FROM schedules ORDER BY isRecurring DESC, startMinuteOfDay ASC, oneTimeStartMs ASC")
    fun observeSchedules(): Flow<List<ScheduleEntity>>

    @Query("SELECT * FROM schedules WHERE enabled = 1")
    suspend fun getEnabledSchedules(): List<ScheduleEntity>

    @Query("SELECT * FROM schedules WHERE id = :id")
    suspend fun getScheduleById(id: Long): ScheduleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSchedule(schedule: ScheduleEntity): Long

    @Update
    suspend fun updateSchedule(schedule: ScheduleEntity)

    @Query("DELETE FROM schedules WHERE id = :id")
    suspend fun deleteSchedule(id: Long)

    @Query("UPDATE schedules SET enabled = 0 WHERE isRecurring = 0 AND oneTimeEndMs > 0 AND oneTimeEndMs <= :nowMs")
    suspend fun disableExpiredOneTimeSchedules(nowMs: Long)

    // --- Focus Sessions ---
    @Query("SELECT * FROM focus_sessions WHERE active = 1 ORDER BY endWallMs DESC LIMIT 1")
    fun observeActiveSession(): Flow<FocusSessionEntity?>

    @Query("SELECT * FROM focus_sessions WHERE active = 1 ORDER BY endWallMs DESC LIMIT 1")
    suspend fun getActiveSession(): FocusSessionEntity?

    @Query("SELECT * FROM focus_sessions WHERE active = 0 ORDER BY startWallMs DESC LIMIT 20")
    fun observeRecentSessions(): Flow<List<FocusSessionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: FocusSessionEntity): Long

    @Update
    suspend fun updateSession(session: FocusSessionEntity)

    @Query("UPDATE focus_sessions SET active = 0, completedNormally = :completedNormally WHERE active = 1")
    suspend fun deactivateAllSessions(completedNormally: Boolean)

    @Query("UPDATE focus_sessions SET blockedAttemptsCount = blockedAttemptsCount + 1 WHERE id = :sessionId")
    suspend fun incrementBlockedAttempts(sessionId: Long)

    // --- Block Events ---
    @Query("SELECT * FROM block_events ORDER BY timestampMs DESC LIMIT 60")
    fun observeRecentBlockEvents(): Flow<List<BlockEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBlockEvent(event: BlockEventEntity)

    @Query("DELETE FROM block_events")
    suspend fun clearBlockEvents()

    // --- Approved YouTube Channels (Shared across YouTube, Morphe YT, ReVanced & supported clients) ---
    @Query("SELECT * FROM approved_youtube_channels ORDER BY title COLLATE NOCASE ASC")
    fun observeApprovedYouTubeChannels(): Flow<List<ApprovedYouTubeChannelEntity>>

    @Query("SELECT * FROM approved_youtube_channels ORDER BY title COLLATE NOCASE ASC")
    suspend fun getAllApprovedYouTubeChannels(): List<ApprovedYouTubeChannelEntity>

    @Query("SELECT * FROM approved_youtube_channels WHERE channelId = :channelId LIMIT 1")
    suspend fun getApprovedYouTubeChannelById(channelId: String): ApprovedYouTubeChannelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertApprovedYouTubeChannel(channel: ApprovedYouTubeChannelEntity)

    @Query("DELETE FROM approved_youtube_channels WHERE channelId = :channelId")
    suspend fun deleteApprovedYouTubeChannel(channelId: String)

    // --- Verified Video -> Channel ID Offline Cache ---
    @Query("SELECT * FROM youtube_video_channel_cache ORDER BY verifiedAtMs DESC LIMIT 500")
    suspend fun getRecentVideoChannelCache(): List<YouTubeVideoChannelCacheEntity>

    @Query("SELECT * FROM youtube_video_channel_cache WHERE videoId = :videoId LIMIT 1")
    suspend fun getCachedVideoChannel(videoId: String): YouTubeVideoChannelCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVideoChannelCache(entry: YouTubeVideoChannelCacheEntity)

    @Query("DELETE FROM youtube_video_channel_cache WHERE verifiedAtMs < :cutoffMs")
    suspend fun pruneOldVideoChannelCache(cutoffMs: Long)

    // --- Dedicated Universal SafeSearch Provider Rules ---
    @Query("SELECT * FROM safesearch_provider_rules ORDER BY displayName COLLATE NOCASE ASC")
    fun observeSafeSearchProviderRules(): Flow<List<SafeSearchProviderRuleEntity>>

    @Query("SELECT * FROM safesearch_provider_rules")
    suspend fun getAllSafeSearchProviderRules(): List<SafeSearchProviderRuleEntity>

    @Query("SELECT COUNT(*) FROM safesearch_provider_rules")
    suspend fun countSafeSearchProviderRules(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSafeSearchProviderRules(rules: List<SafeSearchProviderRuleEntity>)

    // --- Selective, Bounded Companion Memory (User-Inspectable & Editable) ---
    @Query("SELECT * FROM companion_memories ORDER BY pinned DESC, updatedAtMs DESC LIMIT 120")
    fun observeCompanionMemories(): Flow<List<CompanionMemoryEntity>>

    @Query("SELECT * FROM companion_memories ORDER BY pinned DESC, updatedAtMs DESC LIMIT 120")
    suspend fun getAllCompanionMemories(): List<CompanionMemoryEntity>

    @Query("SELECT * FROM companion_memories WHERE category = :category ORDER BY pinned DESC, updatedAtMs DESC LIMIT 40")
    suspend fun getCompanionMemoriesByCategory(category: String): List<CompanionMemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCompanionMemory(memory: CompanionMemoryEntity): Long

    @Query("DELETE FROM companion_memories WHERE id = :id")
    suspend fun deleteCompanionMemory(id: Long)

    @Query("DELETE FROM companion_memories")
    suspend fun clearAllCompanionMemories()

    @Query(
        """
        DELETE FROM companion_memories
        WHERE id IN (
            SELECT id FROM companion_memories
            WHERE pinned = 0
            ORDER BY helpfulScore ASC, updatedAtMs ASC
            LIMIT :excessCount
        )
        """
    )
    suspend fun pruneOldestUnpinnedMemories(excessCount: Int)

    @Query("SELECT COUNT(*) FROM companion_memories")
    suspend fun countCompanionMemories(): Int

    // --- Rolling 30-Day Behavioral Growth Aggregates (Zero Private Content) ---
    @Query("SELECT * FROM daily_behavioral_summaries ORDER BY dateKey DESC LIMIT 30")
    fun observeDailyBehavioralSummaries(): Flow<List<DailyBehavioralSummaryEntity>>

    @Query("SELECT * FROM daily_behavioral_summaries ORDER BY dateKey DESC LIMIT 30")
    suspend fun getRecentDailyBehavioralSummaries(): List<DailyBehavioralSummaryEntity>

    @Query("SELECT * FROM daily_behavioral_summaries WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDailyBehavioralSummary(dateKey: String): DailyBehavioralSummaryEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyBehavioralSummary(summary: DailyBehavioralSummaryEntity)

    @Query(
        """
        DELETE FROM daily_behavioral_summaries
        WHERE dateKey NOT IN (
            SELECT dateKey FROM daily_behavioral_summaries
            ORDER BY dateKey DESC
            LIMIT 30
        )
        """
    )
    suspend fun pruneOldDailyBehavioralSummaries()

    // --- Persistent Companion Conversation Turns (Bounded 200) ---
    @Query("SELECT * FROM companion_conversation_turns ORDER BY timestampMs DESC, id DESC LIMIT 200")
    fun observeConversationTurns(): Flow<List<CompanionConversationTurnEntity>>

    @Query("SELECT * FROM companion_conversation_turns ORDER BY timestampMs ASC, id ASC LIMIT 200")
    suspend fun getRecentConversationTurns(): List<CompanionConversationTurnEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertConversationTurn(turn: CompanionConversationTurnEntity): Long

    @Query("DELETE FROM companion_conversation_turns")
    suspend fun clearConversationTurns()

    @Query(
        """
        DELETE FROM companion_conversation_turns
        WHERE id NOT IN (
            SELECT id FROM companion_conversation_turns
            ORDER BY timestampMs DESC, id DESC
            LIMIT 200
        )
        """
    )
    suspend fun pruneExcessConversationTurns()

    // --- Agentic Task Execution History (Bounded 100) ---
    @Query("SELECT * FROM agent_task_executions ORDER BY updatedAtMs DESC LIMIT 100")
    fun observeAgentTaskExecutions(): Flow<List<AgentTaskExecutionEntity>>

    @Query("SELECT * FROM agent_task_executions ORDER BY updatedAtMs DESC LIMIT 100")
    suspend fun getRecentAgentTaskExecutions(): List<AgentTaskExecutionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAgentTaskExecution(task: AgentTaskExecutionEntity)

    @Query("DELETE FROM agent_task_executions")
    suspend fun clearAgentTaskExecutions()

    @Query(
        """
        DELETE FROM agent_task_executions
        WHERE taskId NOT IN (
            SELECT taskId FROM agent_task_executions
            ORDER BY updatedAtMs DESC
            LIMIT 100
        )
        """
    )
    suspend fun pruneExcessAgentTaskExecutions()

    // --- Structured Learned Preferences (Bounded 80) ---
    @Query("SELECT * FROM companion_learned_preferences ORDER BY updatedAtMs DESC LIMIT 80")
    fun observeLearnedPreferences(): Flow<List<CompanionLearnedPreferenceEntity>>

    @Query("SELECT * FROM companion_learned_preferences ORDER BY updatedAtMs DESC LIMIT 80")
    suspend fun getAllLearnedPreferences(): List<CompanionLearnedPreferenceEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLearnedPreference(pref: CompanionLearnedPreferenceEntity)

    @Query("DELETE FROM companion_learned_preferences WHERE prefKey = :prefKey")
    suspend fun deleteLearnedPreference(prefKey: String)

    @Query("DELETE FROM companion_learned_preferences")
    suspend fun clearLearnedPreferences()

    // --- 24-Hour Weekday/Weekend Behavioral Rhythm Heatmap (Max 48 rows) ---
    @Query("SELECT * FROM hourly_behavior_profile ORDER BY isWeekend ASC, hourOfDay ASC")
    fun observeHourlyBehaviorProfiles(): Flow<List<HourlyBehaviorProfileEntity>>

    @Query("SELECT * FROM hourly_behavior_profile ORDER BY isWeekend ASC, hourOfDay ASC")
    suspend fun getAllHourlyBehaviorProfiles(): List<HourlyBehaviorProfileEntity>

    @Query("SELECT * FROM hourly_behavior_profile WHERE hourSlotKey = :slotKey LIMIT 1")
    suspend fun getHourlyBehaviorProfile(slotKey: String): HourlyBehaviorProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHourlyBehaviorProfile(profile: HourlyBehaviorProfileEntity)

    @Query("DELETE FROM hourly_behavior_profile")
    suspend fun clearHourlyBehaviorProfiles()
}
