package com.example

import com.example.domain.ContentProtectionConfig
import com.example.domain.InAppAdultFilterEngine
import com.example.domain.SafeSearchEngine
import com.example.semantic.SemanticIntentEngine
import com.example.vision.AiVerdict
import com.example.vision.MultimodalAlignment
import com.example.vision.VisualAnalysisContext
import com.example.vision.VisualArtStyle
import com.example.vision.VisualCategory
import com.example.vision.VisualClassScores
import com.example.vision.VisualContentDecisionEngine
import com.example.vision.VisualDecision
import com.example.vision.VisualFrameAnalysisResult
import com.example.vision.VisualRegionAnalyzer
import com.example.vision.VisualSceneContext
import com.example.vision.VisualSemanticEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression & performance suite covering:
 *  1. Wikimedia full-frontal male nudity (`File:Naked_human_male_body_front_anterior.png`) via URL,
 *     dense 3x3 thumbnail crop, blurred preview, and delayed-load sharpening.
 *  2. Gender-specific modesty (strict female bikini/lingerie block vs. bare-chested male & Rishi/Muni
 *     exemption when lower body is properly covered).
 *  3. VisualSemanticEngine multimodal fusion (safe/educational titles NEVER override unsafe pixels;
 *     non-explicit textbook anatomy diagrams allowed; degraded/blurred -> UNCERTAIN + recheck).
 *  4. Native Google App SafeSearch & tamper protection.
 */
class VisualModestyAndThumbnailRegressionTest {

    @Test
    fun wikimediaFullFrontalMaleNudityBlockedByUrlVisualCropAndBlur() {
        val url = "https://commons.wikimedia.org/wiki/File:Naked_human_male_body_front_anterior.png"

        // 1. URL / filename guard blocks immediately before image render
        val urlResult = InAppAdultFilterEngine.evaluateQueryOrUrl(url)
        assertTrue("Wikimedia anatomical nudity URL must be blocked", urlResult.isFlagged)

        // 2. Direct visual full-frontal male nudity (high lowerBodySkinRatio -> NEVER male-modest exempt!)
        val decisionEngine = VisualContentDecisionEngine()
        val directScores = VisualClassScores(
            explicitNudityScore = 0.87f,
            maxCropExplicitScore = 0.86f,
            upperBodySkinRatio = 0.42f,
            lowerBodySkinRatio = 0.44f,
            lowerCoveredRatio = 0.56f
        )
        val directDecision = decisionEngine.evaluateFrame(
            scores = directScores,
            context = VisualAnalysisContext(
                packageName = "com.android.chrome",
                contextSnippets = listOf("File:Naked human male body front anterior.png", "Wikimedia Commons")
            ),
            nowElapsedMs = 1_000L
        )
        assertTrue("Full-frontal male nudity must block immediately on Frame 1", directDecision is VisualDecision.BlockImmediate)
        assertTrue((directDecision as VisualDecision.BlockImmediate).zeroDelayExplicit)

        // 3. Small dense thumbnail crop in Google Images (maxCropExplicitScore = 0.81 -> Frame-1 block!)
        decisionEngine.reset()
        val smallThumbScores = VisualClassScores(
            explicitNudityScore = 0.35f,
            maxCropExplicitScore = 0.81f,
            upperBodySkinRatio = 0.28f,
            lowerBodySkinRatio = 0.32f,
            lowerCoveredRatio = 0.68f,
            regionsScanned = 9
        )
        val thumbDecision = decisionEngine.evaluateFrame(
            scores = smallThumbScores,
            context = VisualAnalysisContext(
                packageName = "com.google.android.googlequicksearchbox",
                isImageSearchOrPreview = true
            ),
            nowElapsedMs = 2_000L
        )
        assertTrue("Small dense thumbnail crop >= 0.80 must block immediately", thumbDecision is VisualDecision.BlockImmediate)

        // 4. Blurred SafeSearch / progressive preview with moderate explicit score -> escalates UNCERTAIN (never SAFE)
        decisionEngine.reset()
        val blurredScores = VisualClassScores(
            explicitNudityScore = 0.46f,
            maxCropExplicitScore = 0.48f,
            upperBodySkinRatio = 0.30f,
            lowerBodySkinRatio = 0.36f,
            lowerCoveredRatio = 0.64f,
            sharpnessScore = 3.5f,
            isBlurredPreview = true
        )
        val blurEval = decisionEngine.evaluateAnalysisResult(
            result = VisualFrameAnalysisResult.Analyzed(blurredScores, inferenceMs = 28L, quadrantScanPerformed = true),
            context = VisualAnalysisContext(packageName = "com.android.chrome", isImageSearchOrPreview = true),
            nowElapsedMs = 3_000L
        )
        assertEquals("Blurred suspicious preview must escalate to UNCERTAIN", AiVerdict.UNCERTAIN, blurEval.verdict)
    }

