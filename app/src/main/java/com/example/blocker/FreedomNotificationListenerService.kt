package com.example.blocker

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.FreedomApplication
import com.example.domain.BlockDecisionEngine
import com.example.domain.InAppAdultFilterEngine
import com.example.domain.YouTubeClientRegistry
import com.example.domain.YouTubeStudyEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 1. Suppresses distracting notifications from non-allowlisted apps while a Freedom focus
 *    session is active and "Disable Notifications" is enabled.
 * 2. Real `MediaSessionManager` playback termination across all 5 supported YouTube clients
 *    (Official YouTube, Morphe, ReVanced/RVX, NewPipe, LibreTube):
 *      - Immediately terminates ANY adult/visual/semantic-blocked or quarantined playback via
 *        `MediaController.transportControls.stop()` + `pause()` even when YouTube Study Mode is off!
 *      - Enforces Study Mode background audio allowlisting using strictly notification metadata
 *        (zero audio recording, zero microphone usage).
 */
class FreedomNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isConnected.value = true
        instance = this
        sweepBlockedNotificationsIfActive()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isConnected.value = false
        if (instance === this) instance = null
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        if (shouldSuppress(posted.packageName)) {
            runCatching { cancelNotification(posted.key) }
            return
        }
        enforceYouTubeBackgroundAudioPolicy(posted)
    }

    fun sweepBlockedNotificationsIfActive() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        for (sbn in active) {
            if (shouldSuppress(sbn.packageName)) {
                runCatching { cancelNotification(sbn.key) }
            } else {
                enforceYouTubeBackgroundAudioPolicy(sbn)
            }
        }
    }

    /**
     * Hard-terminates every active OS [MediaController] session owned by [targetPackage]
     * using [MediaSessionManager.getActiveSessions], sends transport Pause/Stop actions on
     * any active transport notifications, and removes lingering media notifications.
     */
    fun terminateMediaSessionsForPackageInternal(targetPackage: String): Boolean {
        var terminatedAny = false
        val msm = getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        if (msm != null) {
            val component = ComponentName(this, FreedomNotificationListenerService::class.java)
            val controllers: List<MediaController> = runCatching {
                msm.getActiveSessions(component)
            }.getOrDefault(emptyList())
            for (controller in controllers) {
                if (controller.packageName != targetPackage) continue
                val state = controller.playbackState?.state
                val isActiveOrBuffering = state == null ||
                    state == PlaybackState.STATE_PLAYING ||
                    state == PlaybackState.STATE_BUFFERING ||
                    state == PlaybackState.STATE_FAST_FORWARDING ||
                    state == PlaybackState.STATE_REWINDING ||
                    state == PlaybackState.STATE_PAUSED
                if (isActiveOrBuffering) {
                    runCatching { controller.transportControls.pause() }
                    runCatching { controller.transportControls.stop() }
                    terminatedAny = true
                }
            }
        }

        // Also dismiss and click Pause/Stop/Close on any active transport notification from targetPackage
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        for (sbn in active) {
            if (sbn.packageName != targetPackage) continue
            val notification = sbn.notification ?: continue
            if (isMediaTransportNotification(notification)) {
                triggerTransportStopActions(notification)
                runCatching { cancelNotification(sbn.key) }
                terminatedAny = true
            }
        }
        return terminatedAny
    }

    private fun enforceYouTubeBackgroundAudioPolicy(sbn: StatusBarNotification) {
        val container = (applicationContext as? FreedomApplication)?.container ?: return
        val pkg = sbn.packageName ?: return
        val appLabel = container.installedAppsProvider.getAppLabel(pkg)
        if (YouTubeClientRegistry.identifyClient(pkg, appLabel) == null) return

        val notification = sbn.notification ?: return
        if (!isMediaTransportNotification(notification)) return

        val extras = notification.extras ?: return
        val mediaTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim()
        val mediaSubtitle = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            ?: extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim()

        // 1. ALWAYS-ON Hard Kill for Quarantined / Adult / Explicit Background Playback
        //    (Active even when YouTube Study Mode is OFF so blocked videos NEVER leak to background audio!)
        val nowMs = SystemClock.elapsedRealtime()
        val inHardKillWindow = BlockedPlaybackQuarantine.isPackageInHardKillWindow(pkg, nowMs)
        val quarantineReason = BlockedPlaybackQuarantine.findQuarantineReason(
            packageName = pkg,
            title = mediaTitle,
            nowElapsedMs = nowMs
        )
        val adultMediaTitleFlagged = !mediaTitle.isNullOrBlank() &&
            InAppAdultFilterEngine.evaluateActiveContent(
                urlOrQuery = mediaTitle,
                visibleSnippets = listOfNotNull(mediaSubtitle)
            ).isFlagged

        if (inHardKillWindow || quarantineReason != null || adultMediaTitleFlagged) {
            if (adultMediaTitleFlagged && quarantineReason == null) {
                BlockedPlaybackQuarantine.recordBlockedPlayback(
                    packageName = pkg,
                    title = mediaTitle,
                    reason = "Explicit background playback stopped",
                    nowElapsedMs = nowMs
                )
            }
            terminateMediaSessionsForPackageInternal(pkg)
            triggerTransportStopActions(notification)
            runCatching { cancelNotification(sbn.key) }
            FreedomAccessibilityService.requestStopUnapprovedYouTubeAudio(pkg)
            return
        }

        // 2. YouTube Study Mode background audio allowlist verification
        val contentConfig = container.fastStore.readContentProtectionConfig()
        if (!contentConfig.youtubeStudyModeEnabled) return

        val approved = container.fastStore.readApprovedChannelsSnapshot()
        val hasApprovedSession = FreedomAccessibilityService.isApprovedYouTubeSessionActive(pkg)

        val shouldBlock = YouTubeStudyEngine.shouldBlockBackgroundMediaNotification(
            mediaTitle = mediaTitle,
            mediaSubtitle = mediaSubtitle,
            approved = approved,
            config = contentConfig,
            hasActiveApprovedSession = hasApprovedSession
        )
        if (!shouldBlock) return

        terminateMediaSessionsForPackageInternal(pkg)
        triggerTransportStopActions(notification)
        runCatching { cancelNotification(sbn.key) }
        FreedomAccessibilityService.requestStopUnapprovedYouTubeAudio(pkg)
    }

    private fun isMediaTransportNotification(notification: Notification): Boolean {
        val extras = notification.extras ?: return false
        return notification.category == Notification.CATEGORY_TRANSPORT ||
            extras.containsKey(Notification.EXTRA_MEDIA_SESSION) ||
            (notification.actions?.any { act ->
                val t = act.title?.toString()?.lowercase().orEmpty()
                t.contains("pause") || t.contains("play") || t.contains("stop") || t.contains("close")
            } == true)
    }

    private fun triggerTransportStopActions(notification: Notification) {
        notification.actions?.forEach { action ->
            val title = action.title?.toString()?.lowercase().orEmpty()
            if (title.contains("pause") || title.contains("stop") || title.contains("close")) {
                runCatching { action.actionIntent?.send() }
            }
        }
    }

    private fun shouldSuppress(pkg: String): Boolean {
        val container = (applicationContext as? FreedomApplication)?.container ?: return false
        val snapshot = container.fastStore.readSnapshot()
        if (!snapshot.hideBlockedNotifications) return false
        if (!snapshot.isStillActive(System.currentTimeMillis(), SystemClock.elapsedRealtime())) return false
        if (pkg == packageName) return false
        if (pkg in BlockDecisionEngine.CORE_EXEMPT_PACKAGES) return false
        if (pkg in container.installedAppsProvider.getDynamicExemptPackages()) return false
        if (pkg in snapshot.allowedPackages) return false
        return true
    }

    companion object {
        @Volatile
        private var instance: FreedomNotificationListenerService? = null

        private val _isConnected = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = _isConnected.asStateFlow()

        fun sweepNow() {
            instance?.sweepBlockedNotificationsIfActive()
        }

        /**
         * Invokes real OS [MediaSessionManager] `stop()` + `pause()` on [targetPackage] whenever
         * Notification Access is granted. Returns true if an active session or transport was stopped.
         */
        fun terminateMediaSessionForPackage(targetPackage: String): Boolean {
            return instance?.terminateMediaSessionsForPackageInternal(targetPackage) == true
        }

        /**
         * Privacy-safe local summary of active notifications (counts grouped by app label —
         * never leaks OTP codes or private message bodies outside the device).
         */
        fun summarizeActiveNotificationsSafe(context: Context): Pair<Int, String> {
            val svc = instance ?: return -1 to "Notification Access is not enabled yet."
            val active = runCatching { svc.activeNotifications }.getOrNull().orEmpty()
                .filter { !it.isOngoing && it.packageName != context.packageName }
            if (active.isEmpty()) {
                return 0 to "Your notification shade is completely clear right now."
            }
            val pm = context.packageManager
            val grouped = active.groupingBy { sbn ->
                runCatching {
                    val info = pm.getApplicationInfo(sbn.packageName, 0)
                    pm.getApplicationLabel(info).toString()
                }.getOrDefault(sbn.packageName)
            }.eachCount().entries.sortedByDescending { it.value }
            val top = grouped.take(5).joinToString(", ") { "${it.key} (${it.value})" }
            return active.size to "You have ${active.size} active notification(s): $top."
        }

        /**
         * Clears non-ongoing, dismissible notifications (preserving Smaranam's own status notification
         * and ongoing system/call notifications).
         */
        fun clearNonEssentialNotifications(context: Context): Int {
            val svc = instance ?: return -1
            val active = runCatching { svc.activeNotifications }.getOrNull().orEmpty()
            var cleared = 0
            for (sbn in active) {
                if (sbn.isOngoing || !sbn.isClearable) continue
                if (sbn.packageName == context.packageName) continue
                if (runCatching { svc.cancelNotification(sbn.key) }.isSuccess) {
                    cleared++
                }
            }
            return cleared
        }
    }
}
