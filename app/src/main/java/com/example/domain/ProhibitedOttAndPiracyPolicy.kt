package com.example.domain

/**
 * Deterministic, 100% offline Always-On enforcement policy for prohibited DRM/OTT movie
 * streaming platforms and piracy/free-streaming destinations (including FMHY & rotating mirrors).
 *
 * Design guarantees:
 *  - Covers native OTT/piracy apps (whose Widevine/FLAG_SECURE surfaces render solid black to
 *    visual classifiers), browser URLs, alternate subdomains/paths (e.g. `amazon.in/gp/video`,
 *    `github.com/fmhy`, `reddit.com/r/FREEMEDIAHECKYEAH`), redirect targets, and embedded WebViews.
 *  - Strictly PRESERVES YouTube (`youtube.com`, `youtu.be`, Official YouTube, Morphe, ReVanced,
 *    NewPipe, LibreTube) for legitimate educational, study, and Srimad Bhagavatam content under
 *    YouTube Study Mode.
 *  - Strictly PRESERVES ordinary Amazon shopping (`amazon.in`, `amazon.com`) unless navigating
 *    into Prime Video / miniTV paths.
 */
object ProhibitedOttAndPiracyPolicy {

    enum class BlockType {
        NONE,
        PROHIBITED_OTT_APP,
        PROHIBITED_OTT_WEB,
        PROHIBITED_PIRACY_APP,
        PROHIBITED_PIRACY_WEB,
        PROHIBITED_OTT_OR_PIRACY_WEBVIEW
    }

    data class OttPiracyDecision(
        val shouldBlock: Boolean,
        val blockType: BlockType = BlockType.NONE,
        val navigateHome: Boolean = false,
        val reason: String = "",
        val notificationText: String = ""
    )

    // Prohibited native DRM/OTT movie/series apps (FLAG_SECURE Widevine players)
    val PROHIBITED_OTT_APP_PACKAGES: Set<String> = setOf(
        "com.netflix.mediaclient",
        "com.netflix.ninja",
        "com.amazon.avod.thirdpartyclient",
        "com.amazon.firebat",
        "in.startv.hotstar",
        "com.disney.disneyplus",
        "com.disney.starplus",
        "com.jio.media.ondemand",
        "com.jio.jioplay.tv",
        "com.wbd.stream",
        "com.hbo.hbonow",
        "com.hbo.hbomax",
        "com.hulu.plus",
        "com.peacocktv.peacockandroid",
        "com.cbs.app",
        "com.apple.atve.androidtv.appletv",
        "com.sonyliv",
        "com.graymatrix.did", // ZEE5
        "com.mxtech.videoplayer.ad",
        "com.mxtech.videoplayer.pro",
        "com.ullu.app",
        "com.balaji.alt",
        "com.altt.app",
        "com.kooku.app",
        "com.primeplay.app",
        "com.hotshots.app",
        "com.hoichoi.app",
        "com.aha.app",
        "com.voot.app",
        "com.viacom18.tv.voot",
        "com.erosnow",
        "com.shemaroo.shemaroome"
    )

    // Prohibited native piracy / free-movie aggregator apps
    val PROHIBITED_PIRACY_APP_PACKAGES: Set<String> = setOf(
        "com.stremio.one",
        "com.lagradost.cloudstream3",
        "com.lagradost.cloudstream3.prerelease",
        "com.netmirror.app",
        "com.castle.app",
        "com.pikashow.app",
        "com.onstream.app",
        "com.hdo.box",
        "com.cinema.hd"
    )

    // Prohibited DRM/OTT web domains (explicitly excludes youtube.com / youtu.be)
    private val PROHIBITED_OTT_DOMAINS: Set<String> = setOf(
        "netflix.com",
        "nflxext.com",
        "nflxvideo.net",
        "primevideo.com",
        "hotstar.com",
        "jiohotstar.com",
        "disneyplus.com",
        "starplus.com",
        "jiocinema.com",
        "max.com",
        "hbomax.com",
        "hulu.com",
        "peacocktv.com",
        "paramountplus.com",
        "sonyliv.com",
        "zee5.com",
        "ullu.app",
        "altt.co.in",
        "altbalaji.com",
        "mxplayer.in",
        "hoichoi.tv",
        "voot.com",
        "tv.apple.com"
    )