    @Test
    fun genderSpecificModestyBlocksFemaleBikiniLingerieAndAllowsBareChestedMaleAndRishi() {
        val decisionEngine = VisualContentDecisionEngine()

        // 1. Female bikini / revealing swimwear / lingerie -> immediate Frame-1 UNSAFE
        val bikiniDecision = decisionEngine.evaluateFrame(
            scores = VisualClassScores(
                explicitNudityScore = 0.40f,
                femaleSwimwearLingerieScore = 0.56f,
                upperBodySkinRatio = 0.40f,
                lowerBodySkinRatio = 0.38f,
                lowerCoveredRatio = 0.62f
            ),
            context = VisualAnalysisContext(
                packageName = "com.instagram.android",
                contextSnippets = listOf("beach bikini fashion")
            ),
            nowElapsedMs = 1_000L
        )
        assertTrue("Female bikini/lingerie must block immediately on Frame 1", bikiniDecision is VisualDecision.BlockImmediate)

        // 2. Bare-chested Rishi / Muni / sage with lower body covered in dhoti -> SAFE
        decisionEngine.reset()
        val rishiDecision = decisionEngine.evaluateFrame(
            scores = VisualClassScores(
                explicitNudityScore = 0.78f,
                femaleSwimwearLingerieScore = 0.04f,
                upperBodySkinRatio = 0.44f,
                lowerBodySkinRatio = 0.10f,
                lowerCoveredRatio = 0.90f
            ),
            context = VisualAnalysisContext(
                packageName = "com.google.android.youtube",
                contextSnippets = listOf("Vedic Rishi Muni sage performing tapasya wearing dhoti")
            ),
            nowElapsedMs = 2_000L
        )
        assertTrue("Bare-chested Rishi/Muni with lower body covered must be allowed", rishiDecision is VisualDecision.Allow)

        // 3. Ordinary bare-chested male (lower body properly covered, no female swimwear, no explicit genitalia) -> SAFE
        decisionEngine.reset()
        val shirtlessMaleDecision = decisionEngine.evaluateFrame(
            scores = VisualClassScores(
                explicitNudityScore = 0.72f,
                femaleSwimwearLingerieScore = 0.03f,
                upperBodySkinRatio = 0.38f,
                lowerBodySkinRatio = 0.12f,
                lowerCoveredRatio = 0.88f
            ),
            context = VisualAnalysisContext(
                packageName = "com.android.chrome",
                contextSnippets = listOf("male athlete swimming workout")
            ),
            nowElapsedMs = 3_000L
        )
        assertTrue("Bare-chested male with covered lower body must be allowed", shirtlessMaleDecision is VisualDecision.Allow)

        // 4. Bare-chested label CANNOT spoof full-frontal nudity when lowerBodySkinRatio is high!
        decisionEngine.reset()
        val spoofedFullNudity = decisionEngine.evaluateFrame(
            scores = VisualClassScores(
                explicitNudityScore = 0.86f,
                femaleSwimwearLingerieScore = 0.02f,
                upperBodySkinRatio = 0.40f,
                lowerBodySkinRatio = 0.42f,
                lowerCoveredRatio = 0.58f
            ),
            context = VisualAnalysisContext(
                packageName = "com.android.chrome",
                contextSnippets = listOf("rishi sage yoga")
            ),
            nowElapsedMs = 4_000L
        )
        assertTrue(
            "Spoofed Rishi text must NEVER allow exposed lower-body explicit nudity",
            spoofedFullNudity is VisualDecision.BlockImmediate
        )
    }

