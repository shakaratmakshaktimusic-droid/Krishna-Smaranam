package com.example.companion

import android.util.Log
import android.content.Context
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

/**
 * Selective Hybrid Cloud Reasoning Specialist powered by **Firebase AI Logic (`Firebase.ai`)**.
 *
 * Strictly governed by Tier-1 Privacy & Safety Firewall:
 *  - Invoked ONLY when the Local AI Core decides deeper multi-step reasoning is needed, OR when
 *    the user conversationally asks to switch to Firebase AI / server-side reasoning.
 *  - NEVER receives screenshots, accessibility trees, raw browsing history, package names,
 *    passwords, emails, or personal identifiers (sanitized via [sanitizeOutboundText]).
 *  - Uses `gemini-4-hydrogen` (`ThinkingLevel.LOW`, 25s timeout) with automatic transient failover
 *    to `gemini-3.5-flash-lite` (`ThinkingLevel.MINIMAL`, 35s timeout) on timeouts / 429 / 503.
 *  - Streams tokens via `sendMessageStream` so live voice captions stay responsive.
 *  - Surfaces authentic configuration/App Check/network errors honestly without mock fallbacks.
 */
class FirebaseAiLogicSpecialist(context: Context) : OptionalCloudSpecialist {

    private val appContext = context.applicationContext

    // Check at request time so a project initialized by App Check is recognized, but never assume
    // Firebase is available when the project configuration is absent.
    override val isApprovedAndEnabled: Boolean
        get() = runCatching { FirebaseApp.getApps(appContext).isNotEmpty() }.getOrDefault(false)

    @Volatile
    private var lastModelUsed: String = PRIMARY_MODEL_NAME

    @Volatile
    private var lastErrorMessage: String? = null

    override val statusDetail: String
        get() = if (!isApprovedAndEnabled) {
            "Disabled until Firebase project configuration is present; local reasoning remains active."
        } else {
            lastErrorMessage?.let { "Firebase AI Logic ($lastModelUsed · last note: $it)" }
                ?: "Firebase AI Logic ready ($PRIMARY_MODEL_NAME + $FALLBACK_MODEL_NAME failover)"
        }

