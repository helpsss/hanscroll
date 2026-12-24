package com.example

import com.example.data.dictionary.CcCedictStore
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.HanLpEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DictionaryAndHanLpTest {

    @Test
    fun ccCedictLoadsAndLooksUpCompoundsAndPolyphonicChars() {
        val asset = File("src/main/assets/cc_cedict.tsv.gz")
        assertTrue("cc_cedict.tsv.gz must exist at ${asset.absolutePath}", asset.exists())
        asset.inputStream().use { stream ->
            assertTrue(CcCedictStore.loadFromGzipStream(stream))
        }
        assertTrue("Expected >120,000 CC-CEDICT entries, got ${CcCedictStore.size}", CcCedictStore.size > 120_000)

        val field = ChineseDictionary.lookup("田")
        assertNotNull(field)
        assertTrue(field!!.definition.contains("field", ignoreCase = true))

        val ceiling = ChineseDictionary.lookup("天花板")
        assertNotNull(ceiling)
        assertTrue(ceiling!!.definition.contains("ceiling", ignoreCase = true))

        val idiom = ChineseDictionary.lookup("不知不觉")
        assertNotNull(idiom)
        assertTrue(idiom!!.definition.contains("unconscious", ignoreCase = true))

        val laptop = ChineseDictionary.lookup("笔记本电脑")
        assertNotNull(laptop)
        assertTrue(laptop!!.definition.contains("laptop", ignoreCase = true))

        val doorPlate = ChineseDictionary.lookup("门牌")
        assertNotNull(doorPlate)
        assertTrue(doorPlate!!.definition.contains("door", ignoreCase = true))

        // Curated polyphonic readings must take priority over rare/surname readings
        val green = ChineseDictionary.lookup("绿")
        assertNotNull(green)
        assertEquals("lǜ", green!!.pinyin)
        assertTrue(green.definition.contains("green", ignoreCase = true))

        // Dictionary search across 121k+ CC-CEDICT entries (Hanzi, Pinyin, English)
        val hits = ChineseDictionary.search("笔记本电脑")
        assertTrue(hits.any { it.hanzi == "笔记本电脑" })
        val pinyinHits = ChineseDictionary.search("tianhuaban")
        assertTrue("Expected 天花板 in pinyin search hits", pinyinHits.any { it.hanzi == "天花板" })
        val enHits = ChineseDictionary.search("two birds with one stone")
        assertTrue(enHits.any { it.hanzi == "一举两得" })

        // Character breakdown works for detected character names too
        val breakdown = ChineseDictionary.characterBreakdown("周明瑞")
        assertTrue("Expected breakdown for 周明瑞 to contain characters, got '$breakdown'", breakdown.contains("明") && breakdown.contains("瑞"))

        // Starter stories start unread & unbookmarked
        val starters = com.example.data.local.StarterLibrary.starterArticles()
        assertTrue(starters.all { !it.isBookmarked && it.scrollProgress == 0f && it.lastReadAt == 0L })
    }

    @Test
    fun hanLpSegmentsCompoundsAndDetectsNames() {
        assertTrue("HanLP portable 1.8.5 must initialize from classpath resources", HanLpEngine.ensureInitialized())

        val sample = "周明瑞缓缓睁开眼睛，看着天花板上的金色波纹，不知不觉站了起来。" +
            "林凡和陈默在北京大学图书馆讨论了这个问题。克莱恩·莫雷蒂点了点头，奥黛丽微微一笑。"

        val rawHanLp = HanLpEngine.segment(sample)
        println("Raw HanLP tokens: ${rawHanLp?.joinToString(" | ") { "${it.word}/${it.nature}" }}")
        val detectedNames = ChineseDictionary.detectCharacterNames(sample)
        println("Detected names: $detectedNames")
        assertTrue("Expected Chinese name 周明瑞 in $detectedNames", detectedNames.contains("周明瑞"))
        assertTrue("Expected Chinese name 林凡 in $detectedNames", detectedNames.contains("林凡"))
        assertTrue("Expected Chinese name 陈默 in $detectedNames", detectedNames.contains("陈默"))
        assertTrue("Expected foreign name 克莱恩 in $detectedNames", detectedNames.contains("克莱恩"))
        assertTrue("Expected foreign name 奥黛丽 in $detectedNames", detectedNames.contains("奥黛丽"))

        val (tokens, _) = ChineseDictionary.segmentParagraph(
            paragraph = "周明瑞看着天花板，不知不觉站了起来。",
            detectedNames = detectedNames
        )
        val texts = tokens.filter { it.isCjk }.map { it.text }
        println("Segmented tokens: $texts")
        assertTrue("Expected 周明瑞 kept together: $texts", texts.contains("周明瑞"))
        assertTrue("Expected 天花板 kept together: $texts", texts.contains("天花板"))
        assertTrue("Expected 不知不觉 kept together: $texts", texts.contains("不知不觉"))
        assertTrue("Expected 站/起来 recognized cleanly: $texts", texts.contains("起来"))

        // Verify HanLP contextual pinyin works for unknown/rare compounds
        val py = ChineseDictionary.fallbackPinyin("周明瑞")
        println("HanLP pinyin for 周明瑞: $py")
        assertTrue("Expected valid pinyin for 周明瑞, got '$py'", py.contains("zhōu") && py.contains("míng"))
    }
}
