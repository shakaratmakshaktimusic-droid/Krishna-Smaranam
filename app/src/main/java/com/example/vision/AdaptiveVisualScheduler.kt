package com.example.vision

import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin adaptive scheduling, package targeting, perceptual dHash static-frame skipping,
 * and blank/FLAG_SECURE frame detection for low-power on-device visual recognition.
 */
object AdaptiveVisualScheduler {

    const val CALM_WEB_INTERVAL_MS = 1_800L
    const val CALM_VIDEO_INTERVAL_MS = 2_400L // Used for static-lecture backoff on motionless video frames
    const val ACTIVE_VIDEO_ACCESSIBILITY_INTERVAL_MS = 1_050L // Continuous active mid-video cadence (2.3x faster)
    const val ACTIVE_VIDEO_MEDIA_PROJECTION_INTERVAL_MS = 600L // High-speed mid-video cadence with MediaProjection
    const val TRANSITION_ACCESSIBILITY_INTERVAL_MS = 1_020L
    const val TRANSITION_MEDIA_PROJECTION_INTERVAL_MS = 320L
    const val BURST_ACCESSIBILITY_INTERVAL_MS = 1_050L
    const val BURST_MEDIA_PROJECTION_INTERVAL_MS = 400L
    const val DELAYED_IMAGE_LOAD_RECHECK_MS = 1_100L
    const val DELAYED_IMAGE_LOAD_PROJECTION_RECHECK_MS = 450L
    const val STATIC_DHASH_THRESHOLD = 4
    const val IDLE_UNLOAD_MS = 90_000L

    private const val GOOGLE_APP_PACKAGE = "com.google.android.googlequicksearchbox"

    private val ALWAYS_SKIP_PACKAGES = setOf(
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.contacts",
        "com.google.android.contacts",
        "com.android.deskclock",
        "com.google.android.deskclock",
        "com.android.calculator2",
        "com.google.android.calculator",
        "com.google.android.inputmethod.latin",
        "com.samsung.android.honeyboard",
        "com.microsoft.swiftkey",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller"
    )

    val TELEGRAM_FAMILY_PACKAGES = setOf(
        "org.telegram.messenger",
        "org.telegram.messenger.web",
        "org.telegram.plus",
        "org.thunderdog.challegram", // Telegram X
        "tw.nekomimi.nekogram",
        "com.radolyn.ayugram",
        "uz.unnarsx.cherrygram",
        "org.vidogram.messenger",
        "ir.ilmili.telegraph",
        "nekox.messenger"
    )

    val CLOUD_MEDIA_SHARING_PACKAGES = setOf(
        "com.dubox.drive", // TeraBox official Play Store package ID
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
        "video.player.videoplayer", // XPlayer
        "com.inshot.videoplayer"
    )

    private val VIDEO_SOCIAL_IMAGE_PACKAGES = setOf(
        GOOGLE_APP_PACKAGE,
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.reddit.frontpage",
        "com.twitter.android",
        "com.facebook.katana",
        "com.facebook.lite",
        "com.snapchat.android",
        "com.pinterest",
        "com.discord",
        "com.mxtech.videoplayer.ad",
        "com.mxtech.videoplayer.pro",
        "org.videolan.vlc",
        "com.tumblr",
        "tv.twitch.android.app",
        "com.vimeo.android.videoapp",
        "com.dailymotion.dailymotion",
        "com.vkontakte.android",
        "com.quora.android",
        "com.google.android.apps.photos",
        "com.sec.android.gallery3d",
        "com.miui.gallery",
        "com.oneplus.gallery"
    ) + TELEGRAM_FAMILY_PACKAGES + CLOUD_MEDIA_SHARING_PACKAGES

    private val VIDEO_PLAYBACK_PACKAGES = setOf(
        "com.instagram.android",
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.mxtech.videoplayer.ad",
        "com.mxtech.videoplayer.pro",
        "org.videolan.vlc",
        "tv.twitch.android.app",
        "com.vimeo.android.videoapp",
        "com.dailymotion.dailymotion",
        "com.playit.videoplayer",
        "com.playit.videoplayer.lite",
        "video.player.videoplayer",
        "com.inshot.videoplayer"
    )

