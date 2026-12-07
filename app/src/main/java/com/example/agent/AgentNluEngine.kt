package com.example.agent

import android.provider.Settings
import com.example.data.repository.InstalledAppInfo
import com.example.domain.InAppAdultFilterEngine
import com.example.domain.ProhibitedOttAndPiracyPolicy
import java.util.Locale

/**
 * Stage 1: On-Device Natural Language Understanding & Multi-Turn Anaphora Resolution.
 *
 * Parses single-step and multi-step Android commands (e.g., "Open Settings and enable battery saver",
 * "Turn on DND and start a 45-minute focus session", "Open YouTube and search Bhagavatam class",
 * "Put phone down for 30 minutes of practical seva", "Now turn it off", "Mute volume", "Check notifications").
 *
 * Strictly checks Smaranam's protection policy BEFORE planning any app launch or web search so
 * OTT/piracy or adult requests are blocked at Tier-1.
 */
class AgentNluEngine {

    fun parseCommand(
        rawInput: String,
        installedApps: List<InstalledAppInfo>,
        contextMemory: AgentContextMemory
    ): AgentIntent {
        val cleaned = rawInput.trim().replace(Regex("\\s+"), " ")
        if (cleaned.length < 2) return AgentIntent.NotAnAgentCommand

        // Tier-1 policy gate before any agentic planning
        val lexical = InAppAdultFilterEngine.evaluateQueryOrUrl(cleaned)
        if (lexical.isFlagged) {
            return AgentIntent.BlockedByPolicy("Blocked by Smaranam protection policy: ${lexical.reason}")
        }
        val ottPiracy = ProhibitedOttAndPiracyPolicy.evaluateWebOrWebView(
            host = cleaned,
            fullUrl = cleaned
        )
        if (ottPiracy.shouldBlock) {
            return AgentIntent.BlockedByPolicy("Blocked by OTT/piracy protection policy: ${ottPiracy.reason}")
        }

        // Check for URL pre-inspection command ("check link https://...", "inspect url ...")
        val urlMatch = URL_EXTRACT_REGEX.find(cleaned)
        if (urlMatch != null && (cleaned.contains("check", true) || cleaned.contains("inspect", true) ||
                cleaned.contains("safe", true) || cleaned.contains("open", true) || cleaned.contains("scan", true))
        ) {
            return AgentIntent.InspectUrlBeforeOpen(urlMatch.value)
        }

        // Handle multi-step compound commands joined by " and ", " then ", ", then "
        val clauses = splitCompoundClauses(cleaned)
        if (clauses.size > 1) {
            val parsed = mutableListOf<AgentIntent>()
            var rollingContext = contextMemory
            for (clause in clauses) {
                val sub = parseSingleClause(clause, installedApps, rollingContext)
                if (sub is AgentIntent.BlockedByPolicy) return sub
                if (sub !is AgentIntent.NotAnAgentCommand) {
                    parsed.add(sub)
                    rollingContext = updateRollingContext(rollingContext, sub)
                }
            }
            return when {
                parsed.isEmpty() -> AgentIntent.NotAnAgentCommand
                parsed.size == 1 -> parsed.first()
                else -> AgentIntent.Compound(parsed)
            }
        }

        return parseSingleClause(cleaned, installedApps, contextMemory)
    }

