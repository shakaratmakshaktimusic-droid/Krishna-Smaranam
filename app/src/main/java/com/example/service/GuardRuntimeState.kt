package com.example.service

import com.example.data.ClassificationVerdict
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class RuntimeTelemetry(
    val accessibilityServiceRunning: Boolean = false,
    val localDnsVpnRunning: Boolean = false,
    val screenCaptureRunning: Boolean = false,
    val mediaListenerRunning: Boolean = false,
    val currentForegroundPackage: String = "",
    val currentForegroundIsSensitiveExcluded: Boolean = false,
    val dnsQueriesInspected: Long = 0L,
    val dnsQueriesBlocked: Long = 0L,
    val framesAnalyzed: Long = 0L,
    val lastVisualLatencyMs: Long = 0L,
    val lastTextLatencyMs: Long = 0L,
    val burstSamplingActive: Boolean = false,
    val currentSampleIntervalMs: Long = 1400L,
    val lastVerdict: ClassificationVerdict = ClassificationVerdict.SAFE,
    val lastStatusNote: String = "Idle — waiting for monitored app activity",
    val activeVideoWindowMode: String = "None",
    val thermalStatusLabel: String = "Normal"
)

/**
 * Process-wide in-memory reactive runtime telemetry shared between Android services and UI.
 * Never persists screenshots, URLs, or personal content.
 */
object GuardRuntimeState {
    private val _telemetry = MutableStateFlow(RuntimeTelemetry())
    val telemetry: StateFlow<RuntimeTelemetry> = _telemetry.asStateFlow()

    fun update(transform: (RuntimeTelemetry) -> RuntimeTelemetry) {
        _telemetry.update(transform)
    }
}
