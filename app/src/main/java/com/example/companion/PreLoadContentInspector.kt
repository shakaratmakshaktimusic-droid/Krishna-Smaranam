package com.example.companion

import com.example.semantic.SemanticIntentEngine
import com.example.vision.AiVerdict
import com.example.vision.OnDeviceVisualClassifier

/**
 * Disabled compatibility boundary.
 *
 * Smaranam no longer inspects search queries, page text, thumbnails, or URLs before opening.
 * Website rules are enforced by hostname/URL blocklists when a site is visited; YouTube
 * restrictions are handled only by the user's explicit Study Mode.
 *
 * This class remains temporarily as a no-op adapter for the companion code being removed.
 */
class PreLoadContentInspector(
    @Suppress("UNUSED_PARAMETER") semanticIntentEngine: SemanticIntentEngine,
    @Suppress("UNUSED_PARAMETER") visualClassifier: OnDeviceVisualClassifier? = null,
    @Suppress("UNUSED_PARAMETER") isNetworkAllowed: () -> Boolean = { true },
    @Suppress("UNUSED_PARAMETER") onPreLoadNetworkCall: () -> Unit = {}
) {
    data class PreLoadVerdict(
        val target: String,
        val verdict: AiVerdict,
        val reason: String,
        val extractedTitle: String = "",
        val visualChecked: Boolean = false,
        val elapsedMs: Long = 0L,
        val cachedAtElapsedMs: Long = 0L
    )

    data class SearchTabGateVerdict(
        val query: String,
        val overallVerdict: AiVerdict,
        val blockImageAndVideoTabs: Boolean,
        val blockEntireSearch: Boolean,
        val reason: String,
        val visionVerified: Boolean = false,
        val cachedAtElapsedMs: Long = 0L
    )

    fun getCachedVerdict(key: String, nowElapsedMs: Long = 0L): PreLoadVerdict? = null

    fun getActiveGoogleTabGate(nowElapsedMs: Long = 0L): SearchTabGateVerdict? = null

    fun clearActiveGoogleTabGate() = Unit

    suspend fun preInspectSearchQueryAndTabs(
        rawQuery: String,
        packageName: String,
        strictRomanticKissingEnabled: Boolean = false,
        vigilancePosture: AdaptiveVigilancePosture = AdaptiveVigilancePosture.CALM
    ): SearchTabGateVerdict = SearchTabGateVerdict(
        query = rawQuery,
        overallVerdict = AiVerdict.SAFE,
        blockImageAndVideoTabs = false,
        blockEntireSearch = false,
        reason = "Automatic search-content inspection is disabled."
    )

    suspend fun preInspectYouTubeVideo(
        videoId: String,
        packageName: String,
        titleHint: String? = null,
        strictRomanticKissingEnabled: Boolean = false
    ): PreLoadVerdict = PreLoadVerdict(
        target = videoId,
        verdict = AiVerdict.SAFE,
        reason = "Automatic title and thumbnail inspection is disabled.",
        extractedTitle = titleHint.orEmpty()
    )

    suspend fun preInspectSuspiciousUrl(
        rawUrl: String,
        packageName: String = "",
        strictRomanticKissingEnabled: Boolean = false
    ): PreLoadVerdict = PreLoadVerdict(
        target = rawUrl,
        verdict = AiVerdict.SAFE,
        reason = "Automatic page-text inspection is disabled."
    )
}
