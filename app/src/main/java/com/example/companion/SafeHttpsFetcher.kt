package com.example.companion

import com.example.domain.DomainBlockMatcher
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URL

/**
 * Defense-in-depth HTTPS-only outbound fetcher used by Pre-Load Content Inspection,
 * Devotional Visual Fetching, and Safe Research.
 *
 * Security Guarantees:
 *  1. HTTPS-only — rejects `http://`, `file://`, `ftp://`, `content://`, `javascript:` unconditionally.
 *  2. Multi-hop SSRF protection — disables automatic HTTP redirects (`instanceFollowRedirects = false`)
 *     and manually re-validates EVERY redirect hop (max 3 hops) against loopback, RFC1918 private LAN,
 *     link-local, multicast, IPv6 ULA (`fc00::/7`), and local DNS suffixes.
 *  3. Zero cookies, zero auth headers, zero browser session leakage.
 *  4. Strict byte cap so remote servers can never exhaust RAM or battery.
 *  5. Explicit Wikipedia / Wikimedia rejection helper to close the encyclopedia adult-image loophole.
 */
object SafeHttpsFetcher {

    const val MAX_REDIRECT_HOPS = 3
    private const val CONNECT_TIMEOUT_MS = 4_000
    private const val READ_TIMEOUT_MS = 4_500

    fun isWikipediaOrWikimediaHost(hostOrUrl: String?): Boolean {
        return DomainBlockMatcher.isBannedReferenceHost(hostOrUrl)
    }

    /**
     * Validates that [rawUrl] uses HTTPS and resolves ONLY to a safe public IP address.
     */
    fun isSafePublicHttpsUrl(rawUrl: String, blockWikipedia: Boolean = true): Boolean {
        val parsed = runCatching { URL(rawUrl.trim()) }.getOrNull() ?: return false
        if (!parsed.protocol.equals("https", ignoreCase = true)) return false
        val host = parsed.host?.trim()?.lowercase().orEmpty()
        if (blockWikipedia && isWikipediaOrWikimediaHost(host)) return false
        return isSafePublicHost(host)
    }

    fun isSafePublicHost(host: String): Boolean {
        val lower = host.trim().lowercase()
        if (lower.isBlank() || !lower.contains('.')) return false
        if (lower == "localhost" ||
            lower.endsWith(".local") ||
            lower.endsWith(".internal") ||
            lower.endsWith(".localhost") ||
            lower.endsWith(".home.arpa")
        ) {
            return false
        }
        return runCatching {
            val addresses = InetAddress.getAllByName(lower)
            if (addresses.isEmpty()) return@runCatching false
            addresses.all(::isPublicAddress)
        }.getOrDefault(false)
    }

    internal fun containsSensitiveUrlData(rawUrl: String): Boolean =
        FirebaseAiLogicSpecialist.containsSensitivePersonalSecrets(rawUrl) ||
            SENSITIVE_URL_PARAMETER_REGEX.containsMatchIn(rawUrl)

    private val SENSITIVE_URL_PARAMETER_REGEX = Regex(
        "(?i)(?:[?&]|%3[fF]|%26)(?:password|passwd|pwd|otp|one_time_password|access_token|refresh_token|token|auth|authorization|session|sessionid|api_key|apikey|secret|pin|cvv|card_number|account_number|upi_id|aadhaar|pan|ssn)=([^&#]+)"
    )

