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
    const val MAX_TRACKED_ATTEMPTS = FAST_RETRY_LIMIT + 1

    /** Number of retries already completed selects the next retry cadence. */
    fun nextDelayMs(attemptsCompleted: Int): Long = when {
        attemptsCompleted <= 0 -> FIRST_RETRY_MS
        attemptsCompleted == 1 -> SECOND_RETRY_MS
        else -> STEADY_RETRY_MS
    }

    /** Saturating counter: persistent uncertainty never causes integer overflow. */
    fun nextAttemptCount(attemptsCompleted: Int): Int {
        if (attemptsCompleted >= MAX_TRACKED_ATTEMPTS) return MAX_TRACKED_ATTEMPTS
        return (attemptsCompleted.coerceAtLeast(0) + 1).coerceAtMost(MAX_TRACKED_ATTEMPTS)
    }

    fun shouldUseFastRetry(attemptsCompleted: Int): Boolean =
        attemptsCompleted < FAST_RETRY_LIMIT
}
