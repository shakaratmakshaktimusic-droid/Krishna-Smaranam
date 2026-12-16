# Krishna Smaranam

A lightweight Android app for Krishna-smaranam, devotional routines, focus sessions, simple app/website blocking, and explicitly activated YouTube Study Mode.

## Product direction

- Keep the original devotional screens, scripture experience, daily sadhana, schedules, focus sessions, app blocklists, website/domain blocking, and persistence.
- YouTube must remain completely unrestricted during normal use. YouTube enforcement is active only while the user has explicitly enabled YouTube Study Mode.
- Remove AI assistants, conversational/agentic features, AI-based visual and semantic content detection, automatic background research, and AI-driven content enforcement from this app.
- Keep protection deterministic, understandable, privacy-preserving, and lightweight.
- Do not silently add YouTube restrictions outside Study Mode.
- Preserve the existing application ID and user data compatibility.

## Scope boundary

Universal on-device AI research is maintained separately in [Smaranam](https://github.com/shakaratmakshaktimusic-droid/Smaranam). It is not part of Krishna Smaranam.

## Development

Build and test with the repository's Android Gradle wrapper and GitHub Actions workflow. Physical-device testing is required for AccessibilityService enforcement, scheduled sessions, and OEM-specific behavior.