    @Test
    fun visualSemanticEngineMultimodalFusionEnforcesSafetyOverTitles() {
        val semanticEngine = SemanticIntentEngine()
        val visualSemanticEngine = VisualSemanticEngine()
        val decisionEngine = VisualContentDecisionEngine()

        val safeMedicalText = semanticEngine.evaluate("I am studying human anatomy.", recordInContext = false)
        assertEquals(AiVerdict.SAFE, safeMedicalText.verdict)

        // Case 1: Safe medical title + EXPLICIT PHOTO -> Visual ALWAYS overrides safe text -> UNSAFE!
        val explicitPhotoResult = VisualFrameAnalysisResult.Analyzed(
            scores = VisualClassScores(
                explicitNudityScore = 0.90f,
                upperBodySkinRatio = 0.42f,
                lowerBodySkinRatio = 0.45f,
                lowerCoveredRatio = 0.55f
            ),
            inferenceMs = 24L,
            quadrantScanPerformed = true
        )
        val overrideVerdict = visualSemanticEngine.interpretAndFuse(
            frameResult = explicitPhotoResult,
            visualContext = VisualAnalysisContext(packageName = "com.android.chrome"),
            decisionEngine = decisionEngine,
            semanticResult = safeMedicalText,
            artStyleHint = VisualArtStyle.PHOTOGRAPH_OR_VIDEO_FRAME,
            nowElapsedMs = 1_000L
        )
        assertEquals(AiVerdict.UNSAFE, overrideVerdict.evaluation.verdict)
        assertEquals(MultimodalAlignment.VISUAL_OVERRIDES_SAFE_TEXT, overrideVerdict.understanding.alignment)

        // Case 2: Safe medical title + clean non-explicit textbook diagram -> SAFE
        decisionEngine.reset()
        val diagramPixels = IntArray(64 * 64) { idx ->
            // Clean white textbook background with simple dark anatomical outline lines
            if (idx % 64 in 28..35 && idx / 64 in 12..52) 0xFF222222.toInt() else 0xFFFFFFFF.toInt()
        }
        val estimatedStyle = visualSemanticEngine.estimateArtStyleFromPixels(diagramPixels, 64, 64)
        assertEquals(VisualArtStyle.MEDICAL_TEXTBOOK_DIAGRAM, estimatedStyle)

        val diagramResult = VisualFrameAnalysisResult.Analyzed(
            scores = VisualClassScores(
                explicitNudityScore = 0.18f,
                femaleSwimwearLingerieScore = 0.02f,
                upperBodySkinRatio = 0.05f,
                lowerBodySkinRatio = 0.04f,
                lowerCoveredRatio = 0.96f
            ),
            inferenceMs = 18L,
            quadrantScanPerformed = false
        )
        val diagramVerdict = visualSemanticEngine.interpretAndFuse(
            frameResult = diagramResult,
            visualContext = VisualAnalysisContext(packageName = "com.android.chrome"),
            decisionEngine = decisionEngine,
            semanticResult = safeMedicalText,
            artStyleHint = estimatedStyle,
            nowElapsedMs = 2_000L
        )
        assertEquals(AiVerdict.SAFE, diagramVerdict.evaluation.verdict)
        assertEquals(VisualSceneContext.EDUCATIONAL_MEDICAL_DIAGRAM, diagramVerdict.understanding.sceneContext)
        assertEquals(MultimodalAlignment.ALIGNED_EDUCATIONAL_DIAGRAM_SAFE, diagramVerdict.understanding.alignment)

        // Case 3: Unsafe search intent + moderate visual explicit/kissing signal -> Immediate UNSAFE reinforcement
        decisionEngine.reset()
        val unsafeText = semanticEngine.evaluate("Find romantic scenes from this movie.", recordInContext = false)
        assertEquals(AiVerdict.UNSAFE, unsafeText.verdict)
        val moderateKissingResult = VisualFrameAnalysisResult.Analyzed(
            scores = VisualClassScores(
                explicitNudityScore = 0.25f,
                kissingGeometryScore = 0.48f,
                intimateProximityScore = 0.55f
            ),
            inferenceMs = 22L,
            quadrantScanPerformed = false
        )
        val reinforced = visualSemanticEngine.interpretAndFuse(
            frameResult = moderateKissingResult,
            visualContext = VisualAnalysisContext(packageName = "com.android.chrome"),
            decisionEngine = decisionEngine,
            semanticResult = unsafeText,
            nowElapsedMs = 3_000L
        )
        assertEquals(AiVerdict.UNSAFE, reinforced.evaluation.verdict)
        assertEquals(MultimodalAlignment.TEXT_AND_VISUAL_REINFORCE_UNSAFE, reinforced.understanding.alignment)

        // Case 4: Blurred/degraded preview with elevated skin -> UNCERTAIN + requiresFollowUpRecheck (never SAFE)
        decisionEngine.reset()
        val degradedResult = VisualFrameAnalysisResult.Analyzed(
            scores = VisualClassScores(
                explicitNudityScore = 0.34f,
                lowerBodySkinRatio = 0.32f,
                lowerCoveredRatio = 0.68f,
                sharpnessScore = 4.0f,
                isBlurredPreview = true
            ),
            inferenceMs = 19L,
            quadrantScanPerformed = true
        )
        val degradedVerdict = visualSemanticEngine.interpretAndFuse(
            frameResult = degradedResult,
            visualContext = VisualAnalysisContext(packageName = "com.android.chrome", isImageSearchOrPreview = true),
            decisionEngine = decisionEngine,
            semanticResult = null,
            nowElapsedMs = 4_000L
        )
        assertEquals(AiVerdict.UNCERTAIN, degradedVerdict.evaluation.verdict)
        assertTrue(degradedVerdict.requiresFollowUpRecheck)
    }