    fun isTelegramFamilyPackage(packageName: String): Boolean {
        if (packageName in TELEGRAM_FAMILY_PACKAGES) return true
        val lower = packageName.lowercase()
        return lower.contains("telegram") ||
            lower.contains("challegram") ||
            lower.contains("nekogram") ||
            lower.contains("ayugram") ||
            lower.contains("cherrygram") ||
            lower.contains("vidogram")
    }

    fun isCloudMediaSharingPackage(packageName: String): Boolean {
        if (packageName in CLOUD_MEDIA_SHARING_PACKAGES) return true
        val lower = packageName.lowercase()
        return lower.contains("terabox") ||
            lower.contains("dubox") ||
            lower.contains("diskwala") ||
            lower.contains("pikpak") ||
            lower.contains("mdisk") ||
            lower.contains("pdisk") ||
            lower.contains("playit") ||
            lower.contains("xplayer")
    }

    fun isTargetPackage(
        packageName: String,
        isKnownBrowser: Boolean,
        isYouTubeClient: Boolean,
        ownPackageName: String,
        dynamicExemptPackages: Set<String> = emptySet()
    ): Boolean {
        if (packageName.isBlank()) return false
        if (packageName == ownPackageName) return false
        if (packageName in ALWAYS_SKIP_PACKAGES) return false
        if (packageName in dynamicExemptPackages) return false
        if (packageName.contains("launcher", ignoreCase = true) && !isKnownBrowser) return false
        if (packageName.contains("inputmethod", ignoreCase = true)) return false
        if (packageName.contains("keyboard", ignoreCase = true)) return false

        if (isKnownBrowser || isYouTubeClient) return true
        if (packageName == GOOGLE_APP_PACKAGE) return true
        if (packageName in VIDEO_SOCIAL_IMAGE_PACKAGES) return true
        if (isTelegramFamilyPackage(packageName) || isCloudMediaSharingPackage(packageName)) return true

        val lower = packageName.lowercase()
        return lower.contains("browser") ||
            lower.contains("webview") ||
            lower.contains("videoplayer") ||
            lower.contains("media.player") ||
            lower.contains("anime") ||
            lower.contains("manga") ||
            lower.contains("reels") ||
            lower.contains("shorts")
    }

    private val BROWSER_VIDEO_URL_MARKERS = listOf(
        "youtube.com/watch",
        "m.youtube.com/watch",
        "youtu.be/",
        "youtube.com/shorts",
        "youtube.com/live",
        "vimeo.com/",
        "dailymotion.com/video",
        "twitch.tv/",
        "instagram.com/reel",
        "tiktok.com/",
        "facebook.com/watch",
        "facebook.com/reel",
        "x.com/i/status",
        "reddit.com/r/",
        "terabox.com",
        "teraboxapp.com",
        "1024tera.com",
        "1024terabox.com",
        "4funbox.com",
        "mirrobox.com",
        "nephobox.com",
        "momerybox.com",
        "tibibox.com",
        "freeterabox.com",
        "terasharelink.com",
        "diskwala.com",
        "mdisk.me",
        "pdisk.me",
        "playit.app",
        "mypikpak.com",
        "t.me/"
    )

    private val BROWSER_VIDEO_CONTROL_MARKERS = listOf(
        "enter full screen",
        "exit full screen",
        "full screen",
        "pause video",
        "play video",
        "seek slider",
        "video player",
        "mute audio",
        "unmute audio",
        "playback speed",
        "captions",
        "picture in picture",
        "save to terabox",
        "watch video",
        "save to gallery"
    )

    private val DURATION_TIMESTAMP_REGEX = Regex("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b")

