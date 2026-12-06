package com.example.enforcement

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.view.KeyEvent
import com.example.ai.PolicyDecision
import com.example.data.EnforcementActionStep
import com.example.data.EnforcementOutcome
import com.example.data.EnforcementStepResult
import com.example.service.GuardAccessibilityService
import com.example.service.GuardDeviceAdminReceiver
import com.example.service.GuardMediaNotificationListener
import java.util.concurrent.atomic.AtomicLong

/**
 * Abstraction over Android system enforcement APIs so the exact incident sequence can be
 * verified deterministically in JVM / Robolectric tests as well as executed on real devices.
 */
interface EnforcementSystemBridge {
    fun blockVisibleContent(): EnforcementStepResult
    fun stopMediaPlayback(): EnforcementStepResult
    fun closeOrRestrictApp(packageName: String): EnforcementStepResult
    fun lockDeviceScreen(): EnforcementStepResult
    fun isDeviceAdminActive(): Boolean
    fun isDeviceOwnerActive(): Boolean
}

/**
 * Enforces the mandatory incident response sequence in exact order:
 *   1. BLOCK CONTENT
 *   2. STOP PLAYBACK
 *   3. CLOSE / RESTRICT OFFENDING APP
 *   4. LOCK DEVICE (actual Android lock screen via DevicePolicyManager.lockNow() or Accessibility lock)
 *
 * Never displays motivational popups, fake lock screens, cooldown timers, or distracting messages.
 * Never locks the device merely because of an UNCERTAIN technical/model error (enforced by PolicyDecision).
 */
class EnforcementOrchestrator(
    private val bridge: EnforcementSystemBridge,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val debounceWindowMs: Long = 1200L
) {
    private val lastEnforcementMs = AtomicLong(0L)

    fun enforce(
        offendingPackage: String,
        decision: PolicyDecision,
        bypassDebounce: Boolean = false
    ): EnforcementOutcome? {
        if (!decision.shouldBlockContent &&
            !decision.shouldStopPlayback &&
            !decision.shouldCloseOrRestrictApp &&
            !decision.shouldLockDevice
        ) {
            return null
        }

        val now = clockMs()
        if (!bypassDebounce) {
            val prev = lastEnforcementMs.get()
            if (now - prev < debounceWindowMs) {
                return null
            }
            if (!lastEnforcementMs.compareAndSet(prev, now)) {
                return null
            }
        } else {
            lastEnforcementMs.set(now)
        }

        val startNs = System.nanoTime()
        val steps = mutableListOf<EnforcementStepResult>()

        // STEP 1: BLOCK CONTENT
        if (decision.shouldBlockContent) {
            steps.add(bridge.blockVisibleContent())
        }

        // STEP 2: STOP PLAYBACK
        if (decision.shouldStopPlayback) {
            steps.add(bridge.stopMediaPlayback())
        }

        // STEP 3: CLOSE OR RESTRICT OFFENDING APP
        if (decision.shouldCloseOrRestrictApp) {
            steps.add(bridge.closeOrRestrictApp(offendingPackage))
        }

        // STEP 4: LOCK ACTUAL ANDROID DEVICE SCREEN
        var locked = false
        if (decision.shouldLockDevice) {
            val lockResult = bridge.lockDeviceScreen()
            locked = lockResult.succeeded
            steps.add(lockResult)
        }

        val latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
        return EnforcementOutcome(
            verdict = decision.verdict,
            category = decision.category,
            offendingPackage = offendingPackage,
            triggeredLock = locked,
            steps = steps,
            latencyMs = latencyMs,
            timestampMs = now
        )
    }

    fun resetDebounceForNewUserInteraction() {
        lastEnforcementMs.set(0L)
    }
}