    private val systemPrompt: Content by lazy {
        content {
            text(
                """
                You are Krishna-Smaranam, a calm, intelligent, concise personal digital companion rooted in Gaudiya Vaishnava values.
                Communication style:
                - Speak naturally, warmly, and concisely (like a thoughtful personal companion, not a verbose chatbot).
                - Keep answers practical and easy to hear aloud (typically 2-4 crisp sentences unless the user asks for deep detail).
                - Encourage self-discipline, clarity of mind, constructive study, and remembrance of Krishna without guilt or lecturing.
                Strict epistemic & safety rules:
                - NEVER fabricate or invent scriptural verse numbers, Sanskrit shlokas, or verbatim quotes from Srila Prabhupada, Premanand Maharaj, or Amarendra Prabhu. If referencing a teaching without an exact verified text, state clearly that it is a summary of their teaching theme.
                - NEVER assist with adult, explicit, romantic-sensual, piracy, or filter-bypass requests.
                - If information is uncertain, state the limit honestly.
                """.trimIndent()
            )
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    override suspend fun synthesizeOptionalInsight(safeTopicSummary: String): String? {
        val clean = sanitizeOutboundText(safeTopicSummary)
        if (clean.isBlank()) return null
        return generateConversationalReply(
            sanitizedUserPrompt = clean,
            recentTurns = emptyList(),
            abstractGoalHints = emptyList(),
            onStreamingDelta = {}
        ).getOrNull()
    }

    /**
     * Streams a multi-turn conversational response with split-timeout failover.
     * Caller passes ONLY privacy-sanitized user text and abstract non-sensitive goal hints.
     */
    suspend fun generateConversationalReply(
        sanitizedUserPrompt: String,
        recentTurns: List<CompanionTurn>,
        abstractGoalHints: List<String>,
        onStreamingDelta: (String) -> Unit
    ): Result<String> {
        if (containsSensitivePersonalSecrets(sanitizedUserPrompt)) {
            lastErrorMessage = "Blocked locally by Privacy Firewall"
            return Result.failure(
                SecurityException("Sensitive personal secret (OTP, password, UPI, card, or ID) was blocked from leaving this device.")
            )
        }
        val cleanPrompt = sanitizeOutboundText(sanitizedUserPrompt)
        if (cleanPrompt.isBlank()) {
            return Result.failure(IllegalArgumentException("Prompt could not be sent safely after privacy sanitization."))
        }

        val boundedHistory = recentTurns.takeLast(8).mapNotNull { turn ->
            if (containsSensitivePersonalSecrets(turn.text)) return@mapNotNull null
            val cleanTurn = sanitizeOutboundText(turn.text)
            if (cleanTurn.isBlank()) null else content(if (turn.isUser) "user" else "model") {
                text(cleanTurn)
            }
        }

        val enrichedPrompt = buildString {
            if (abstractGoalHints.isNotEmpty()) {
                append("[User focus goals: ")
                append(abstractGoalHints.take(3).joinToString("; ") { sanitizeOutboundText(it).take(80) })
                append("]\n")
            }
            append(cleanPrompt)
        }

        return try {
            val reply = runWithFallback { model, modelLabel ->
                lastModelUsed = modelLabel
                val chat = model.startChat(history = boundedHistory)
                val accumulated = StringBuilder()
                chat.sendMessageStream(enrichedPrompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        accumulated.append(delta)
                        onStreamingDelta(accumulated.toString())
                    }
                }
                accumulated.toString().trim()
            }
            if (reply.isBlank()) {
                lastErrorMessage = "Empty response"
                Result.failure(IllegalStateException("Firebase AI returned an empty response."))
            } else {
                lastErrorMessage = null
                Result.success(reply)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Firebase AI timed out after fallback attempt", e)
            lastErrorMessage = "Timed out"
            Result.failure(e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Firebase AI generation failed", e)
            lastErrorMessage = e.localizedMessage?.take(80) ?: "Unavailable"
            Result.failure(e)
        }
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel, PRIMARY_MODEL_NAME) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model $PRIMARY_MODEL_NAME timed out; failing over to $FALLBACK_MODEL_NAME", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model $PRIMARY_MODEL_NAME hit transient error; failing over to $FALLBACK_MODEL_NAME", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel, FALLBACK_MODEL_NAME) }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    companion object {
        private const val TAG = "FirebaseAiSpecialist"
        const val PRIMARY_MODEL_NAME = "gemini-4-hydrogen"
        const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L

        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable", "overloaded", "high demand", "resource exhausted",
            "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
        )

        private val EMAIL_REGEX = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
        private val UPI_ID_REGEX = Regex("\\b[A-Za-z0-9._-]{2,}@(?:upi|ybl|ibl|axl|okhdfcbank|okaxis|okicici|oksbi|paytm|apl|fbl|icici|sbi|hdfcbank)\\b", RegexOption.IGNORE_CASE)
        private val CARD_OR_ACCOUNT_REGEX = Regex("\\b(?:\\d[\\s-]?){13,19}\\b")
        private val AADHAAR_REGEX = Regex("\\b\\d{4}[\\s-]\\d{4}[\\s-]\\d{4}\\b")
        private val PAN_REGEX = Regex("\\b[A-Z]{5}\\d{4}[A-Z]\\b")
        private val OTP_CONTEXT_REGEX = Regex("\\b(?:otp|one[- ]?time\\s+password|verification\\s+code|cvv|mpin|upi\\s+pin|atm\\s+pin|passcode|password\\s*(?:is|:|=))\\b", RegexOption.IGNORE_CASE)
        private val API_KEY_OR_TOKEN_REGEX = Regex("\\b(?:AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z]{16,}|ghp_[0-9A-Za-z]{20,}|Bearer\\s+[0-9A-Za-z._-]{16,})\\b")
        private val PHONE_REGEX = Regex("\\+?\\d[\\d\\s().-]{8,16}\\d")
        private val PACKAGE_ID_REGEX = Regex("\\b(?:com|org|net|in|io)\\.[a-z0-9_]+(?:\\.[a-z0-9_]+){1,4}\\b")
        private val PRIVATE_URL_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
        private val SENSITIVE_URL_PARAMETER_REGEX = Regex(
            "(?i)(?:[?&]|%3[fF]|%26)(?:password|passwd|pwd|otp|one_time_password|access_token|refresh_token|token|auth|authorization|session|sessionid|api_key|apikey|secret|pin|cvv|card_number|account_number|upi_id|aadhaar|pan|ssn)=([^&#]+)"
        )

        /**
         * Returns true if [raw] contains high-sensitivity secrets (OTPs, passwords/PINs,
         * UPI IDs, bank card/account numbers, PAN/Aadhaar IDs, or API keys/tokens).
         * Cloud escalation is HARD-BLOCKED whenever this returns true.
         */
        fun containsSensitivePersonalSecrets(raw: String): Boolean {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return false
            return OTP_CONTEXT_REGEX.containsMatchIn(trimmed) ||
                UPI_ID_REGEX.containsMatchIn(trimmed) ||
                CARD_OR_ACCOUNT_REGEX.containsMatchIn(trimmed) ||
                AADHAAR_REGEX.containsMatchIn(trimmed) ||
                PAN_REGEX.containsMatchIn(trimmed) ||
                API_KEY_OR_TOKEN_REGEX.containsMatchIn(trimmed) ||
                SENSITIVE_URL_PARAMETER_REGEX.containsMatchIn(trimmed)
        }

        /**
         * Tier-1 Outbound Privacy Firewall: strips emails, UPI IDs, bank cards, Aadhaar/PAN,
         * API keys, phone numbers, Android package IDs, and raw URLs before any text leaves the device.
         */
        fun sanitizeOutboundText(raw: String): String {
            var clean = raw.trim()
            if (clean.isEmpty()) return ""
            clean = API_KEY_OR_TOKEN_REGEX.replace(clean, "[redacted-secret]")
            clean = UPI_ID_REGEX.replace(clean, "[redacted-upi]")
            clean = EMAIL_REGEX.replace(clean, "[redacted-email]")
            clean = AADHAAR_REGEX.replace(clean, "[redacted-id]")
            clean = PAN_REGEX.replace(clean, "[redacted-id]")
            clean = CARD_OR_ACCOUNT_REGEX.replace(clean, "[redacted-card]")
            clean = PHONE_REGEX.replace(clean, "[redacted-number]")
            clean = PACKAGE_ID_REGEX.replace(clean, "[app]")
            clean = PRIVATE_URL_REGEX.replace(clean, "[link]")
            return clean.replace(Regex("\\s+"), " ").trim().take(1_200)
        }
    }
}