    fun isVideoPlaybackLikely(
        packageName: String,
        isYouTubeClient: Boolean,
        isYouTubeWatchOrShorts: Boolean,
        rawUrl: String? = null,
        visibleSnippets: List<String> = emptyList()
    ): Boolean {
        if (isYouTubeClient) return isYouTubeWatchOrShorts
        if (packageName in VIDEO_PLAYBACK_PACKAGES) return true
        val lowerPkg = packageName.lowercase()
        if (lowerPkg.contains("videoplayer") || lowerPkg.contains("reels") || lowerPkg.contains("shorts")) {
            return true
        }
        val lowerUrl = rawUrl?.lowercase().orEmpty()
        if (lowerUrl.isNotEmpty() && BROWSER_VIDEO_URL_MARKERS.any { lowerUrl.contains(it) }) {
            return true
        }
        val isTelegramOrCloud = isTelegramFamilyPackage(packageName) || isCloudMediaSharingPackage(packageName)
        if (visibleSnippets.isNotEmpty()) {
            var playerCueHits = 0
            var hasTimestamp = false
            var hasMediaControl = false
            for (s in visibleSnippets.take(24)) {
                val ls = s.lowercase()
                if (BROWSER_VIDEO_CONTROL_MARKERS.any { ls.contains(it) }) {
                    playerCueHits++
                    hasMediaControl = true
                    if (playerCueHits >= 2 || ls == "pause video" || ls == "play video" || ls == "video player") {
                        return true
                    }
                }
                if (isTelegramOrCloud) {
                    if (DURATION_TIMESTAMP_REGEX.containsMatchIn(ls)) hasTimestamp = true
                    if (ls == "mute" || ls == "unmute" || ls == "pause" || ls == "play" ||
                        ls == "hd" || ls == "1080p" || ls == "720p" || ls == "1.0x" ||
                        ls.contains("speed") || ls.contains("fullscreen") || ls.contains("download")
                    ) {
                        hasMediaControl = true
                    }
                    if (hasTimestamp && hasMediaControl) return true
                }
            }
        }
        return false
    }

    /**
     * Enables overlapping multi-scale tile/quadrant scanning for dense thumbnail grids
     * (Google App Images/Discover, browsers, Pinterest, Reddit, Telegram channels/albums,
     * TeraBox folders, Discord) where explicit thumbnails may occupy only a small window
     * or render on custom Canvas/TextureView UIs without Accessibility ImageView bounds.
     */
    fun shouldScanQuadrants(
        packageName: String,
        isKnownBrowser: Boolean
    ): Boolean {
        if (packageName == GOOGLE_APP_PACKAGE) return true
        if (isKnownBrowser) return true
        if (isTelegramFamilyPackage(packageName) || isCloudMediaSharingPackage(packageName)) return true
        return packageName == "com.pinterest" ||
            packageName == "com.reddit.frontpage" ||
            packageName == "com.tumblr" ||
            packageName == "com.twitter.android" ||
            packageName == "com.instagram.android" ||
            packageName == "com.discord"
    }

    fun requiredIntervalMs(
        isBurstEscalated: Boolean,
        isMediaProjectionActive: Boolean,
        isVideoPlaybackLikely: Boolean,
        isScreenTransitionOrScroll: Boolean = false,
        isStaticVideoBackoff: Boolean = false
    ): Long {
        return when {
            isBurstEscalated && isMediaProjectionActive -> BURST_MEDIA_PROJECTION_INTERVAL_MS
            isBurstEscalated -> BURST_ACCESSIBILITY_INTERVAL_MS
            isScreenTransitionOrScroll && isMediaProjectionActive -> TRANSITION_MEDIA_PROJECTION_INTERVAL_MS
            isScreenTransitionOrScroll -> TRANSITION_ACCESSIBILITY_INTERVAL_MS
            isVideoPlaybackLikely && isStaticVideoBackoff -> CALM_VIDEO_INTERVAL_MS
            isVideoPlaybackLikely && isMediaProjectionActive -> ACTIVE_VIDEO_MEDIA_PROJECTION_INTERVAL_MS
            isVideoPlaybackLikely -> ACTIVE_VIDEO_ACCESSIBILITY_INTERVAL_MS
            else -> CALM_WEB_INTERVAL_MS
        }
    }

