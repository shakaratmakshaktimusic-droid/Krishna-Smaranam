package com.example.service

import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.GuardApplication
import com.example.MainActivity
import com.example.R

/**
 * Device Administrator receiver enabling immediate real Android screen locking via
 * DevicePolicyManager.lockNow(). Also supports optional Device Owner package suspension
 * when legitimately provisioned via ADB `dpm set-device-owner`.
 */
class GuardDeviceAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        super.onEnabled(context, intent)
        GuardRuntimeState.update {
            it.copy(lastStatusNote = "Device Administrator active — real screen locking ready")
        }
    }

    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Disabling Device Administrator prevents AI Content Guard from immediately locking the device screen via DevicePolicyManager.lockNow()."
    }

    override fun onDisabled(context: Context, intent: Intent) {
        super.onDisabled(context, intent)
        GuardRuntimeState.update {
            it.copy(lastStatusNote = "Device Administrator was disabled — tap Recovery to re-enable")
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val openIntent = PendingIntent.getActivity(
            context,
            301,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val alert = NotificationCompat.Builder(context, GuardApplication.CHANNEL_RECOVERY)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Device Lock Permission Disabled")
            .setContentText("Re-enable Device Administrator in AI Content Guard to restore screen lock.")
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        runCatching { nm.notify(1301, alert) }
    }
}
