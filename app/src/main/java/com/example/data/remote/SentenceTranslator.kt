package com.example.data.remote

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
 * Caches responses in memory and falls back cleanly with a Result failure when offline.
 */
class SentenceTranslator {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .build()

    private val cache = ConcurrentHashMap<String, String>()

    suspend fun translateToEnglish(chineseText: String): Result<String> = withContext(Dispatchers.IO) {
        val text = chineseText.trim()
        if (text.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty text."))
        }
        cache[text]?.let { cached ->
            return@withContext Result.success(cached)
        }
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
                    cache[text] = decoded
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