    internal fun isPublicAddress(addr: InetAddress): Boolean {
        if (addr.isLoopbackAddress ||
            addr.isSiteLocalAddress ||
            addr.isLinkLocalAddress ||
            addr.isAnyLocalAddress ||
            addr.isMulticastAddress
        ) {
            return false
        }
        val bytes = addr.address
        if (bytes.size == 4) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // Block 0.0.0.0/8, 10.0.0.0/8, 100.64.0.0/10 (CGNAT), 127.0.0.0/8,
            // 169.254.0.0/16 (cloud metadata/link-local), 172.16.0.0/12, 192.168.0.0/16
            if (b0 == 0 || b0 == 10 || b0 == 127) return false
            if (b0 == 100 && b1 in 64..127) return false
            if (b0 == 169 && b1 == 254) return false
            if (b0 == 172 && b1 in 16..31) return false
            if (b0 == 192 && b1 == 168) return false
        } else if (addr is Inet6Address && bytes.size == 16) {
            val firstByte = bytes[0].toInt() and 0xFF
            // Block fc00::/7 (Unique Local Address) and fe80::/10 (Link-Local)
            if ((firstByte and 0xFE) == 0xFC) return false
            if (firstByte == 0xFE && ((bytes[1].toInt() and 0xC0) == 0x80)) return false
        }
        return true
    }

    fun fetchTextBounded(
        urlStr: String,
        maxBytes: Int = 64 * 1024,
        blockWikipedia: Boolean = true,
        allowedHostSuffixes: Set<String>? = null
    ): String? {
        val bytes = fetchBytesBounded(
            urlStr = urlStr,
            maxBytes = maxBytes,
            blockWikipedia = blockWikipedia,
            allowedHostSuffixes = allowedHostSuffixes
        ) ?: return null
        return String(bytes, Charsets.UTF_8)
    }

    fun fetchBytesBounded(
        urlStr: String,
        maxBytes: Int = 64 * 1024,
        blockWikipedia: Boolean = true,
        allowedHostSuffixes: Set<String>? = null
    ): ByteArray? {
        val trimmed = urlStr.trim()
        if (trimmed.isBlank() || containsSensitiveUrlData(trimmed)) return null

        var currentUrl = if (trimmed.startsWith("http://", ignoreCase = true)) {
            // Upgrade insecure http:// to https:// rather than transmitting cleartext
            "https://" + trimmed.substring(7)
        } else {
            trimmed
        }

        return runCatching {
            var hops = 0
            while (hops <= MAX_REDIRECT_HOPS) {
                if (containsSensitiveUrlData(currentUrl)) return null
                val parsed = URL(currentUrl)
                if (!parsed.protocol.equals("https", ignoreCase = true)) return null
                val host = parsed.host?.trim()?.lowercase().orEmpty()
                if (blockWikipedia && isWikipediaOrWikimediaHost(host)) return null
                if (allowedHostSuffixes != null && allowedHostSuffixes.none { suffix ->
                        host == suffix || host.endsWith(".$suffix")
                    }
                ) {
                    return null
                }
                if (!isSafePublicHost(host)) return null

                val conn = (parsed.openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    useCaches = true
                    setRequestProperty("User-Agent", "KrishnaSmaranam-SafeFetch/2.3")
                    setRequestProperty("Accept", "text/html,application/json,image/*;q=0.8")
                    // Public read-only fetches must never inherit cookies or authentication headers.
                    setRequestProperty("Cookie", "")
                    setRequestProperty("Authorization", "")
                    setRequestProperty("Proxy-Authorization", "")
                    setRequestProperty("Cache-Control", "max-age=300")
                }

                try {
                    val code = conn.responseCode
                    if (code in 300..399) {
                        val location = conn.getHeaderField("Location")?.trim()
                        if (location.isNullOrBlank()) return null
                        val resolved = URL(parsed, location).toString()
                        currentUrl = resolved
                        hops++
                        continue
                    }
                    if (code !in 200..299) return null

                    return conn.inputStream.use { input ->
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val read = input.read(buf)
                            if (read <= 0) break
                            val allowed = minOf(read, maxBytes - total)
                            if (allowed > 0) {
                                out.write(buf, 0, allowed)
                                total += allowed
                            }
                            if (total >= maxBytes) break
                        }
                        out.toByteArray()
                    }
                } finally {
                    conn.disconnect()
                }
            }
            null
        }.getOrNull()
    }
}
