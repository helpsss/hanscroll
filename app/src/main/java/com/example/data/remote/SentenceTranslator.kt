package com.example.data.remote

import com.example.data.local.TranslationCacheDao
import com.example.data.local.TranslationCacheEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Fetches live Chinese-to-English word and sentence translations using the public MyMemory API.
 * Permanently persists every downloaded translation in Room (`translation_cache`) and keeps
 * a fast in-memory cache so repeated lookups work instantaneously offline forever.
 */
class SentenceTranslator(
    private val cacheDao: TranslationCacheDao? = null
) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val memoryCache = ConcurrentHashMap<String, String>()

    suspend fun getCached(chineseText: String): String? = withContext(Dispatchers.IO) {
        val text = chineseText.trim()
        if (text.isEmpty()) return@withContext null
        memoryCache[text]?.let { return@withContext it }
        val dbHit = try {
            cacheDao?.get(text)?.translatedText?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
        if (dbHit != null) {
            memoryCache[text] = dbHit
        }
        dbHit
    }

    suspend fun translateToEnglish(
        chineseText: String,
        kind: String = if (chineseText.trim().length <= 4) "word" else "sentence"
    ): Result<String> = withContext(Dispatchers.IO) {
        val text = chineseText.trim()
        if (text.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty text."))
        }
        // 1. Check in-memory cache
        memoryCache[text]?.let { cached ->
            return@withContext Result.success(cached)
        }
        // 2. Check permanent Room SQLite cache
        val persisted = try {
            cacheDao?.get(text)?.translatedText?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }
        if (persisted != null) {
            memoryCache[text] = persisted
            return@withContext Result.success(persisted)
        }
        // 3. Download once and cache permanently
        try {
            val encoded = URLEncoder.encode(text.take(480), "UTF-8")
            val url = "https://api.mymemory.translated.net/get?q=$encoded&langpair=zh-CN|en"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(
                        IllegalStateException("Translation service unavailable (HTTP ${response.code}).")
                    )
                }
                val body = response.body?.string()
                    ?: return@withContext Result.failure(IllegalStateException("Empty translation response."))
                val json = JSONObject(body)
                val status = json.optInt("responseStatus", 200)
                val translated = json.optJSONObject("responseData")
                    ?.optString("translatedText", "")
                    ?.trim()
                    .orEmpty()

                if (status != 200 || translated.isEmpty() || translated.startsWith("MYMEMORY WARNING", ignoreCase = true)) {
                    Result.failure(IllegalStateException("Could not translate this text right now."))
                } else {
                    val decoded = decodeHtmlEntities(translated)
                    memoryCache[text] = decoded
                    try {
                        cacheDao?.upsert(
                            TranslationCacheEntity(
                                sourceText = text,
                                translatedText = decoded,
                                kind = kind,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    } catch (_: Exception) {
                        // Still return successful translation even if cache write fails
                    }
                    Result.success(decoded)
                }
            }
        } catch (e: Exception) {
            Result.failure(
                IllegalStateException(e.localizedMessage ?: "Offline — unable to reach translation service.")
            )
        }
    }

    private fun decodeHtmlEntities(input: String): String {
        return input
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }
}
