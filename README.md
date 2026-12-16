# Krishna Smaranam

A lightweight Android focus-session blocker with devotional visual design, app allowlists, website rules and optional YouTube Study Mode.

## Product direction

- Keep the devotional artwork, visual identity, colors and polished transitions.
- Keep focus sessions, saved schedules, app allowlist profiles, website exceptions and reliable session recovery.
- Force SafeSearch on in the native Google app and supported browser search engines. Do not apply SafeSearch rules to YouTube.
- Keep YouTube Study Mode, approved channels and subscription retrieval. YouTube remains unrestricted whenever Study Mode is off.
- Keep blocking deterministic, understandable, privacy-preserving and lightweight.
- Remove the Companion/chatbot, agentic OS, voice assistant, memory and behavioral-learning systems.
- Remove AI-driven visual/semantic scanning, cloud/local AI runtimes and automatic threat research from this app.
- Remove daily verse retrieval, daily sadhana checklists, devotional feeds/recommendations and daily-offering workflows from the home experience.
- Keep setup limited to Accessibility Service, Device Administrator and Notification Access. Other Android platform capabilities are used only where technically necessary and should not become extra setup prompts.
- Preserve the existing application ID and user data compatibility.

## Scope boundary

Universal on-device AI research belongs in the separate [Smaranam](https://github.com/shakaratmakshaktimusic-droid/Smaranam) project. It is not part of Krishna Smaranam.

## Development

Build and test with the repository's Android Gradle wrapper and GitHub Actions workflow. Physical-device testing is required for AccessibilityService enforcement, scheduled sessions, reboot recovery, allowlist editing and YouTube Study Mode.
