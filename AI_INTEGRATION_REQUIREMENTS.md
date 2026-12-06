# Smaranam AI Integration — Non-Negotiable Requirements

Migration baseline: original Smaranam repository main at commit `f27531adf5f5f16add358dbed5035b30c4498c42`. Migrated into this repository's `main` branch with the requested application ID.

This repository must remain the original Smaranam application. The goal is
the original app plus a correctly integrated AI layer, not a replacement app.

## Preserve the original application
- Keep the original Smaranam UI, navigation, themes, scripture cards, devotional
  identity, settings, protection engine, blocklists, services, YouTube integration,
  subscription synchronization, schedules, and existing working behavior.
- Do not introduce a separate AI dashboard, new top-level AI tab, or a replacement
  app shell.
- If AI controls are needed, place a small optional section inside the existing
  Settings screen.
- Keep applicationId exactly "com.aistudio.aicontentguard.qvzmxr".

## AI privacy and architecture
- AI inference must run locally on the device and work offline.
- Never upload screenshots, video frames, OCR text, accessibility-node content,
  browsing activity, or personal content to Gemini, Firebase, or another cloud AI.
- Gemini is the development assistant, not a remote content-inspection service.
- The AI module must not request, own, or independently control Android
  Accessibility permissions. Keep Android permission and capture ownership in the
  existing Smaranam services.
- Analyze ephemeral in-memory data only; do not save screenshots or frames.
- Do not add Firebase AI Logic or cloud dependencies unless the owner explicitly
  confirms the Firebase project configuration and changes the privacy requirement.
- Never embed API keys, credentials, or private tokens in the APK.

## AI verdict contract
- The classifier's external result must be exactly one of: "safe", "unsafe",
  or "uncertain".
- The existing Smaranam protection engine remains the authority for enforcement.
- "unsafe" must invoke the existing protection/blocking path.
- "uncertain" must follow the existing strict protection policy; missing or failed
  models must never be falsely reported as "safe".
- Keep text/domain protection working independently if visual AI is unavailable.

## Detection policy
- Detect explicit nudity, pornography, sexual activity, sexualized animation,
  kissing, romantic/intimate scenes, suggestive poses, thumbnails, and video frames.
- Detect obfuscated words, Unicode lookalikes, spacing/punctuation tricks, and
  supported multilingual variants.
- Real photographic human-anatomy/nudity imagery is not exempt merely because a
  search is described as educational or medical. Only drawn educational diagrams
  are eligible for the requested educational exception.
- Preserve the devotional exception for genuine sacred/devotional artwork, deities,
  temples, scriptures, and devotional videos. A devotional keyword must never
  override unmistakably explicit pornography or explicit sexual content.
- Keep approved devotional/educational YouTube access and existing channel controls
  working.

## Performance and implementation discipline
- Prefer the existing bundled, quantized on-device models and inference pipeline.
- Keep total bundled ML model assets under 15 MB unless the owner approves otherwise.
- Lazy-load expensive stages, reuse buffers, skip unchanged frames, release idle
  models, and avoid unnecessary background capture or inference.
- Do not duplicate the existing protection engine or add a second competing
  enforcement architecture.
- Add focused tests for explicit content, kissing/intimacy, obfuscation, multilingual
  text, devotional exceptions, real-vs-drawn anatomy, uncertain results, model
  failure, and preservation of existing Smaranam behavior.
- Before changing architecture or UI, inspect the original implementation and explain
  the exact files and behavior that would change.
