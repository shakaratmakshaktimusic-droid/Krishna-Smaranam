package com.example.companion

import android.app.ActivityManager
import android.content.Context
import android.os.Debug
import android.os.Environment
import android.os.StatFs
import androidx.compose.runtime.Immutable

/**
 * Inspects real Android hardware telemetry (RAM, CPU cores, free storage, current app footprint)
 * so Krishna-Smaranam stays featherweight on 4 GB devices, balanced on 6–8 GB devices (Vivo T4x),
 * and fast on 12 GB+ devices — without ever inflating idle RAM or battery drain.
 */
object DeviceResourceProfiler {

    @Immutable
    data class DeviceResourceSnapshot(
        val totalRamMb: Int,
        val availableRamMb: Int,
        val isLowRamDevice: Boolean,
        val cpuCores: Int,
        val freeStorageMb: Long,
        val appFootprintMb: Int,
        val detectedProfile: DevicePerformanceProfile,
        val activeProfile: DevicePerformanceProfile,
        val recommendationNote: String
    )

    fun captureSnapshot(
        context: Context,
        overrideProfile: DevicePerformanceProfile = DevicePerformanceProfile.AUTO
    ): DeviceResourceSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)

        val totalRamMb = (memInfo.totalMem / (1024L * 1024L)).toInt().coerceAtLeast(1024)
        val availRamMb = (memInfo.availMem / (1024L * 1024L)).toInt().coerceAtLeast(128)
        val isLowRam = am?.isLowRamDevice ?: (totalRamMb <= 4200)
        val cpuCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        val freeStorageMb = runCatching {
            val stat = StatFs(Environment.getDataDirectory().path)
            (stat.availableBlocksLong * stat.blockSizeLong) / (1024L * 1024L)
        }.getOrDefault(1024L)

        val runtime = Runtime.getRuntime()
        val javaUsedMb = ((runtime.totalMemory() - runtime.freeMemory()) / (1024L * 1024L)).toInt()
        val nativeMb = (Debug.getNativeHeapAllocatedSize() / (1024L * 1024L)).toInt()
        val appFootprintMb = (javaUsedMb + nativeMb).coerceAtLeast(12)

        val detected = when {
            isLowRam || totalRamMb <= 4_600 -> DevicePerformanceProfile.LOW_END_4GB
            totalRamMb >= 10_500 && cpuCores >= 8 -> DevicePerformanceProfile.HIGH_PERFORMANCE
            else -> DevicePerformanceProfile.BALANCED_6_8GB
        }
        val active = if (overrideProfile == DevicePerformanceProfile.AUTO) detected else overrideProfile

        val note = when (active) {
            DevicePerformanceProfile.LOW_END_4GB ->
                "Featherweight mode active: Built-in Local AI Core runs under 30 MB RAM; LiteRT vision loads strictly on-demand."
            DevicePerformanceProfile.BALANCED_6_8GB ->
                "Balanced 6–8 GB profile (ideal for Vivo T4x): Instant Local Core + LiteRT vision + optional local model auto-unloads after 90s idle."
            DevicePerformanceProfile.HIGH_PERFORMANCE ->
                "High-performance profile: Fast multi-specialist local inference with thermal and battery guardrails."
            DevicePerformanceProfile.AUTO ->
                "Auto-tuned for your device hardware."
        }

        return DeviceResourceSnapshot(
            totalRamMb = totalRamMb,
            availableRamMb = availRamMb,
            isLowRamDevice = isLowRam,
            cpuCores = cpuCores,
            freeStorageMb = freeStorageMb,
            appFootprintMb = appFootprintMb,
            detectedProfile = detected,
            activeProfile = active,
            recommendationNote = note
        )
    }
}