class AndroidEnforcementBridge(
    private val context: Context
) : EnforcementSystemBridge {

    private val dpm: DevicePolicyManager?
        get() = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager

    private val adminComponent: ComponentName
        get() = ComponentName(context, GuardDeviceAdminReceiver::class.java)

    override fun isDeviceAdminActive(): Boolean {
        return runCatching { dpm?.isAdminActive(adminComponent) == true }.getOrDefault(false)
    }

    override fun isDeviceOwnerActive(): Boolean {
        return runCatching { dpm?.isDeviceOwnerApp(context.packageName) == true }.getOrDefault(false)
    }

    override fun blockVisibleContent(): EnforcementStepResult {
        val service = GuardAccessibilityService.activeInstance
        if (service != null) {
            val navigated = service.blockOffendingSurface()
            return EnforcementStepResult(
                step = EnforcementActionStep.BLOCK_CONTENT,
                succeeded = navigated,
                mechanismUsed = "AccessibilityService(BACK+HOME)",
                limitationNote = if (navigated) null else "Accessibility global action returned false"
            )
        }
        return EnforcementStepResult(
            step = EnforcementActionStep.BLOCK_CONTENT,
            succeeded = false,
            mechanismUsed = "AccessibilityService(UNAVAILABLE)",
            limitationNote = "Accessibility Service is disabled; enable it in Android Settings to block visible content."
        )
    }

    override fun stopMediaPlayback(): EnforcementStepResult {
        val mechanisms = mutableListOf<String>()
        var stoppedAny = false

        // 1. Active MediaSession transport controls (when Notification Listener is granted)
        val stoppedSessions = GuardMediaNotificationListener.stopAllActiveMediaSessions(context)
        if (stoppedSessions > 0) {
            mechanisms.add("MediaSession.stop($stoppedSessions)")
            stoppedAny = true
        }

        // 2. Exclusive transient audio focus steal + media STOP/PAUSE key dispatch
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (audioManager != null) {
            val focusRequested = requestExclusiveTransientFocus(audioManager)
            if (focusRequested) {
                mechanisms.add("AudioFocus(EXCLUSIVE)")
                stoppedAny = true
            }
            runCatching {
                val now = System.currentTimeMillis()
                audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_STOP, 0))
                audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_STOP, 0))
                audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
                audioManager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_PAUSE, 0))
                mechanisms.add("MediaKey(STOP+PAUSE)")
                stoppedAny = true
            }
        }

        return EnforcementStepResult(
            step = EnforcementActionStep.STOP_PLAYBACK,
            succeeded = stoppedAny,
            mechanismUsed = mechanisms.ifEmpty { listOf("None") }.joinToString("+"),
            limitationNote = if (stoppedSessions == 0) {
                "Using AudioFocus + MediaKey fallback; enable optional Media Control Listener for direct MediaSession.stop()."
            } else null
        )
    }

    override fun closeOrRestrictApp(packageName: String): EnforcementStepResult {
        if (packageName.isBlank() || packageName == context.packageName) {
            return EnforcementStepResult(
                step = EnforcementActionStep.CLOSE_OR_RESTRICT_APP,
                succeeded = false,
                mechanismUsed = "Skipped(self/empty)",
                limitationNote = "No external offending package specified."
            )
        }

        // Strongest legitimate Android mechanism: Device Owner package suspension (API 24+)
        val policyManager = dpm
        if (policyManager != null && isDeviceOwnerActive()) {
            val suspended = runCatching {
                val failed = policyManager.setPackagesSuspended(adminComponent, arrayOf(packageName), true)
                failed.isEmpty()
            }.getOrDefault(false)
            GuardAccessibilityService.activeInstance?.navigateHome()
            if (suspended) {
                return EnforcementStepResult(
                    step = EnforcementActionStep.CLOSE_OR_RESTRICT_APP,
                    succeeded = true,
                    mechanismUsed = "DeviceOwner.setPackagesSuspended",
                    limitationNote = null
                )
            }
        }

        // Strongest standard (non-Device-Owner) legitimate fallback:
        // Leave foreground via GLOBAL_ACTION_HOME + request background process cleanup.
        val leftForeground = GuardAccessibilityService.activeInstance?.navigateHome() ?: false
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val killRequested = runCatching {
            am?.killBackgroundProcesses(packageName)
            am != null
        }.getOrDefault(false)

        return EnforcementStepResult(
            step = EnforcementActionStep.CLOSE_OR_RESTRICT_APP,
            succeeded = leftForeground || killRequested,
            mechanismUsed = "Fallback(HOME+killBackgroundProcesses)",
            limitationNote = "Android prohibits ordinary apps from force-stopping another app's process. Provisioning Device Owner via ADB unlocks setPackagesSuspended()."
        )
    }

    override fun lockDeviceScreen(): EnforcementStepResult {
        // Primary: DevicePolicyManager.lockNow() — locks the real Android screen immediately
        val policyManager = dpm
        if (policyManager != null && isDeviceAdminActive()) {
            val locked = runCatching {
                policyManager.lockNow()
                true
            }.getOrDefault(false)
            if (locked) {
                return EnforcementStepResult(
                    step = EnforcementActionStep.LOCK_DEVICE,
                    succeeded = true,
                    mechanismUsed = "DevicePolicyManager.lockNow()",
                    limitationNote = null
                )
            }
        }

        // Secondary legitimate fallback (Android 9+ / API 28+): Accessibility GLOBAL_ACTION_LOCK_SCREEN
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val lockedViaAccessibility = GuardAccessibilityService.activeInstance?.lockScreenViaAccessibility() == true
            if (lockedViaAccessibility) {
                return EnforcementStepResult(
                    step = EnforcementActionStep.LOCK_DEVICE,
                    succeeded = true,
                    mechanismUsed = "AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN",
                    limitationNote = "Device Administrator inactive; locked via Accessibility API 28+ fallback."
                )
            }
        }

        return EnforcementStepResult(
            step = EnforcementActionStep.LOCK_DEVICE,
            succeeded = false,
            mechanismUsed = "LockUnavailable",
            limitationNote = "Enable Device Administrator permission so DevicePolicyManager.lockNow() can lock the device."
        )
    }

    @Suppress("DEPRECATION")
    private fun requestExclusiveTransientFocus(audioManager: AudioManager): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .build()
                audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            } else {
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE
                ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            }
        }.getOrDefault(false)
    }
}
