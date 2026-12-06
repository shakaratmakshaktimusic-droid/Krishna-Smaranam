package com.example.data

/**
 * Curated, verified default local blocklists, monitored video clients, and sensitive exclusions.
 *
 * Honesty note:
 * - Only verified, real Android package identifiers are included here.
 * - Unverified forks (such as unofficial YouTube Morphe builds whose package ID varies by build)
 *   are NOT invented; instead, users can detect and add installed video clients dynamically.
 * - Domain blocklists cannot catch every newly registered mirror automatically; use the verified
 *   blocklist update mechanism + custom rules + on-device contextual/visual protection together.
 */
object DefaultBlocklists {

    data class DomainSeed(
        val domain: String,
        val category: DomainCategory,
        val note: String
    )

    data class PackageSeed(
        val packageName: String,
        val displayName: String,
        val ruleType: PackageRuleType,
        val note: String
    )

    val blockedDomains: List<DomainSeed> = listOf(
        // OTT & Movie Streaming Websites
        DomainSeed("netflix.com", DomainCategory.OTT_STREAMING, "Netflix OTT"),
        DomainSeed("nflxvideo.net", DomainCategory.OTT_STREAMING, "Netflix media CDN"),
        DomainSeed("primevideo.com", DomainCategory.OTT_STREAMING, "Amazon Prime Video"),
        DomainSeed("hotstar.com", DomainCategory.OTT_STREAMING, "Disney+ Hotstar"),
        DomainSeed("jiohotstar.com", DomainCategory.OTT_STREAMING, "JioHotstar OTT"),
        DomainSeed("disneyplus.com", DomainCategory.OTT_STREAMING, "Disney+ OTT"),
        DomainSeed("hulu.com", DomainCategory.OTT_STREAMING, "Hulu OTT"),
        DomainSeed("max.com", DomainCategory.OTT_STREAMING, "Max / HBO OTT"),
        DomainSeed("hbomax.com", DomainCategory.OTT_STREAMING, "HBO Max OTT"),
        DomainSeed("zee5.com", DomainCategory.OTT_STREAMING, "ZEE5 OTT"),
        DomainSeed("sonyliv.com", DomainCategory.OTT_STREAMING, "SonyLIV OTT"),
        DomainSeed("jiocinema.com", DomainCategory.OTT_STREAMING, "JioCinema OTT"),
        DomainSeed("peacocktv.com", DomainCategory.OTT_STREAMING, "Peacock OTT"),
        DomainSeed("paramountplus.com", DomainCategory.OTT_STREAMING, "Paramount+ OTT"),
        DomainSeed("crunchyroll.com", DomainCategory.OTT_STREAMING, "Crunchyroll Streaming"),
        DomainSeed("tv.apple.com", DomainCategory.OTT_STREAMING, "Apple TV+ OTT"),
        DomainSeed("mxplayer.in", DomainCategory.OTT_STREAMING, "MX Player OTT"),
        DomainSeed("altbalaji.com", DomainCategory.OTT_STREAMING, "ALTT / ALTBalaji OTT"),
        DomainSeed("altt.studio", DomainCategory.OTT_STREAMING, "ALTT OTT"),
        DomainSeed("ullu.app", DomainCategory.OTT_STREAMING, "Ullu OTT"),
        DomainSeed("voot.com", DomainCategory.OTT_STREAMING, "Voot OTT"),
        DomainSeed("aha.video", DomainCategory.OTT_STREAMING, "Aha OTT"),
        DomainSeed("hoichoi.tv", DomainCategory.OTT_STREAMING, "Hoichoi OTT"),
        DomainSeed("mubi.com", DomainCategory.OTT_STREAMING, "MUBI Streaming"),
        DomainSeed("tubitv.com", DomainCategory.OTT_STREAMING, "Tubi Streaming"),
        DomainSeed("pluto.tv", DomainCategory.OTT_STREAMING, "Pluto TV Streaming"),
        DomainSeed("plex.tv", DomainCategory.OTT_STREAMING, "Plex Streaming"),
        DomainSeed("viki.com", DomainCategory.OTT_STREAMING, "Rakuten Viki Streaming"),
        DomainSeed("erosnow.com", DomainCategory.OTT_STREAMING, "Eros Now OTT"),

        // Piracy Directories & Movie Piracy Websites (including FMHY & mirrors)
        DomainSeed("fmhy.net", DomainCategory.PIRACY_FMHY, "FMHY piracy directory"),
        DomainSeed("fmhy.pages.dev", DomainCategory.PIRACY_FMHY, "FMHY Cloudflare mirror"),
        DomainSeed("fmhy.vercel.app", DomainCategory.PIRACY_FMHY, "FMHY Vercel mirror"),
        DomainSeed("fmhy.xyz", DomainCategory.PIRACY_FMHY, "FMHY mirror"),
        DomainSeed("fmhy.ml", DomainCategory.PIRACY_FMHY, "FMHY mirror"),
        DomainSeed("freemediaheckyeah.com", DomainCategory.PIRACY_FMHY, "FMHY directory"),
        DomainSeed("fmovies.to", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("fmoviesz.to", DomainCategory.PIRACY_FMHY, "Movie piracy mirror"),
        DomainSeed("fmovies24.to", DomainCategory.PIRACY_FMHY, "Movie piracy mirror"),
        DomainSeed("soap2day.to", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("soap2dayhd.com", DomainCategory.PIRACY_FMHY, "Movie piracy mirror"),
        DomainSeed("123moviesfree.net", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("hdtoday.tv", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("hdtodayz.to", DomainCategory.PIRACY_FMHY, "Movie piracy mirror"),
        DomainSeed("flixhq.to", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("sflix.to", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("braflix.ru", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("braflix.video", DomainCategory.PIRACY_FMHY, "Movie piracy mirror"),
        DomainSeed("cineb.rs", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("moviesjoy.is", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("lookmovie2.to", DomainCategory.PIRACY_FMHY, "Movie piracy streaming"),
        DomainSeed("vidsrc.to", DomainCategory.PIRACY_FMHY, "Piracy video embed host"),
        DomainSeed("vidsrc.xyz", DomainCategory.PIRACY_FMHY, "Piracy video embed mirror"),
        DomainSeed("1337x.to", DomainCategory.PIRACY_FMHY, "Torrent piracy directory"),
        DomainSeed("thepiratebay.org", DomainCategory.PIRACY_FMHY, "Torrent piracy directory"),
        DomainSeed("yts.mx", DomainCategory.PIRACY_FMHY, "Movie torrent site"),
        DomainSeed("vegamovies.nl", DomainCategory.PIRACY_FMHY, "Movie piracy directory"),
        DomainSeed("hdhub4u.tv", DomainCategory.PIRACY_FMHY, "Movie piracy directory"),
        DomainSeed("bollyflix.diy", DomainCategory.PIRACY_FMHY, "Movie piracy directory"),
        DomainSeed("filmyzilla.com", DomainCategory.PIRACY_FMHY, "Movie piracy directory"),
        DomainSeed("aniwave.to", DomainCategory.PIRACY_FMHY, "Unofficial anime streaming"),
        DomainSeed("hianime.to", DomainCategory.PIRACY_FMHY, "Unofficial anime streaming"),
        DomainSeed("gogoanime3.co", DomainCategory.PIRACY_FMHY, "Unofficial anime streaming"),
        DomainSeed("stremio.com", DomainCategory.PIRACY_FMHY, "Streaming aggregator"),

        // Explicit Adult Domains (representative baseline for local DNS + URL pre-check)
        DomainSeed("pornhub.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("xvideos.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("xnxx.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("xhamster.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("redtube.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("youporn.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("spankbang.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("eporner.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("brazzers.com", DomainCategory.ADULT_EXPLICIT, "Explicit adult site"),
        DomainSeed("onlyfans.com", DomainCategory.ADULT_EXPLICIT, "Adult creator platform"),
        DomainSeed("fansly.com", DomainCategory.ADULT_EXPLICIT, "Adult creator platform"),
        DomainSeed("chaturbate.com", DomainCategory.ADULT_EXPLICIT, "Adult webcam site"),
        DomainSeed("stripchat.com", DomainCategory.ADULT_EXPLICIT, "Adult webcam site"),
        DomainSeed("bongacams.com", DomainCategory.ADULT_EXPLICIT, "Adult webcam site"),
        DomainSeed("livejasmin.com", DomainCategory.ADULT_EXPLICIT, "Adult webcam site"),
        DomainSeed("cam4.com", DomainCategory.ADULT_EXPLICIT, "Adult webcam site"),
        DomainSeed("rule34.xxx", DomainCategory.ADULT_EXPLICIT, "Explicit illustration site"),
        DomainSeed("nhentai.net", DomainCategory.ADULT_EXPLICIT, "Explicit manga site"),
        DomainSeed("hanime.tv", DomainCategory.ADULT_EXPLICIT, "Explicit anime site"),
        DomainSeed("hentaihaven.xxx", DomainCategory.ADULT_EXPLICIT, "Explicit anime site"),
        DomainSeed("erome.com", DomainCategory.ADULT_EXPLICIT, "Adult media hosting"),
        DomainSeed("redgifs.com", DomainCategory.ADULT_EXPLICIT, "Adult GIF hosting")
    )

    val blockedTlds: Set<String> = setOf("xxx", "porn", "sex", "adult", "cam", "sexy")

    val packageRules: List<PackageSeed> = listOf(
        // Blocked OTT & Movie Streaming Apps
        PackageSeed("com.netflix.mediaclient", "Netflix", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.amazon.avod.thirdpartyclient", "Amazon Prime Video", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("in.startv.hotstar", "Disney+ Hotstar / JioHotstar", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.disney.disneyplus", "Disney+", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.hulu.plus", "Hulu", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.wbd.stream", "Max", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.hbo.hbonow", "HBO Max", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.graymatrix.did", "ZEE5", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.sonyliv", "SonyLIV", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.jio.media.ondemand", "JioCinema", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.mxtech.videoplayer.ad", "MX Player (OTT)", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.crunchyroll.crunchyroid", "Crunchyroll", PackageRuleType.BLOCKED_OTT, "Streaming"),
        PackageSeed("com.apple.atve.androidtv.appletv", "Apple TV", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.peacocktv.peacockandroid", "Peacock TV", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.cbs.ott", "Paramount+", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.balaji.alt", "ALTT / ALTBalaji", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.ullu.app", "Ullu", PackageRuleType.BLOCKED_OTT, "OTT Streaming"),
        PackageSeed("com.tubitv", "Tubi", PackageRuleType.BLOCKED_OTT, "Streaming"),
        PackageSeed("tv.pluto.android", "Pluto TV", PackageRuleType.BLOCKED_OTT, "Streaming"),
        PackageSeed("com.viki.android", "Rakuten Viki", PackageRuleType.BLOCKED_OTT, "Streaming"),

        // Monitored YouTube & Verified Third-Party Video Clients
        PackageSeed("com.google.android.youtube", "YouTube", PackageRuleType.MONITORED_VIDEO_CLIENT, "Official YouTube client"),
        PackageSeed("app.revanced.android.youtube", "YouTube ReVanced", PackageRuleType.MONITORED_VIDEO_CLIENT, "Verified ReVanced default package"),
        PackageSeed("org.schabi.newpipe", "NewPipe", PackageRuleType.MONITORED_VIDEO_CLIENT, "Open-source YouTube client"),
        PackageSeed("com.github.libretube", "LibreTube", PackageRuleType.MONITORED_VIDEO_CLIENT, "Open-source Piped client"),

        // Monitored Browsers & Google Search
        PackageSeed("com.android.chrome", "Google Chrome", PackageRuleType.MONITORED_BROWSER, "Browser"),
        PackageSeed("com.google.android.googlequicksearchbox", "Google Search App", PackageRuleType.MONITORED_BROWSER, "Google Search & Discover"),
        PackageSeed("org.mozilla.firefox", "Firefox", PackageRuleType.MONITORED_BROWSER, "Browser"),
        PackageSeed("com.brave.browser", "Brave Browser", PackageRuleType.MONITORED_BROWSER, "Browser"),
        PackageSeed("com.microsoft.emmx", "Microsoft Edge", PackageRuleType.MONITORED_BROWSER, "Browser"),
        PackageSeed("com.opera.browser", "Opera Browser", PackageRuleType.MONITORED_BROWSER, "Browser"),
        PackageSeed("com.duckduckgo.mobile.android", "DuckDuckGo", PackageRuleType.MONITORED_BROWSER, "Browser"),
        PackageSeed("com.sec.android.app.sbrowser", "Samsung Internet", PackageRuleType.MONITORED_BROWSER, "Browser"),
        PackageSeed("com.vivaldi.browser", "Vivaldi", PackageRuleType.MONITORED_BROWSER, "Browser"),

        // Sensitive Banking, UPI, Payment & System Security Exclusions (never visually captured)
        PackageSeed("com.google.android.apps.nbu.paisa.user", "Google Pay", PackageRuleType.SENSITIVE_EXCLUDED, "UPI / Payment privacy exclusion"),
        PackageSeed("com.phonepe.app", "PhonePe", PackageRuleType.SENSITIVE_EXCLUDED, "UPI / Payment privacy exclusion"),
        PackageSeed("net.one97.paytm", "Paytm", PackageRuleType.SENSITIVE_EXCLUDED, "UPI / Payment privacy exclusion"),
        PackageSeed("in.org.npci.upiapp", "BHIM UPI", PackageRuleType.SENSITIVE_EXCLUDED, "UPI / Payment privacy exclusion"),
        PackageSeed("com.sbi.lotusintouch", "YONO SBI", PackageRuleType.SENSITIVE_EXCLUDED, "Banking privacy exclusion"),
        PackageSeed("com.snapwork.hdfc", "HDFC MobileBanking", PackageRuleType.SENSITIVE_EXCLUDED, "Banking privacy exclusion"),
        PackageSeed("com.csam.icici.bank.imobile", "iMobile Pay", PackageRuleType.SENSITIVE_EXCLUDED, "Banking privacy exclusion"),
        PackageSeed("com.axis.mobile", "Axis Mobile", PackageRuleType.SENSITIVE_EXCLUDED, "Banking privacy exclusion"),
        PackageSeed("com.x8bit.bitwarden", "Bitwarden", PackageRuleType.SENSITIVE_EXCLUDED, "Password manager exclusion"),
        PackageSeed("com.onepassword.android", "1Password", PackageRuleType.SENSITIVE_EXCLUDED, "Password manager exclusion"),
        PackageSeed("com.google.android.apps.authenticator2", "Google Authenticator", PackageRuleType.SENSITIVE_EXCLUDED, "2FA exclusion"),
        PackageSeed("com.android.systemui", "Android System UI", PackageRuleType.SENSITIVE_EXCLUDED, "System UI / Lock screen"),
        PackageSeed("com.android.settings", "Android Settings", PackageRuleType.SENSITIVE_EXCLUDED, "Device Settings")
    )

    val sensitivePackageTokens: Set<String> = setOf(
        "bank", "banking", "upi", "paisa", "wallet", "paytm", "phonepe",
        "authenticator", "keyguard", "biometric", "credential", "password", "keepass", "bitwarden"
    )

    val unknownStreamingHeuristicTokens: Set<String> = setOf(
        "watchmovies", "freemovies", "hdmovies", "streammovies", "123movies",
        "fmovies", "gomovies", "putlocker", "solarmovie", "moviebox", "ottplay",
        "webseries", "fullmovie", "piratebay", "torrent", "fmhy"
    )
}