    private fun parseSingleClause(
        clause: String,
        installedApps: List<InstalledAppsProvider.InstalledAppInfo>,
        contextMemory: AgentContextMemory
    ): AgentIntent {
        val lower = clause.lowercase(Locale.ROOT).trim()

        // 1. Multi-turn anaphora: "now turn it off", "turn it back on", "disable it"
        if ((lower == "turn it off" || lower == "now turn it off" || lower == "disable it" ||
                lower == "turn it on" || lower == "enable it") &&
            contextMemory.lastSettingLabel != null
        ) {
            val enable = lower.contains(" on") || lower.contains("enable")
            val label = contextMemory.lastSettingLabel
            if (label.equals("Do Not Disturb", ignoreCase = true)) {
                return AgentIntent.SetDnd(enabled = enable)
            }
            return AgentIntent.ToggleSettingViaUi(
                settingLabel = label,
                settingsAction = contextMemory.lastSettingsAction ?: Settings.ACTION_SETTINGS,
                desiredEnabled = enable
            )
        }

        // 2. "Put phone down" / Practical Seva / Start Focus Session
        if (lower.contains("focus session") || lower.contains("start focus") ||
            lower.contains("lock distractions") || lower.contains("put phone down") ||
            lower.contains("practical seva") || lower.contains("detach mode") ||
            (lower.contains("start") && lower.contains("seva"))
        ) {
            val minutes = DURATION_MIN_REGEX.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: DURATION_HR_REGEX.find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()?.times(60)
                ?: 30
            val clamped = minutes.coerceIn(5, 240)
            val isSeva = lower.contains("seva") || lower.contains("put phone down") || lower.contains("detach")
            val label = if (isSeva) "Practical Seva · Detach" else "Companion Focus Session"
            return AgentIntent.StartFocusOrSeva(
                durationMinutes = clamped,
                label = label,
                strictMode = !lower.contains("unlocked") && !lower.contains("gentle"),
                isPracticalSeva = isSeva
            )
        }

        // 3. Do Not Disturb (DND)
        if (lower.contains("do not disturb") || Regex("\\bdnd\\b").containsMatchIn(lower)) {
            val enable = !lower.contains("off") && !lower.contains("disable") && !lower.contains("stop")
            return AgentIntent.SetDnd(enabled = enable)
        }

        // 4. Volume control (mute / unmute / set volume)
        if (lower.contains("mute") || lower.contains("silent volume") || lower.contains("volume")) {
            val mute = lower.contains("mute") || lower.contains("zero") || lower.contains("silent")
            val pct = Regex("(\\d{1,3})\\s*%?").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return AgentIntent.SetVolume(mute = mute, percent = pct?.coerceIn(0, 100))
        }

        // 5. Notifications (read / check / clear)
        if (lower.contains("notification")) {
            return if (lower.contains("clear") || lower.contains("dismiss") || lower.contains("clean")) {
                AgentIntent.ClearNotifications
            } else if (lower.contains("open") && lower.contains("setting")) {
                AgentIntent.OpenSettingsPanel("notifications", Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, "Notification Settings")
            } else {
                AgentIntent.ReadNotifications
            }
        }

        // 6. Battery Saver / Airplane / Wi-Fi / Bluetooth / Dark Mode toggles
        if (lower.contains("battery saver") || lower.contains("power saver")) {
            val enable = !lower.contains("off") && !lower.contains("disable")
            return AgentIntent.ToggleSettingViaUi(
                settingLabel = "Battery Saver",
                settingsAction = Settings.ACTION_BATTERY_SAVER_SETTINGS,
                desiredEnabled = enable
            )
        }
        if ((lower.contains("enable") || lower.contains("disable") || lower.contains("turn on") || lower.contains("turn off")) &&
            (lower.contains("wi-fi") || lower.contains("wifi") || lower.contains("bluetooth") || lower.contains("dark theme") || lower.contains("dark mode"))
        ) {
            val enable = lower.contains("enable") || lower.contains("turn on")
            val (label, action) = when {
                lower.contains("bluetooth") -> "Bluetooth" to Settings.ACTION_BLUETOOTH_SETTINGS
                lower.contains("dark") -> "Dark theme" to Settings.ACTION_DISPLAY_SETTINGS
                else -> "Wi-Fi" to Settings.ACTION_WIFI_SETTINGS
            }
            return AgentIntent.ToggleSettingViaUi(
                settingLabel = label,
                settingsAction = action,
                desiredEnabled = enable
            )
        }

        // 7. Open Android System Settings panels
        if (lower.contains("setting") || lower.startsWith("open wi-fi") || lower.startsWith("open wifi") ||
            lower.startsWith("open bluetooth") || lower.startsWith("open display") ||
            lower.startsWith("open battery") || lower.startsWith("open accessibility")
        ) {
            val (key, action, label) = when {
                lower.contains("wi-fi") || lower.contains("wifi") ->
                    Triple("wifi", Settings.ACTION_WIFI_SETTINGS, "Wi-Fi Settings")
                lower.contains("bluetooth") ->
                    Triple("bluetooth", Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth Settings")
                lower.contains("display") || lower.contains("brightness") ->
                    Triple("display", Settings.ACTION_DISPLAY_SETTINGS, "Display Settings")
                lower.contains("battery") ->
                    Triple("battery", Settings.ACTION_BATTERY_SAVER_SETTINGS, "Battery Settings")
                lower.contains("sound") || lower.contains("audio") ->
                    Triple("sound", Settings.ACTION_SOUND_SETTINGS, "Sound Settings")
                lower.contains("accessibility") ->
                    Triple("accessibility", Settings.ACTION_ACCESSIBILITY_SETTINGS, "Accessibility Settings")
                lower.contains("storage") ->
                    Triple("storage", Settings.ACTION_INTERNAL_STORAGE_SETTINGS, "Storage Settings")
                lower.contains("app") ->
                    Triple("apps", Settings.ACTION_APPLICATION_SETTINGS, "Apps Settings")
                else ->
                    Triple("main", Settings.ACTION_SETTINGS, "Android Settings")
            }
            return AgentIntent.OpenSettingsPanel(key, action, label)
        }

        // 8. Global System Navigation ("go home", "go back", "open recents", "pull down quick settings")
        when {
            lower == "go home" || lower == "home screen" || lower == "take me home" ->
                return AgentIntent.GlobalNav("HOME", "Go to Home Screen")
            lower == "go back" || lower == "navigate back" || lower == "press back" ->
                return AgentIntent.GlobalNav("BACK", "Navigate Back")
            lower == "open recents" || lower == "recent apps" ->
                return AgentIntent.GlobalNav("RECENTS", "Open Recent Apps")
            lower == "open quick settings" || lower == "pull down quick settings" ->
                return AgentIntent.GlobalNav("QUICK_SETTINGS", "Open Quick Settings Shade")
        }

        // 9. Search inside an app ("search Bhagavatam class", "search X on YouTube", "search Bhagavad Gita there")
        val searchMatch = SEARCH_COMMAND_REGEX.find(clause)
        if (searchMatch != null) {
            val query = searchMatch.groupValues[1].trim()
                .removeSuffix(" there")
                .removeSuffix(" on youtube")
                .removeSuffix(" in youtube")
                .trim()
            if (query.isBlank()) {
                return AgentIntent.Ambiguous("What topic or lecture would you like me to search for?")
            }
            val queryPolicy = InAppAdultFilterEngine.evaluateQueryOrUrl(query)
            if (queryPolicy.isFlagged) {
                return AgentIntent.BlockedByPolicy("Blocked unsafe search query: ${queryPolicy.reason}")
            }
            val appHint = when {
                lower.contains("youtube") -> "YouTube"
                lower.contains("newpipe") -> "NewPipe"
                lower.contains("libretube") -> "LibreTube"
                lower.contains("there") && contextMemory.lastOpenedAppLabel != null -> contextMemory.lastOpenedAppLabel
                contextMemory.lastOpenedAppLabel != null -> contextMemory.lastOpenedAppLabel
                else -> "YouTube"
            }
            val resolved = findInstalledApp(appHint, installedApps)
            return AgentIntent.SearchInApp(
                appQuery = appHint,
                resolvedPackage = resolved?.packageName ?: contextMemory.lastOpenedAppPackage,
                query = query
            )
        }

        // 10. Open / Launch an installed app ("open YouTube", "launch Calculator", "open Calendar")
        val launchMatch = LAUNCH_APP_REGEX.find(clause)
        if (launchMatch != null) {
            val appName = launchMatch.groupValues[1].trim()
            if (appName.isBlank()) {
                return AgentIntent.Ambiguous("Which app would you like me to open?")
            }
            if (ProhibitedOttAndPiracyPolicy.evaluateNativePackage("", appName).isBlocked ||
                BLOCKED_OTT_NAMES.any { appName.contains(it, ignoreCase = true) }
            ) {
                return AgentIntent.BlockedByPolicy("OTT/streaming app \"$appName\" is restricted by Smaranam's strict protection policy.")
            }
            val matched = findInstalledApp(appName, installedApps)
            if (matched != null && ProhibitedOttAndPiracyPolicy.evaluateNativePackage(matched.packageName, matched.label).shouldBlock) {
                return AgentIntent.BlockedByPolicy("${matched.label} is blocked under Smaranam's OTT protection policy.")
            }
            return AgentIntent.LaunchApp(
                appQuery = appName,
                resolvedPackage = matched?.packageName,
                resolvedLabel = matched?.label
            )
        }

        // Ambiguous bare action ("open", "turn off", "search")
        if (lower in setOf("open", "launch", "search", "turn off", "turn on", "enable", "disable")) {
            return AgentIntent.Ambiguous("Could you tell me which app, setting, or topic you want me to handle?")
        }

        return AgentIntent.NotAnAgentCommand
    }

    private fun splitCompoundClauses(input: String): List<String> {
        val rawParts = COMPOUND_SPLIT_REGEX.split(input)
            .map { it.trim() }
            .filter { it.length >= 3 }
        return if (rawParts.size > 1) rawParts.take(4) else listOf(input)
    }

    private fun updateRollingContext(prev: AgentContextMemory, intent: AgentIntent): AgentContextMemory {
        return when (intent) {
            is AgentIntent.LaunchApp -> prev.copy(
                lastOpenedAppPackage = intent.resolvedPackage ?: prev.lastOpenedAppPackage,
                lastOpenedAppLabel = intent.resolvedLabel ?: intent.appQuery
            )
            is AgentIntent.OpenSettingsPanel -> prev.copy(
                lastSettingsAction = intent.settingsAction,
                lastSettingLabel = intent.displayLabel
            )
            is AgentIntent.ToggleSettingViaUi -> prev.copy(
                lastSettingsAction = intent.settingsAction,
                lastSettingLabel = intent.settingLabel,
                lastBooleanSettingState = intent.desiredEnabled
            )
            is AgentIntent.SetDnd -> prev.copy(
                lastSettingLabel = "Do Not Disturb",
                lastBooleanSettingState = intent.enabled
            )
            else -> prev
        }
    }

    internal fun findInstalledApp(
        query: String,
        installedApps: List<InstalledAppInfo>
    ): InstalledAppInfo? {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return null
        // 1. Exact label match
        installedApps.firstOrNull { it.label.equals(q, ignoreCase = true) }?.let { return it }
        // 2. Prefix match
        installedApps.firstOrNull { it.label.lowercase(Locale.ROOT).startsWith(q) }?.let { return it }
        // 3. Contains match (preferring shorter closest match)
        return installedApps
            .filter { it.label.lowercase(Locale.ROOT).contains(q) || it.packageName.lowercase(Locale.ROOT).contains(q) }
            .minByOrNull { it.label.length }
    }

    companion object {
        private val COMPOUND_SPLIT_REGEX = Regex("\\s+(?:and\\s+then|and|then)\\s+|,\\s*then\\s+", RegexOption.IGNORE_CASE)
        private val LAUNCH_APP_REGEX = Regex("^(?:please\\s+)?(?:open|launch|start|switch\\s+to)\\s+(.+)$", RegexOption.IGNORE_CASE)
        private val SEARCH_COMMAND_REGEX = Regex("^(?:please\\s+)?(?:search|find|look\\s+up|play)\\s+(?:for\\s+)?(.+)$", RegexOption.IGNORE_CASE)
        private val DURATION_MIN_REGEX = Regex("(\\d{1,3})\\s*(?:min|mins|minute|minutes|m\\b)", RegexOption.IGNORE_CASE)
        private val DURATION_HR_REGEX = Regex("(\\d{1,2})\\s*(?:hr|hrs|hour|hours|h\\b)", RegexOption.IGNORE_CASE)
        private val URL_EXTRACT_REGEX = Regex("https?://\\S+|(?:www\\.)?[a-zA-Z0-9-]+\\.[a-zA-Z]{2,}(?:/\\S*)?")
        private val BLOCKED_OTT_NAMES = setOf("netflix", "prime video", "hotstar", "jiohotstar", "disney+", "jiocinema", "sonyliv", "zee5", "mx player", "hulu", "max")
    }
}
