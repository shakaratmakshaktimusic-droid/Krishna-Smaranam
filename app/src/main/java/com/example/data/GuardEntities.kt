package com.example.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "blocked_domains",
    indices = [Index(value = ["domain"], unique = true)]
)
data class BlockedDomainEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val domain: String,
    val category: String,
    val note: String,
    val enabled: Boolean = true,
    val isUserAdded: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "package_rules",
    indices = [Index(value = ["packageName"], unique = true)]
)
data class PackageRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val displayName: String,
    val ruleType: String,
    val note: String,
    val enabled: Boolean = true,
    val isUserAdded: Boolean = false
)

/**
 * Local-only sanitized incident log.
 * Privacy rule: NEVER store screenshots, video frames, personal URLs, or sensitive browsing history.
 */
@Entity(tableName = "incident_logs")
data class IncidentLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val offendingPackage: String,
    val verdict: String,
    val category: String,
    val enforcementSummary: String,
    val deviceLocked: Boolean,
    val latencyMs: Long
)

@Entity(
    tableName = "ai_models",
    indices = [Index(value = ["stage"], unique = true)]
)
data class AiModelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val stage: String,
    val modelName: String,
    val fileName: String,
    val filePath: String,
    val sha256: String,
    val licenseName: String,
    val labelsDescription: String,
    val knownLimitations: String,
    val inputSize: Int,
    val readiness: String,
    val installedAtMs: Long = System.currentTimeMillis()
)
