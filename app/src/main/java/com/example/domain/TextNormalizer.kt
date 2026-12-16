package com.example.domain

import java.text.Normalizer

/** Unicode normalization retained for matching verified YouTube channel names only. */
object TextNormalizer {
    private val combiningDiacritics = Regex("\\p{Mn}+")

    fun normalizeUnicodeForMatching(raw: String): String {
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase().trim()
        val out = StringBuilder(nfkc.length)
        for (ch in nfkc) {
            if (ch in '\u00C0'..'\u024F') {
                val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
                out.append(combiningDiacritics.replace(decomposed, ""))
            } else {
                out.append(ch)
            }
        }
        return out.toString()
    }
}