    fun shouldCaptureNow(
        nowElapsedMs: Long,
        lastCaptureElapsedMs: Long,
        isInteractive: Boolean,
        isBurstEscalated: Boolean,
        isMediaProjectionActive: Boolean,
        isVideoPlaybackLikely: Boolean,
        isScreenTransitionOrScroll: Boolean = false,
        isStaticVideoBackoff: Boolean = false
    ): Boolean {
        if (!isInteractive) return false
        if (lastCaptureElapsedMs <= 0L) return true
        val minInterval = requiredIntervalMs(
            isBurstEscalated = isBurstEscalated,
            isMediaProjectionActive = isMediaProjectionActive,
            isVideoPlaybackLikely = isVideoPlaybackLikely,
            isScreenTransitionOrScroll = isScreenTransitionOrScroll,
            isStaticVideoBackoff = isStaticVideoBackoff
        )
        return (nowElapsedMs - lastCaptureElapsedMs) >= minInterval
    }

    /**
     * Computes a fast 64-bit difference hash (dHash) over a 9x8 luminance grid sampled from ARGB pixels.
     * Sub-millisecond on JVM/Android with zero heap allocations beyond the 72-element local array.
     */
    fun computeDHash64(argbPixels: IntArray, width: Int, height: Int): Long {
        if (width < 9 || height < 8 || argbPixels.size < width * height) return 0L
        val luma = IntArray(9 * 8)
        for (row in 0 until 8) {
            val sy = ((row + 0.5f) * height / 8f).toInt().coerceIn(0, height - 1)
            val rowOffset = sy * width
            for (col in 0 until 9) {
                val sx = ((col + 0.5f) * width / 9f).toInt().coerceIn(0, width - 1)
                val px = argbPixels[rowOffset + sx]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                luma[row * 9 + col] = (r * 77 + g * 150 + b * 29) ushr 8
            }
        }
        var hash = 0L
        var bitIndex = 0
        for (row in 0 until 8) {
            val base = row * 9
            for (col in 0 until 8) {
                if (luma[base + col] > luma[base + col + 1]) {
                    hash = hash or (1L shl bitIndex)
                }
                bitIndex++
            }
        }
        return hash
    }

    fun hammingDistance(a: Long, b: Long): Int {
        return java.lang.Long.bitCount(a xor b)
    }

    fun isStaticFrame(previousHash: Long, currentHash: Long, hasPreviousHash: Boolean): Boolean {
        if (!hasPreviousHash) return false
        return hammingDistance(previousHash, currentHash) <= STATIC_DHASH_THRESHOLD
    }

    /**
     * Detects uniform blank or black frames returned by Android when an app uses FLAG_SECURE
     * or Widevine DRM (e.g., Netflix, Prime Video, Disney+, banking apps).
     */
    fun isBlankOrSecureFrame(argbPixels: IntArray, width: Int, height: Int): Boolean {
        if (width <= 0 || height <= 0 || argbPixels.size < width * height) return true
        val stepX = max(1, width / 16)
        val stepY = max(1, height / 16)

        var minLuma = 255
        var maxLuma = 0
        var sumLuma = 0L
        var count = 0

        var y = 0
        while (y < height) {
            val rowOffset = y * width
            var x = 0
            while (x < width) {
                val px = argbPixels[rowOffset + x]
                val r = (px ushr 16) and 0xFF
                val g = (px ushr 8) and 0xFF
                val b = px and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) ushr 8
                minLuma = min(minLuma, luma)
                maxLuma = max(maxLuma, luma)
                sumLuma += luma
                count++
                x += stepX
            }
            y += stepY
        }

        if (count == 0) return true
        val avgLuma = sumLuma / count
        val dynamicRange = maxLuma - minLuma
        // Completely black/dark DRM surface or solid uniform color canvas
        return (avgLuma <= 8 && dynamicRange <= 10) || dynamicRange <= 4
    }
}
