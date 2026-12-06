package com.example

import android.app.ActivityManager
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Build
import com.example.ai.ContextualTextAnalyzer
import com.example.ai.LiteRtVisualClassifier
import com.example.ai.ModelFileManager
import com.example.ai.OnDeviceOcrEngine
import com.example.ai.StrictDecisionEngine
import com.example.ai.TemporalVideoAnalyzer
import com.example.data.GuardDatabase
import com.example.data.GuardPreferencesRepository
import com.example.data.GuardRepository
import com.example.enforcement.AndroidEnforcementBridge
import com.example.enforcement.EnforcementOrchestrator
import com.example.service.BlocklistUpdateWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class GuardApplication : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var database: GuardDatabase
        private set
    lateinit var repository: GuardRepository
        private set
    lateinit var preferencesRepository: GuardPreferencesRepository
        private set
    lateinit var textAnalyzer: ContextualTextAnalyzer
        private set
    lateinit var visualClassifier: LiteRtVisualClassifier
        private set
    lateinit var ocrEngine: OnDeviceOcrEngine
        private set
    lateinit var temporalVideoAnalyzer: TemporalVideoAnalyzer
        private set
    lateinit var decisionEngine: StrictDecisionEngine
        private set
    lateinit var modelFileManager: ModelFileManager
        private set
    lateinit var enforcementOrchestrator: EnforcementOrchestrator
        private set

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()

        database = GuardDatabase.getInstance(this)
        repository = GuardRepository(database)
        preferencesRepository = GuardPreferencesRepository(this)
        textAnalyzer = ContextualTextAnalyzer()
        ocrEngine = OnDeviceOcrEngine()
        temporalVideoAnalyzer = TemporalVideoAnalyzer()
        decisionEngine = StrictDecisionEngine()

        visualClassifier = LiteRtVisualClassifier(
            stage1FileProvider = { modelFileManager.getStage1ModelFile() },
            stage2FileProvider = { modelFileManager.getStage2ModelFile() },
            cpuThreadsProvider = { recommendedInferenceThreads() }
        )
        modelFileManager = ModelFileManager(this, visualClassifier)

        enforcementOrchestrator = EnforcementOrchestrator(
            bridge = AndroidEnforcementBridge(this)
        )

        appScope.launch {
            repository.ensureSeededAndWarmCache()
            BlocklistUpdateWorker.schedulePeriodicVerification(this@GuardApplication)
        }
    }

    private fun recommendedInferenceThreads(): Int {
        val am = getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val info = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(info) }
        val totalMb = info.totalMem / (1024L * 1024L)
        return when {
            totalMb in 1..4096 -> 2
            else -> 3 // Reference Vivo T4x 8GB RAM uses 3 XNNPACK threads safely
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            visualClassifier.releaseStage2ForLowMemory()
        }
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val protectionChannel = NotificationChannel(
            CHANNEL_PROTECTION,
            getString(R.string.notification_channel_protection_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notification_channel_protection_desc)
            setShowBadge(false)
        }

        val recoveryChannel = NotificationChannel(
            CHANNEL_RECOVERY,
            getString(R.string.notification_channel_recovery_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.notification_channel_recovery_desc)
        }

        nm.createNotificationChannel(protectionChannel)
        nm.createNotificationChannel(recoveryChannel)
    }

    companion object {
        const val CHANNEL_PROTECTION = "guard_active_protection"
        const val CHANNEL_RECOVERY = "guard_recovery_alerts"
    }
}
