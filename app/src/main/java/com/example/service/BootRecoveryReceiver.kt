package com.example.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.GuardApplication
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Restores local blocklist cache, checks protection health after device reboot or app update,
 * and posts a recovery alert if Android requires user re-consent (e.g., MediaProjection or VPN).
 */
class BootRecoveryReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as? GuardApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app?.repository?.ensureSeededAndWarmCache()
                val settings = app?.preferencesRepository?.settingsFlow?.first()
                if (settings?.protectionEnabled == true) {
                    val status = SystemPermissionInspector.inspect(context)
                    if (settings.localDnsVpnEnabled && status.vpnConsentPrepared) {
                        LocalDnsVpnService.start(context)
                    }
                    if (!status.accessibilityEnabled || !status.deviceAdminActive || settings.visualFrameInspectionEnabled) {
                        postPostBootRecoveryAlert(context, status, settings.visualFrameInspectionEnabled)
                    }
                }
                BlocklistUpdateWorker.schedulePeriodicVerification(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postPostBootRecoveryAlert(
        context: Context,
        status: PermissionHealthSnapshot,
        hadVisualCaptureEnabled: Boolean
    ) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val missing = buildList {
            if (!status.accessibilityEnabled) add("Accessibility")
            if (!status.deviceAdminActive) add("Device Admin")
            if (hadVisualCaptureEnabled) add("Video Frame Capture (Android requires re-consent after reboot)")
        }
        if (missing.isEmpty()) return

        val openIntent = PendingIntent.getActivity(
            context,
            401,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, GuardApplication.CHANNEL_RECOVERY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("AI Content Guard — Post-Reboot Check")
            .setContentText("Tap to restore: ${missing.joinToString(", ")}")
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        runCatching { nm.notify(1401, notification) }
    }
}