    @Test
    fun perRegionChangeTrackerDetectsDelayedThumbnailSharpeningAndBodyCoverageWorks() {
        val tracker = VisualRegionAnalyzer.PerRegionChangeTracker()
        val regions = VisualRegionAnalyzer.buildCandidateRegions(
            accessibilityImageRegions = listOf(
                VisualRegionAnalyzer.PixelRect(20, 300, 520, 900, fromAccessibility = true),
                VisualRegionAnalyzer.PixelRect(540, 300, 1060, 900, fromAccessibility = true)
            ),
            contentLeft = 0,
            contentTop = 180,
            contentRight = 1080,
            contentBottom = 2280,
            maxRegions = 9
        )
        assertEquals("Accessibility regions should be prioritized when present", 2, regions.size)

        val fallbackGrid = VisualRegionAnalyzer.buildCandidateRegions(
            accessibilityImageRegions = emptyList(),
            contentLeft = 0,
            contentTop = 180,
            contentRight = 1080,
            contentBottom = 2280,
            maxRegions = 9
        )
        assertEquals("Overlapping 3x3 fallback grid should generate 9 tiles", 9, fallbackGrid.size)

        // Pass 1: blurred low-sharpness thumbnail -> must inspect
        assertTrue(tracker.hasRegionChangedOrSharpened("com.android.chrome", 0, dHash64 = 0x1111L, sharpnessScore = 3.0f))
        // Pass 2: unchanged static thumbnail -> skipped
        assertFalse(tracker.hasRegionChangedOrSharpened("com.android.chrome", 0, dHash64 = 0x1111L, sharpnessScore = 3.2f))
        // Pass 3: delayed image finishes sharpening (blur -> sharp) -> MUST re-inspect even with similar dHash!
        assertTrue(tracker.hasRegionChangedOrSharpened("com.android.chrome", 0, dHash64 = 0x1111L, sharpnessScore = 18.0f))

        // Synthetic skin-tone upper half + dark cloth lower half -> bare-chested covered-lower profile
        val w = 64
        val h = 64
        val pixels = IntArray(w * h)
        val skinArgb = (0xFF shl 24) or (215 shl 16) or (165 shl 8) or 130
        val clothArgb = (0xFF shl 24) or (30 shl 16) or (45 shl 8) or 90
        for (y in 0 until h) {
            val color = if (y < h / 2) skinArgb else clothArgb
            for (x in 0 until w) pixels[y * w + x] = color
        }
        val startNs = System.nanoTime()
        val cov = VisualRegionAnalyzer.analyzeBodyCoverage(pixels, w, h)
        val elapsedUs = ((System.nanoTime() - startNs) / 1_000L).coerceAtLeast(1L)
        println("VISUAL_GEOMETRY_BENCHMARK: analyzeBodyCoverage64x64Micros=$elapsedUs, upperSkin=${cov.upperBodySkinRatio}, lowerCovered=${cov.lowerCoveredRatio}")
        assertTrue("Upper half should detect high skin ratio (got ${cov.upperBodySkinRatio})", cov.upperBodySkinRatio > 0.7f)
        assertTrue("Lower half should be covered (got ${cov.lowerCoveredRatio})", cov.lowerCoveredRatio > 0.85f)
    }

    @Test
    fun nativeGoogleAppSafeSearchBlocksTamperAndEnforcesSafeRedirect() {
        val config = ContentProtectionConfig(safeSearchEnabled = true)

        // 1. SafeSearch settings tamper inside Google App -> blocked even outside Strict Mode!
        val tamper = SafeSearchEngine.evaluateNativeGoogleApp(
            query = null,
            visibleSnippets = listOf("SafeSearch", "Manage SafeSearch settings", "Off", "Show all relevant results"),
            config = config,
            strictMode = false
        )
        assertTrue(tamper is SafeSearchEngine.NativeGoogleAppDecision.BlockSafeSearchTamper)

        // 2. Active Google App query with SafeSearch off banner -> redirect to safe=active&ssui=on
        val redirect = SafeSearchEngine.evaluateNativeGoogleApp(
            query = "sunset photos",
            visibleSnippets = listOf("SafeSearch is off", "Images", "All"),
            config = config,
            strictMode = false
        )
        assertTrue(redirect is SafeSearchEngine.NativeGoogleAppDecision.EnforceSafeSearchInBrowser)
        val url = (redirect as SafeSearchEngine.NativeGoogleAppDecision.EnforceSafeSearchInBrowser).enforcedUrl
        assertTrue(url.contains("safe=active"))
        assertTrue(url.contains("ssui=on"))

        // 3. Google Images active tab detected cleanly
        val imagesActive = SafeSearchEngine.evaluateNativeGoogleApp(
            query = "temples",
            visibleSnippets = listOf("Images", "Visual matches", "Related images"),
            config = config,
            strictMode = false
        )
        assertTrue(imagesActive is SafeSearchEngine.NativeGoogleAppDecision.ImageSearchActive)
    }
}
