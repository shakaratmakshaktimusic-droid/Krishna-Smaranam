# DEPRECATED — AI integration is removed from the Krishna Smaranam product scope

This document is retained only as historical engineering context. It is NOT an implementation instruction.

The current product direction is defined in README.md:
- Krishna Smaranam must not ship an AI chatbot, AI companion, agentic Android assistant, AI-based semantic detection, AI-based visual detection, or AI-driven enforcement.
- YouTube must remain unrestricted unless the user explicitly enables YouTube Study Mode.
- Keep simple deterministic app and website blocking, focus sessions, schedules, allowlists, devotional screens, and scripture features.
- Do not add cloud AI, Gemini, Firebase AI, local LLMs, LiteRT visual models, or background AI research to this app.

Universal AI research belongs exclusively in the separate Smaranam repository.

Any removal of legacy AI code must preserve the original app's data compatibility and non-AI features. Remove code in dependency-aware stages, update tests, build the APK, and verify the resulting behavior before declaring the migration complete.
