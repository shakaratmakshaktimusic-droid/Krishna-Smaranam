# AI Content Guard

**AI Content Guard** is a standalone, privacy-preserving, native Android content-protection application built with Kotlin, Jetpack Compose, Room, DataStore, WorkManager, Google LiteRT, and bundled offline ML Kit OCR.

All inspection and enforcement runs **100% locally on your Android device**. The app makes **zero cloud AI calls** (no Gemini API, no Firebase AI, no OpenAI), uploads **zero screenshots or browsing history**, and contains **zero analytics, ads, or API keys**.

---

## Core Protection Flow (Mandatory Order)

When explicit content, suggestive/kissing/intimate scenes, or blocked OTT/piracy platforms are detected, AI Content Guard executes these steps in strict order:

1. **BLOCK**: Immediately leaves/hides the offending surface via Accessibility navigation (no motivational popups, countdowns, or fake lock screens).
2. **STOP PLAYBACK**: Stops active media via `MediaSession` transport controls (when Media Control Listener is active), exclusive transient `AudioFocus`, and `KEYCODE_MEDIA_STOP` / `KEYCODE_MEDIA_PAUSE`.
3. **CLOSE / RESTRICT OFFENDING APP**:
   - **Device Owner mode** (optional ADB setup): Suspends the offending package via `DevicePolicyManager.setPackagesSuspended()`.
   - **Standard mode** (default Android): Navigates to Home and calls `ActivityManager.killBackgroundProcesses()`. *(Standard Android apps cannot force-stop another app's process.)*
4. **LOCK DEVICE**: Immediately locks your real Android lock screen via `DevicePolicyManager.lockNow()` (with Android 9+ Accessibility `GLOBAL_ACTION_LOCK_SCREEN` fallback), requiring your normal PIN, password, pattern, or biometrics to unlock.

---

## Simple Setup Guide (For Beginners)

1. **Install and open AI Content Guard** on your Android phone (tested target: Vivo T4x 8 GB RAM / Android 14+, works on Android 7.0+ / API 24+).
2. On the **Status** tab, grant permissions one by one through Android's normal consent screens:
   - **Accessibility Service (Required)**: Tap **Enable** → select **AI Content Guard** → turn on. *(Note: On Android 13+, if sideloaded via APK, open App Info → top-right 3-dot menu → "Allow restricted settings" first.)*
   - **Device Administrator (Required for `lockNow`)**: Tap **Activate** → confirm to allow immediate real screen locking.
   - **Media Control Listener (Recommended)**: Tap **Grant** so background and PiP media players can be stopped directly via `MediaSession`.
   - **Protection Alerts (Android 13+)**: Tap **Allow** so Android can notify you if a service stops or needs attention after a reboot.
3. **No VPN is used or required.** Accessibility monitoring checks supported browsers, Google Search, YouTube/video clients, and explicitly listed OTT apps. Without a VPN, Android does not permit this app to perform system-wide DNS filtering across every app; domain checks are limited to URLs visible in supported browsers.
4. **Optional — Enable On-Device Video Frame Inspection**:
   - First, import verified `.tflite` visual weights in the **AI Engine** tab (see `MODEL_LICENSES.md`).
   - Then switch on **On-Device Video Frame Inspection** on the **Status** tab and accept Android's screen-capture consent dialog.
5. **Custom Video Clients (e.g., YouTube Morphe)**:
   - Open the **Rules** tab → **YouTube & Video Client Detection**.
   - Official YouTube, YouTube ReVanced, NewPipe, and LibreTube are detected automatically.
   - For custom forks whose package ID varies by build (such as YouTube Morphe), enter its exact Android package ID and tap **Add Package Rule**.

---

## Optional: Device Owner Provisioning (Stronger App Restriction)

Android does not allow ordinary apps to force-stop or suspend other apps. If you want true `setPackagesSuspended()` support on a dedicated personal device (requires a device with no Google accounts added yet or fresh factory setup):

```bash
adb shell dpm set-device-owner com.aistudio.aicontentguard.qvzmxr/com.example.service.GuardDeviceAdminReceiver
```

---

## Building & Testing

- **Build APK**: Export the project or run `gradle :app:assembleDebug` (or build via Android Studio / AI Studio export menu).
- **Run Automated Unit & Robolectric Tests**:
  ```bash
  gradle :app:testDebugUnitTest
  ```

See `ARCHITECTURE.md`, `MODEL_LICENSES.md`, and `ANDROID_LIMITATIONS.md` for complete technical documentation.
