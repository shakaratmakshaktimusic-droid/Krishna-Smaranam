package com.example.domain

/**
 * Hostname/path-only catalog for explicitly prohibited piracy and streaming websites.
 * It never examines search terms, page text, titles, cards, or media content.
 */
object MatureMediaCatalog {

    // Structural host substrings common across rotating free-movie / piracy download sites
    private val PIRACY_HOST_TOKENS: List<String> = listOf(
        "movies4u", "vegamovies", "hdhub4u", "bollyflix", "filmyzilla", "filmywap",
        "katmovie", "moviesmod", "mkvcine", "pagalmovies", "mp4moviez", "skymovies",
        "worldfree4u", "9xmovies", "extramovies", "khatrimaza", "123mkv", "tamilrockers",
        "tamilyogi", "movierulz", "ibomma", "bappam", "isaimini", "kuttymovies",
        "123movies", "fmovies", "flixhq", "sflix", "braflix", "hdtoday", "soap2day",
        "hurawatch", "lookmovie", "moviesjoy", "myflixer", "vidsrc", "bflix", "cineb",
        "solarmovie", "putlocker", "watchseries", "gomovies", "himovies", "netmirror",
        "fmhy", "atlantic.bz", "fprime", "shuttletv", "flystream", "cinezo", "movy",
        "hianime", "aniwatch", "gogoanime", "dramacool", "kisskh", "freemovies",
        "watchmovies", "hdmovies", "allmovieshub", "desiremovies", "cinevood",
        "downloadhub", "jalshamoviez", "mlsbd", "prmovies", "uwatchfree", "yesmovies",
        "yts.", "1337x", "thepiratebay", "nyaa.si", "rarbg", "torrentgalaxy"
    )

    // Generic movie/streaming host hints (require corroborating page/URL signals)
    private val GENERIC_MOVIE_HOST_HINTS: List<String> = listOf(
        "movie", "movies", "flix", "filmy", "cine", "stream", "tvshow", "webseries",
        "torrent", "hdhub", "mkv", "bolly", "tolly", "holly", "anime", "drama"
    )

    private val PIRACY_URL_PATHS: List<String> = listOf(
        "/title/movie/", "/title/tv/", "/watch/movie/", "/watch/tv/", "/watch-movie/",
        "/watch-tv/", "/movie/", "/movies/", "/web-series/", "/webseries/", "/tv-show/",
        "/tv-shows/", "/stream/", "/episode/", "/series/", "/download/"
    )

    /**
     * Host and URL-path only score. visibleTextSnippets is deliberately ignored.
     * A generic hostname is only blocked when combined with a known prohibited path.
     */
    fun scorePiracyOrUnmoderatedMediaSite(
        host: String,
        fullUrl: String,
        @Suppress("UNUSED_PARAMETER") visibleTextSnippets: List<String>
    ): Int {
        val normalizedHost = DomainBlockMatcher.normalizeDomain(host) ?: return 0
        if (isSafeDomain(normalizedHost)) return 0
        val lowerHost = normalizedHost.lowercase()
        val pathOnly = fullUrl.substringBefore('?').substringBefore('#').lowercase()
        var score = 0
        if (PIRACY_HOST_TOKENS.any { lowerHost.contains(it) }) score += 6
        else if (GENERIC_MOVIE_HOST_HINTS.any { lowerHost.contains(it) }) score += 3
        if (PIRACY_URL_PATHS.any { pathOnly.contains(it) }) score += 3
        return score
    }

    private fun isSafeDomain(normalizedHost: String): Boolean {
        if (WebsiteCatalog.CLASSIFIER_SAFE_TLDS.any { normalizedHost.endsWith(it) }) return true
        var safe = false
        DomainBlockMatcher.forEachParentDomain(normalizedHost) { parent ->
            if (parent in WebsiteCatalog.CLASSIFIER_SAFE_DOMAINS) safe = true
        }
        return safe
    }
}
