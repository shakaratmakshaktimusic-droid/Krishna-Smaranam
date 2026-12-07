# Local AI Content Protection: Architecture Audit

**Status:** Investigation baseline; no production behavior changed by this audit.
**Branch:** `fix/unified-local-ai-protection`
**Audited base:** `main` at `d576cc94ce14d490b91161f4215d206b8bb7ec4a`

## Executive finding

The current app does not have one local-AI-owned content decision pipeline. It has several independently maintained classifiers and policy engines, with Android Accessibility and screenshot capture supplying incomplete, changing observations. The separate components are not automatically equivalent to a single continuously learning AI. Their decisions, caches, timeouts, and fallbacks can diverge.

The correct target is one versioned local content-understanding and decision interface, with modality-specific perception modules behind it and a separate deterministic Android enforcement adapter. Personal preferences (for example, YouTube approved-channel mode) remain policy inputs, not learned facts.

## Confirmed architecture in the audited source

- `InAppAdultFilterEngine`: Unicode/obfuscation lexical matching and dynamic token/phrase hashes.
- `UnknownSiteClassifier`: independent URL/host and visible-snippet heuristics; called from `FreedomAccessibilityService` when the primary website decision allows.
- `SemanticIntentEngine`: a separate text-intent path used by the service and pre-load inspector.
- `YouTubeStudyEngine`: channel attribution, client compatibility, screen-mode and playback policy; not the same thing as content classification.
- `OnDeviceVisualClassifier`: LiteRT image/frame inference and visual fingerprint caching.
- `VisualContentDecisionEngine` and `VisualSemanticEngine`: separate visual policy and text/vision fusion layers.
- `PreLoadContentInspector`: separately combines lexical, semantic, movie/OTT policy and optional online metadata/thumbnail retrieval before search/video opening.
- `FreedomAccessibilityService`: observes Accessibility events, scans windows, invokes the separate engines and performs enforcement.

## Concrete fragility points to investigate and resolve

### 1. Visual uncertainty is represented inconsistently

In `VisualContentDecisionEngine.evaluateAnalysisResult`, unavailable or secure/blank visual input without an explicit text cue returns:
- verdict = `UNCERTAIN`
- decision = `VisualDecision.Allow`
- `failProtectiveActive = true`

The service later branches on the effective verdict, not merely the decision subtype. For `UNCERTAIN`, it dismisses any transient inspection veil and retries image-search previews only a bounded number of times (`uncertainStaticRecheckCount < 2`). After those attempts, that branch schedules no further image-preview recheck. This creates a meaningful gap between “not verified safe” and the user-facing enforcement behavior. The fix must not blindly block every DRM/blank frame: it needs a clear, tested protective-pending state and modality-aware fallback.

### 2. Screenshot/Accessibility observations are inherently incomplete

The service throttles content events (110 ms priority / 220 ms other) and schedules trailing rechecks for priority apps. The YouTube inspector infers screen mode and channel identity from Accessibility-visible nodes. App UI changes, lazy loading, virtualized lists, OEM behavior, FLAG_SECURE and missing nodes can make the observation incomplete. AI cannot infer pixels/text that Android does not expose or that capture permissions cannot obtain.

### 3. YouTube is a policy pipeline plus several content pipelines

YouTube has a distinct approved-channel policy, attribution verification, title/query lexical and semantic checks, pre-load thumbnail inspection, in-player visual monitoring, and playback-cut actions. These need one orchestrator and a single auditable verdict contract, while keeping channel approval as an explicit user-selected policy. A missing channel identity must not be silently interpreted as safe; nor should a safe channel automatically make every video safe.

### 4. Optional online enrichment is not a dependable local protection dependency

`PreLoadContentInspector` can retrieve YouTube oEmbed / search preview metadata and thumbnails when networking is allowed. The local decision must remain complete and privacy-preserving without those calls. Network enrichment must be optional evidence only, never a required classifier or hidden source of policy updates.

### 5. “Continuous learning” must not mean uncontrolled self-modification

The app must not rewrite its own blocking policy from unreviewed observations. Learning should be a bounded, versioned process:
- store minimal local feedback/evidence with explicit user controls;
- separate user corrections from raw observations;
- validate proposed changes against a frozen regression corpus;
- check false-positive and false-negative tradeoffs per category and language;
- atomically activate only validated model/policy versions;
- retain rollback and a visible version/audit record;
- never upload screen content, queries, URLs, or user feedback by default.