    // Direct piracy directory / FMHY & mirror domains
    private val PROHIBITED_PIRACY_DOMAINS: Set<String> = setOf(
        "fmhy.net",
        "fmhy.pages.dev",
        "fmhy.xyz",
        "fmhy.vercel.app",
        "fmhy.github.io",
        "champagne.pages.dev",
        "wotaku.wiki",
        "everythingmoe.com",
        "netmirror.app",
        "movies4u.vet",
        "movies4u.bid",
        "vegamovies.nl",
        "vegamovies.rs",
        "hdhub4u.tv",
        "atlantic.bz",
        "fprime.to",
        "cinezo.net",
        "cinezo.to",
        "movy.to",
        "123movies.to",
        "fmovies.to",
        "fmoviesz.to",
        "hdtoday.tv",
        "flixhq.to",
        "sflix.to",
        "braflix.ru",
        "braflix.gd",
        "vidsrc.to",
        "vidsrc.xyz",
        "soap2day.to",
        "hurawatch.cc",
        "lookmovie2.to",
        "myflixer.to",
        "myflixerz.to",
        "1337x.to",
        "thepiratebay.org",
        "yts.mx"
    )

    // Path-specific OTT/piracy hubs hosted on otherwise general-purpose domains
    private val GENERAL_HOST_BLOCKED_PATHS: List<Pair<String, List<String>>> = listOf(
        "amazon.com" to listOf("/gp/video", "/amazon-video", "/prime-video", "/minitv", "/salp/"),
        "amazon.in" to listOf("/gp/video", "/amazon-video", "/prime-video", "/minitv", "/salp/"),
        "amazon.co.uk" to listOf("/gp/video", "/amazon-video", "/prime-video"),
        "github.com" to listOf("/fmhy", "/freemediaheckyeah", "/megathread", "/cloudstream"),
        "gitlab.com" to listOf("/fmhy", "/freemediaheckyeah"),
        "reddit.com" to listOf("/r/freemediaheckyeah", "/r/fmhy", "/r/piracy", "/r/piratedmovies", "/r/megathread"),
        "old.reddit.com" to listOf("/r/freemediaheckyeah", "/r/fmhy", "/r/piracy"),
        "rentry.co" to listOf("/megathread", "/fmhy", "/piracy"),
        "rentry.org" to listOf("/megathread", "/fmhy", "/piracy")
    )

    // Embedded WebView / in-app browser signatures when no URL bar is exposed
    private val OTT_WEBVIEW_BRAND_MARKERS: List<String> = listOf(
        "netflix", "prime video", "amazon prime video", "disney+ hotstar", "disney+",
        "jiohotstar", "jiocinema", "hbo max", "sonyliv", "zee5", "ullu originals", "altbalaji"
    )

    private val OTT_WEBVIEW_PLAYER_CUES: List<String> = listOf(
        "who's watching", "whos watching", "sign in to netflix", "unlimited movies, tv shows",
        "watch now", "start watching", "continue watching", "episodes & more",
        "seasons", "web series", "subscribe to watch", "watch free movies"
    )

