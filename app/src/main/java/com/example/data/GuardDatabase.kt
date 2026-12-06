package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        BlockedDomainEntity::class,
        PackageRuleEntity::class,
        IncidentLogEntity::class,
        AiModelEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class GuardDatabase : RoomDatabase() {
    abstract fun blockedDomainDao(): BlockedDomainDao
    abstract fun packageRuleDao(): PackageRuleDao
    abstract fun incidentLogDao(): IncidentLogDao
    abstract fun aiModelDao(): AiModelDao

    companion object {
        @Volatile
        private var instance: GuardDatabase? = null

        fun getInstance(context: Context): GuardDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    GuardDatabase::class.java,
                    "ai_content_guard.db"
                ).build().also { instance = it }
            }
        }

        fun createInMemory(context: Context): GuardDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                GuardDatabase::class.java
            ).allowMainThreadQueries().build()
        }
    }
}
