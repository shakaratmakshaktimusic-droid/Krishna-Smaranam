# AI Content Guard — Architecture Documentation

## 1. Module Overview

- **`com.example.data`**: Local-only persistence using Room (`GuardDatabase`, `BlockedDomainEntity`, `PackageRuleEntity`, `IncidentLogEntity`, `AiModelEntity`) and Jetpack DataStore (`GuardPreferencesRepository`). `GuardRepository` maintains lock-free `ConcurrentHashMap` caches for sub-millisecond lookups in Accessibility and VPN loops.
- **`com.example.ai`**:
  - `ContextualTextAnalyzer`: Multilingual (English, Hindi/Devanagari, Hinglish, Spanish, French, Portuguese, Indonesian, Arabic) and obfuscation-resistant normalizer/classifier with safe-context false-positive suppression (medical, anatomy, sports/swimming, history, everyday words).
  - `LiteRtVisualClassifier`: Multi-stage on-device visual inference using Google LiteRT (`com.google.ai.edge.litert:litert:1.4.0`). Supports INT8, UINT8, and FLOAT32 quantized/float `.tflite` models, XNNPACK CPU execution, lazy loading of Stage 2 deep verifier on borderline frames, and immediate Stage 2 eviction on `onTrimMemory()`.
  - `OnDeviceOcrEngine`: Bundled offline Google ML Kit Text Recognition v2 (Latin + Devanagari) running locally on sampled frames.
  - `TemporalVideoAnalyzer`: Sliding-window video scene analyzer computing 8x8 luma scene-cut deltas, adaptive burst sampling (320–450 ms on scene cuts / borderline frames; 1400–2400 ms routine), multi-frame confirmation of prolonged suggestive/intimate scenes, and uniform-black `FLAG_SECURE`/DRM frame detection.
  - `StrictDecisionEngine`: Combines domain, package, text, OCR, visual, and temporal signals into the 4-state verdict (`SAFE`, `SUGGESTIVE`, `EXPLICIT`, `UNCERTAIN`) with fail-closed handling and safe device-lock gating.
  - `ModelFileManager`: Validates `.tflite` FlatBuffer `"TFL3"` header, computes SHA-256 digest, and verifies LiteRT graph loadability before storing weights in app-private storage.
- **`com.example.enforcement`**:
  - `EnforcementOrchestrator` & `AndroidEnforcementBridge`: Executes the strict 4-step pipeline (`BLOCK -> STOP PLAYBACK -> CLOSE/RESTRICT -> LOCK DEVICE`) with clean testability and honest mechanism/limitation reporting.
- **`com.example.service`**:
  - `GuardAccessibilityService`: Monitors browsers, Google Search/Images, YouTube & video clients (including PiP/mini-player windows where exposed), blocks OTT apps immediately, and strictly excludes banking/UPI/payment/password apps.
  - `BrowserInspectionStateTracker`: Prevents the repeated-search / back-navigation / refresh / scroll bypass bug by invalidating cached verdicts on every transition, scroll, text edit, and post-block return.
  - `LocalDnsVpnService` & `DnsPacketFilter`: Pure-Kotlin RFC-1035 IPv4/UDP local DNS filter blocking adult, OTT, and FMHY/piracy domains with instant local `NXDOMAIN`.
  - `ScreenCaptureMonitorService`: User-consented `MediaProjection` foreground service (`foregroundServiceType="mediaProjection"`) driving adaptive on-device video frame inspection.
  - `GuardDeviceAdminReceiver`, `GuardMediaNotificationListener`, `BootRecoveryReceiver`, `BlocklistUpdateWorker`.
- **`com.example.ui`**: Lightweight Jetpack Compose Material 3 UI with adaptive `NavigationBar` / `NavigationRail`, bundled `Plus Jakarta Sans` + `JetBrains Mono` typography, and interactive offline self-test tools.

## 2. Strict 4-State Decision Matrix

| Verdict | Trigger | Enforcement Action | Locks Device? |
| --- | --- | --- | --- |
| `EXPLICIT` | Nudity, porn, blocked adult/OTT/piracy | Block → Stop Playback → Close/Restrict → Lock | Yes (configurable) |
| `SUGGESTIVE` | Sexualized poses, kissing, prolonged intimate scenes | Block → Stop Playback → Close/Restrict → Lock | Yes (configurable) |
| `UNCERTAIN` | Missing `.tflite` weights, model error, borderline visual score, DRM black surface | Fail-closed: Restrict/Block & Stop Playback (never silently allow) | **No** (never locks solely on technical errors) |
| `SAFE` | Verified benign content or protected medical/sports/everyday context | Allow while continuing adaptive monitoring | No |

## 3. Privacy Architecture

- `android:allowBackup="false"` prevents cloud backup of local database files.
- Zero Firebase, Gemini, OpenAI, analytics, crash-reporting, or ad SDKs are compiled into the APK.
- Incident logs store only sanitized metadata (`verdict`, `category`, `packageName`, `enforcementSummary`, `latencyMs`) — never screenshots, frames, URLs, or personal search text.
- Banking, UPI, wallet, authenticator, and System UI apps are excluded by both explicit package list and token heuristics.
