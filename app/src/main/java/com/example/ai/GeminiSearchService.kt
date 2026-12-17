package com.example.ai

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import com.google.firebase.appcheck.FirebaseAppCheck
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

sealed interface GeminiAnswerUiState {
    data object Idle : GeminiAnswerUiState
    data class Loading(val query: String) : GeminiAnswerUiState
    data class Streaming(val query: String, val text: String) : GeminiAnswerUiState
    data class Success(val query: String, val text: String) : GeminiAnswerUiState
    data class Error(val query: String, val message: String) : GeminiAnswerUiState
    data class Dismissed(val query: String) : GeminiAnswerUiState
}

val GeminiAnswerUiState.isVisible: Boolean
    get() = this is GeminiAnswerUiState.Loading ||
        this is GeminiAnswerUiState.Streaming ||
        this is GeminiAnswerUiState.Success ||
        this is GeminiAnswerUiState.Error

val GeminiAnswerUiState.queryOrNull: String?
    get() = when (this) {
        is GeminiAnswerUiState.Idle -> null
        is GeminiAnswerUiState.Loading -> query
        is GeminiAnswerUiState.Streaming -> query
        is GeminiAnswerUiState.Success -> query
        is GeminiAnswerUiState.Error -> query
        is GeminiAnswerUiState.Dismissed -> query
    }

class GeminiSearchService(
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class CachedAnswer(val text: String, val storedAtMs: Long)

    private val warmedUp = AtomicBoolean(false)
    private val cacheLock = Any()
    private val answerCache = object : LinkedHashMap<String, CachedAnswer>(MAX_CACHE_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedAnswer>?): Boolean =
            size > MAX_CACHE_ENTRIES
    }

    private val searchSystemInstruction by lazy {
        content {
            text(
                "Answer the user's search query directly in 1 to 2 short sentences, or up to 3 brief bullet points for steps or lists. " +
                    "Start with the answer immediately with no greeting or filler. " +
                    "Reply in the exact same language as the query (such as Sorani Kurdish, Arabic, Turkish, Persian, or English). " +
                    "For a website or brand name alone, write one brief sentence describing it. " +
                    "Never use markdown headings, tables, or code fences."
            )
        }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                temperature = 0.2f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = searchSystemInstruction
        )

    private val primaryModel: GenerativeModel by lazy {
        // Ultra-fast model with MINIMAL thinking for lowest time-to-first-token on search answers.
        createModel(modelName = PRIMARY_MODEL_NAME, level = ThinkingLevel.MINIMAL)
    }

    private val fallbackModel: GenerativeModel by lazy {
        // gemini-4-hydrogen defaults to HIGH thinking and rejects MINIMAL with HTTP 400.
        createModel(modelName = FALLBACK_MODEL_NAME, level = ThinkingLevel.LOW)
    }

    /**
     * Pre-fetches the App Check token and initializes the lazy model client off the main thread
     * after startup so the user's first search does not pay cold-start overhead.
     */
    suspend fun warmUp(context: Context) {
        if (!warmedUp.compareAndSet(false, true)) return
        withContext(Dispatchers.IO) {
            runCatching {
                if (FirebaseApp.getApps(context).isNotEmpty()) {
                    FirebaseAppCheck.getInstance()
                        .getAppCheckToken(false)
                        .addOnFailureListener { err ->
                            Log.d(TAG, "Background App Check warm-up skipped: ${err.message}")
                        }
                    primaryModel
                } else {
                    warmedUp.set(false)
                }
            }.onFailure { err ->
                warmedUp.set(false)
                Log.d(TAG, "Background Gemini warm-up skipped: ${err.message}")
            }
        }
    }

    fun getCachedAnswer(rawQuery: String): String? {
        val key = cacheKey(rawQuery)
        if (key.isEmpty()) return null
        val now = clockMs()
        synchronized(cacheLock) {
            val entry = answerCache[key] ?: return null
            if (now - entry.storedAtMs > CACHE_TTL_MS) {
                answerCache.remove(key)
                return null
            }
            return entry.text
        }
    }

    internal fun putCachedAnswer(rawQuery: String, answer: String) {
        val key = cacheKey(rawQuery)
        val trimmed = answer.trim()
        if (key.isEmpty() || trimmed.isEmpty()) return
        synchronized(cacheLock) {
            answerCache[key] = CachedAnswer(trimmed, clockMs())
        }
    }

    fun clearCache() {
        synchronized(cacheLock) {
            answerCache.clear()
        }
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            return isTransientErrorMessage(e.message)
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun streamAnswer(
        query: String,
        forceRefresh: Boolean = false,
        allowCache: Boolean = true,
        onAttemptStarted: () -> Unit,
        onPartial: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        if (allowCache && !forceRefresh) {
            getCachedAnswer(query)?.let { return@withContext it }
        }
        val result = runWithFallback { model ->
            onAttemptStarted()
            val accumulated = StringBuilder()
            model.generateContentStream(query).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    accumulated.append(delta)
                    onPartial(accumulated.toString())
                }
            }
            accumulated.toString()
        }
        val cleaned = result.trim()
        if (allowCache && cleaned.isNotEmpty()) {
            putCachedAnswer(query, cleaned)
        }
        cleaned
    }

    companion object {
        private const val TAG = "GeminiSearchService"
        internal const val PRIMARY_MODEL_NAME = "gemini-3.5-flash-lite"
        internal const val FALLBACK_MODEL_NAME = "gemini-4-hydrogen"
        internal const val PRIMARY_TIMEOUT_MS = 12_000L
        internal const val FALLBACK_TIMEOUT_MS = 25_000L
        internal const val MAX_CACHE_ENTRIES = 40
        internal const val CACHE_TTL_MS = 10 * 60 * 1000L

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded"
        )

        fun normalizeQuery(raw: String?): String =
            raw.orEmpty().trim().replace(WHITESPACE_REGEX, " ")

        private fun cacheKey(raw: String?): String =
            normalizeQuery(raw).lowercase(Locale.ROOT)

        fun shouldAnswerQuery(rawQuery: String?): Boolean {
            val clean = normalizeQuery(rawQuery)
            if (clean.isEmpty()) return false
            if (clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true) ||
                clean.startsWith("kurd://", ignoreCase = true)
            ) {
                return false
            }
            return clean.length >= 2 || clean.endsWith('?') || clean.endsWith('؟')
        }

        fun isTransientErrorMessage(rawMessage: String?): Boolean {
            val message = rawMessage.orEmpty().lowercase()
            if (message.isBlank()) return false
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
    }
}
