package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        BlocklistProfileEntity::class,
        BlocklistAllowedAppEntity::class,
        AllowedWebsiteEntity::class,
        CustomBlockedWebsiteEntity::class,
        AutoLearnedHashEntity::class,
        FilterFeedStatusEntity::class,
        ScheduleEntity::class,
        FocusSessionEntity::class,
        BlockEventEntity::class,
        ApprovedYouTubeChannelEntity::class,
        YouTubeVideoChannelCacheEntity::class
    ],
    version = 7,
    exportSchema = false
)
abstract class FreedomDatabase : RoomDatabase() {
    abstract fun freedomDao(): FreedomDao

    companion object {
        @Volatile
        private var INSTANCE: FreedomDatabase? = null

        /**
         * Non-destructive upgrade from v3 -> v4 so existing users updating via the
         * permanent release APK preserve all blocklists, allowed apps, allowed websites,
         * schedules, and session history intact.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `approved_youtube_channels` (
                        `channelId` TEXT NOT NULL,
                        `handle` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `avatarUrl` TEXT NOT NULL,
                        `subscriberSummary` TEXT NOT NULL,
                        `verifiedSource` TEXT NOT NULL,
                        `verifiedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`channelId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `youtube_video_channel_cache` (
                        `videoId` TEXT NOT NULL,
                        `channelId` TEXT NOT NULL,
                        `channelTitle` TEXT NOT NULL,
                        `verifiedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`videoId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `safesearch_provider_rules` (
                        `providerId` TEXT NOT NULL,
                        `displayName` TEXT NOT NULL,
                        `hostsCsv` TEXT NOT NULL,
                        `searchPathsCsv` TEXT NOT NULL,
                        `strictParamKey` TEXT NOT NULL,
                        `strictParamValue` TEXT NOT NULL,
                        `unsafeParamValuesCsv` TEXT NOT NULL,
                        `settingsPathsCsv` TEXT NOT NULL,
                        `imageIndicatorsCsv` TEXT NOT NULL,
                        `enforceMethod` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`providerId`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive upgrade from v4 -> v5 adding selective, bounded local companion
         * memory and anonymous 30-day behavioral growth aggregates.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `companion_memories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `pinned` INTEGER NOT NULL,
                        `helpfulScore` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_companion_memories_category` ON `companion_memories` (`category`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_companion_memories_updatedAtMs` ON `companion_memories` (`updatedAtMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `daily_behavioral_summaries` (
                        `dateKey` TEXT NOT NULL,
                        `focusMinutes` INTEGER NOT NULL,
                        `completedSessions` INTEGER NOT NULL,
                        `distractionPauses` INTEGER NOT NULL,
                        `rapidScrollBursts` INTEGER NOT NULL,
                        `studyMinutes` INTEGER NOT NULL,
                        `sadhanaCompletedCount` INTEGER NOT NULL,
                        `sadhanaTotalCount` INTEGER NOT NULL,
                        `helpfulNudges` INTEGER NOT NULL,
                        `dismissedNudges` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`dateKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Non-destructive upgrade from v5 -> v6 adding persistent conversation turns,
         * agentic task execution history, learned preferences, and the 24-hour
         * weekday/weekend behavioral rhythm profile.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `companion_conversation_turns` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `turnUid` TEXT NOT NULL,
                        `isUser` INTEGER NOT NULL,
                        `text` TEXT NOT NULL,
                        `backendLabel` TEXT NOT NULL,
                        `entryPoint` TEXT NOT NULL,
                        `scriptureCitation` TEXT NOT NULL,
                        `timestampMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_companion_conversation_turns_timestampMs` ON `companion_conversation_turns` (`timestampMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `agent_task_executions` (
                        `taskId` TEXT NOT NULL,
                        `commandText` TEXT NOT NULL,
                        `intentSummary` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `completedSteps` INTEGER NOT NULL,
                        `totalSteps` INTEGER NOT NULL,
                        `riskLevel` TEXT NOT NULL,
                        `verificationSummary` TEXT NOT NULL,
                        `backendLabel` TEXT NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`taskId`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_agent_task_executions_updatedAtMs` ON `agent_task_executions` (`updatedAtMs`)"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `companion_learned_preferences` (
                        `prefKey` TEXT NOT NULL,
                        `label` TEXT NOT NULL,
                        `valueText` TEXT NOT NULL,
                        `confidence` REAL NOT NULL,
                        `source` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`prefKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `hourly_behavior_profile` (
                        `hourSlotKey` TEXT NOT NULL,
                        `isWeekend` INTEGER NOT NULL,
                        `hourOfDay` INTEGER NOT NULL,
                        `activeUsageMinutes` INTEGER NOT NULL,
                        `focusMinutes` INTEGER NOT NULL,
                        `distractionPauses` INTEGER NOT NULL,
                        `rapidScrollBursts` INTEGER NOT NULL,
                        `preLoadBlocks` INTEGER NOT NULL,
                        `attachmentAlerts` INTEGER NOT NULL,
                        `triggerChainCountsCsv` TEXT NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL,
                        PRIMARY KEY(`hourSlotKey`)
                    )
                    """.trimIndent()
                )
            }
        }

        /**
         * Remove obsolete companion, agent, behavioural-learning and legacy search-rule tables.
         * Core blocklists, explicit website rules, schedules, sessions and devotional data remain.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    "safesearch_provider_rules",
                    "companion_memories",
                    "daily_behavioral_summaries",
                    "companion_conversation_turns",
                    "agent_task_executions",
                    "companion_learned_preferences",
                    "hourly_behavior_profile"
                ).forEach { table -> db.execSQL("DROP TABLE IF EXISTS `$table`") }
            }
        }

        fun getInstance(context: Context): FreedomDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FreedomDatabase::class.java,
                    "freedom_blocker.db"
                )
                    .addMigrations(MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
