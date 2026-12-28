package com.example.util

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import java.net.URLEncoder

/**
 * Launches the Pleco Chinese Dictionary Android app directly to a word's definition screen
 * using Pleco's official x-callback-url API (`plecoapi://x-callback-url/df`).
 */
object PlecoLauncher {

    fun openDefinition(context: Context, hanzi: String, pinyin: String = ""): Boolean {
        val cleanHw = hanzi.trim()
        if (cleanHw.isEmpty()) return false

        val encodedHw = URLEncoder.encode(cleanHw, "UTF-8")
        val encodedPy = pinyin.trim().takeIf { it.isNotEmpty() }?.let { URLEncoder.encode(it, "UTF-8") }

        val primaryUri = buildString {
            append("plecoapi://x-callback-url/df?hw=")
            append(encodedHw)
            if (!encodedPy.isNullOrEmpty()) {
                append("&py=")
                append(encodedPy)
            }
        }
        if (tryStartViewIntent(context, primaryUri)) return true

        // Fallback to Pleco search URL if df handler wasn't matched
        val searchUri = "plecoapi://x-callback-url/s?q=$encodedHw"
        if (tryStartViewIntent(context, searchUri)) return true

        Toast.makeText(
            context,
            "Pleco app is not installed on this device.",
            Toast.LENGTH_SHORT
        ).show()
        return false
    }

    fun openSearch(context: Context, chineseText: String): Boolean {
        val clean = chineseText.trim()
        if (clean.isEmpty()) return false
        val encoded = URLEncoder.encode(clean, "UTF-8")
        if (tryStartViewIntent(context, "plecoapi://x-callback-url/s?q=$encoded")) return true
        if (tryStartViewIntent(context, "plecoapi://x-callback-url/df?hw=$encoded")) return true
        Toast.makeText(
            context,
            "Pleco app is not installed on this device.",
            Toast.LENGTH_SHORT
        ).show()
        return false
    }

    fun openGoogleTranslate(context: Context, chineseText: String): Boolean {
        val clean = chineseText.trim()
        if (clean.isEmpty()) return false
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return openWebUrl(
            context,
            "https://translate.google.com/?sl=zh-CN&tl=en&text=$encoded&op=translate"
        )
    }

    fun openDeepL(context: Context, chineseText: String): Boolean {
        val clean = chineseText.trim()
        if (clean.isEmpty()) return false
        // DeepL fragment expects %20 for spaces rather than +
        val encoded = URLEncoder.encode(clean, "UTF-8").replace("+", "%20")
        return openWebUrl(
            context,
            "https://www.deepl.com/translator#zh/en/$encoded"
        )
    }

    fun openMdbg(context: Context, chineseText: String): Boolean {
        val clean = chineseText.trim()
        if (clean.isEmpty()) return false
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return openWebUrl(
            context,
            "https://www.mdbg.net/chinese/dictionary?page=worddict&wdrst=0&wdqb=$encoded"
        )
    }

    private fun openWebUrl(context: Context, url: String): Boolean {
        if (tryStartViewIntent(context, url)) return true
        Toast.makeText(context, "No browser app found to open link.", Toast.LENGTH_SHORT).show()
        return false
    }

    private fun tryStartViewIntent(context: Context, uriString: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uriString)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
