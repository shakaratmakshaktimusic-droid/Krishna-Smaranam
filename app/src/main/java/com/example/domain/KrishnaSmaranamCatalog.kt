package com.example.domain

import java.util.concurrent.atomic.AtomicInteger

/**
 * Curated Gaudiya Vaishnava Krishna-smaranam reminders and Hare Krishna Mahamantra
 * shown gently when a distraction is paused or evicted.
 */
object KrishnaSmaranamCatalog {

    val MAHAMANTRA_LINES: List<String> = listOf(
        "Hare Krishna Hare Krishna",
        "Krishna Krishna Hare Hare",
        "Hare Rama Hare Rama",
        "Rama Rama Hare Hare"
    )

    val MAHAMANTRA_TEXT: String = MAHAMANTRA_LINES.joinToString("\n")

    /**
     * Rotating, guilt-free active-service & sadhu-sanga reminders shown when a
     * distraction is gently paused or evicted.
     */
    val ACTIVE_SERVICE_REMINDERS: List<String> = listOf(
        "Pause. Remember Sri Krishna — now return to active service.",
        "Smartavyah satatam visnur — never forget Krishna; act with purpose (BG 8.7).",
        "Offer this study and practical duty to Sri Krishna (BG 9.27).",
        "Step away from the screen — pick up your japa beads or return to your duty.",
        "Real results come from steady active service, not passive scrolling.",
        "Remember Sri Krishna and seek real sadhu-sanga over digital distraction.",
        "Withdraw the flickering mind gently and engage it in offered work (BG 6.26).",
        "Use this moment for Krishna: finish your task, read a page of Gita, or call a devotee."
    )

    private val reminderCursor = AtomicInteger(0)

    fun nextActiveServiceReminder(seed: Int? = null): String {
        val idx = if (seed != null) {
            Math.floorMod(seed, ACTIVE_SERVICE_REMINDERS.size)
        } else {
            Math.floorMod(reminderCursor.getAndIncrement(), ACTIVE_SERVICE_REMINDERS.size)
        }
        return ACTIVE_SERVICE_REMINDERS[idx]
    }
}