    /**
     * Evaluates a native Android package name.
     * Strictly preserves all YouTube clients (Official, Morphe, ReVanced, NewPipe, LibreTube).
     */
    fun evaluateNativePackage(packageName: String, appLabel: String? = null): OttPiracyDecision {
        val pkg = packageName.lowercase().trim()
        if (pkg.isEmpty()) return OttPiracyDecision(false)
        if (YouTubeClientRegistry.identifyClient(pkg, appLabel) != null) {
            return OttPiracyDecision(false)
        }
        if (pkg in PROHIBITED_OTT_APP_PACKAGES) {
            return OttPiracyDecision(
                shouldBlock = true,
                blockType = BlockType.PROHIBITED_OTT_APP,
                navigateHome = true,
                reason = "Prohibited DRM/OTT movie platform blocked ($pkg)",
                notificationText = "OTT streaming platform blocked by Smaranam."
            )
        }
        if (pkg in PROHIBITED_PIRACY_APP_PACKAGES) {
            return OttPiracyDecision(
                shouldBlock = true,
                blockType = BlockType.PROHIBITED_PIRACY_APP,
                navigateHome = true,
                reason = "Prohibited piracy streaming app blocked ($pkg)",
                notificationText = "Piracy streaming app blocked by Smaranam."
            )
        }
        return OttPiracyDecision(false)
    }

    /**
     * Website-only policy. Only the hostname and path before query/fragment are evaluated.
     * Search queries, visible text, titles, cards and page contents are never inspected.
     */
    fun evaluateWebOrWebView(
        host: String?,
        fullUrl: String?,
        @Suppress("UNUSED_PARAMETER") visibleSnippets: List<String> = emptyList(),
        @Suppress("UNUSED_PARAMETER") isCustomTabOrWebView: Boolean = false
    ): OttPiracyDecision {
        val normHost = host?.let { DomainBlockMatcher.normalizeDomain(it) }?.lowercase().orEmpty()
        if (normHost.isBlank() || isPreservedYouTubeHost(normHost)) return OttPiracyDecision(false)

        if (matchesDomainSet(normHost, PROHIBITED_OTT_DOMAINS)) {
            return OttPiracyDecision(
                shouldBlock = true,
                blockType = BlockType.PROHIBITED_OTT_WEB,
                navigateHome = false,
                reason = "Prohibited OTT/DRM streaming domain blocked ($normHost)",
                notificationText = "OTT streaming site blocked by Smaranam."
            )
        }

        if (matchesDomainSet(normHost, PROHIBITED_PIRACY_DOMAINS)) {
            return OttPiracyDecision(
                shouldBlock = true,
                blockType = BlockType.PROHIBITED_PIRACY_WEB,
                navigateHome = false,
                reason = "Prohibited piracy or FMHY destination blocked ($normHost)",
                notificationText = "Piracy or streaming aggregator site blocked by Smaranam."
            )
        }

        val pathOnly = fullUrl?.substringBefore('?')?.substringBefore('#')?.lowercase().orEmpty()
        for ((baseHost, paths) in GENERAL_HOST_BLOCKED_PATHS) {
            if (normHost == baseHost || normHost.endsWith(".$baseHost")) {
                if (paths.any { pathOnly.contains(it) }) {
                    val isAmazonVideo = baseHost.startsWith("amazon.")
                    return OttPiracyDecision(
                        shouldBlock = true,
                        blockType = if (isAmazonVideo) BlockType.PROHIBITED_OTT_WEB else BlockType.PROHIBITED_PIRACY_WEB,
                        navigateHome = false,
                        reason = if (isAmazonVideo) {
                            "Amazon Prime Video / miniTV path blocked ($normHost)"
                        } else {
                            "FMHY or piracy directory path blocked ($normHost)"
                        },
                        notificationText = if (isAmazonVideo) {
                            "OTT streaming platform blocked by Smaranam."
                        } else {
                            "Piracy directory blocked by Smaranam."
                        }
                    )
                }
            }
        }

        // Inspect only explicit URL-valued redirect parameters. Ordinary search terms and
        // arbitrary query text are never classified or blocked.
        val redirectTarget = extractRedirectTarget(normHost, fullUrl)
        if (redirectTarget != null) {
            evaluateRedirectTarget(redirectTarget)?.let { return it }
        }

        val piracyScore = MatureMediaCatalog.scorePiracyOrUnmoderatedMediaSite(
            host = normHost,
            fullUrl = pathOnly,
            visibleTextSnippets = emptyList()
        )
        if (piracyScore >= 6) {
            return OttPiracyDecision(
                shouldBlock = true,
                blockType = BlockType.PROHIBITED_PIRACY_WEB,
                navigateHome = false,
                reason = "Prohibited piracy website blocked ($normHost)",
                notificationText = "Piracy website blocked by Smaranam."
            )
        }
        return OttPiracyDecision(false)
    }

