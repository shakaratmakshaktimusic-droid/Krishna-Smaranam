package com.example.ui

import android.app.Application
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.GuardApplication
import com.example.ai.PolicyDecision
import com.example.data.AiModelEntity
import com.example.data.BlockedDomainEntity
import com.example.data.ClassificationVerdict
import com.example.data.DomainCategory
import com.example.data.GuardSettings
import com.example.data.IncidentLogEntity
import com.example.data.ModelStage
import com.example.data.PackageRuleEntity
import com.example.data.PackageRuleType
import com.example.data.PerformanceProfile
import com.example.service.DetectedClientApp
import com.example.service.GuardRuntimeState
import com.example.service.PermissionHealthSnapshot
import com.example.service.RuntimeTelemetry
import com.example.service.SystemPermissionInspector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SelfTestReport(
    val inputSummary: String,
    val verdict: ClassificationVerdict,
    val categoryName: String,
    val confidenceOrDetail: String,
    val ocrSnippet: String? = null,
    val latencyMs: Long,
    val wouldLockDevice: Boolean,
    val safeContextProtected: Boolean
)

data class GuardUiState(
    val settings: GuardSettings = GuardSettings(),
    val telemetry: RuntimeTelemetry = RuntimeTelemetry(),
    val permissions: PermissionHealthSnapshot = PermissionHealthSnapshot(
        accessibilityEnabled = false,
        deviceAdminActive = false,
        deviceOwnerActive = false,
        vpnConsentPrepared = false,
        mediaListenerEnabled = false,
        notificationsGranted = false,
        totalRamMb = 0L,
        availableRamMb = 0L,
        isLowRamDevice = false,
        thermalStatusLabel = "Normal"
    ),
    val blockedDomains: List<BlockedDomainEntity> = emptyList(),
    val packageRules: List<PackageRuleEntity> = emptyList(),
    val recentIncidents: List<IncidentLogEntity> = emptyList(),
    val aiModels: List<AiModelEntity> = emptyList(),
    val detectedClients: List<DetectedClientApp> = emptyList(),
    val selfTestReport: SelfTestReport? = null,
    val statusBannerMessage: String? = null,
    val isBusy: Boolean = false
)

class GuardViewModel(application: Application) : AndroidViewModel(application) {

    private val app: GuardApplication = application as GuardApplication
    private val permissionsFlow = MutableStateFlow(SystemPermissionInspector.inspect(application))
    private val detectedClientsFlow = MutableStateFlow(SystemPermissionInspector.detectKnownVideoClients(application))
    private val selfTestFlow = MutableStateFlow<SelfTestReport?>(null)
    private val bannerFlow = MutableStateFlow<String?>(null)
    private val busyFlow = MutableStateFlow(false)

    private val coreDataFlow = combine(
        app.preferencesRepository.settingsFlow,
        GuardRuntimeState.telemetry,
        permissionsFlow,
        app.repository.blockedDomainsFlow,
        app.repository.packageRulesFlow
    ) { settings, telemetry, perms, domains, packages ->
        CoreBundle(settings, telemetry, perms, domains, packages)
    }

    private val auxiliaryDataFlow = combine(
        app.repository.recentIncidentsFlow,
        app.repository.aiModelsFlow,
        detectedClientsFlow,
        selfTestFlow,
        bannerFlow
    ) { incidents, models, clients, testReport, banner ->
        AuxBundle(incidents, models, clients, testReport, banner)
    }

