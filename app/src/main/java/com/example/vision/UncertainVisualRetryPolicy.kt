package com.example.vision

/**
 * Retry cadence for visual observations that remain UNCERTAIN.
 *
 * The first two retries are prompt because progressive thumbnails often become readable
 * shortly after the initial capture. Persistent unavailable/blank previews back off to a
 * low-frequency cadence instead of being silently abandoned or busy-looped.
 *
 * This policy schedules another observation; it does NOT convert UNCERTAIN to SAFE and
 * does not claim that inaccessible FLAG_SECURE content has become inspectable.
 */
object UncertainVisualRetryPolicy {
    const val FIRST_RETRY_MS = 480L
    const val SECOND_RETRY_MS = 700L
    const val STEADY_RETRY_MS = 2_500L
    const val FAST_RETRY_LIMIT = 2

    /**
     * [attemptsCompleted] counts retries already scheduled for this unchanged content.
     * Once the fast retry budget is exhausted, the cadence remains bounded and predictable.
     */
    fun nextDelayMs(attemptsCompleted: Int): Long = when {
        attemptsCompleted <= 0 -> FIRST_RETRY_MS
        attemptsCompleted == 1 -> SECOND_RETRY_MS
        else -> STEADY_RETRY_MS
    }
}
