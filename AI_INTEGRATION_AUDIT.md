# Smaranam AI integration audit — current main

This file is a factual engineering handoff for the next Gemini session. It distinguishes implemented code paths from behavior that still needs validation.

## Canonical project

- Repository: `shakaratmakshaktimusic-droid/Krishna-Smaranam`
- Branch: `main`
- Original source baseline: `shakaratmakshaktimusic-droid/Smaranam` commit `f27531adf5f5f16add358dbed5035b30c4498c42`
- Android application ID: `com.aistudio.aicontentguard.qvzmxr`
- Product: original Smaranam, not the separate AI Content Guard app.

## Confirmed corrections now present on main

1. **Visual target-package gate fixed.** The accessibility service previously passed the foreground package as `ownPackageName` to `AdaptiveVisualScheduler.isTargetPackage`. Since those values were always equal, the scheduler rejected every target and visual inspection never started. It now passes `applicationContext.packageName`.
2. **Three-way verdict contract added.** `VisualVerdict` exposes `SAFE`, `UNSAFE`, and `UNCERTAIN`. Allow, immediate block, borderline escalation, and uncertain block map to those verdicts.
3. **Visual failures now fail closed.** Missing required models, invalid output tensors, blank/protected surfaces, screenshot failures, MediaProjection capture failures, and unsupported screenshot API versions are routed as UNCERTAIN and blocked through Smaranam's existing enforcement path.
4. **Failed model runs no longer poison static-frame deduplication.** A frame fingerprint is cached only after required model stages complete successfully.
5. **Devotional exceptions tightened.** Religious text alone is no longer enough to whitelist an image. The exception requires visual devotional evidence and cannot override the explicit model's unsafe threshold.
6. **Tests added** for the three verdict values and for religious keywords not bypassing a high-confidence explicit visual.

## Existing implementation and model facts

- The original `FreedomAccessibilityService` (the service used by Smaranam) owns visible UI inspection and invokes the on-device visual classifier. The AI classifier does not own Android Accessibility permission.
- Visual inference uses Google AI Edge LiteRT locally; no runtime Gemini/Firebase AI inference or screenshot upload should be introduced.
- Bundled model assets are:
  - `nsfw_explicit_int8.tflite` — upstream AutoML two-label model; upstream dictionary order is `nonnude` then `nude`.
  - `blaze_face_short_range.tflite` — face landmarks used for heuristic face proximity/lip-contact scoring.
  - `scene_context_int8.tflite` — ImageNet-1000 scene classifier with grouped generic classes.
- The three model assets are intended to remain under the repository's 15 MB budget.

## Important remaining gaps — do not claim these are solved yet

1. The two-label nude/nonnude model is not a complete detector for kissing, romance, suggestive poses, sexualized anime, or all explicit content.
2. BlazeFace geometry is a heuristic, not a trained semantic kissing/romance classifier. It needs real-device precision/recall validation and false-positive tests.
3. The ImageNet scene model uses generic classes such as clothing, bedroom objects, religious buildings, and illustrated-book cues. It is not a dedicated devotional-art, anime-sexualization, or suggestive-scene model.
4. The current model combination does not prove that all requested thumbnail grids, every browser, every third-party app, or DRM-protected frames can be inspected. Report unsupported/inaccessible surfaces as UNCERTAIN.
5. The multilingual/obfuscated text engine must be audited against an explicit test matrix: Hindi, Hinglish, transliteration, Unicode lookalikes, inserted punctuation, spacing, symbols, and common misspellings.
6. Devotional protection must be tested with actual Gaudiya Vaishnava artwork and scripture thumbnails, not only synthetic score tests. A devotional keyword must never override high-confidence explicit visual content.
7. Real educational anatomy photographs must not receive an educational exemption. Drawn textbook diagrams may be allowed only when the visual model can distinguish them reliably; otherwise UNCERTAIN.
8. Verify the end-to-end path from pre-open URL/text/thumbnail checks to verdict to the existing block action. Do not add a second blocker, a VPN, a separate dashboard, or a replacement app shell.
9. Validate CPU time, memory, thermal behavior, and battery usage on a real mid-range Android device. Keep deep models lazy and frame sampling adaptive.

## Build/test evidence

The last available CI run on the original source baseline compiled Kotlin and assembled a debug APK successfully, but the unit-test task failed with 3 pre-existing YouTube-related assertions:

- `youtubeStudyMode_nonPipInAppCutActionsForWatchMiniplayerAndShorts`
- `stage4_youtubeLiveStreaming_approvedAllowed_unapprovedAndUnknownBlocked_miniplayerAndTransitions`
- `approvedChannelLithoTitleNormalizationAndMultiCandidateMatching`

The run completed 71 tests with 3 failures. A KSP IntelliJ application NPE appeared in the log but was not the task failure. The latest AI corrections on this branch still require a fresh CI run; do not describe the current revision as build-verified until that happens.

## Required next work

- Run `./gradlew :app:testDebugUnitTest :app:assembleDebug --no-daemon`.
- Fix regressions without weakening original YouTube/Morphe/ReVanced/NewPipe/LibreTube behavior.
- Add real classifier tests with representative, consented test images and a clear confusion matrix.
- Audit the full pipeline and close the remaining gaps above before declaring the planned AI complete.
