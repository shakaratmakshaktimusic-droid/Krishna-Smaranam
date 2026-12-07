package com.example.semantic

/**
 * 100% offline foreground-surface context classifier.
 *
 * Understands WHERE the user currently is (AI/developer workspace, email/notes/docs,
 * messaging/cloud-media app like Telegram or TeraBox, video/social platform, or web browser)
 * AND whether visible text is meta-discussion about safety/blocking/models rather than
 * adult media consumption.
 *
 * This prevents false-positive blocks when the user is typing bug reports, discussing
 * content filters, coding, or asking about AI models in AI Studio, ChatGPT, Claude,
 * GitHub, Notes, or chat apps, while strengthening protection on media-sharing surfaces
 * like Telegram and TeraBox.
 */
object SurfaceContextClassifier {

    enum class SurfaceType {
        /** AI Studio, ChatGPT, Claude, Gemini, GitHub, Docs, Gmail, Notes, Wikipedia, IDEs */
        PRODUCTIVITY_AI_DEV_WORKSPACE,
        /** Telegram variants, TeraBox, DiskWala, PlayIt, MEGA, PikPak, Discord, WhatsApp */
        MESSAGING_OR_CLOUD_MEDIA_APP,
        /** YouTube, Instagram, Reddit, X/Twitter, Pinterest, TikTok, Vimeo, Dailymotion */
        VIDEO_OR_SOCIAL_MEDIA,
        /** Chrome, Brave, Firefox, Edge, Opera, Samsung Internet, Google App */
        SEARCH_OR_WEB_BROWSING,
        /** Any other native Android app */
        GENERAL_APP
    }

    data class SurfaceClassification(
        val surfaceType: SurfaceType,
        val isMetaSafetyOrTechDiscussion: Boolean,
        val suppressTextOnlyAutoBlock: Boolean
    )

    private val PRODUCTIVITY_AI_DEV_HOSTS = setOf(
        "aistudio.google.com",
        "makersuite.google.com",
        "chatgpt.com",
        "chat.openai.com",
        "platform.openai.com",
        "claude.ai",
        "gemini.google.com",
        "perplexity.ai",
        "copilot.microsoft.com",
        "poe.com",
        "github.com",
        "gist.github.com",
        "gitlab.com",
        "stackoverflow.com",
        "stackexchange.com",
        "developer.android.com",
        "kotlinlang.org",
        "docs.google.com",
        "drive.google.com",
        "mail.google.com",
        "outlook.live.com",
        "outlook.office.com",
        "notion.so",
        "huggingface.co",
        "kaggle.com",
        "arxiv.org",
        "wikipedia.org",
        "en.wikipedia.org",
        "hi.wikipedia.org",
        "scholar.google.com",
        "colab.research.google.com",
        "firebase.google.com",
        "console.cloud.google.com",
        "console.firebase.google.com",
        "play.google.com"
    )

    private val PRODUCTIVITY_AI_DEV_PACKAGES = setOf(
        "com.openai.chatgpt",
        "com.anthropic.claude",
        "com.google.android.apps.bard",
        "ai.perplexity.app.android",
        "com.microsoft.copilot",
        "com.github.android",
        "com.google.android.gm",
        "com.microsoft.office.outlook",
        "com.google.android.apps.docs",
        "com.google.android.apps.docs.editors.docs",
        "com.google.android.apps.docs.editors.sheets",
        "com.google.android.apps.docs.editors.slides",
        "com.google.android.keep",
        "com.samsung.android.app.notes",
        "com.miui.notes",
        "com.oneplus.note",
        "com.vivo.notes",
        "com.bbk.notes",
        "notion.id",
        "md.obsidian",
        "com.google.android.apps.classroom",
        "org.wikipedia"
    )

