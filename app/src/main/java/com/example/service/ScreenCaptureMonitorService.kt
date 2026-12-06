package com.example.service

import android.app.Activity
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import com.example.GuardApplication
import com.example.MainActivity
import com.example.R
import com.example.data.ClassificationVerdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * User-consented MediaProjection foreground service for adaptive on-device video frame analysis.
 *
 * Privacy & Android Compliance:
 * - Started ONLY after explicit Android MediaProjection consent dialog.
 * - Declares foregroundServiceType="mediaProjection" (Android 14+ compliant).
 * - Immediately pauses capture when any sensitive excluded app (banking, UPI, payment, Settings,
 *   System UI, or AI Content Guard) is in the foreground.
 * - Immediately recycles every Image & Bitmap after local LiteRT + ML Kit OCR inference.
 * - Never saves frames to storage or transmits frames over the network.
 * - Never attempts to bypass Android FLAG_SECURE or DRM protections.
 */
class ScreenCaptureMonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var monitorJob: Job? = null
    private var lastAnalyzedPackage: String = ""

    private val captureWidth = 360
    private val captureHeight = 640

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCaptureInternal()
            stopSelf()
            return START_NOT_STICKY
        }

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
            ?: Activity.RESULT_CANCELED
        val resultData: Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }

        if (resultCode != Activity.RESULT_OK || resultData == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundSafely()

        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
        val projection = runCatching {
            projectionManager?.getMediaProjection(resultCode, resultData)
        }.getOrNull()

        if (projection == null) {
            stopCaptureInternal()
            stopSelf()
            return START_NOT_STICKY
        }

        mediaProjection = projection
        projection.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                stopCaptureInternal()
                stopSelf()
            }
        }, null)

        val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        imageReader = reader
        virtualDisplay = projection.createVirtualDisplay(
            "AIContentGuardDisplay",
            captureWidth,
            captureHeight,
            resources.displayMetrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            null
        )

        GuardRuntimeState.update {
            it.copy(
                screenCaptureRunning = true,
                lastStatusNote = "On-device video frame inspection active (adaptive sampling)"
            )
        }

        val app = application as GuardApplication
        scope.launch { app.preferencesRepository.updateServiceFlags(visualInspection = true) }

        monitorJob?.cancel()
        monitorJob = scope.launch {
            runAdaptiveCaptureLoop(app)
        }
        return START_NOT_STICKY
    }

    private suspend fun runAdaptiveCaptureLoop(app: GuardApplication) {
        var nextIntervalMs = 1400L

        while (scope.isActive && mediaProjection != null) {
            delay(nextIntervalMs)

            val runtime = GuardRuntimeState.telemetry.value
            val fgPkg = runtime.currentForegroundPackage

            // Capture only apps the Guard explicitly supports. Never scan or enforce on every app.
            if (runtime.currentForegroundIsSensitiveExcluded || fgPkg == packageName || fgPkg.isBlank()) {
                lastAnalyzedPackage = ""
                nextIntervalMs = 1500L
                continue
            }

            val settings = app.preferencesRepository.settingsFlow.first()
            if (!settings.protectionEnabled) {
                lastAnalyzedPackage = ""
                nextIntervalMs = 2000L
                continue
            }

            val isSupportedTarget =
                (settings.monitorBrowsersAndSearch && app.repository.isMonitoredBrowser(fgPkg)) ||
                (settings.monitorYoutubeClients && app.repository.isMonitoredVideoClient(fgPkg)) ||
                (settings.blockOttPlatforms && app.repository.isBlockedOttPackage(fgPkg))
            if (!isSupportedTarget) {
                lastAnalyzedPackage = ""
                nextIntervalMs = 1500L
                continue
            }

            // Thermal monitoring (API 29+)
            val thermallyThrottled = isDeviceThermallyThrottled()
            GuardRuntimeState.update {
                it.copy(thermalStatusLabel = if (thermallyThrottled) "Warm (Adaptive)" else "Normal")
            }

            val image = runCatching { imageReader?.acquireLatestImage() }.getOrNull() ?: continue
            var bitmap: Bitmap? = null
            try {
                bitmap = imageToBitmap(image)
                if (bitmap == null) continue

                // Preserve the temporal window across frames; reset only when the monitored app changes.
                if (lastAnalyzedPackage != fgPkg) {
                    app.temporalVideoAnalyzer.resetSession(fgPkg)
                    lastAnalyzedPackage = fgPkg
                }
                val (lumaSig, isUniformBlack) = app.temporalVideoAnalyzer.computeLumaSignature(bitmap)

                // Stage 1 + lazy Stage 2 LiteRT visual inference
                val visualResult = app.visualClassifier.classifyBitmap(bitmap)

                // On-device bundled ML Kit OCR (catches suggestive/explicit subtitles & overlays)
                val ocrResult = app.ocrEngine.recognizeText(bitmap)
                val ocrTextVerdict = if (ocrResult.succeeded && ocrResult.extractedText.isNotBlank()) {
                    app.textAnalyzer.analyze(ocrResult.extractedText)
                } else {
                    null
                }

                // Missing/broken model weights are a setup problem, not evidence of unsafe content.
                // OCR may still identify explicit text, but unavailable visual AI must never close an app.
                if (visualResult.readiness != com.example.data.ModelReadiness.READY) {
                    val textOnlyDecision = app.decisionEngine.combineSignals(
                        textResult = ocrTextVerdict,
                        visualResult = null,
                        temporalDecision = null,
                        settings = settings
                    )
                    GuardRuntimeState.update {
                        it.copy(
                            framesAnalyzed = it.framesAnalyzed + 1,
                            lastVisualLatencyMs = visualResult.latencyMs,
                            lastVerdict = textOnlyDecision.verdict,
                            lastStatusNote = if (ocrTextVerdict == null) {
                                "Visual model unavailable — no app action taken"
                            } else {
                                "Visual model unavailable — OCR-only check: ${textOnlyDecision.verdict}"
                            }
                        )
                    }
                    if (textOnlyDecision.shouldBlockContent) {
                        val outcome = app.enforcementOrchestrator.enforce(fgPkg, textOnlyDecision)
                        if (outcome != null) app.repository.recordIncident(outcome)
                    }
                    nextIntervalMs = 2200L
                    continue
                }

                // Temporal sliding-window confirmation & adaptive sampling cadence
                val temporalDecision = app.temporalVideoAnalyzer.recordFrameAndDecide(
                    timestampMs = System.currentTimeMillis(),
                    frameVerdict = visualResult.verdict,
                    explicitScore = visualResult.explicitScore,
                    suggestiveScore = visualResult.suggestiveScore,
                    lumaSignature = lumaSig,
                    isUniformBlackSecureFrame = isUniformBlack,
                    performanceProfile = settings.performanceProfile,
                    isThermallyThrottled = thermallyThrottled
                )
                nextIntervalMs = temporalDecision.recommendedNextSampleMs

                val policyDecision = app.decisionEngine.combineSignals(
                    textResult = ocrTextVerdict,
                    visualResult = visualResult,
                    temporalDecision = temporalDecision,
                    settings = settings
                )

                GuardRuntimeState.update {
                    it.copy(
                        framesAnalyzed = it.framesAnalyzed + 1,
                        lastVisualLatencyMs = visualResult.latencyMs,
                        burstSamplingActive = temporalDecision.burstModeActive,
                        currentSampleIntervalMs = nextIntervalMs,
                        lastVerdict = policyDecision.verdict,
                        lastStatusNote = policyDecision.reason
                    )
                }

                if (policyDecision.shouldBlockContent || policyDecision.shouldLockDevice) {
                    val outcome = app.enforcementOrchestrator.enforce(fgPkg, policyDecision)
                    if (outcome != null) {
                        app.repository.recordIncident(outcome)
                    }
                }
            } finally {
                bitmap?.recycle()
                runCatching { image.close() }
            }
        }
    }

    private fun imageToBitmap(image: android.media.Image): Bitmap? {
        val plane = image.planes.firstOrNull() ?: return null
        val buffer = plane.buffer ?: return null
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * captureWidth
        val fullWidth = captureWidth + rowPadding / pixelStride
        val tempBitmap = Bitmap.createBitmap(fullWidth, captureHeight, Bitmap.Config.ARGB_8888)
        tempBitmap.copyPixelsFromBuffer(buffer)
        return if (fullWidth == captureWidth) {
            tempBitmap
        } else {
            val cropped = Bitmap.createBitmap(tempBitmap, 0, 0, captureWidth, captureHeight)
            tempBitmap.recycle()
            cropped
        }
    }

    private fun isDeviceThermallyThrottled(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    }

    private fun startForegroundSafely() {
        val openIntent = PendingIntent.getActivity(
            this,
            201,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification: Notification = NotificationCompat.Builder(this, GuardApplication.CHANNEL_PROTECTION)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("AI Content Guard — On-Device Frame Inspection")
            .setContentText("Analyzing video frames locally. Banking & payment apps are excluded.")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopCaptureInternal() {
        monitorJob?.cancel()
        monitorJob = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
        GuardRuntimeState.update {
            it.copy(
                screenCaptureRunning = false,
                burstSamplingActive = false
            )
        }
        val app = application as? GuardApplication
        app?.let {
            CoroutineScope(Dispatchers.IO).launch {
                it.preferencesRepository.updateServiceFlags(visualInspection = false)
            }
        }
    }

    override fun onDestroy() {
        stopCaptureInternal()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.service.SCREEN_CAPTURE_START"
        const val ACTION_STOP = "com.example.service.SCREEN_CAPTURE_STOP"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        private const val NOTIFICATION_ID = 2002

        fun start(context: Context, resultCode: Int, data: Intent) {
            val intent = Intent(context, ScreenCaptureMonitorService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_RESULT_CODE, resultCode)
                putExtra(EXTRA_RESULT_DATA, data)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ScreenCaptureMonitorService::class.java).setAction(ACTION_STOP)
            )
        }
    }
}
