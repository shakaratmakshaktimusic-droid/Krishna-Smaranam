package com.example.service

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.GuardApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Optional NotificationListenerService that enables:
 * 1. Direct MediaSessionManager.getActiveSessions() -> transportControls.stop()/pause()
 *    for Step 2 (STOP PLAYBACK) across YouTube, NewPipe, LibreTube, ReVanced, and browsers.
 * 2. Background playback metadata inspection (title/artist) when a monitored video client
 *    plays in the background or Picture-in-Picture with screen minimized.
 */
class GuardMediaNotificationListener : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onListenerConnected() {
        super.onListenerConnected()
        GuardRuntimeState.update { it.copy(mediaListenerRunning = true) }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        GuardRuntimeState.update { it.copy(mediaListenerRunning = false) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val pkg = sbn?.packageName ?: return
        val app = application as? GuardApplication ?: return
        if (!app.repository.isMonitoredVideoClient(pkg) && !app.repository.isBlockedOttPackage(pkg)) {
            return
        }

        val extras = sbn.notification?.extras
        val title = extras?.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras?.getCharSequence("android.text")?.toString().orEmpty()
        val combined = "$title $text".trim()
        if (combined.isBlank()) return

        scope.launch {
            val settings = app.preferencesRepository.settingsFlow.first()
            if (!settings.protectionEnabled) return@launch

            if (settings.blockOttPlatforms && app.repository.isBlockedOttPackage(pkg)) {
                val decision = app.decisionEngine.decideForBlockedPackage(pkg, settings)
                val outcome = app.enforcementOrchestrator.enforce(pkg, decision)
                if (outcome != null) app.repository.recordIncident(outcome)
                return@launch
            }

            if (settings.monitorYoutubeClients) {
                val textResult = app.textAnalyzer.analyze(combined)
                val decision = app.decisionEngine.combineSignals(
                    textResult = textResult,
                    visualResult = null,
                    temporalDecision = null,
                    settings = settings
                )
                if (decision.shouldBlockContent) {
                    GuardRuntimeState.update {
                        it.copy(
                            activeVideoWindowMode = "Background Playback",
                            lastVerdict = decision.verdict,
                            lastStatusNote = "Blocked background media playback in $pkg"
                        )
                    }
                    val outcome = app.enforcementOrchestrator.enforce(pkg, decision)
                    if (outcome != null) app.repository.recordIncident(outcome)
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        fun stopAllActiveMediaSessions(context: Context): Int {
            return runCatching {
                val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                    ?: return 0
                val component = ComponentName(context, GuardMediaNotificationListener::class.java)
                val controllers = manager.getActiveSessions(component)
                var stopped = 0
                for (controller in controllers) {
                    runCatching {
                        controller.transportControls.stop()
                        controller.transportControls.pause()
                        stopped++
                    }
                }
                stopped
            }.getOrDefault(0)
        }

        fun getActiveMediaTitles(context: Context): List<Pair<String, String>> {
            return runCatching {
                val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                    ?: return emptyList()
                val component = ComponentName(context, GuardMediaNotificationListener::class.java)
                manager.getActiveSessions(component).mapNotNull { controller ->
                    val title = controller.metadata?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty()
                    if (title.isBlank()) null else controller.packageName to title
                }
            }.getOrDefault(emptyList())
        }
    }
}
