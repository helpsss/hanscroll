package com.hanzhi.ai

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Immutable
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout

enum class AiExplainMode(val label: String) {
    SENTENCE("Sentence Breakdown"),
    WORD_OR_IDIOM("Usage & Idiom"),
    CHARACTER_ETYMOLOGY("Character Origin")
}

@Immutable
data class AiExplainRequest(
    val mode: AiExplainMode,
    val subject: String,
    val pinyin: String = "",
    val definition: String = "",
    val contextSentence: String = "",
    val sourceTitle: String = ""
)

@Immutable
sealed interface AiExplainState {
    data object Idle : AiExplainState
    data object Loading : AiExplainState
    data class Streaming(val text: String) : AiExplainState
    data class Success(val text: String) : AiExplainState
    data class Error(val message: String) : AiExplainState
}

/**
 * Gemini-powered Chinese language tutor backed by Firebase AI Logic.
 * Lazily initializes models so App Check is always installed first, streams responses live,
 * caches completed explanations in memory, and fails over cleanly on transient timeouts/5xx.
 */
class HanzhiAiService(context: Context) {

    private val appContext: Context = context.applicationContext

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.LOW
                }
            },
            systemInstruction = systemInstructionContent()
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = generationConfig {
                temperature = 0.35f
                maxOutputTokens = 2048
                thinkingConfig = thinkingConfig {
                    thinkingLevel = ThinkingLevel.MINIMAL
                }
            },
            systemInstruction = systemInstructionContent()
        )
    }

    private val cacheLock = Any()
    private val responseCache = object : LinkedHashMap<String, String>(80, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > 80
        }
    }

    private fun ensureFirebaseReady(): Boolean {
        if (FirebaseApp.getApps(appContext).isNotEmpty()) return true
        return FirebaseApp.initializeApp(appContext) != null
    }

    fun explainStream(request: AiExplainRequest, forceRefresh: Boolean = false): Flow<AiExplainState> = flow {
        val cacheKey = buildCacheKey(request)
        if (!forceRefresh) {
            val cached = synchronized(cacheLock) { responseCache[cacheKey] }
            if (!cached.isNullOrBlank()) {
                emit(AiExplainState.Success(cached))
                return@flow
            }
        }

        if (!ensureFirebaseReady()) {
            Log.e(TAG, "FirebaseApp is not initialized — google-services.json was missing when this APK was built.")
            emit(
                AiExplainState.Error(
                    "Firebase is not configured in this APK build (missing google-services.json). " +
                        "If you built this APK via GitHub Actions, add GOOGLE_SERVICES_JSON to your repository secrets and rebuild."
                )
            )
            return@flow
        }

        emit(AiExplainState.Loading)
        val prompt = buildPrompt(request)

        try {
            val text = streamWithModel(primaryModel, PRIMARY_TIMEOUT_MS, prompt) { partial ->
                emit(AiExplainState.Streaming(partial))
            }
            if (text.isNotBlank()) {
                synchronized(cacheLock) { responseCache[cacheKey] = text }
                emit(AiExplainState.Success(text))
            } else {
                emit(AiExplainState.Error("No explanation was returned. Tap Retry to try again."))
            }
        } catch (t: Throwable) {
            if (t is CancellationException && t !is TimeoutCancellationException) throw t

            if (isAppCheckError(t)) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "AI call hit App Check error; attempting forced App Check token refresh", t)
                val refreshResult = try {
                    withTimeout(APP_CHECK_REFRESH_TIMEOUT_MS) {
                        fetchAppCheckToken(forceRefresh = true)
                    }
                } catch (refreshErr: Throwable) {
                    if (refreshErr is CancellationException && refreshErr !is TimeoutCancellationException) {
                        throw refreshErr
                    }
                    Result.failure(refreshErr)
                }

                if (refreshResult.isSuccess) {
                    try {
                        val retriedText = streamWithModel(primaryModel, PRIMARY_TIMEOUT_MS, prompt) { partial ->
                            emit(AiExplainState.Streaming(partial))
                        }
                        if (retriedText.isNotBlank()) {
                            synchronized(cacheLock) { responseCache[cacheKey] = retriedText }
                            emit(AiExplainState.Success(retriedText))
                        } else {
                            emit(AiExplainState.Error("No explanation was returned. Tap Retry to try again."))
                        }
                        return@flow
                    } catch (retryErr: Throwable) {
                        if (retryErr is CancellationException && retryErr !is TimeoutCancellationException) {
                            throw retryErr
                        }
                        Log.e(TAG, "AI retry after App Check token refresh failed", retryErr)
                        emit(AiExplainState.Error(appCheckDiagnosticMessage(retryErr, null)))
                        return@flow
                    }
                } else {
                    val underlying = refreshResult.exceptionOrNull()
                    Log.e(TAG, "Forced App Check token refresh failed", underlying ?: t)
                    emit(AiExplainState.Error(appCheckDiagnosticMessage(t, underlying)))
                    return@flow
                }
            }

            if (isTransientFailoverError(t)) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Primary AI model hit transient failure; falling back to $FALLBACK_MODEL", t)
                try {
                    val fallbackText = streamWithModel(fallbackModel, FALLBACK_TIMEOUT_MS, prompt) { partial ->
                        emit(AiExplainState.Streaming(partial))
                    }
                    if (fallbackText.isNotBlank()) {
                        synchronized(cacheLock) { responseCache[cacheKey] = fallbackText }
                        emit(AiExplainState.Success(fallbackText))
                    } else {
                        emit(AiExplainState.Error("No explanation was returned. Tap Retry to try again."))
                    }
                    return@flow
                } catch (fallbackErr: Throwable) {
                    if (fallbackErr is CancellationException && fallbackErr !is TimeoutCancellationException) {
                        throw fallbackErr
                    }
                    Log.e(TAG, "Fallback AI explanation failed", fallbackErr)
                    emit(AiExplainState.Error(userFriendlyError(fallbackErr)))
                    return@flow
                }
            }

            Log.e(TAG, "AI explanation failed", t)
            emit(AiExplainState.Error(userFriendlyError(t)))
        }
    }

    private suspend fun streamWithModel(
        model: GenerativeModel,
        timeoutMs: Long,
        prompt: String,
        onPartial: suspend (String) -> Unit
    ): String {
        val buffer = StringBuilder()
        withTimeout(timeoutMs) {
            model.generateContentStream(prompt).collect { chunk ->
                val piece = chunk.text
                if (!piece.isNullOrEmpty()) {
                    buffer.append(piece)
                    onPartial(buffer.toString())
                }
            }
        }
        return buffer.toString().trim()
    }

    private fun isAppCheckError(t: Throwable): Boolean {
        val msg = t.message.orEmpty().lowercase()
        val causeMsg = t.cause?.message.orEmpty().lowercase()
        return "app check" in msg || "app check" in causeMsg || "attestation" in msg
    }

    private fun appCheckDiagnosticMessage(primaryErr: Throwable, tokenErr: Throwable?): String {
        val initStatus = appCheckStatusMessage
        val detail = tokenErr?.localizedMessage?.takeIf { it.isNotBlank() }
            ?: initStatus
            ?: primaryErr.localizedMessage?.takeIf { it.isNotBlank() }
        return if (!detail.isNullOrBlank() && !detail.equals(primaryErr.localizedMessage, ignoreCase = true)) {
            "App Check verification failed ($detail). If this APK was sideloaded from GitHub, check reCAPTCHA/App Check settings for com.hanzhi.app."
        } else {
            "App Check verification failed (${detail ?: "invalid token"}). Check your device clock/network, or verify reCAPTCHA/App Check allows non-Play-Store installs for com.hanzhi.app."
        }
    }

    private fun isTransientFailoverError(t: Throwable): Boolean {
        if (t is TimeoutCancellationException || t is RequestTimeoutException || t is QuotaExceededException) {
            return true
        }
        if (t is ServerException) {
            val msg = t.message.orEmpty().lowercase()
            if ("app check" in msg || "400" in msg || "401" in msg || "403" in msg) {
                return false
            }
            if ("429" in msg || "503" in msg || "504" in msg ||
                "unavailable" in msg || "overloaded" in msg || "high demand" in msg ||
                "quota" in msg || "rate limit" in msg || "resource_exhausted" in msg
            ) {
                return true
            }
        }
        return false
    }

    private fun userFriendlyError(t: Throwable): String {
        val raw = t.localizedMessage.orEmpty()
        return when {
            t is TimeoutCancellationException || t is RequestTimeoutException ->
                "The explanation request timed out. Check your connection and tap Retry."
            t is QuotaExceededException || raw.contains("429") ->
                "AI service is busy right now. Please try again in a moment."
            raw.contains("Unable to resolve host", ignoreCase = true) ||
                raw.contains("Failed to connect", ignoreCase = true) ||
                raw.contains("network", ignoreCase = true) ->
                "You appear to be offline. Connect to the internet to use AI explanations."
            raw.isNotBlank() -> raw
            else -> "Could not generate an explanation right now. Please try again."
        }
    }

    private fun buildCacheKey(req: AiExplainRequest): String {
        return "${req.mode.name}|${req.subject.trim()}|${req.pinyin.trim()}|${req.contextSentence.trim().take(120)}"
    }

    private fun systemInstructionContent() = content {
        text(
            "You are a concise, scholarly Mandarin Chinese tutor inside a Chinese reading app. " +
                "Give accurate, learner-friendly explanations in clear English with tone-marked pinyin in parentheses after Chinese terms. " +
                "Be direct and structured with short plain headings (no long preambles, no filler, no markdown tables). " +
                "Keep responses scannable on a phone screen (around 120–240 words)."
        )
    }

    private fun buildPrompt(req: AiExplainRequest): String = when (req.mode) {
        AiExplainMode.SENTENCE -> buildString {
            appendLine("Explain this Mandarin Chinese sentence for an intermediate-to-advanced learner:")
            appendLine("Sentence: ${req.subject}")
            if (req.sourceTitle.isNotBlank()) {
                appendLine("Source context: ${req.sourceTitle}")
            }
            appendLine()
            appendLine("Cover briefly:")
            appendLine("1. Natural meaning (one clear English sentence)")
            appendLine("2. Grammar & structure (key patterns, particles, or word order)")
            appendLine("3. Notable words, idioms, or literary nuance (only the tricky parts)")
        }

        AiExplainMode.WORD_OR_IDIOM -> buildString {
            appendLine("Explain this Mandarin Chinese word, expression, or idiom:")
            appendLine("Term: ${req.subject}")
            if (req.pinyin.isNotBlank()) appendLine("Pinyin: ${req.pinyin}")
            if (req.definition.isNotBlank()) appendLine("Dictionary gloss: ${req.definition}")
            if (req.contextSentence.isNotBlank()) appendLine("Context sentence: ${req.contextSentence}")
            appendLine()
            appendLine("Cover briefly:")
            appendLine("1. Core meaning & literal-to-figurative bridge (especially if it is an idiom/chengyu or compound)")
            appendLine("2. Register, tone & nuance (formal/literary/colloquial, subtle connotations)")
            if (req.contextSentence.isNotBlank()) {
                appendLine("3. How it works specifically in the context sentence above")
            } else {
                appendLine("3. One natural short example sentence (Hanzi + pinyin + English)")
            }
        }

        AiExplainMode.CHARACTER_ETYMOLOGY -> buildString {
            val subject = req.subject.trim()
            val uniqueChars = subject.toList().distinct().joinToString("")
            val isSingle = subject.length == 1
            val isReduplicated = subject.length == 2 && subject[0] == subject[1]
            when {
                isSingle -> appendLine("Explain how the Chinese character \"$subject\" represents its concept:")
                isReduplicated -> appendLine(
                    "Explain how the character \"${subject[0]}\" represents its concept, and briefly note how reduplicating it to \"$subject\" affects the tone or meaning:"
                )
                else -> appendLine(
                    "Break down how each unique character in \"$subject\" ($uniqueChars) represents its concept and combines to form the whole word:"
                )
            }
            if (req.pinyin.isNotBlank()) appendLine("Pinyin: ${req.pinyin}")
            if (req.definition.isNotBlank()) appendLine("Meaning: ${req.definition}")
            appendLine()
            appendLine("Strict accuracy rules:")
            appendLine("- Always verify the character's Traditional / historical form (繁體字) first when analyzing a Simplified character.")
            appendLine("- Only name components that actually appear in the simplified or traditional glyph. If Simplified Chinese replaced an older phonetic or semantic part with a shorthand (for example, 轻 ← 輕 where 車 + phonetic 巠 was simplified to 车 + 圣, NOT 京; or 又 replacing complex parts), state the real historical component and the simplification clearly.")
            appendLine("- Do not invent folk etymologies or guess a phonetic component; if a component's historical origin is uncertain, say so plainly.")
            appendLine()
            appendLine("Cover briefly:")
            appendLine("1. Structure & components (traditional form if different, semantic radical, phonetic component, and any simplification shorthand)")
            appendLine("2. Conceptual evolution (how the original image or components connect to the modern meaning)")
            appendLine("3. Memory anchor (one crisp takeaway sentence to remember it)")
        }
    }

    companion object {
        private const val TAG = "HanzhiAiService"
        private const val PRIMARY_MODEL = "gemini-4-hydrogen"
        private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
        private const val PRIMARY_TIMEOUT_MS = 25_000L
        private const val FALLBACK_TIMEOUT_MS = 35_000L
        private const val APP_CHECK_REFRESH_TIMEOUT_MS = 12_000L
    }
}
