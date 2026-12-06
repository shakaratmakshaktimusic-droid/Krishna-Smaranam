package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BlockedDomainDao {
    @Query("SELECT * FROM blocked_domains ORDER BY category ASC, domain ASC")
    fun observeAll(): Flow<List<BlockedDomainEntity>>

    @Query("SELECT * FROM blocked_domains WHERE enabled = 1")
    suspend fun getEnabledSnapshot(): List<BlockedDomainEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(domains: List<BlockedDomainEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(domain: BlockedDomainEntity)

    @Query("UPDATE blocked_domains SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM blocked_domains WHERE id = :id AND isUserAdded = 1")
    suspend fun deleteUserDomain(id: Long)

    @Query("SELECT COUNT(*) FROM blocked_domains WHERE enabled = 1")
    fun observeEnabledCount(): Flow<Int>
}

@Dao
interface PackageRuleDao {
    @Query("SELECT * FROM package_rules ORDER BY ruleType ASC, displayName ASC")
    fun observeAll(): Flow<List<PackageRuleEntity>>

    @Query("SELECT * FROM package_rules WHERE enabled = 1")
    suspend fun getEnabledSnapshot(): List<PackageRuleEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(rules: List<PackageRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(rule: PackageRuleEntity)

    @Query("UPDATE package_rules SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM package_rules WHERE id = :id AND isUserAdded = 1")
    suspend fun deleteUserRule(id: Long)
}

@Dao
interface IncidentLogDao {
    @Query("SELECT * FROM incident_logs ORDER BY timestampMs DESC LIMIT 100")
    fun observeRecent(): Flow<List<IncidentLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(log: IncidentLogEntity)

    @Query("DELETE FROM incident_logs")
    suspend fun clearAll()

    @Query("SELECT COUNT(*) FROM incident_logs")
    fun observeTotalCount(): Flow<Int>
}

@Dao
interface AiModelDao {
    @Query("SELECT * FROM ai_models ORDER BY stage ASC")
    fun observeAll(): Flow<List<AiModelEntity>>

    @Query("SELECT * FROM ai_models WHERE stage = :stage LIMIT 1")
    suspend fun getByStage(stage: String): AiModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(model: AiModelEntity)
}
