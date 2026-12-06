package com.example.service

import android.Manifest
import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

data class PermissionHealthSnapshot(
    val accessibilityEnabled: Boolean,
    val deviceAdminActive: Boolean,
    val deviceOwnerActive: Boolean,
    val vpnConsentPrepared: Boolean,
    val mediaListenerEnabled: Boolean,
    val notificationsGranted: Boolean,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val isLowRamDevice: Boolean,
    val thermalStatusLabel: String
) {
    val coreProtectionReady: Boolean
        get() = accessibilityEnabled && deviceAdminActive

    val activeCount: Int
        get() = listOf(
            accessibilityEnabled,
            deviceAdminActive,
            vpnConsentPrepared,
            mediaListenerEnabled,
            notificationsGranted
        ).count { it }
}

data class DetectedClientApp(
    val packageName: String,
    val displayName: String,
    val installed: Boolean,
    val compatibilityNote: String
)

object SystemPermissionInspector {

    fun inspect(context: Context): PermissionHealthSnapshot {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
        val adminComponent = ComponentName(context, GuardDeviceAdminReceiver::class.java)
        val deviceAdmin = runCatching { dpm?.isAdminActive(adminComponent) == true }.getOrDefault(false)
        val deviceOwner = runCatching { dpm?.isDeviceOwnerApp(context.packageName) == true }.getOrDefault(false)

        val accessibility = isAccessibilityServiceEnabled(context) ||
            GuardAccessibilityService.activeInstance != null

        val vpnPrepared = runCatching { VpnService.prepare(context) == null }.getOrDefault(false)

        val mediaListener = isNotificationListenerEnabled(context) ||
            GuardRuntimeState.telemetry.value.mediaListenerRunning

        val notificationsGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        runCatching { am?.getMemoryInfo(memInfo) }
        val totalRamMb = memInfo.totalMem / (1024L * 1024L)
        val availRamMb = memInfo.availMem / (1024L * 1024L)
        val isLowRam = am?.isLowRamDevice == true || totalRamMb in 1..4096

        val thermalLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            when (pm?.currentThermalStatus ?: PowerManager.THERMAL_STATUS_NONE) {
                PowerManager.THERMAL_STATUS_NONE -> "Cool / Normal"
                PowerManager.THERMAL_STATUS_LIGHT -> "Light Warmth"
                PowerManager.THERMAL_STATUS_MODERATE -> "Moderate (Adaptive)"
                PowerManager.THERMAL_STATUS_SEVERE -> "High (Throttled)"
                else -> "Elevated"
            }
        } else {
            "Normal (API < 29)"
        }

        return PermissionHealthSnapshot(
            accessibilityEnabled = accessibility,
            deviceAdminActive = deviceAdmin,
            deviceOwnerActive = deviceOwner,
            vpnConsentPrepared = vpnPrepared,
            mediaListenerEnabled = mediaListener,
            notificationsGranted = notificationsGranted,
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            isLowRamDevice = isLowRam,
            thermalStatusLabel = thermalLabel
        )
    }

    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        return runCatching {
            val enabled = Settings.Secure.getInt(
                context.contentResolver,
                Settings.Secure.ACCESSIBILITY_ENABLED,
                0
            ) == 1
            if (!enabled) return false
            val expected = ComponentName(context, GuardAccessibilityService::class.java).flattenToString()
            val expectedShort = "${context.packageName}/.service.GuardAccessibilityService"
            val services = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            services.split(':').any { it.equals(expected, ignoreCase = true) || it.equals(expectedShort, ignoreCase = true) }
        }.getOrDefault(false)
    }

    fun isNotificationListenerEnabled(context: Context): Boolean {
        return runCatching {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val expected = ComponentName(context, GuardMediaNotificationListener::class.java).flattenToString()
            flat.split(':').any { it.equals(expected, ignoreCase = true) }
        }.getOrDefault(false)
    }

    fun detectKnownVideoClients(context: Context): List<DetectedClientApp> {
        val pm = context.packageManager
        val known = listOf(
            Triple(
                "com.google.android.youtube",
                "Official YouTube",
                "Exposes titles, search bars, mini-player & PiP windows. DRM/purchased movies cannot be visually captured."
            ),
            Triple(
                "app.revanced.android.youtube",
                "YouTube ReVanced",
                "Verified default ReVanced package. Custom-patched package names can be added below."
            ),
            Triple(
                "org.schabi.newpipe",
                "NewPipe",
                "Open-source client; titles, descriptions, and non-DRM playback frames are inspectable."
            ),
            Triple(
                "com.github.libretube",
                "LibreTube",
                "Open-source Piped client; visible UI text and playback frames are inspectable."
            )
        )
        return known.map { (pkg, name, note) ->
            val installed = isPackageInstalled(pm, pkg)
            DetectedClientApp(
                packageName = pkg,
                displayName = name,
                installed = installed,
                compatibilityNote = note
            )
        }
    }

    fun isPackageInstalled(pm: PackageManager, packageName: String): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, 0)
            }
            true
        }.getOrDefault(false)
    }
}
