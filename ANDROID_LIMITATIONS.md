# Android Platform Limitations & Honest Capabilities

AI Content Guard uses only legitimate, documented Android APIs. It never uses root exploits, hidden APIs, security bypasses, or fake success states. Below are the real Android OS restrictions you should know about:

1. **Closing / Force-Stopping Other Apps**
   - **Android restriction**: Ordinary Android apps cannot call `forceStopPackage()` on another app.
   - **Implemented solution**: In standard mode, AI Content Guard immediately navigates away (`GLOBAL_ACTION_HOME`), interrupts media playback, calls `ActivityManager.killBackgroundProcesses()`, and immediately locks the real device screen (`DevicePolicyManager.lockNow()`).
   - **Stronger legitimate option**: Provisioning the app as **Device Owner** via ADB enables `DevicePolicyManager.setPackagesSuspended()`, which genuinely restricts/suspends the offending package.

2. **Local VPN & Encrypted HTTPS Content**
   - **Android / TLS restriction**: A local `VpnService` can inspect DNS hostnames (`netflix.com`, `fmhy.net`, etc.) locally, but cannot read encrypted HTTPS page contents without installing a custom root CA certificate (which weakens device security and is intentionally NOT done).
   - **Implemented solution**: Local DNS VPN blocks domains at resolution time, while `GuardAccessibilityService` inspects permitted visible browser URLs, Google Search queries, titles, and page text.

3. **Video Frame Sampling & Short Scenes**
   - **Hardware/OS restriction**: No mobile app can run deep neural networks on every 60 fps frame without severe overheating and battery drain.
   - **Implemented solution**: Adaptive sampling (1400 ms routine; tightens to 320–450 ms burst mode on scene cuts or borderline scores) reduces missed short scenes while keeping RAM and thermal impact manageable on devices like Vivo T4x (8 GB RAM) and lower-end phones.

4. **DRM & `FLAG_SECURE` Surfaces**
   - **Android restriction**: Android blocks `MediaProjection` from capturing DRM-protected streams (e.g., Widevine movies) or `FLAG_SECURE` windows, returning blank/black frames.
   - **Implemented solution**: AI Content Guard never attempts to bypass DRM. OTT streaming apps are blocked directly by package and domain rules instead. When blank/protected video frames are detected, the temporal analyzer flags `UNCERTAIN` (never falsely marking uninspectable streams `SAFE`).

5. **MediaProjection Consent & Device Reboots**
   - **Android restriction**: Android requires explicit user consent via a system dialog to start screen capture, and revokes MediaProjection tokens when the device reboots.
   - **Implemented solution**: `BootRecoveryReceiver` detects reboot/update events, restores the Local DNS VPN where prepared, and posts a recovery alert notification so you can re-grant screen capture in one tap.

6. **Visual Model Coverage (Explicit vs. Kissing / Intimate Scenes)**
   - **ML capability reality**: Standard open-source NSFW image classifiers (such as MobileNetV2 `nsfw_model`) detect explicit nudity and pornography reliably, but have limited precision on fully clothed kissing scenes.
   - **Implemented solution**: AI Content Guard uses a multi-stage architecture: Stage 1 fast LiteRT screener + Stage 2 lazy-loaded intimacy verifier + bundled offline ML Kit OCR + multilingual contextual text classifier + multi-frame temporal confirmation. When `.tflite` weights are not yet imported, the app transparently reports `MISSING_WEIGHTS` (`UNCERTAIN`) instead of faking visual detection.

7. **Third-Party YouTube Forks (e.g., YouTube Morphe)**
   - **Package ID reality**: Official YouTube (`com.google.android.youtube`), YouTube ReVanced (`app.revanced.android.youtube`), NewPipe (`org.schabi.newpipe`), and LibreTube (`com.github.libretube`) have known package IDs. Unofficial or custom-patched forks (including Morphe builds) vary in package ID and UI hierarchy.
   - **Implemented solution**: AI Content Guard never invents package IDs. Use **Rules → Add Package Rule** to register any custom video client installed on your phone.

8. **Real-Device Benchmark Caveat**
   - Automated unit and Robolectric tests verify logic, regression bugs, DNS packet filtering, Room persistence, and enforcement order inside the build environment, where no physical Android device or emulator is attached. Actual CPU, RAM, battery, and real-world false-positive/false-negative rates must be measured on your physical Vivo T4x device after installing the APK and verified `.tflite` weights.
