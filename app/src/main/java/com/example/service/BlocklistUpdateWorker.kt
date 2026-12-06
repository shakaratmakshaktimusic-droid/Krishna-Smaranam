package com.example.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.GuardApplication
import com.example.data.ModelReadiness
import com.example.data.ModelStage
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * WorkManager background worker performing periodic local integrity verification:
 * - Confirms local Room blocklists are seeded and warm
 * - Verifies SHA-256 digests of any installed local LiteRT .tflite model files
 * - Keeps 100% offline privacy by default (zero telemetry or silent uploads)
 */
class BlocklistUpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? GuardApplication ?: return Result.failure()
        return try {
            app.repository.ensureSeededAndWarmCache()
            val domainCount = app.repository.enabledDomainCountFlow.first()

            // Verify installed LiteRT model files against stored SHA-256 checksums
            val models = app.repository.aiModelsFlow.first()
            var checksumIssues = 0
            for (model in models) {
                if (model.stage == ModelStage.STAGE1_FAST_VISUAL.name ||
                    model.stage == ModelStage.STAGE2_DEEP_VERIFIER.name
                ) {
                    if (model.filePath.isNotBlank() && model.sha256.isNotBlank()) {
                        val file = java.io.File(model.filePath)
                        if (!file.exists()) {
                            checksumIssues++
                            app.repository.updateModelRecord(
                                model.copy(readiness = ModelReadiness.MISSING_WEIGHTS.name)
                            )
                        } else {
                            val currentHash = app.modelFileManager.computeSha256(file)
                            if (!currentHash.equals(model.sha256, ignoreCase = true)) {
                                checksumIssues++
                                app.repository.updateModelRecord(
                                    model.copy(readiness = ModelReadiness.CHECKSUM_FAILED.name)
                                )
                            }
                        }
                    }
                }
            }

            val summary = if (checksumIssues == 0) {
                "Verified $domainCount local domains & model checksums OK"
            } else {
                "Verified $domainCount local domains; $checksumIssues model file(s) need re-import"
            }

            app.preferencesRepository.recordBlocklistVerification(
                version = "2026.12.06-local",
                timestampMs = System.currentTimeMillis(),
                summary = summary
            )
            Result.success()
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "ai_content_guard_integrity_check"

        fun schedulePeriodicVerification(context: Context) {
            val request = PeriodicWorkRequestBuilder<BlocklistUpdateWorker>(12, TimeUnit.HOURS)
                .build()
            runCatching {
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }
    }
}