## Target architecture

1. **Observation adapters:** Accessibility text/metadata, YouTube attribution, browser URL/page evidence, permitted screenshots/thumbnails/video frames. Each observation carries provenance, timestamp, completeness and confidence.
2. **Shared local perception:** one model family / compatible model interfaces for text, image and temporal video evidence. Modality encoders may differ; they must feed a common representation and decision contract.
3. **Unified decision orchestrator:** combines model evidence with explicit user policy. Outputs `SAFE`, `UNSAFE`, or `UNCERTAIN`, confidence, category, evidence provenance, reason code, and whether more evidence is required.
4. **Protective state machine:** distinguishes verified safe, confirmed unsafe, pending inspection, and unavailable observation. Never converts unavailable evidence into a fabricated safe verdict. Uses bounded, battery-aware retries and surface-specific fallback.
5. **Android enforcement adapter:** only this layer performs supported actions (overlay, navigate/close playback, notification, app/window restrictions). It must be idempotent and independent of model internals.
6. **Local learning/update manager:** offline-first, versioned, validated, rollback-capable; no silent network model updates.

## Required test gates before replacing existing protection

- Golden corpus across English, Hindi, Hinglish, obfuscation, idioms, devotional, educational, medical and ordinary safe content.
- Image corpus across explicit, suggestive, kissing, devotional art, clothed scenes, drawings/diagrams, blur, low resolution, crops and mixed-result grids.
- YouTube tests for Home/Search/Subscriptions/Watch/Shorts/Live/Mini-player/PiP, verified/unverified channel attribution, safe and unsafe videos from the same channel, and all supported clients.
- Event-order and race tests: scroll + lazy load + tab switch + window change + capture in flight + service restart + cache invalidation.
- Offline tests: no network, no Firebase configuration, failed metadata fetch, missing/corrupt visual model, FLAG_SECURE and denied screenshot permission.
- Enforcement tests proving an unsafe verdict cannot be downgraded by later uncertain/safe cache paths, and that safe content is not broadly blocked by a neighboring unsafe tile.
- Android instrumentation on actual devices / OEMs; JVM tests alone cannot validate Accessibility timing or playback controls.
- Resource gates on legacy 4 GB RAM Android and current target phone: PSS, peak memory, CPU, thermal throttling, battery, UI jank and inference latency.

## Implementation sequence

1. Freeze and reproduce current failures; add structured, privacy-safe diagnostics and deterministic regression tests.
2. Define shared observation, verdict, policy and enforcement contracts.
3. Implement the unified orchestrator as a shadow evaluator; compare it against existing decisions without changing user-visible blocking.
4. Resolve disagreement cases and test false positives/negatives.
5. Switch one surface at a time (browser text, YouTube text/metadata, image previews, video frames), retaining rollback.
6. Remove duplicated legacy classifiers only after parity and device tests pass.
7. Add validated local learning and signed/versioned model updates after the stable pipeline exists.

## Non-goals / honesty

- This audit does not claim the current from-scratch byte model is capable of content moderation or visual understanding.
- A model cannot remove Android platform limits, inaccessible content, missed events, or OEM-specific behavior by itself.
- A single “AI” label does not guarantee fewer bugs. Reliability comes from a defined contract, complete evidence handling, regression tests, observability, and safe rollback.
- Do not ship a blocking behavior change based only on hosted JVM CI.


## First targeted reliability remediation (branch work)

The first production-path fix addresses the confirmed image-preview uncertainty gap in `FreedomAccessibilityService`:

- Both `SkippedStatic` and unavailable/blank visual results now continue reinspection after the two prompt retries when the surface is an image preview.
- The cadence is 480 ms, then 700 ms, then a steady 2.5 seconds while the same preview remains active.
- The steady cadence avoids the previous “two retries, then abandon” behavior without creating a screenshot busy loop.
- The policy does not change `UNCERTAIN` into `SAFE`, does not cache an uncertain result as safe, and does not claim to bypass Android secure-surface restrictions.
- Added JVM tests for first, second, steady and saturated retry cadence.

This is a targeted mitigation, not a claim that all blocking glitches are fixed. Android instrumentation and device testing are still required to validate event timing, capture availability, battery impact and OEM behavior.
