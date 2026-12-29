package com.example

import com.example.data.dictionary.CcCedictStore
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.ClauseDiscourseSplitter
import com.example.data.dictionary.HanLpEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DictionaryAndHanLpTest {

    @Test
    fun ccCedictLoadsFullDictionaryWithHsk3AndSubtlexFrequency() {
        val asset = File("src/main/assets/cc_cedict.dat")
        assertTrue("cc_cedict.dat must exist at ${asset.absolutePath}", asset.exists())
        asset.inputStream().use { stream ->
            assertTrue(CcCedictStore.loadFromGzipStream(stream))
        }
        assertTrue("Expected >121,000 CC-CEDICT entries, got ${CcCedictStore.size}", CcCedictStore.size > 121_000)

        // Official 2025/2026 CLEC HSK 3.0 Syllabus (300 / 200 / 500 / 1000 / 1600 / 1800 / 5600)
        val hsk1 = ChineseDictionary.entriesByHsk(1)
        val hsk2 = ChineseDictionary.entriesByHsk(2)
        val hsk3 = ChineseDictionary.entriesByHsk(3)
        val hsk4 = ChineseDictionary.entriesByHsk(4)
        val hsk5 = ChineseDictionary.entriesByHsk(5)
        val hsk6 = ChineseDictionary.entriesByHsk(6)
        val hsk79 = ChineseDictionary.entriesByHsk(7)
        assertTrue("Expected HSK 1 in 290..310, got ${hsk1.size}", hsk1.size in 290..310)
        assertTrue("Expected HSK 2 in 190..210, got ${hsk2.size}", hsk2.size in 190..210)
        assertTrue("Expected HSK 3 in 480..510, got ${hsk3.size}", hsk3.size in 480..510)
        assertTrue("Expected HSK 4 in 970..1010, got ${hsk4.size}", hsk4.size in 970..1010)
        assertTrue("Expected HSK 5 in 1550..1620, got ${hsk5.size}", hsk5.size in 1550..1620)
        assertTrue("Expected HSK 6 in 1750..1820, got ${hsk6.size}", hsk6.size in 1750..1820)
        assertTrue("Expected HSK 7-9 in 5500..5650, got ${hsk79.size}", hsk79.size in 5500..5650)

        val field = ChineseDictionary.lookup("田")
        assertNotNull(field)
        assertTrue(field!!.definition.contains("field", ignoreCase = true))

        val ceiling = ChineseDictionary.lookup("天花板")
        assertNotNull(ceiling)
        assertTrue(ceiling!!.definition.contains("ceiling", ignoreCase = true))
        assertTrue("Expected 天花板 to have HSK or SUBTLEX frequency metadata", ceiling.hskLevel > 0 || ceiling.frequencyTier in 1..3)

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

        // Starter stories start unread, unbookmarked, sorted by HSK ascending, each with a unique cover
        val starters = com.example.data.local.StarterLibrary.starterArticles()
        assertEquals(15, starters.size)
        assertTrue(starters.all { !it.isBookmarked && it.scrollProgress == 0f && it.lastReadAt == 0L })
        assertEquals(starters.map { it.hskLevel }.sorted(), starters.map { it.hskLevel })
        assertEquals("Every starter reader must have its own unique coverKey", starters.size, starters.map { it.coverKey }.toSet().size)
    }

    @Test
    fun hanLpSegmentsCompoundsAndDetectsNames() {
        assertTrue("HanLP portable 1.8.5 must initialize from classpath resources", HanLpEngine.ensureInitialized())

        val sample = "周明瑞缓缓睁开眼睛，看着天花板上的金色波纹，不知不觉站了起来。" +
            "林凡和陈默在北京大学图书馆讨论了这个问题。克莱恩·莫雷蒂点了点头，奥黛丽微微一笑。"

        val detectedNames = ChineseDictionary.detectCharacterNames(sample)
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
        assertTrue("Expected 周明瑞 kept together: $texts", texts.contains("周明瑞"))
        assertTrue("Expected 天花板 kept together: $texts", texts.contains("天花板"))
        assertTrue("Expected 不知不觉 kept together: $texts", texts.contains("不知不觉"))
        assertTrue("Expected 站/起来 recognized cleanly: $texts", texts.contains("起来"))

        // Verify HanLP contextual pinyin works for unknown/rare compounds
        val py = ChineseDictionary.fallbackPinyin("周明瑞")
        assertTrue("Expected valid pinyin for 周明瑞, got '$py'", py.contains("zhōu") && py.contains("míng"))
    }

    @Test
    fun discourseClauseSplitterPreservesShortAndCorrelativesWhileSplittingLongSentences() {
        HanLpEngine.ensureInitialized()

        // 1. Short sentence with one comma must NOT be unnecessarily fragmented
        val shortSentence = "他推开木门，走进了温暖的茶馆。"
        val shortClauses = ClauseDiscourseSplitter.split(shortSentence)
        assertEquals("Short sentence should stay intact: $shortClauses", 1, shortClauses.size)

        // 2. Correlative pair (虽然...但是...) under length budget stays together
        val correlative = "虽然外面下着瓢泼大雨，但是茶馆里却十分暖和，让人不想离开。"
        val corrClauses = ClauseDiscourseSplitter.split(correlative)
        assertTrue(
            "Correlative 虽然...但是 should remain in the same clause: ${corrClauses.map { it.text }}",
            corrClauses.first().text.contains("虽然") && corrClauses.first().text.contains("但是")
        )

        // 3. Long multi-comma novel sentence MUST split cleanly at discourse boundaries
        val longNovel = "周明瑞缓缓睁开眼睛，看着天花板上微微晃动的吊灯，脑袋里仍残留着一阵剧烈的抽痛，他扶着桌沿站起身来，走到窗边拉开厚重的窗帘，却发现外面笼罩着一层淡淡的绯红月光，街角煤气路灯正安静地燃烧着。"
        val longClauses = ClauseDiscourseSplitter.split(longNovel)
        assertTrue(
            "Long 90+ char multi-comma sentence should split into 2..5 discourse clauses, got ${longClauses.size}: ${longClauses.map { it.text }}",
            longClauses.size in 2..5
        )
        // Reconstructing clauses covers the entire sentence
        assertEquals(0, longClauses.first().startOffset)
        assertEquals(longNovel.length, longClauses.last().endOffset)

        // Locating a token inside the middle of the long sentence picks the exact containing clause
        val targetOffset = longNovel.indexOf("窗帘")
        val located = ClauseDiscourseSplitter.splitAndLocate(longNovel, "窗帘", targetOffset)
        assertTrue(
            "Active clause must contain 窗帘, got '${located.activeClause.text}'",
            located.activeClause.text.contains("窗帘")
        )
    }

    @Test
    fun officialHsk3ReadingsAndCompositionalSplittingWorkCorrectly() {
        val asset = File("src/main/assets/cc_cedict.dat")
        assertTrue(asset.exists())
        asset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }
        assertTrue(HanLpEngine.ensureInitialized())

        // Official HSK 3.0 primary readings & beginner-friendly definitions
        val ba = ChineseDictionary.lookup("吧")
        assertNotNull(ba)
        assertEquals(1, ba!!.hskLevel)
        assertEquals("ba", ba.pinyin)
        assertTrue("Expected particle sense for 吧, got '${ba.primaryDefinition}'", ba.primaryDefinition.contains("particle", ignoreCase = true))

        val dou = ChineseDictionary.lookup("都")
        assertNotNull(dou)
        assertEquals(1, dou!!.hskLevel)
        assertEquals("dōu", dou.pinyin)
        assertTrue("Expected 'all' sense for 都, got '${dou.primaryDefinition}'", dou.primaryDefinition.contains("all", ignoreCase = true))

        val jia = ChineseDictionary.lookup("家")
        assertNotNull(jia)
        assertEquals(1, jia!!.hskLevel)
        assertEquals("jiā", jia.pinyin)
        assertTrue("Expected home/family sense for 家, got '${jia.primaryDefinition}'", jia.primaryDefinition.contains("home", ignoreCase = true) || jia.primaryDefinition.contains("family", ignoreCase = true))

        val xing = ChineseDictionary.lookup("行")
        assertNotNull(xing)
        assertEquals("xíng", xing!!.pinyin)

        // Compositional non-dictionary token '店里' must split into '店' + '里', while real dictionary entries '家里' / '心里' stay intact
        val (shopTokens, _) = ChineseDictionary.segmentParagraph("店里很干净，也很安静。")
        val shopWords = shopTokens.filter { it.isCjk }.map { it.text }
        assertTrue("Expected 店里 to be split into 店 and 里, got $shopWords", !shopWords.contains("店里") && shopWords.contains("店") && shopWords.contains("里"))

        val (homeTokens, _) = ChineseDictionary.segmentParagraph("他家里和心里都很踏实。")
        val homeWords = homeTokens.filter { it.isCjk }.map { it.text }
        assertTrue("Expected real dictionary words 家里 and 心里 to stay intact, got $homeWords", homeWords.contains("家里") && homeWords.contains("心里"))
    }

    @Test
    fun tatoebaStoreAndExampleProviderReturnAuthenticSentencesWithoutPlaceholders() {
        val dictAsset = File("src/main/assets/cc_cedict.dat")
        dictAsset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }
        val tatAsset = File("src/main/assets/tatoeba_zh.dat")
        assertTrue("tatoeba_zh.dat must exist", tatAsset.exists())
        tatAsset.inputStream().use { stream ->
            assertTrue(com.example.data.dictionary.TatoebaStore.loadFromGzipStream(stream))
        }
        assertTrue("Expected >10,000 direct HSK 3.0 examples, got ${com.example.data.dictionary.TatoebaStore.directCount}", com.example.data.dictionary.TatoebaStore.directCount > 10_000)
        assertTrue("Expected >20,000 Tatoeba pairs, got ${com.example.data.dictionary.TatoebaStore.tatoebaCount}", com.example.data.dictionary.TatoebaStore.tatoebaCount > 20_000)

        val baEx = com.example.data.dictionary.ExampleSentenceProvider.primaryExampleFor("吧", "ba", "particle", 1)
        assertNotNull("Expected authentic example for 吧", baEx)
        assertTrue("Example for 吧 must contain 吧: ${baEx!!.chinese}", baEx.chinese.contains("吧"))
        assertTrue("Example must have English translation", baEx.english.isNotBlank())
        assertTrue("Must not be legacy placeholder", !com.example.data.dictionary.ExampleSentenceProvider.isLegacyPlaceholder(baEx.chinese, baEx.english))

        val ceilingEx = com.example.data.dictionary.ExampleSentenceProvider.primaryExampleFor("天花板", "tiān huā bǎn", "ceiling", 0)
        assertNotNull("Expected Tatoeba example for non-HSK word 天花板", ceilingEx)
        assertTrue(ceilingEx!!.chinese.contains("天花板"))

        // Legacy placeholder detection works
        assertTrue(com.example.data.dictionary.ExampleSentenceProvider.isLegacyPlaceholder("这个句子里有「吧」。", "This sentence uses \"吧\"."))
        assertTrue(com.example.data.dictionary.ExampleSentenceProvider.isLegacyPlaceholder("他经常学习。", "He often studies."))

        // Rare nonsense word returns null rather than a fabricated placeholder
        val missingEx = com.example.data.dictionary.ExampleSentenceProvider.primaryExampleFor("龖龘龖", "dá dá dá", "rare", 0)
        assertEquals(null, missingEx)
    }

    @Test
    fun segmentCacheCodecRoundTripsAndLibrarySectionOrderIsOnlineFirst() {
        val dictAsset = File("src/main/assets/cc_cedict.dat")
        dictAsset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }
        HanLpEngine.ensureInitialized()

        val sampleBody = "周明瑞推开木门，走进店里。\n店里很安静。"
        val detectedNames = ChineseDictionary.detectCharacterNames(sampleBody)
        val (p1, nextIdx) = ChineseDictionary.segmentParagraph("周明瑞推开木门，走进店里。", sentenceOffset = 0, detectedNames = detectedNames)
        val (p2, _) = ChineseDictionary.segmentParagraph("店里很安静。", sentenceOffset = nextIdx, detectedNames = detectedNames)
        val payload = com.example.data.dictionary.CachedSegmentationPayload(
            titleTokens = ChineseDictionary.segmentParagraph("第一章", sentenceOffset = 0, detectedNames = detectedNames).first,
            bookTitleTokens = null,
            paragraphTokens = listOf(p1, p2),
            sentences = listOf("周明瑞推开木门，走进店里。", "店里很安静。")
        )
        val encoded = com.example.data.dictionary.SegmentCacheCodec.encode(payload)
        assertTrue("Encoded segment cache should be non-empty", encoded.isNotEmpty())

        val decoded = com.example.data.dictionary.SegmentCacheCodec.decode(encoded)
        assertNotNull("SegmentCacheCodec must decode cleanly", decoded)
        assertEquals(payload.paragraphTokens.size, decoded!!.paragraphTokens.size)
        assertEquals(payload.sentences, decoded.sentences)
        assertEquals(payload.titleTokens?.map { it.text }, decoded.titleTokens?.map { it.text })
        for (pIdx in payload.paragraphTokens.indices) {
            val origPara = payload.paragraphTokens[pIdx]
            val restPara = decoded.paragraphTokens[pIdx]
            assertEquals(origPara.size, restPara.size)
            for (tIdx in origPara.indices) {
                val orig = origPara[tIdx]
                val restored = restPara[tIdx]
                assertEquals(orig.text, restored.text)
                assertEquals(orig.isCjk, restored.isCjk)
                assertEquals(orig.isDetectedName, restored.isDetectedName)
                assertEquals(orig.sentenceIndex, restored.sentenceIndex)
                assertEquals(orig.entry?.hanzi, restored.entry?.hanzi)
            }
        }

        // Library tabs: Online on left, Local on right
        assertEquals(
            listOf(com.example.ui.library.LibrarySection.ONLINE, com.example.ui.library.LibrarySection.LOCAL),
            com.example.ui.library.LibrarySection.entries
        )
    }

    @Test
    fun pinyinSyllableSplittingAndUniversalToneColorsWorkCorrectly() {
        val dictAsset = File("src/main/assets/cc_cedict.dat")
        dictAsset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }

        // 天花板 must be space-separated so each syllable gets its own tone color (1, 1, 3)
        val ceiling = ChineseDictionary.lookup("天花板")
        assertNotNull(ceiling)
        assertEquals("tiān huā bǎn", ceiling!!.pinyin)
        val ceilingSyllables = com.example.data.dictionary.PinyinUtils.splitSyllables(ceiling.pinyin)
        assertEquals(listOf("tiān", "huā", "bǎn"), ceilingSyllables)
        assertEquals(
            listOf(1, 1, 3),
            ceilingSyllables.map { com.example.data.dictionary.PinyinUtils.toneOfSyllable(it) }
        )

        // Runtime fallback splitter handles unspaced and apostrophe pinyin
        assertEquals(
            listOf("tiān", "huā", "bǎn"),
            com.example.data.dictionary.PinyinUtils.splitSyllables("tiānhuābǎn")
        )
        assertEquals(
            listOf("píng", "ān"),
            com.example.data.dictionary.PinyinUtils.splitSyllables("píng’ān")
        )
        assertEquals(
            listOf("nǚ", "ér"),
            com.example.data.dictionary.PinyinUtils.splitSyllables("nǚ'ér")
        )

        // Universal tone colors are identical across Light and Dark modes
        for (tone in 1..5) {
            assertEquals(
                "Tone $tone must be identical in light and dark modes",
                com.example.ui.components.defaultToneColorFor(tone, isDark = false),
                com.example.ui.components.defaultToneColorFor(tone, isDark = true)
            )
        }
    }

    @Test
    fun ankiLearnAheadKeepsIntradayLearningCardsInRotation() {
        val now = 1_700_000_000_000L
        val cardA = com.example.data.local.SavedWordEntity(
            hanzi = "天花板",
            pinyin = "tiān huā bǎn",
            pinyinPlain = "tianhuaban",
            definition = "ceiling",
            cardState = com.example.data.local.CardState.LEARNING,
            nextReviewAt = now + 10 * 60_000L // +10m (within 20m learn-ahead)
        )
        val cardB = com.example.data.local.SavedWordEntity(
            hanzi = "茶馆",
            pinyin = "chá guǎn",
            pinyinPlain = "chaguan",
            definition = "teahouse",
            cardState = com.example.data.local.CardState.NEW,
            nextReviewAt = now
        )
        val cardC = com.example.data.local.SavedWordEntity(
            hanzi = "图书馆",
            pinyin = "tú shū guǎn",
            pinyinPlain = "tushuguan",
            definition = "library",
            cardState = com.example.data.local.CardState.NEW,
            nextReviewAt = now
        )

        // 1. When cardA was just rated (+10m) and other cards exist, anti-repeat moves it behind other cards (not front)
        val multi = com.example.data.srs.AnkiQueueBuilder.build(
            scopedWords = listOf(cardA, cardB, cardC),
            now = now,
            newRemaining = 20,
            reviewRemaining = 100,
            lastReviewedHanzi = "天花板"
        )
        assertEquals(3, multi.queue.size)
        assertTrue("Just-rated cardA should not be shown immediately back-to-back", multi.queue.first().hanzi != "天花板")
        assertTrue("cardA must remain in rotation via learn-ahead", multi.queue.any { it.hanzi == "天花板" })

        // 2. When cardA (+10m) is the ONLY remaining card, learn-ahead returns it immediately with no wait screen
        val solo = com.example.data.srs.AnkiQueueBuilder.build(
            scopedWords = listOf(cardA),
            now = now,
            newRemaining = 0,
            reviewRemaining = 0,
            lastReviewedHanzi = "天花板"
        )
        assertEquals(1, solo.queue.size)
        assertEquals("天花板", solo.queue.first().hanzi)
        assertEquals(null, solo.nextWaitMinutes)

        // 3. A learning card 30 minutes away (>20m learn-ahead) is NOT pulled ahead and reports wait minutes
        val farCard = cardA.copy(nextReviewAt = now + 30 * 60_000L)
        val waiting = com.example.data.srs.AnkiQueueBuilder.build(
            scopedWords = listOf(farCard),
            now = now,
            newRemaining = 0,
            reviewRemaining = 0
        )
        assertTrue(waiting.queue.isEmpty())
        assertEquals(30, waiting.nextWaitMinutes)
    }

    @Test
    fun ttsVoiceFilterDeduplicatesAliasesAndDropsUninstalledVoices() {
        val raw = listOf(
            com.example.audio.RawVoiceDescriptor("cmn-cn-x-ccc-local", "cmn", "CN", "cmn-CN", isNetworkRequired = false, quality = 400, features = emptySet()),
            com.example.audio.RawVoiceDescriptor("zh-cn-x-ccc-local", "zh", "CN", "zh-CN", isNetworkRequired = false, quality = 400, features = emptySet()),
            com.example.audio.RawVoiceDescriptor("cmn-cn-x-ccc-network", "cmn", "CN", "cmn-CN", isNetworkRequired = true, quality = 400, features = emptySet()),
            com.example.audio.RawVoiceDescriptor("zh-CN-language", "zh", "CN", "zh-CN", isNetworkRequired = false, quality = 400, features = emptySet()),
            com.example.audio.RawVoiceDescriptor("cmn-cn-x-ccd-local", "cmn", "CN", "cmn-CN", isNetworkRequired = false, quality = 400, features = emptySet()),
            com.example.audio.RawVoiceDescriptor("cmn-cn-x-cce-local", "cmn", "CN", "cmn-CN", isNetworkRequired = false, quality = 400, features = setOf("notInstalled")),
            com.example.audio.RawVoiceDescriptor("cmn-tw-x-ctc-local", "cmn", "TW", "cmn-TW", isNetworkRequired = false, quality = 400, features = emptySet())
        )

        val filtered = com.example.audio.TtsVoiceFilter.filterAndDeduplicate(raw)
        assertEquals("Expected 3 distinct installed speakers (Mainland 1, Mainland 2, Taiwan 1), got $filtered", 3, filtered.size)
        assertTrue(filtered.all { it.isOffline })
        assertEquals(listOf("Mainland 1", "Mainland 2", "Taiwan 1"), filtered.map { it.displayLabel })
    }

    @Test
    fun contextualPolyphonicReadingsAndWebnovelSegmentationWorkCorrectly() {
        val dictAsset = File("src/main/assets/cc_cedict.dat")
        dictAsset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }
        assertTrue(HanLpEngine.ensureInitialized())

        // 1. 只 keeps its official HSK 1 primary reading zhī (measure word) and retains [zhǐ] (only) as alternate
        val zhi = ChineseDictionary.lookupBase("只")
        assertNotNull("只 must be in CC-CEDICT", zhi)
        assertEquals("zhī", zhi!!.pinyin)
        assertEquals(1, zhi.hskLevel)
        assertTrue("Expected 'measure' in primary definition, got '${zhi.primaryDefinition}'", zhi.primaryDefinition.contains("measure", ignoreCase = true))
        assertTrue("Expected alternate reading [zhǐ] preserved, got '${zhi.definition}'", zhi.definition.contains("[zhǐ]"))

        // Other HSK polyphonic characters keep their official HSK primary readings in lookupBase
        assertEquals("jiāo", ChineseDictionary.lookupBase("教")?.pinyin)
        assertEquals("chǔ", ChineseDictionary.lookupBase("处")?.pinyin)
        assertEquals("bēi", ChineseDictionary.lookupBase("背")?.pinyin)

        // Context-aware disambiguation for 只 (both standalone helper and full Reader segmentation)
        val zhiAdv = ChineseDictionary.resolveContextualReading("只", "我等可以只废去你修为。", zhi)
        assertEquals("zhǐ", zhiAdv.pinyin)
        assertTrue(zhiAdv.primaryDefinition.contains("only", ignoreCase = true))

        val zhiMw = ChineseDictionary.resolveContextualReading("只", "树上有一只小鸟。", zhi)
        assertEquals("zhī", zhiMw.pinyin)
        assertTrue("Expected measure word gloss for 一只, got '${zhiMw.primaryDefinition}'", zhiMw.primaryDefinition.contains("measure", ignoreCase = true))

        // Mixed sentence with BOTH zhǐ (adverb) and zhī (measure word)
        val (mixedTokens, _) = ChineseDictionary.segmentParagraph("我只养了一只小猫。")
        val zhiTokensInMixed = mixedTokens.filter { it.text == "只" }
        assertEquals("Expected two 只 tokens in mixed sentence: ${mixedTokens.map { it.text }}", 2, zhiTokensInMixed.size)
        assertEquals("zhǐ", zhiTokensInMixed[0].entry?.pinyin)
        assertEquals("zhī", zhiTokensInMixed[1].entry?.pinyin)

        // 2. 修为 must resolve to xiū wéi (cultivation level) and NEVER be tagged as a person name
        val xiuwei = ChineseDictionary.lookupBase("修为")
        assertNotNull("修为 must be in dictionary", xiuwei)
        assertEquals("xiū wéi", xiuwei!!.pinyin)
        assertTrue("Expected cultivation gloss for 修为, got '${xiuwei.definition}'", xiuwei.definition.contains("cultivation", ignoreCase = true))

        val excerpt = "“将《太阴吐纳练气诀》与《月华纪要秘旨》交出，我等可以只废去你修为。”\n" +
            "一道悦耳又冰冷的女声在耳边响起，陆江仙隐隐约约看见一张朦胧的脸庞，却什么也看不清楚。"
        val detectedNames = ChineseDictionary.detectCharacterNames(excerpt)
        assertTrue("修为 must NOT be detected as a person name: $detectedNames", !detectedNames.contains("修为"))
        assertTrue("陆江仙 should still be detected as a person name: $detectedNames", detectedNames.contains("陆江仙"))

        // 3. Compound segmentation for xianxia book titles & dialogue
        val (tokens, _) = ChineseDictionary.segmentParagraph(
            paragraph = "“将《太阴吐纳练气诀》与《月华纪要秘旨》交出，我等可以只废去你修为。”",
            detectedNames = detectedNames
        )
        val cjkWords = tokens.filter { it.isCjk }.map { it.text }
        assertTrue("Expected 太阴 kept together: $cjkWords", cjkWords.contains("太阴"))
        assertTrue("Expected 吐纳 kept together: $cjkWords", cjkWords.contains("吐纳"))
        assertTrue("Expected 秘旨 kept together: $cjkWords", cjkWords.contains("秘旨"))
        assertTrue("Expected 废去 kept together: $cjkWords", cjkWords.contains("废去"))
        assertTrue("Expected 修为 kept together: $cjkWords", cjkWords.contains("修为"))
        assertTrue("Must not mis-segment as 阴吐: $cjkWords", !cjkWords.contains("阴吐"))
        val zhiTokenInDialogue = tokens.first { it.text == "只" }
        assertEquals("Reader token for 只 in '可以只废去你修为' must be zhǐ", "zhǐ", zhiTokenInDialogue.entry?.pinyin)
        assertTrue(
            "Reader token definition for 只 must be 'only', got '${zhiTokenInDialogue.entry?.primaryDefinition}'",
            zhiTokenInDialogue.entry?.primaryDefinition?.contains("only", ignoreCase = true) == true
        )
        val xiuweiToken = tokens.first { it.text == "修为" }
        assertTrue("修为 token must not have isDetectedName=true", !xiuweiToken.isDetectedName)
        assertEquals("xiū wéi", xiuweiToken.entry?.pinyin)
    }

    @Test
    fun pinyinModeAndFlashcardAutoPlayModesAreExpected() {
        assertEquals(
            listOf(
                com.example.data.local.PinyinMode.ALWAYS,
                com.example.data.local.PinyinMode.OFF
            ),
            com.example.data.local.PinyinMode.entries
        )
        assertEquals(
            listOf(
                com.example.data.local.FlashcardAutoPlayMode.NEVER,
                com.example.data.local.FlashcardAutoPlayMode.BEFORE_REVEAL,
                com.example.data.local.FlashcardAutoPlayMode.AFTER_REVEAL
            ),
            com.example.data.local.FlashcardAutoPlayMode.entries
        )
    }

    @Test
    fun chapterTitleSanitizationBodyDeduplicationAndQidianCoverPriorityWork() {
        assertEquals("第一章 初入", com.example.data.local.ChapterGrouping.cleanChapterTitle("第一章 初入 42"))
        assertEquals("第一章 初入", com.example.data.local.ChapterGrouping.cleanChapterTitle("第一章 初入42"))
        assertEquals("第12章 破境", com.example.data.local.ChapterGrouping.cleanChapterTitle("第12章 破境"))
        assertEquals("第12章", com.example.data.local.ChapterGrouping.cleanChapterTitle("第12章"))

        val noisyBody = listOf(
            "顿悟修仙定律，每周速通仙法!",
            "陆江仙做了一个很长很长的梦，梦见田间种稻。",
            "陆江仙做了一个很长很长的梦，梦见田间种稻。",
            "“将《太阴吐纳练气诀》交出，我等可以只废去你修为。”",
            "“将《太阴吐纳练气诀》交出，我等可以只废去你修为。”"
        ).joinToString("\n\n")
        val cleanedBody = com.example.data.local.ChapterGrouping.sanitizeExtractedBody(noisyBody)
        assertEquals(
            "陆江仙做了一个很长很长的梦，梦见田间种稻。\n\n“将《太阴吐纳练气诀》交出，我等可以只废去你修为。”",
            cleanedBody
        )

        val resolvedCover = com.example.data.local.ChapterGrouping.resolveCoverKey(
            explicitCoverUrl = "https://bookcover.yuewen.com/qdbimg/349573/999999/180",
            sourceUrl = "https://m.qidian.com/chapter/1034922147/7320001/",
            fallbackKey = "lantern"
        )
        assertEquals("https://bookcover.yuewen.com/qdbimg/349573/1034922147/180", resolvedCover)
    }

    @Test
    fun polyphoneHanLpAndSegmentCacheRoundTripTest() {
        val dictAsset = File("src/main/assets/cc_cedict.dat")
        dictAsset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }
        assertTrue(HanLpEngine.ensureInitialized())

        // 1. User's exact regression sentence: "早餐自然是不存在的，他只看到天花板上有条缝。"
        val userSentence = "早餐自然是不存在的，他只看到天花板上有条缝。"
        val (userTokens, _) = ChineseDictionary.segmentParagraph(userSentence)
        val userZhi = userTokens.firstOrNull { it.text == "只" }
        assertNotNull("Expected 只 token in '$userSentence': ${userTokens.map { it.text }}", userZhi)
        assertEquals("zhǐ", userZhi!!.entry?.pinyin)
        assertTrue(
            "Expected 'only' primary definition for 他只看到, got '${userZhi.entry?.primaryDefinition}'",
            userZhi.entry?.primaryDefinition?.contains("only", ignoreCase = true) == true
        )

        // 2. SegmentCacheCodec MUST preserve contextual polyphone readings losslessly!
        val payload = com.example.data.dictionary.CachedSegmentationPayload(
            titleTokens = null,
            bookTitleTokens = null,
            paragraphTokens = listOf(userTokens),
            sentences = listOf(userSentence)
        )
        val encoded = com.example.data.dictionary.SegmentCacheCodec.encode(payload)
        val decoded = com.example.data.dictionary.SegmentCacheCodec.decode(encoded)
        assertNotNull("Expected SegmentCacheCodec decode to succeed", decoded)
        val cachedZhi = decoded!!.paragraphTokens.first().firstOrNull { it.text == "只" }
        assertNotNull(cachedZhi)
        assertEquals("Cached 只 MUST keep zhǐ after cache round-trip!", "zhǐ", cachedZhi!!.entry?.pinyin)
        assertTrue(
            "Cached 只 MUST keep 'only' definition, got '${cachedZhi.entry?.primaryDefinition}'",
            cachedZhi.entry?.primaryDefinition?.contains("only", ignoreCase = true) == true
        )

        // 3. Measure word contexts (一只, 两只, 三只, 几只) vs adverb contexts (只看, 只废去, 只养)
        val mwSentences = listOf("我家有一只小猫。", "树上有两只小鸟。", "笼子里有三只鸡。", "这里有几只狗？")
        for (s in mwSentences) {
            val (toks, _) = ChineseDictionary.segmentParagraph(s)
            val zhiTok = toks.firstOrNull { it.text == "只" }
            assertNotNull("Expected 只 in '$s': ${toks.map { it.text }}", zhiTok)
            assertEquals("Expected zhī for '$s'", "zhī", zhiTok!!.entry?.pinyin)
            assertTrue(
                "Expected measure word gloss for '$s', got '${zhiTok.entry?.primaryDefinition}'",
                zhiTok.entry?.primaryDefinition?.contains("measure", ignoreCase = true) == true
            )
        }

        // 4. Demonstrative + classifier + noun (这只狗/那只猫 -> zhī) vs adverb + verb (这只说明/他只废了修为 -> zhǐ)
        val (demoZhi, _) = ChineseDictionary.segmentParagraph("这只狗真可爱。")
        assertEquals("zhī", demoZhi.firstOrNull { it.text == "只" }?.entry?.pinyin)
        val (demoCat, _) = ChineseDictionary.segmentParagraph("那只猫很胖。")
        assertEquals("zhī", demoCat.firstOrNull { it.text == "只" }?.entry?.pinyin)
        val (demoVerb, _) = ChineseDictionary.segmentParagraph("这只说明一个问题。")
        assertEquals("zhǐ", demoVerb.firstOrNull { it.text == "只" }?.entry?.pinyin)
        val (pronounZhi, _) = ChineseDictionary.segmentParagraph("他只废了修为。")
        assertEquals("zhǐ", pronounZhi.firstOrNull { it.text == "只" }?.entry?.pinyin)

        // 5. Other HanLP POS-driven polyphones (地 de vs 地上 dì shang, 还 hái vs huán)
        val (diAdv, _) = ChineseDictionary.segmentParagraph("他慢慢地走过来。")
        assertEquals("de", diAdv.firstOrNull { it.text == "地" }?.entry?.pinyin)
        val (diNoun, _) = ChineseDictionary.segmentParagraph("他坐在地上休息。")
        assertTrue(
            "Expected 地上 (dì shang) or 地 (dì), got ${diNoun.map { it.text to it.entry?.pinyin }}",
            diNoun.any { (it.text == "地上" && it.entry?.pinyin?.startsWith("dì") == true) || (it.text == "地" && it.entry?.pinyin == "dì") }
        )

        val (huanStill, _) = ChineseDictionary.segmentParagraph("我还有很多书。")
        assertEquals("hái", huanStill.firstOrNull { it.text == "还" }?.entry?.pinyin)
        val (huanReturn, _) = ChineseDictionary.segmentParagraph("他把钱还给了朋友。")
        assertEquals("huán", huanReturn.firstOrNull { it.text == "还" }?.entry?.pinyin)
    }

    @Test
    fun hanLpInitializesWithoutCustomDictionaryErrors() {
        val severeMessages = mutableListOf<String>()
        val handler = object : java.util.logging.Handler() {
            override fun publish(record: java.util.logging.LogRecord?) {
                if (record != null && record.level.intValue() >= java.util.logging.Level.SEVERE.intValue()) {
                    severeMessages.add(record.message.orEmpty())
                }
            }
            override fun flush() {}
            override fun close() {}
        }
        val logger = com.hankcs.hanlp.utility.Predefine.logger
        logger.addHandler(handler)
        try {
            assertTrue(HanLpEngine.ensureInitialized())
            // Explicitly trigger CustomDictionary static initialization as well as segment + pinyin
            com.hankcs.hanlp.dictionary.CustomDictionary.get("测试")
            assertNotNull(HanLpEngine.segment("陆江仙看着天空。"))
            assertNotNull(HanLpEngine.pinyinFor("玄鉴仙族"))
        } finally {
            logger.removeHandler(handler)
        }
        assertTrue("Expected zero HanLP SEVERE logs, got: $severeMessages", severeMessages.isEmpty())
    }

    @Test
    fun mandarinBeanSanitizationStripsDualScriptAndInlinePinyin() {
        val polluted = "今年 今年jīn nián秋天 秋天 qiū tiān，我 我wǒ和 和hé几 幾jǐ 个 個gè好好hǎo朋友 朋 友 péng you" +
            "想 想xiǎng去 去qù南方 南方nán fāng的 的de一 一yī个 個 gè城市 城 市chéng shì旅游 旅 遊 lǚ yóu。" +
            "为了 為 了wèi le节省 節 省jié shěng时间 時 間shí jiān，我们 我 們wǒ men决定 决 定 jué dìng" +
            "坐 坐zuò高铁 高 鐵 gāo tiě去 去qù。现在 現 在 xiàn zài，中国 中 國Zhōng guó"
        val expected = "今年秋天，我和几个好朋友想去南方的一个城市旅游。为了节省时间，我们决定坐高铁去。现在，中国"
        assertEquals(expected, com.example.data.local.ChapterGrouping.sanitizeExtractedBody(polluted))

        // Clean Chinese paragraphs must remain completely untouched
        val clean = "今年秋天，我和几个好朋友想去南方的一个城市旅游。"
        assertEquals(clean, com.example.data.local.ChapterGrouping.sanitizeExtractedBody(clean))
    }
}