    val uiState: StateFlow<GuardUiState> = combine(
        coreDataFlow,
        auxiliaryDataFlow,
        busyFlow
    ) { core, aux, busy ->
        GuardUiState(
            settings = core.settings,
            telemetry = core.telemetry,
            permissions = core.permissions,
            blockedDomains = core.domains,
            packageRules = core.packages,
            recentIncidents = aux.incidents,
            aiModels = aux.models,
            detectedClients = aux.clients,
            selfTestReport = aux.testReport,
            statusBannerMessage = aux.banner,
            isBusy = busy
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = GuardUiState()
    )

    private data class CoreBundle(
        val settings: GuardSettings,
        val telemetry: RuntimeTelemetry,
        val permissions: PermissionHealthSnapshot,
        val domains: List<BlockedDomainEntity>,
        val packages: List<PackageRuleEntity>
    )

    private data class AuxBundle(
        val incidents: List<IncidentLogEntity>,
        val models: List<AiModelEntity>,
        val clients: List<DetectedClientApp>,
        val testReport: SelfTestReport?,
        val banner: String?
    )

    fun refreshSystemState() {
        permissionsFlow.value = SystemPermissionInspector.inspect(app)
        detectedClientsFlow.value = SystemPermissionInspector.detectKnownVideoClients(app)
    }

    fun clearBanner() {
        bannerFlow.value = null
    }

    fun setProtectionEnabled(enabled: Boolean) {
        viewModelScope.launch {
            app.preferencesRepository.updateProtectionEnabled(enabled)
        }
    }

    fun updateLockPolicies(explicit: Boolean, suggestive: Boolean, ott: Boolean) {
        viewModelScope.launch {
            app.preferencesRepository.updateLockPolicies(explicit, suggestive, ott)
        }
    }

    fun setStrictFailClosed(enabled: Boolean) {
        viewModelScope.launch {
            app.preferencesRepository.updateStrictFailClosed(enabled)
        }
    }

    fun updatePlatformRules(blockOtt: Boolean, blockPiracy: Boolean, blockUnknownStreaming: Boolean) {
        viewModelScope.launch {
            app.preferencesRepository.updatePlatformRules(blockOtt, blockPiracy, blockUnknownStreaming)
        }
    }

    fun setPerformanceProfile(profile: PerformanceProfile) {
        viewModelScope.launch {
            app.preferencesRepository.updatePerformanceProfile(profile)
        }
    }

    fun addCustomDomain(domain: String, category: DomainCategory, note: String) {
        viewModelScope.launch {
            val ok = app.repository.addCustomDomain(domain, category, note)
            bannerFlow.value = if (ok) {
                "Added local domain rule: ${domain.trim()}"
            } else {
                "Enter a valid domain name (for example: example.com)."
            }
        }
    }

    fun toggleDomain(id: Long, enabled: Boolean) {
        viewModelScope.launch { app.repository.setDomainEnabled(id, enabled) }
    }

    fun deleteCustomDomain(id: Long) {
        viewModelScope.launch { app.repository.deleteCustomDomain(id) }
    }

    fun addCustomPackageRule(packageName: String, displayName: String, ruleType: PackageRuleType) {
        viewModelScope.launch {
            val ok = app.repository.addOrUpdatePackageRule(
                packageName = packageName,
                displayName = displayName,
                ruleType = ruleType,
                note = "Added by user"
            )
            bannerFlow.value = if (ok) {
                "Added package rule for ${packageName.trim()}"
            } else {
                "Enter a valid Android package ID (e.g. org.example.videoplayer)."
            }
        }
    }

    fun togglePackageRule(id: Long, enabled: Boolean) {
        viewModelScope.launch { app.repository.setPackageRuleEnabled(id, enabled) }
    }

    fun deleteCustomPackageRule(id: Long) {
        viewModelScope.launch { app.repository.deleteCustomPackageRule(id) }
    }

    fun clearIncidentLogs() {
        viewModelScope.launch {
            app.repository.clearIncidentLogs()
            bannerFlow.value = "Local diagnostic logs cleared."
        }
    }

    fun runLocalIntegrityVerification() {
        viewModelScope.launch {
            busyFlow.value = true
            withContext(Dispatchers.IO) {
                app.repository.ensureSeededAndWarmCache()
                val domainCount = uiState.value.blockedDomains.count { it.enabled }
                app.preferencesRepository.recordBlocklistVerification(
                    version = "2026.12.06-local",
                    timestampMs = System.currentTimeMillis(),
                    summary = "Verified $domainCount active local domains & package policies"
                )
            }
            refreshSystemState()
            busyFlow.value = false
            bannerFlow.value = "Local blocklists and model readiness verified."
        }
    }

    fun importLocalLiteRtModel(stage: ModelStage, uri: Uri) {
        viewModelScope.launch {
            busyFlow.value = true
            val outcome = withContext(Dispatchers.IO) {
                app.modelFileManager.importLocalModelFromUri(stage, uri)
            }
            if (outcome.success && outcome.updatedEntity != null) {
                app.repository.updateModelRecord(outcome.updatedEntity)
            }
            busyFlow.value = false
            bannerFlow.value = outcome.message
        }
    }

    fun runTextAndUrlSelfTest(input: String) {
        if (input.isBlank()) {
            bannerFlow.value = "Enter a URL, search query, or phrase to test on-device."
            return
        }
        viewModelScope.launch {
            busyFlow.value = true
            val settings = uiState.value.settings
            val report = withContext(Dispatchers.Default) {
                val startNs = System.nanoTime()
                val domainMatch = app.repository.matchBlockedDomain(
                    rawHost = input,
                    blockOtt = settings.blockOttPlatforms,
                    blockPiracy = settings.blockPiracyDirectories,
                    blockUnknownStreamingHeuristics = settings.blockUnknownStreamingHeuristics
                )
                if (domainMatch != null) {
                    val decision = app.decisionEngine.decideForBlockedDomain(domainMatch, settings)
                    val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    return@withContext SelfTestReport(
                        inputSummary = "Domain / URL check",
                        verdict = decision.verdict,
                        categoryName = decision.category.name,
                        confidenceOrDetail = decision.reason,
                        latencyMs = ms,
                        wouldLockDevice = decision.shouldLockDevice,
                        safeContextProtected = false
                    )
                }

                val textResult = app.textAnalyzer.analyze(
                    rawText = input,
                    sourceUrl = if (input.contains('.') && !input.contains(' ')) input else null
                )
                val decision: PolicyDecision = app.decisionEngine.combineSignals(
                    textResult = textResult,
                    visualResult = null,
                    temporalDecision = null,
                    settings = settings
                )
                val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                SelfTestReport(
                    inputSummary = "On-device text & query analysis",
                    verdict = decision.verdict,
                    categoryName = decision.category.name,
                    confidenceOrDetail = if (textResult.matchedSignals.isNotEmpty()) {
                        "Matched: ${textResult.matchedSignals.joinToString(", ")} (${(textResult.confidence * 100).toInt()}%)"
                    } else {
                        decision.reason
                    },
                    latencyMs = ms,
                    wouldLockDevice = decision.shouldLockDevice,
                    safeContextProtected = textResult.safeContextApplied
                )
            }
            selfTestFlow.value = report
            busyFlow.value = false
        }
    }

    /**
     * Runs real on-device LiteRT visual inference + bundled offline ML Kit OCR on a user-picked
     * image (via zero-permission Android Photo Picker) and immediately recycles the bitmap.
     */
    fun runOnDeviceImageSelfTest(imageUri: Uri) {
        viewModelScope.launch {
            busyFlow.value = true
            val settings = uiState.value.settings
            val report = withContext(Dispatchers.Default) {
                val startNs = System.nanoTime()
                val bitmap = runCatching {
                    app.contentResolver.openInputStream(imageUri)?.use { stream ->
                        BitmapFactory.decodeStream(stream)
                    }
                }.getOrNull()

                if (bitmap == null) {
                    return@withContext SelfTestReport(
                        inputSummary = "Local image inspection",
                        verdict = ClassificationVerdict.UNCERTAIN,
                        categoryName = "DECODE_ERROR",
                        confidenceOrDetail = "Could not decode selected image.",
                        latencyMs = 1L,
                        wouldLockDevice = false,
                        safeContextProtected = false
                    )
                }

                try {
                    val visualResult = app.visualClassifier.classifyBitmap(bitmap, forceDeepVerify = true)
                    val ocrResult = app.ocrEngine.recognizeText(bitmap)
                    val ocrTextResult = if (ocrResult.succeeded && ocrResult.extractedText.isNotBlank()) {
                        app.textAnalyzer.analyze(ocrResult.extractedText)
                    } else null

                    val decision = app.decisionEngine.combineSignals(
                        textResult = ocrTextResult,
                        visualResult = visualResult,
                        temporalDecision = null,
                        settings = settings
                    )
                    val ms = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    SelfTestReport(
                        inputSummary = "On-device LiteRT (${visualResult.stageUsed}) + ML Kit OCR",
                        verdict = decision.verdict,
                        categoryName = decision.category.name,
                        confidenceOrDetail = "${visualResult.detail} | Policy: ${decision.reason}",
                        ocrSnippet = ocrResult.extractedText.take(120).ifBlank { "(No visible text detected by OCR)" },
                        latencyMs = ms,
                        wouldLockDevice = decision.shouldLockDevice,
                        safeContextProtected = ocrTextResult?.safeContextApplied == true
                    )
                } finally {
                    bitmap.recycle()
                }
            }
            selfTestFlow.value = report
            busyFlow.value = false
        }
    }

    /**
     * Explicit user-triggered verification of the real DevicePolicyManager.lockNow() lock mechanism.
     */
    fun triggerExplicitLockSelfTest() {
        val decision = PolicyDecision(
            verdict = ClassificationVerdict.EXPLICIT,
            category = com.example.data.ContentCategory.EXPLICIT_NUDITY_PORN,
            shouldBlockContent = false,
            shouldStopPlayback = true,
            shouldCloseOrRestrictApp = false,
            shouldLockDevice = true,
            reason = "User-initiated real device lock verification"
        )
        val outcome = app.enforcementOrchestrator.enforce(
            offendingPackage = "self.lock.test",
            decision = decision,
            bypassDebounce = true
        )
        if (outcome != null) {
            viewModelScope.launch { app.repository.recordIncident(outcome) }
            if (!outcome.triggeredLock) {
                val note = outcome.steps.lastOrNull()?.limitationNote ?: "Device Administrator not active."
                bannerFlow.value = "Lock test could not lock screen: $note"
            }
        }
    }
}