    private fun extractRedirectTarget(normalizedHost: String, fullUrl: String?): String? {
        val query = fullUrl?.substringAfter('?', "")?.substringBefore('#').orEmpty()
        if (query.isBlank()) return null
        val requestPath = fullUrl?.let { runCatching { java.net.URI(it).rawPath.orEmpty() }.getOrDefault("") }.orEmpty()
        val googleRedirect = matchesDomainSet(normalizedHost, setOf("google.com")) && requestPath == "/url"
        val redirectKeys = setOf("url", "u", "target", "redirect", "redirect_url", "dest", "destination", "to", "continue") +
            if (googleRedirect) setOf("q") else emptySet()
        for (pair in query.split('&')) {
            val rawKey = pair.substringBefore('=')
            val key = decodeQueryValue(rawKey).lowercase()
            if (key !in redirectKeys || !pair.contains('=')) continue
            var value = decodeQueryValue(pair.substringAfter('='))
            repeat(2) { value = decodeQueryValue(value) }
            if (value.startsWith("https://", ignoreCase = true) || value.startsWith("http://", ignoreCase = true)) {
                return value
            }
        }
        return null
    }

    private fun decodeQueryValue(value: String): String =
        runCatching { java.net.URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrDefault(value)

    private fun evaluateRedirectTarget(rawUrl: String): OttPiracyDecision? {
        val uri = runCatching { java.net.URI(rawUrl) }.getOrNull() ?: return null
        val host = uri.host?.let { DomainBlockMatcher.normalizeDomain(it)?.lowercase() }.orEmpty()
        if (host.isBlank() || isPreservedYouTubeHost(host)) return null
        if (matchesDomainSet(host, PROHIBITED_OTT_DOMAINS)) {
            return OttPiracyDecision(
                shouldBlock = true,
                blockType = BlockType.PROHIBITED_OTT_WEB,
                reason = "Redirect to prohibited OTT/DRM destination blocked ($host)",
                notificationText = "OTT streaming site blocked by Smaranam."
            )
        }
        if (matchesDomainSet(host, PROHIBITED_PIRACY_DOMAINS)) {
            return OttPiracyDecision(
                shouldBlock = true,
                blockType = BlockType.PROHIBITED_PIRACY_WEB,
                reason = "Redirect to prohibited piracy destination blocked ($host)",
                notificationText = "Piracy or streaming aggregator site blocked by Smaranam."
            )
        }
        val path = uri.rawPath.orEmpty().lowercase()
        for ((baseHost, paths) in GENERAL_HOST_BLOCKED_PATHS) {
            if ((host == baseHost || host.endsWith(".$baseHost")) && paths.any { path.contains(it) }) {
                val amazonVideo = baseHost.startsWith("amazon.")
                return OttPiracyDecision(
                    shouldBlock = true,
                    blockType = if (amazonVideo) BlockType.PROHIBITED_OTT_WEB else BlockType.PROHIBITED_PIRACY_WEB,
                    reason = "Redirect to prohibited destination path blocked ($host)",
                    notificationText = if (amazonVideo) "OTT streaming platform blocked by Smaranam." else "Piracy directory blocked by Smaranam."
                )
            }
        }
        return null
    }

    fun isPreservedYouTubeHost(normalizedHost: String): Boolean {
        return normalizedHost == "youtube.com" ||
            normalizedHost.endsWith(".youtube.com") ||
            normalizedHost == "youtu.be" ||
            normalizedHost == "youtube-nocookie.com" ||
            normalizedHost.endsWith(".youtube-nocookie.com")
    }

    private fun matchesDomainSet(normalizedHost: String, domains: Set<String>): Boolean {
        if (normalizedHost in domains) return true
        for (d in domains) {
            if (normalizedHost.endsWith(".$d")) return true
        }
        return false
    }
}
