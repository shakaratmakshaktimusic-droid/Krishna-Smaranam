package com.example.data

import kotlinx.coroutines.flow.Flow
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Local repository bridging Room persistence with fast lock-free in-memory lookup tables
 * used by AccessibilityService and LocalDnsVpnService without blocking the main thread.
 */
class GuardRepository(
    private val database: GuardDatabase
) {
    private val domainDao = database.blockedDomainDao()
    private val packageDao = database.packageRuleDao()
    private val incidentDao = database.incidentLogDao()
    private val modelDao = database.aiModelDao()

    val blockedDomainsFlow: Flow<List<BlockedDomainEntity>> = domainDao.observeAll()
    val enabledDomainCountFlow: Flow<Int> = domainDao.observeEnabledCount()
    val packageRulesFlow: Flow<List<PackageRuleEntity>> = packageDao.observeAll()
    val recentIncidentsFlow: Flow<List<IncidentLogEntity>> = incidentDao.observeRecent()
    val totalIncidentCountFlow: Flow<Int> = incidentDao.observeTotalCount()
    val aiModelsFlow: Flow<List<AiModelEntity>> = modelDao.observeAll()

    // Fast concurrent caches for sub-millisecond service checks
    private val activeDomainMap = ConcurrentHashMap<String, DomainCategory>()
    private val activePackageMap = ConcurrentHashMap<String, PackageRuleType>()

    suspend fun ensureSeededAndWarmCache() {
        val domainEntities = DefaultBlocklists.blockedDomains.map {
            BlockedDomainEntity(
                domain = normalizeDomain(it.domain),
                category = it.category.name,
                note = it.note,
                enabled = true,
                isUserAdded = false
            )
        }
        domainDao.insertAllIgnore(domainEntities)

        val packageEntities = DefaultBlocklists.packageRules.map {
            PackageRuleEntity(
                packageName = it.packageName,
                displayName = it.displayName,
                ruleType = it.ruleType.name,
                note = it.note,
                enabled = true,
                isUserAdded = false
            )
        }
        packageDao.insertAllIgnore(packageEntities)

        ensureDefaultModelRegistry()
        refreshInMemoryCaches()
    }

    private suspend fun ensureDefaultModelRegistry() {
        if (modelDao.getByStage(ModelStage.STAGE1_FAST_VISUAL.name) == null) {
            modelDao.upsert(
                AiModelEntity(
                    stage = ModelStage.STAGE1_FAST_VISUAL.name,
                    modelName = "MobileNetV2 NSFW Quantized (224x224)",
                    fileName = "stage1_nsfw_mobilenetv2.tflite",
                    filePath = "",
                    sha256 = "",
                    licenseName = "MIT License (GantMan / nsfw_model compatible)",
                    labelsDescription = "5-class: drawings, hentai, neutral, porn, sexy",
                    knownLimitations = "Requires local .tflite import. Reliable for explicit nudity/pornography; limited accuracy on clothed kissing scenes without Stage 2 verifier.",
                    inputSize = 224,
                    readiness = ModelReadiness.MISSING_WEIGHTS.name
                )
            )
        }
        if (modelDao.getByStage(ModelStage.STAGE2_DEEP_VERIFIER.name) == null) {
            modelDao.upsert(
                AiModelEntity(
                    stage = ModelStage.STAGE2_DEEP_VERIFIER.name,
                    modelName = "Deep Visual / Intimacy Scene Verifier",
                    fileName = "stage2_intimacy_verifier.tflite",
                    filePath = "",
                    sha256 = "",
                    licenseName = "Apache-2.0 / MIT (user-verified .tflite)",
                    labelsDescription = "4-class or 5-class: safe, suggestive, kissing_intimate, explicit",
                    knownLimitations = "Lazy-loaded only on borderline Stage 1 scores or scene changes. Requires dedicated intimacy-trained .tflite weights for high-accuracy kissing detection.",
                    inputSize = 224,
                    readiness = ModelReadiness.MISSING_WEIGHTS.name
                )
            )
        }
        if (modelDao.getByStage(ModelStage.STAGE3_ON_DEVICE_OCR.name) == null) {
            modelDao.upsert(
                AiModelEntity(
                    stage = ModelStage.STAGE3_ON_DEVICE_OCR.name,
                    modelName = "Google ML Kit On-Device OCR (Latin + Devanagari)",
                    fileName = "bundled-mlkit-ocr-v16.0.1",
                    filePath = "bundled",
                    sha256 = "bundled-apk-verified",
                    licenseName = "Google ML Kit Terms / Apache-2.0",
                    labelsDescription = "Extracts visible on-screen text in Latin and Devanagari scripts offline",
                    knownLimitations = "Cannot inspect Android FLAG_SECURE or DRM-protected video surfaces.",
                    inputSize = 0,
                    readiness = ModelReadiness.READY.name
                )
            )
        }
        if (modelDao.getByStage(ModelStage.STAGE4_CONTEXTUAL_TEXT.name) == null) {
            modelDao.upsert(
                AiModelEntity(
                    stage = ModelStage.STAGE4_CONTEXTUAL_TEXT.name,
                    modelName = "Multilingual Contextual & Obfuscation Classifier",
                    fileName = "built-in-contextual-engine",
                    filePath = "bundled",
                    sha256 = "bundled-apk-verified",
                    licenseName = "Project Native Engine (On-Device)",
                    labelsDescription = "4-state verdict (SAFE, SUGGESTIVE, EXPLICIT, UNCERTAIN) with context disambiguation",
                    knownLimitations = "Text-based signals cannot catch silent visual-only scenes without active visual weights.",
                    inputSize = 0,
                    readiness = ModelReadiness.READY.name
                )
            )
        }
    }

    suspend fun refreshInMemoryCaches() {
        val domains = domainDao.getEnabledSnapshot()
        activeDomainMap.clear()
        for (entity in domains) {
            val cat = runCatching { DomainCategory.valueOf(entity.category) }
                .getOrDefault(DomainCategory.CUSTOM_BLOCKED)
            activeDomainMap[normalizeDomain(entity.domain)] = cat
        }

        val packages = packageDao.getEnabledSnapshot()
        activePackageMap.clear()
        for (entity in packages) {
            val type = runCatching { PackageRuleType.valueOf(entity.ruleType) }
                .getOrDefault(PackageRuleType.BLOCKED_OTT)
            activePackageMap[entity.packageName] = type
        }
    }

    suspend fun addCustomDomain(rawDomain: String, category: DomainCategory, note: String): Boolean {
        val clean = normalizeDomain(rawDomain)
        if (clean.isBlank() || !clean.contains('.')) return false
        domainDao.upsert(
            BlockedDomainEntity(
                domain = clean,
                category = category.name,
                note = note.ifBlank { "Custom blocked domain" },
                enabled = true,
                isUserAdded = true
            )
        )
        refreshInMemoryCaches()
        return true
    }

    suspend fun setDomainEnabled(id: Long, enabled: Boolean) {
        domainDao.setEnabled(id, enabled)
        refreshInMemoryCaches()
    }

    suspend fun deleteCustomDomain(id: Long) {
        domainDao.deleteUserDomain(id)
        refreshInMemoryCaches()
    }

    suspend fun addOrUpdatePackageRule(
        packageName: String,
        displayName: String,
        ruleType: PackageRuleType,
        note: String
    ): Boolean {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isBlank() || !cleanPkg.contains('.')) return false
        packageDao.upsert(
            PackageRuleEntity(
                packageName = cleanPkg,
                displayName = displayName.ifBlank { cleanPkg },
                ruleType = ruleType.name,
                note = note.ifBlank { "Custom package rule" },
                enabled = true,
                isUserAdded = true
            )
        )
        refreshInMemoryCaches()
        return true
    }

    suspend fun setPackageRuleEnabled(id: Long, enabled: Boolean) {
        packageDao.setEnabled(id, enabled)
        refreshInMemoryCaches()
    }

    suspend fun deleteCustomPackageRule(id: Long) {
        packageDao.deleteUserRule(id)
        refreshInMemoryCaches()
    }

    suspend fun recordIncident(outcome: EnforcementOutcome) {
        val summary = outcome.steps.joinToString(" -> ") {
            val tag = if (it.succeeded) "OK" else "LIMITED"
            "${it.step.name}:$tag(${it.mechanismUsed})"
        }
        incidentDao.insert(
            IncidentLogEntity(
                timestampMs = outcome.timestampMs,
                offendingPackage = outcome.offendingPackage,
                verdict = outcome.verdict.name,
                category = outcome.category.name,
                enforcementSummary = summary,
                deviceLocked = outcome.triggeredLock,
                latencyMs = outcome.latencyMs
            )
        )
    }

    suspend fun clearIncidentLogs() = incidentDao.clearAll()

    suspend fun updateModelRecord(entity: AiModelEntity) {
        modelDao.upsert(entity)
    }

    /**
     * Checks whether a host or any parent suffix matches the local enabled domain blocklist.
     * Supports subdomain matching (e.g., www.fmhy.net or m.netflix.com -> matches parent).
     */
    fun matchBlockedDomain(
        rawHost: String,
        blockOtt: Boolean = true,
        blockPiracy: Boolean = true,
        blockUnknownStreamingHeuristics: Boolean = true
    ): DomainCategory? {
        val host = normalizeDomain(rawHost)
        if (host.isBlank()) return null

        // Direct or suffix match
        var candidate = host
        while (candidate.isNotEmpty()) {
            val matched = activeDomainMap[candidate]
            if (matched != null) {
                val allowedByToggle = when (matched) {
                    DomainCategory.OTT_STREAMING -> blockOtt
                    DomainCategory.PIRACY_FMHY -> blockPiracy
                    DomainCategory.ADULT_EXPLICIT, DomainCategory.CUSTOM_BLOCKED -> true
                }
                if (allowedByToggle) return matched
            }
            val dotIndex = candidate.indexOf('.')
            if (dotIndex < 0) break
            candidate = candidate.substring(dotIndex + 1)
        }

        // Adult TLD check
        val tld = host.substringAfterLast('.', "")
        if (tld in DefaultBlocklists.blockedTlds) {
            return DomainCategory.ADULT_EXPLICIT
        }

        // Strict policy heuristic for unknown piracy / streaming mirror domains
        if (blockUnknownStreamingHeuristics) {
            val compact = host.replace(".", "").replace("-", "")
            if (DefaultBlocklists.unknownStreamingHeuristicTokens.any { compact.contains(it) }) {
                return DomainCategory.PIRACY_FMHY
            }
        }
        return null
    }

    fun getPackageRule(packageName: String): PackageRuleType? {
        if (packageName.isBlank()) return null
        activePackageMap[packageName]?.let { return it }

        // Heuristic fallback to protect banking/UPI/payment apps from visual capture
        val lower = packageName.lowercase(Locale.US)
        if (DefaultBlocklists.sensitivePackageTokens.any { lower.contains(it) }) {
            return PackageRuleType.SENSITIVE_EXCLUDED
        }
        return null
    }

    fun isSensitiveExcludedPackage(packageName: String): Boolean {
        return getPackageRule(packageName) == PackageRuleType.SENSITIVE_EXCLUDED
    }

    fun isBlockedOttPackage(packageName: String): Boolean {
        return getPackageRule(packageName) == PackageRuleType.BLOCKED_OTT
    }

    fun isMonitoredVideoClient(packageName: String): Boolean {
        return getPackageRule(packageName) == PackageRuleType.MONITORED_VIDEO_CLIENT
    }

    fun isMonitoredBrowser(packageName: String): Boolean {
        return getPackageRule(packageName) == PackageRuleType.MONITORED_BROWSER
    }

    companion object {
        fun normalizeDomain(raw: String): String {
            var value = raw.trim().lowercase(Locale.US)
            value = value.removePrefix("https://").removePrefix("http://")
            value = value.substringBefore('/').substringBefore('?').substringBefore('#')
            value = value.substringBefore(':')
            value = value.trimEnd('.')
            if (value.startsWith("www.")) value = value.removePrefix("www.")
            if (value.startsWith("m.")) value = value.removePrefix("m.")
            return value
        }
    }
}
