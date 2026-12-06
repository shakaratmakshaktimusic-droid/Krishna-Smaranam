package com.example

import com.example.ai.ContextualTextAnalyzer
import com.example.data.ClassificationVerdict
import com.example.service.BrowserInspectionSnapshot
import com.example.service.BrowserInspectionStateTracker
import com.example.service.InspectionTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dedicated regression suite for Google Search and Google Images:
 * Ensures unsafe queries/results blocked on the first attempt are NEVER allowed after
 * pressing Back, returning from another page, refreshing, scrolling, loading more results,
 * or repeating the exact same search query.
 */
class BrowserSearchRegressionTest {

    private val analyzer = ContextualTextAnalyzer()

    @Test
    fun repeatedGoogleSearchAfterBackNavigationIsBlockedEveryTime() {
        val tracker = BrowserInspectionStateTracker(staticNoiseCoalesceMs = 250L)
        val unsafeQuery = "https://www.google.com/search?q=passionate+kissing+scene+video"

        // Attempt 1: initial search
        val firstSnap = BrowserInspectionSnapshot(
            packageName = "com.android.chrome",
            urlOrDomain = unsafeQuery,
            searchQuery = "passionate kissing scene video",
            visibleText = "Google Search results",
            triggerEvent = InspectionTrigger.WINDOW_STATE_CHANGED,
            timestampMs = 1_000L
        )
        val check1 = tracker.evaluateShouldInspect(firstSnap)
        assertTrue("First attempt must be inspected", check1.shouldInspectNow)
        assertEquals(
            ClassificationVerdict.SUGGESTIVE,
            analyzer.analyze(firstSnap.searchQuery, firstSnap.urlOrDomain).verdict
        )
        tracker.onEnforcementTriggered()

        // User returns to browser after block/unlock and repeats the EXACT same Google Search!
        val repeatSnap = firstSnap.copy(
            triggerEvent = InspectionTrigger.CONTENT_CHANGED,
            timestampMs = 1_100L // even within coalesce window!
        )
        val check2 = tracker.evaluateShouldInspect(repeatSnap)
        assertTrue(
            "Repeated Google Search after returning MUST be re-inspected immediately",
            check2.shouldInspectNow
        )
        assertEquals(
            ClassificationVerdict.SUGGESTIVE,
            analyzer.analyze(repeatSnap.searchQuery, repeatSnap.urlOrDomain).verdict
        )
    }

    @Test
    fun googleImagesScrollingAndDynamicLoadForcesImmediateRecheck() {
        val tracker = BrowserInspectionStateTracker(staticNoiseCoalesceMs = 500L)

        // Initial harmless top fold of Google Images
        val topFold = BrowserInspectionSnapshot(
            packageName = "com.google.android.googlequicksearchbox",
            urlOrDomain = "https://www.google.com/search?tbm=isch&q=movie+scenes",
            searchQuery = "movie scenes",
            visibleText = "Action movie poster classic cinema",
            triggerEvent = InspectionTrigger.WINDOW_STATE_CHANGED,
            timestampMs = 2_000L
        )
        assertTrue(tracker.evaluateShouldInspect(topFold).shouldInspectNow)
        assertEquals(ClassificationVerdict.SAFE, analyzer.analyze(topFold.visibleText, topFold.urlOrDomain).verdict)

        // User scrolls down and dynamically loaded images expose unsafe alt/caption text
        tracker.onScrollDetected("com.google.android.googlequicksearchbox")
        val scrolledFold = topFold.copy(
            visibleText = "Hot bedroom kissing scene uncensored clip",
            triggerEvent = InspectionTrigger.VIEW_SCROLLED,
            timestampMs = 2_050L
        )
        val scrolledCheck = tracker.evaluateShouldInspect(scrolledFold)
        assertTrue("Scroll event must invalidate cache and inspect new results", scrolledCheck.shouldInspectNow)
        assertEquals(
            ClassificationVerdict.SUGGESTIVE,
            analyzer.analyze(scrolledFold.visibleText, scrolledFold.urlOrDomain).verdict
        )
    }

    @Test
    fun returningFromAnotherAppOrRefreshingTriggersRecheck() {
        val tracker = BrowserInspectionStateTracker(staticNoiseCoalesceMs = 500L)
        val snap = BrowserInspectionSnapshot(
            packageName = "com.android.chrome",
            urlOrDomain = "https://www.google.com/search?q=science",
            searchQuery = "science",
            visibleText = "Physics article",
            triggerEvent = InspectionTrigger.WINDOW_STATE_CHANGED,
            timestampMs = 5_000L
        )
        assertTrue(tracker.evaluateShouldInspect(snap).shouldInspectNow)

        // Switch away to launcher and return
        tracker.onWindowTransition("com.android.launcher3")
        tracker.onWindowTransition("com.android.chrome")

        val returnedSnap = snap.copy(
            triggerEvent = InspectionTrigger.BACK_OR_RETURN_NAVIGATION,
            timestampMs = 5_050L
        )
        assertTrue("Returning from another page must always recheck", tracker.evaluateShouldInspect(returnedSnap).shouldInspectNow)

        val refreshSnap = snap.copy(
            triggerEvent = InspectionTrigger.REPEATED_SEARCH_OR_REFRESH,
            timestampMs = 5_080L
        )
        assertTrue("Page refresh must always recheck", tracker.evaluateShouldInspect(refreshSnap).shouldInspectNow)
    }
}
