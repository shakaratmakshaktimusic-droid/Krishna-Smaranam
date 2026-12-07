package com.example

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.agent.AgentActionExecutor
import com.example.agent.AgentNluEngine
import com.example.agent.AgentOrchestrator
import com.example.agent.AgentPlanningEngine
import com.example.blocker.FreedomMonitorService
import com.example.blocker.PermissionStatusChecker
import com.example.blocker.SessionAlarmScheduler
import com.example.companion.BehavioralRhythmLearner
import com.example.companion.CompanionAutoInvoker
import com.example.companion.DevotionalVisualFetcher
import com.example.companion.LocalConversationalEngine
import com.example.companion.OptionalLocalLlmBridge
import com.example.companion.PreLoadNetworkPolicy
import com.example.data.local.FastBlockStateStore
import com.example.data.local.FreedomDatabase
import com.example.data.repository.FreedomRepository
import com.example.data.repository.InstalledAppsProvider
import com.example.data.sync.FilterListSyncEngine
import com.example.domain.CompactDomainIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class FreedomContainer(app: Application) {
    private val containerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: FreedomDatabase = FreedomDatabase.getInstance(app)
    val fastStore: FastBlockStateStore = FastBlockStateStore(app)
    val domainIndex: CompactDomainIndex = CompactDomainIndex()
    val installedAppsProvider: InstalledAppsProvider = InstalledAppsProvider(app)
    val alarmScheduler: SessionAlarmScheduler = SessionAlarmScheduler(app)
    val permissionChecker: PermissionStatusChecker = PermissionStatusChecker(app)
    val youtubeChannelResolver: com.example.data.remote.YouTubeChannelResolver =
        com.example.data.remote.YouTubeChannelResolver()
    val filterSyncEngine: FilterListSyncEngine = FilterListSyncEngine(
        context = app,
        dao = database.freedomDao(),
        fastStore = fastStore,
        domainIndex = domainIndex
    )
    val repository: FreedomRepository = FreedomRepository(
        context = app,
        dao = database.freedomDao(),
        fastStore = fastStore,
        installedAppsProvider = installedAppsProvider,
        alarmScheduler = alarmScheduler,
        filterSyncEngine = filterSyncEngine,
        youtubeChannelResolver = youtubeChannelResolver
    )
    val visualClassifier: com.example.vision.OnDeviceVisualClassifier =
        com.example.vision.OnDeviceVisualClassifier(app)
    val visualDecisionEngine: com.example.vision.VisualContentDecisionEngine =
        com.example.vision.VisualContentDecisionEngine()
    val semanticIntentEngine: com.example.semantic.SemanticIntentEngine =
        com.example.semantic.SemanticIntentEngine()
    val visualSemanticEngine: com.example.vision.VisualSemanticEngine =
        com.example.vision.VisualSemanticEngine()
    val temporalVisualRiskTracker: com.example.vision.TemporalVisualRiskTracker =
        com.example.vision.TemporalVisualRiskTracker()
    val companionMemoryRepository: com.example.companion.CompanionMemoryRepository =
        com.example.companion.CompanionMemoryRepository(database.freedomDao())
    val behavioralRhythmLearner: BehavioralRhythmLearner =
        BehavioralRhythmLearner(companionMemoryRepository, fastStore)
    val localConversationalEngine: LocalConversationalEngine =
        LocalConversationalEngine()
    val optionalLocalLlmBridge: OptionalLocalLlmBridge =
        OptionalLocalLlmBridge(app).apply {
            refreshFromStoredPath(fastStore.getOptionalLocalModelPath())
        }
    val devotionalVisualFetcher: DevotionalVisualFetcher =
        DevotionalVisualFetcher(
            context = app,
            visualClassifier = visualClassifier,
            onOnlineImageFetched = {
                fastStore.recordOutboundTelemetry(
                    todayKey = com.example.companion.CompanionMemoryRepository.todayIsoDateKey(),
                    addDevotionalImage = 1
                )
            }
        )
    val firebaseAiSpecialist: com.example.companion.FirebaseAiLogicSpecialist =
        com.example.companion.FirebaseAiLogicSpecialist(app)
    val preLoadContentInspector: com.example.companion.PreLoadContentInspector =
        com.example.companion.PreLoadContentInspector(
            semanticIntentEngine = semanticIntentEngine,
            visualClassifier = visualClassifier,
            isNetworkAllowed = { isPreLoadNetworkPermitted(app, fastStore.getPreLoadNetworkPolicy()) },
            onPreLoadNetworkCall = {
                fastStore.recordOutboundTelemetry(
                    todayKey = com.example.companion.CompanionMemoryRepository.todayIsoDateKey(),
                    addPreLoad = 1
                )
            }
        )
    val intelligenceCoordinator: com.example.companion.UnifiedIntelligenceCoordinator =
        com.example.companion.UnifiedIntelligenceCoordinator(
            context = app,
            fastStore = fastStore,
            memoryRepository = companionMemoryRepository,
            semanticIntentEngine = semanticIntentEngine,
            visualClassifier = visualClassifier,
            cloudSpecialist = firebaseAiSpecialist,
            preLoadInspector = preLoadContentInspector,
            localConversationalEngine = localConversationalEngine,
            behavioralRhythmLearner = behavioralRhythmLearner,
            devotionalVisualFetcher = devotionalVisualFetcher,
            optionalLocalLlmBridge = optionalLocalLlmBridge
        )
    val companionVoiceEngine: com.example.companion.CompanionVoiceEngine =
        com.example.companion.CompanionVoiceEngine(app, intelligenceCoordinator)
    val geminiLiveVoiceManager: com.example.companion.GeminiLiveVoiceSessionManager =
        com.example.companion.GeminiLiveVoiceSessionManager(app, intelligenceCoordinator)
    val companionNotificationController: com.example.companion.CompanionNotificationController =
        com.example.companion.CompanionNotificationController(app, intelligenceCoordinator)
    val companionAutoInvoker: CompanionAutoInvoker =
        CompanionAutoInvoker(
            appContext = app,
            stateStore = fastStore,
            voiceEngine = companionVoiceEngine,
            notificationController = companionNotificationController,
            isConversationActiveProvider = { intelligenceCoordinator.isConversationActive.value }
        )
    val agentActionExecutor: AgentActionExecutor =
        AgentActionExecutor(
            context = app,
            installedAppsProvider = installedAppsProvider,
            preLoadContentInspector = preLoadContentInspector,
            onStartFocusSession = { durationMinutes, label, strictMode, isSeva ->
                runCatching {
                    val profiles = database.freedomDao().getAllBlocklists()
                    val profileId = profiles.firstOrNull()?.id ?: 1L
                    repository.startImmediateSession(
                        label = label,
                        blocklistId = profileId,
                        durationMinutes = durationMinutes,
                        strictMode = strictMode
                    )
                    intelligenceCoordinator.onFocusSessionStateChanged(active = true, strictMode = strictMode)
                    if (isSeva) {
                        behavioralRhythmLearner.onPracticalSevaActivated()
                    }
                    true
                }.getOrDefault(false)
            }
        )
    val agentOrchestrator: AgentOrchestrator =
        AgentOrchestrator(
            nluEngine = AgentNluEngine(),
            planningEngine = AgentPlanningEngine(),
            executor = agentActionExecutor,
            installedAppsProvider = installedAppsProvider,
            memoryRepository = companionMemoryRepository,
            scope = containerScope
        )

    init {
        intelligenceCoordinator.agentOrchestrator = agentOrchestrator
        companionVoiceEngine.setLocalVoiceTuning(
            speechRate = fastStore.getLocalVoiceSpeechRate(),
            pitch = fastStore.getLocalVoicePitch()
        )
        repository.onSessionCompleted = { durationMinutes, strictMode, blockedAttempts ->
            intelligenceCoordinator.onFocusSessionCompleted(
                durationMinutes = durationMinutes,
                strictMode = strictMode,
                blockedAttempts = blockedAttempts
            )
            containerScope.launch {
                val rhythm = behavioralRhythmLearner.onFocusCompleted(durationMinutes)
                companionAutoInvoker.invokeIfPermitted(
                    trigger = CompanionAutoInvoker.AutoInvokeTrigger.FOCUS_SESSION_COMPLETE,
                    activeBucket = intelligenceCoordinator.sharedContext.value.activeBucket,
                    rhythmSnapshot = rhythm
                )
            }
        }
    }

    private fun isPreLoadNetworkPermitted(context: Context, policy: PreLoadNetworkPolicy): Boolean {
        return when (policy) {
            PreLoadNetworkPolicy.OFF -> false
            PreLoadNetworkPolicy.AUTO -> true
            PreLoadNetworkPolicy.WIFI_ONLY -> runCatching {
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val active = cm?.activeNetwork ?: return@runCatching false
                val caps = cm.getNetworkCapabilities(active) ?: return@runCatching false
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            }.getOrDefault(false)
        }
    }
}

class FreedomApplication : Application() {

    lateinit var container: FreedomContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        FreedomMonitorService.ensureNotificationChannels(this)
        com.example.companion.MonthlyThreatResearchSync.loadPersistedPatternsIntoEngine(this)
        container = FreedomContainer(this)
        container.companionNotificationController.ensureChannel()
        com.example.companion.MonthlyThreatResearchSync.scheduleMonthlyJob(this)
        appScope.launch {
            // Scrub any sensitive legacy records before the Companion loads persistent history.
            runCatching { container.companionMemoryRepository.purgeSensitiveStoredData() }
            container.intelligenceCoordinator.initializeAsync()
            container.repository.initialize()
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::container.isInitialized) return
        val shouldUnloadModels = container.visualClassifier.resourceProfile.onTrimMemory(level)
        if (shouldUnloadModels) {
            com.example.diagnostics.ProtectionLatencyProfiler.recordMemoryPressureEvent()
            container.semanticIntentEngine.clearContext()
            container.optionalLocalLlmBridge.unloadModel("System low memory")
            container.intelligenceCoordinator.onScreenOffOrMemoryPressure()
            appScope.launch {
                container.visualClassifier.releaseIdleModels(force = true)
            }
        }
    }
}
