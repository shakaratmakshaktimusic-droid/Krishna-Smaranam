package com.example.service

import android.accessibilityservice.AccessibilityService
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.example.GuardApplication
import com.example.data.ClassificationVerdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Permitted AccessibilityService for real-time visible UI, browser, Google Search/Images,
 * OTT package blocking, and YouTube / third-party video client monitoring.
 *
 * Key guarantees:
 * - Excludes sensitive banking, UPI, payment, password manager, and System UI apps.
 * - Immediately enforces on blocked OTT apps without wasting AI cycles.
 * - Uses BrowserInspectionStateTracker so repeated Google Search / Google Images queries,
 *   back navigation, refresh, scrolling, and dynamic loading are ALWAYS re-evaluated.
 * - Inspects interactive windows including Picture-in-Picture and mini-player windows where exposed.
 */
class GuardAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val browserTracker = BrowserInspectionStateTracker()

    private val urlBarViewIds = listOf(
        "com.android.chrome:id/url_bar",
        "com.brave.browser:id/url_bar",
        "com.microsoft.emmx:id/url_bar",
        "com.opera.browser:id/url_field",
        "com.duckduckgo.mobile.android:id/omnibarTextInput",
        "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "org.mozilla.firefox:id/url_bar_title",
        "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "com.vivaldi.browser:id/url_bar",
        "com.google.android.googlequicksearchbox:id/googleapp_search_box",
        "com.google.android.googlequicksearchbox:id/search_box"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        GuardRuntimeState.update {
            it.copy(
                accessibilityServiceRunning = true,
                lastStatusNote = "Accessibility Guard connected — monitoring active"
            )
        }
        val app = application as? GuardApplication ?: return
        scope.launch { app.repository.ensureSeededAndWarmCache() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg.isBlank() || pkg == packageName) return

        val app = application as? GuardApplication ?: return
        val isSensitive = app.repository.isSensitiveExcludedPackage(pkg)

        GuardRuntimeState.update {
            it.copy(
                currentForegroundPackage = pkg,
                currentForegroundIsSensitiveExcluded = isSensitive
            )
        }

        // Strict privacy exclusion: never inspect banking, UPI, payment, or system credential screens
        if (isSensitive) {
            return
        }

        val trigger = when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                if (app.repository.isMonitoredBrowser(pkg)) {
                    browserTracker.onWindowTransition(pkg)
                    app.enforcementOrchestrator.resetDebounceForNewUserInteraction()
                }
                InspectionTrigger.WINDOW_STATE_CHANGED
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                if (app.repository.isMonitoredBrowser(pkg)) {
                    browserTracker.onScrollDetected(pkg)
                }
                InspectionTrigger.VIEW_SCROLLED
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> InspectionTrigger.TEXT_CHANGED
            else -> InspectionTrigger.CONTENT_CHANGED
        }

        scope.launch {
            val settings = app.preferencesRepository.settingsFlow.first()
            if (!settings.protectionEnabled) return@launch

            val isBlockedOtt = settings.blockOttPlatforms && app.repository.isBlockedOttPackage(pkg)
            val isBrowser = settings.monitorBrowsersAndSearch && app.repository.isMonitoredBrowser(pkg)
            val isVideoClient = settings.monitorYoutubeClients && app.repository.isMonitoredVideoClient(pkg)

            // Unknown apps are not inspected and never receive enforcement actions.
            if (!isBlockedOtt && !isBrowser && !isVideoClient) return@launch

            // 1. Immediate OTT / Streaming app block (no AI cycles wasted)
            if (isBlockedOtt) {
                val decision = app.decisionEngine.decideForBlockedPackage(pkg, settings)
                val outcome = app.enforcementOrchestrator.enforce(pkg, decision)
                if (outcome != null) {
                    app.repository.recordIncident(outcome)
                    GuardRuntimeState.update {
                        it.copy(
                            lastVerdict = outcome.verdict,
                            lastStatusNote = "Blocked OTT app: $pkg"
                        )
                    }
                }
                return@launch
            }

            // Capture visible UI only after confirming this is a supported browser/video client.
            val extracted = extractVisibleWindowData(pkg)

            // 2. Browser, Google Search & Google Images inspection
            if (isBrowser) {
                val snapshot = BrowserInspectionSnapshot(
                    packageName = pkg,
                    urlOrDomain = extracted.urlOrDomain,
                    searchQuery = extracted.searchQuery,
                    visibleText = extracted.visibleText,
                    triggerEvent = trigger
                )
                val recheck = browserTracker.evaluateShouldInspect(snapshot)
                if (!recheck.shouldInspectNow) return@launch

                // Pre-navigation / domain blocklist check
                if (extracted.urlOrDomain.isNotBlank()) {
                    val domainMatch = app.repository.matchBlockedDomain(
                        rawHost = extracted.urlOrDomain,
                        blockOtt = settings.blockOttPlatforms,
                        blockPiracy = settings.blockPiracyDirectories,
                        blockUnknownStreamingHeuristics = settings.blockUnknownStreamingHeuristics
                    )
                    if (domainMatch != null) {
                        val decision = app.decisionEngine.decideForBlockedDomain(domainMatch, settings)
                        browserTracker.onEnforcementTriggered()
                        val outcome = app.enforcementOrchestrator.enforce(pkg, decision)
                        if (outcome != null) {
                            app.repository.recordIncident(outcome)
                            GuardRuntimeState.update {
                                it.copy(
                                    lastVerdict = outcome.verdict,
                                    lastStatusNote = "Blocked browser destination (${domainMatch.name})"
                                )
                            }
                        }
                        return@launch
                    }
                }

                // Multilingual + obfuscation-resistant contextual text + query analysis
                val startNs = System.nanoTime()
                val textResult = app.textAnalyzer.analyze(
                    rawText = "${extracted.searchQuery} ${extracted.visibleText}",
                    sourceUrl = extracted.urlOrDomain.ifBlank { null }
                )
                val textMs = (System.nanoTime() - startNs) / 1_000_000L
                val decision = app.decisionEngine.combineSignals(
                    textResult = textResult,
                    visualResult = null,
                    temporalDecision = null,
                    settings = settings
                )
                GuardRuntimeState.update {
                    it.copy(
                        lastTextLatencyMs = textMs,
                        lastVerdict = decision.verdict,
                        lastStatusNote = if (decision.verdict == ClassificationVerdict.SAFE) {
                            "Browser verified safe (recheck #${recheck.inspectionEpoch})"
                        } else {
                            "Browser blocked: ${decision.category.name}"
                        }
                    )
                }

                if (decision.shouldBlockContent) {
                    browserTracker.onEnforcementTriggered()
                    val outcome = app.enforcementOrchestrator.enforce(pkg, decision)
                    if (outcome != null) {
                        app.repository.recordIncident(outcome)
                    }
                }
                return@launch
            }

            // 3. YouTube & Compatible Video Clients (normal, mini-player, Picture-in-Picture)
            if (isVideoClient) {
                GuardRuntimeState.update {
                    it.copy(activeVideoWindowMode = extracted.windowModeLabel)
                }
                val startNs = System.nanoTime()
                val textResult = app.textAnalyzer.analyze(
                    rawText = extracted.visibleText,
                    sourceUrl = extracted.urlOrDomain.ifBlank { null }
                )
                val textMs = (System.nanoTime() - startNs) / 1_000_000L
                val decision = app.decisionEngine.combineSignals(
                    textResult = textResult,
                    visualResult = null,
                    temporalDecision = null,
                    settings = settings
                )
                GuardRuntimeState.update {
                    it.copy(
                        lastTextLatencyMs = textMs,
                        lastVerdict = decision.verdict,
                        lastStatusNote = if (decision.verdict == ClassificationVerdict.SAFE) {
                            "Video client (${extracted.windowModeLabel}): text safe; visual frame scan continues if active"
                        } else {
                            "Video client blocked (${extracted.windowModeLabel}): ${decision.category.name}"
                        }
                    )
                }
                if (decision.shouldBlockContent) {
                    val outcome = app.enforcementOrchestrator.enforce(pkg, decision)
                    if (outcome != null) {
                        app.repository.recordIncident(outcome)
                    }
                }
            }
        }
    }

    private data class ExtractedUiData(
        val urlOrDomain: String,
        val searchQuery: String,
        val visibleText: String,
        val windowModeLabel: String
    )

    private fun extractVisibleWindowData(targetPackage: String): ExtractedUiData {
        var foundUrl = ""
        var foundSearchQuery = ""
        val textParts = mutableListOf<String>()
        var windowMode = "Standard"

        val candidateRoots = mutableListOf<AccessibilityNodeInfo>()
        runCatching {
            val allWindows = windows
            if (!allWindows.isNullOrEmpty()) {
                for (w in allWindows) {
                    val root = w.root ?: continue
                    val rootPkg = root.packageName?.toString().orEmpty()
                    if (rootPkg == targetPackage) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && w.isInPictureInPictureMode) {
                            windowMode = "Picture-in-Picture"
                        } else if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION && w.boundsInScreenHeightRatioSmall()) {
                            windowMode = "Mini-Player / Split"
                        }
                        candidateRoots.add(root)
                    }
                }
            }
        }
        if (candidateRoots.isEmpty()) {
            // The active root can change between the event and this asynchronous inspection.
            // Never read a different app's window as a fallback.
            rootInActiveWindow?.let { root ->
                if (root.packageName?.toString() == targetPackage) {
                    candidateRoots.add(root)
                }
            }
        }

        for (root in candidateRoots) {
            // Try direct known browser URL/search view IDs first
            if (foundUrl.isBlank()) {
                for (viewId in urlBarViewIds) {
                    val nodes = runCatching { root.findAccessibilityNodeInfosByViewId(viewId) }.getOrNull()
                    val text = nodes?.firstOrNull()?.text?.toString()?.trim().orEmpty()
                    if (text.isNotBlank()) {
                        if (looksLikeUrlOrDomain(text)) {
                            foundUrl = text
                        } else if (foundSearchQuery.isBlank()) {
                            foundSearchQuery = text
                        }
                        break
                    }
                }
            }

            // Bounded BFS traversal to collect visible titles, search snippets, image alt descriptions
            collectNodeTextBounded(root, textParts, maxNodes = 80, maxChars = 1800) { candidate ->
                if (foundUrl.isBlank() && looksLikeUrlOrDomain(candidate)) {
                    foundUrl = candidate
                }
            }
        }

        if (foundSearchQuery.isBlank() && foundUrl.isNotBlank()) {
            val app = application as? GuardApplication
            foundSearchQuery = app?.textAnalyzer?.extractSearchQueryFromUrl(foundUrl).orEmpty()
        }

        return ExtractedUiData(
            urlOrDomain = foundUrl,
            searchQuery = foundSearchQuery,
            visibleText = textParts.joinToString(" "),
            windowModeLabel = windowMode
        )
    }

    private fun AccessibilityWindowInfo.boundsInScreenHeightRatioSmall(): Boolean {
        val rect = android.graphics.Rect()
        getBoundsInScreen(rect)
        return rect.height() in 1..600 && rect.width() in 1..900
    }

    private fun collectNodeTextBounded(
        root: AccessibilityNodeInfo,
        out: MutableList<String>,
        maxNodes: Int,
        maxChars: Int,
        onCandidateUrl: (String) -> Unit
    ) {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        var chars = 0

        while (queue.isNotEmpty() && visited < maxNodes && chars < maxChars) {
            val node = queue.removeFirst()
            visited++

            val nodeText = node.text?.toString()?.trim().orEmpty()
            val descText = node.contentDescription?.toString()?.trim().orEmpty()

            if (nodeText.isNotBlank()) {
                onCandidateUrl(nodeText)
                out.add(nodeText)
                chars += nodeText.length
            }
            if (descText.isNotBlank() && descText != nodeText) {
                out.add(descText)
                chars += descText.length
            }

            val childCount = node.childCount
            for (i in 0 until childCount) {
                val child = node.getChild(i) ?: continue
                queue.add(child)
            }
        }
    }

    private fun looksLikeUrlOrDomain(text: String): Boolean {
        val lower = text.trim().lowercase(Locale.US)
        if (lower.contains(' ')) return false
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            (lower.contains('.') && lower.length in 4..200 && !lower.endsWith('.'))
    }

    fun blockOffendingSurface(): Boolean {
        // Immediate navigation away without motivational popups or custom fake lock screens
        val backOk = performGlobalAction(GLOBAL_ACTION_BACK)
        val homeOk = performGlobalAction(GLOBAL_ACTION_HOME)
        return homeOk || backOk
    }

    fun navigateHome(): Boolean {
        return performGlobalAction(GLOBAL_ACTION_HOME)
    }

    fun lockScreenViaAccessibility(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        } else {
            false
        }
    }

    override fun onInterrupt() {
        GuardRuntimeState.update {
            it.copy(lastStatusNote = "Accessibility Guard temporarily interrupted by system")
        }
    }

    override fun onDestroy() {
        activeInstance = null
        GuardRuntimeState.update {
            it.copy(
                accessibilityServiceRunning = false,
                lastStatusNote = "Accessibility Guard disconnected — re-enable in Settings"
            )
        }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var activeInstance: GuardAccessibilityService? = null
            private set
    }
}