    private val MESSAGING_AND_CLOUD_MEDIA_PACKAGES = setOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.telegram.plus",
        "org.thunderdog.challegram",
        "tw.nekomimi.nekogram",
        "com.radolyn.ayugram",
        "uz.unnarsx.cherrygram",
        "org.vidogram.messenger",
        "ir.ilmili.telegraph",
        "nekox.messenger",
        "com.dubox.drive",
        "com.terabox.app",
        "com.terabox.lite",
        "com.flextech.terabox",
        "com.diskwala.app",
        "com.diskwala.cloud",
        "com.playit.videoplayer",
        "com.playit.videoplayer.lite",
        "mega.privacy.android.app",
        "com.mediafire.android",
        "com.pikpak.cloud",
        "com.ucturbo",
        "com.uc.disk",
        "video.player.videoplayer",
        "com.inshot.videoplayer",
        "com.discord",
        "com.whatsapp",
        "com.whatsapp.w4b"
    )

    private val VIDEO_OR_SOCIAL_PACKAGES = setOf(
        "com.google.android.youtube",
        "com.instagram.android",
        "com.reddit.frontpage",
        "com.twitter.android",
        "com.pinterest",
        "com.facebook.katana",
        "com.facebook.lite",
        "com.snapchat.android",
        "com.tumblr",
        "tv.twitch.android.app",
        "com.vimeo.android.videoapp",
        "com.dailymotion.dailymotion",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill"
    )

    /**
     * Phrases that clearly signal the user is discussing, testing, reporting, or researching
     * content-blocking software, AI safety models, or app bugs — NOT consuming adult media.
     */
    private val META_SAFETY_OR_TECH_CUES = listOf(
        "does not block",
        "doesn't block",
        "did not block",
        "didn't block",
        "not blocking",
        "blocking everything",
        "blocked it",
        "blocked and closed",
        "blocked that",
        "why did it block",
        "make it work",
        "will it work",
        "so will it work",
        "visual shield",
        "on-device visual",
        "content filter",
        "adult filter",
        "porn blocker",
        "blocker app",
        "content blocker",
        "false positive",
        "overblocking",
        "censor detection",
        "anime censor",
        "nudenet",
        "embeddinggemma",
        "nsfw classifier",
        "nsfw model",
        "nsfw detection",
        "image model",
        "text and image model",
        "ai studio",
        "aistudio",
        "chatgpt suggested",
        "one bug that i noticed",
        "in a small window",
        "small window right now",
        "checking image safety",
        "gaudiya vaishnava",
        "premananda maharaj",
        "premanand maharaj",
        "sadhu who is telling",
        "improvement is required in video blocking",
        "not able to identify",
        "sent you these messages"
    )

    private val META_TECH_SUPPORTING_TOKENS = listOf(
        "blocker", "blocking", "blocked", "filter", "filtering", "shield",
        "detection", "detector", "classifier", "model", "models", "nudenet",
        "tflite", "litert", "onnx", "bug", "glitch", "flicker", "screenshot",
        "aistudio", "chatgpt", "claude", "gemini", "github", "kotlin", "android",
        "false positive", "overblocking", "recognize", "recognizing", "understanding"
    )

    fun isProductivityAiOrDevHost(host: String?): Boolean {
        val clean = host?.trim()?.lowercase()?.removePrefix("www.") ?: return false
        if (clean.isEmpty()) return false
        if (clean in PRODUCTIVITY_AI_DEV_HOSTS) return true
        return PRODUCTIVITY_AI_DEV_HOSTS.any { clean.endsWith(".$it") }
    }

    fun isProductivityAiOrDevPackage(packageName: String?): Boolean {
        val clean = packageName?.trim()?.lowercase() ?: return false
        if (clean.isEmpty()) return false
        if (clean in PRODUCTIVITY_AI_DEV_PACKAGES) return true
        return clean.contains("aistudio") ||
            clean.contains("chatgpt") ||
            clean.contains("claude") ||
            clean.contains("obsidian") ||
            clean.contains("notion") ||
            clean.contains("android.keep")
    }

    fun isMessagingOrCloudMediaPackage(packageName: String?): Boolean {
        val clean = packageName?.trim()?.lowercase() ?: return false
        if (clean.isEmpty()) return false
        if (clean in MESSAGING_AND_CLOUD_MEDIA_PACKAGES) return true
        return clean.contains("telegram") ||
            clean.contains("challegram") ||
            clean.contains("nekogram") ||
            clean.contains("ayugram") ||
            clean.contains("cherrygram") ||
            clean.contains("terabox") ||
            clean.contains("dubox") ||
            clean.contains("diskwala") ||
            clean.contains("pikpak") ||
            clean.contains("playit") ||
            clean.contains("xplayer")
    }

    /**
     * Detects whether [text] is meta-discussion about content blocking, software testing,
     * bug reporting, or AI safety models (e.g. "apps like telegram and terabox where they
     * share adult content explicitly — will it work? make it work" or "NudeNet 320n").
     */
    fun isMetaSafetyOrTechDiscussionText(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.lowercase()
        if (META_SAFETY_OR_TECH_CUES.any { lower.contains(it) }) {
            return true
        }
        var techHits = 0
        for (tok in META_TECH_SUPPORTING_TOKENS) {
            if (lower.contains(tok)) {
                techHits++
                if (techHits >= 2) return true
            }
        }
        return false
    }

    fun classify(
        packageName: String,
        host: String? = null,
        rawUrl: String? = null,
        visibleSnippets: List<String> = emptyList(),
        isKnownBrowser: Boolean = false
    ): SurfaceClassification {
        val lowerUrl = rawUrl?.lowercase().orEmpty()
        val isWorkspaceHost = isProductivityAiOrDevHost(host) ||
            lowerUrl.contains("aistudio.google.com") ||
            lowerUrl.contains("chatgpt.com") ||
            lowerUrl.contains("claude.ai") ||
            lowerUrl.contains("gemini.google.com") ||
            lowerUrl.contains("github.com") ||
            lowerUrl.contains("stackoverflow.com") ||
            lowerUrl.contains("huggingface.co")
        val isWorkspacePkg = isProductivityAiOrDevPackage(packageName)

        // Check snippets for AI Studio / ChatGPT / dev workspace UI headers even if URL bar is hidden
        val joinedSample = visibleSnippets.take(14).joinToString(" ")
        val lowerSample = joinedSample.lowercase()
        val looksLikeAiWorkspaceUi = lowerSample.contains("google ai studio") ||
            lowerSample.contains("aistudio.google.com") ||
            lowerSample.contains("chatgpt") && (lowerSample.contains("ask anything") || lowerSample.contains("message chatgpt"))

        val surfaceType = when {
            isWorkspaceHost || isWorkspacePkg || looksLikeAiWorkspaceUi -> SurfaceType.PRODUCTIVITY_AI_DEV_WORKSPACE
            isMessagingOrCloudMediaPackage(packageName) -> SurfaceType.MESSAGING_OR_CLOUD_MEDIA_APP
            packageName in VIDEO_OR_SOCIAL_PACKAGES -> SurfaceType.VIDEO_OR_SOCIAL_MEDIA
            isKnownBrowser || packageName == "com.google.android.googlequicksearchbox" -> SurfaceType.SEARCH_OR_WEB_BROWSING
            else -> SurfaceType.GENERAL_APP
        }

        val isMetaDiscussion = surfaceType == SurfaceType.PRODUCTIVITY_AI_DEV_WORKSPACE ||
            isMetaSafetyOrTechDiscussionText(joinedSample)

        val suppressTextOnlyAutoBlock = surfaceType == SurfaceType.PRODUCTIVITY_AI_DEV_WORKSPACE ||
            (isMetaDiscussion && surfaceType != SurfaceType.VIDEO_OR_SOCIAL_MEDIA)

        return SurfaceClassification(
            surfaceType = surfaceType,
            isMetaSafetyOrTechDiscussion = isMetaDiscussion,
            suppressTextOnlyAutoBlock = suppressTextOnlyAutoBlock
        )
    }
}
