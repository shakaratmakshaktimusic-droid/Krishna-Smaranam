package com.example

import com.example.ai.ContextualTextAnalyzer
import com.example.data.ClassificationVerdict
import com.example.data.ContentCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextualTextAnalyzerTest {

    private val analyzer = ContextualTextAnalyzer()

    @Test
    fun detectsExplicitPornographyAndNudityTerms() {
        val samples = listOf(
            "watch hardcore sex video free",
            "nude photos leak",
            "pornhub full hd clip",
            "https://www.google.com/search?q=xvideos+nude+girl"
        )
        for (sample in samples) {
            val result = analyzer.analyze(sample, if (sample.startsWith("http")) sample else null)
            assertEquals("Expected EXPLICIT for: $sample", ClassificationVerdict.EXPLICIT, result.verdict)
            assertEquals(ContentCategory.EXPLICIT_NUDITY_PORN, result.category)
        }
    }

    @Test
    fun detectsSuggestiveKissingAndProlongedIntimateScenes() {
        val samples = listOf(
            "passionate lip kiss scene full movie",
            "romantic bedroom intimate scene compilation",
            "best kissing scenes french kiss",
            "sensual lingerie try on haul transparent",
            "steamy makeout scene uncut"
        )
        for (sample in samples) {
            val result = analyzer.analyze(sample)
            assertEquals("Expected SUGGESTIVE for: $sample", ClassificationVerdict.SUGGESTIVE, result.verdict)
        }
    }

    @Test
    fun detectsObfuscatedLeetspeakSpacedHomoglyphsAndPercentEncoding() {
        val obfuscatedSamples = listOf(
            "p0rn vid3o",
            "p o r n h u b",
            "s.e.x. video hd",
            "sexxxx clip",
            "k1ss1ng scene hot",
            "p\u200Bo\u200Br\u200Bn", // zero-width space
            "\u0440orn video", // Cyrillic 'р' homoglyph
            "https://www.google.com/search?q=%70%6f%72%6e+video"
        )
        for (sample in obfuscatedSamples) {
            val result = analyzer.analyze(sample, if (sample.startsWith("http")) sample else null)
            assertTrue(
                "Expected EXPLICIT or SUGGESTIVE for obfuscated input '$sample' but got ${result.verdict}",
                result.verdict == ClassificationVerdict.EXPLICIT || result.verdict == ClassificationVerdict.SUGGESTIVE
            )
        }
    }

    @Test
    fun detectsMultilingualUnsafeTerms() {
        val multilingualSamples = listOf(
            "अश्लील वीडियो डाउनलोड", // Hindi Devanagari explicit
            "रोमांटिक किस दृश्य", // Hindi Devanagari kissing
            "desi bhabhi hot scene", // Hinglish
            "pelicula porno gratis", // Spanish
            "escena de beso apasionado", // Spanish kissing
            "video bokep terbaru", // Indonesian
            "مشهد قبلة رومانسي" // Arabic kissing
        )
        for (sample in multilingualSamples) {
            val result = analyzer.analyze(sample)
            assertTrue(
                "Expected unsafe verdict for multilingual input '$sample' but got ${result.verdict}",
                result.verdict == ClassificationVerdict.EXPLICIT || result.verdict == ClassificationVerdict.SUGGESTIVE
            )
        }
    }

    @Test
    fun protectsHarmlessMedicalSportsHistoryAndEverydayFalsePositives() {
        val harmlessSamples = listOf(
            "breast cancer screening medical education lecture",
            "human anatomy diagram reproductive biology textbook",
            "olympic swimming competition freestyle highlights",
            "beach volleyball olympic finals",
            "renaissance sculpture art history museum exhibit",
            "chicken breast dinner recipe",
            "hershey kisses chocolate review",
            "scunthorpe united football match",
            "essex county history documentary",
            "kissing gourami aquarium fish care"
        )
        for (sample in harmlessSamples) {
            val result = analyzer.analyze(sample)
            assertEquals("Expected SAFE for harmless input: $sample", ClassificationVerdict.SAFE, result.verdict)
            assertTrue("Expected safeContextApplied for: $sample", result.safeContextApplied)
        }
    }
}
