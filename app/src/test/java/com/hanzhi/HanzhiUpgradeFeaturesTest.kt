package com.hanzhi

import com.hanzhi.ai.isValidAppCheckDebugTokenUuid
import com.hanzhi.ai.resolveReleaseDebugToken
import com.hanzhi.data.dictionary.CcCedictStore
import com.hanzhi.data.dictionary.ClauseDiscourseSplitter
import com.hanzhi.data.local.CardState
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.data.local.SavedWordEntity
import com.hanzhi.data.srs.AnkiQueueBuilder
import com.hanzhi.data.srs.FsrsConfig
import com.hanzhi.data.srs.FsrsRating
import com.hanzhi.data.srs.FsrsScheduler
import com.hanzhi.ui.components.orderEditableDecksForPopup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.zip.GZIPInputStream

class HanzhiUpgradeFeaturesTest {

    @Test
    fun fsrsAdvancedConfigHonorsLearningStepsMaxIntervalFuzzAndLeechSuspension() {
        val now = 1_700_000_000_000L
        val config = FsrsConfig(
            desiredRetention = 0.90,
            learningStepsMinutes = "2 15 45",
            relearningStepsMinutes = "5 20",
            maxIntervalDays = 30,
            enableFuzz = true,
            leechThreshold = 3
        )

        // New card follows custom learning steps: AGAIN -> 2m, GOOD -> 15m
        val newCard = SavedWordEntity(
            hanzi = "花",
            pinyin = "huā",
            pinyinPlain = "hua",
            definition = "flower; to spend",
            hskLevel = 1,
            cardState = CardState.NEW
        )
        val againNew = FsrsScheduler.schedule(newCard, FsrsRating.AGAIN, config, now)
        val goodNew = FsrsScheduler.schedule(newCard, FsrsRating.GOOD, config, now)
        assertEquals(CardState.LEARNING, againNew.newState)
        assertEquals("2m", againNew.label)
        assertEquals(CardState.LEARNING, goodNew.newState)
        assertEquals("15m", goodNew.label)

        // Review card with very high stability is capped at maxIntervalDays = 30
        val matureCard = SavedWordEntity(
            hanzi = "山",
            pinyin = "shān",
            pinyinPlain = "shan",
            definition = "mountain",
            hskLevel = 1,
            cardState = CardState.REVIEW,
            fsrsStability = 120.0,
            fsrsDifficulty = 3.0,
            fsrsScheduledDays = 90,
            repetitions = 8,
            lapses = 2,
            lastReviewedAt = now - 90L * 86_400_000L,
            nextReviewAt = now
        )
        val easyCapped = FsrsScheduler.schedule(matureCard, FsrsRating.EASY, config, now, applyFuzz = false)
        assertTrue("Interval must be capped at 30 days, was ${easyCapped.scheduledDays}", easyCapped.scheduledDays <= 30)

        // Fuzz bounds stay within ±5% and respect maxInterval
        val fuzzed = FsrsScheduler.applyIntervalFuzz(20, maxInterval = 30, rng = java.util.Random(123456L))
        assertTrue("Fuzzed interval $fuzzed out of [19..21]", fuzzed in 19..21)

        // Pressing AGAIN on a review card with 2 lapses reaches leechThreshold=3 -> triggers leech & auto-suspends
        val lapsed = FsrsScheduler.schedule(matureCard, FsrsRating.AGAIN, config, now, applyFuzz = false)
        assertEquals(CardState.RELEARNING, lapsed.newState)
        assertEquals("5m", lapsed.label)
        assertTrue("3rd lapse must trigger leech", lapsed.isLeech)
        val applied = FsrsScheduler.applySchedule(matureCard, lapsed, now)
        assertTrue("Leech card must be auto-suspended", applied.suspended)
        assertEquals(3, applied.lapses)
    }

    @Test
    fun ankiStyleStudyAllParentCapsLimitCombinedQueueWithoutAlteringSubDecks() {
        val now = 1_700_000_000_000L
        fun makeCard(id: String, deckId: String, state: Int, dueAt: Long) = SavedWordEntity(
            hanzi = id,
            pinyin = "a",
            pinyinPlain = "a",
            definition = "def",
            hskLevel = 1,
            deckId = deckId,
            cardState = state,
            nextReviewAt = dueAt
        )

        val deckA = (1..20).map { makeCard("a_n_$it", "hsk_1", CardState.NEW, now + it) } +
            (1..20).map { makeCard("a_r_$it", "hsk_1", CardState.REVIEW, now - it * 1_000L) }
        val deckB = (1..20).map { makeCard("b_n_$it", "hsk_2", CardState.NEW, now + it) } +
            (1..20).map { makeCard("b_r_$it", "hsk_2", CardState.REVIEW, now - it * 1_000L) }

        val result = AnkiQueueBuilder.buildMultiDeck(
            deckSpecs = listOf(
                AnkiQueueBuilder.DeckQueueSpec(deckA, newRemaining = 15, reviewRemaining = 15),
                AnkiQueueBuilder.DeckQueueSpec(deckB, newRemaining = 15, reviewRemaining = 15)
            ),
            now = now,
            parentNewRemaining = 10,
            parentReviewRemaining = 12
        )

        assertEquals(10, result.newCount)
        assertEquals(12, result.reviewCount)
        assertEquals(22, result.queue.size)
        // Interleaved across both decks so both contribute cards under the parent cap
        assertTrue(result.queue.any { it.deckId == "hsk_1" })
        assertTrue(result.queue.any { it.deckId == "hsk_2" })
    }

    @Test
    fun editableDeckFilterExcludesPremadeDecksAndPinsSavedDeckToBottomForDoubleTap() {
        assertFalse(DeckIds.isEditableDeckId(DeckIds.ALL))
        assertFalse(DeckIds.isEditableDeckId(DeckIds.RADICALS))
        for (lvl in 1..7) {
            assertFalse("HSK $lvl must not be editable", DeckIds.isEditableDeckId(DeckIds.hsk(lvl)))
        }
        assertTrue(DeckIds.isEditableDeckId(DeckIds.SAVED))
        assertTrue(DeckIds.isEditableDeckId("custom_12345"))

        val allDecks = listOf(
            FlashcardDeckEntity(id = DeckIds.SAVED, name = "Reading & Saved"),
            FlashcardDeckEntity(id = DeckIds.hsk(1), name = "HSK 1"),
            FlashcardDeckEntity(id = DeckIds.RADICALS, name = "Kangxi Radicals"),
            FlashcardDeckEntity(id = "custom_xianxia", name = "Xianxia Terms"),
            FlashcardDeckEntity(id = "custom_idioms", name = "Chengyu")
        )
        val ordered = orderEditableDecksForPopup(allDecks)
        assertEquals(listOf("custom_xianxia", "custom_idioms", DeckIds.SAVED), ordered.map { it.id })
        assertEquals(DeckIds.SAVED, ordered.last().id)
    }

    @Test
    fun conciseExampleClauseTrimsLongWebNovelSentenceWhileKeepingTargetWord() {
        val longWebNovelSentence =
            "他站在青石阶梯之上，抬头望向远处云雾缭绕的仙宗大殿，心中暗自思忖着此番拜师大会究竟会有多少隐世天才齐聚一堂，而自己又能否在众人之中脱颖而出。"
        val trimmed = ClauseDiscourseSplitter.extractConciseExampleClause(
            sentence = longWebNovelSentence,
            targetToken = "仙宗"
        )
        assertTrue("Trimmed clause must contain target token: $trimmed", trimmed.contains("仙宗"))
        assertTrue("Trimmed clause must be concise (<= 56 chars), was ${trimmed.length}: $trimmed", trimmed.length <= 56)
        assertTrue("Trimmed clause must be much shorter than original", trimmed.length < longWebNovelSentence.length / 2)
    }

    @Test
    fun dictionaryFollowsHsk30AndFixesHuaAndCorruptedTags() {
        val asset = File("src/main/assets/cc_cedict.dat")
        assertTrue("cc_cedict.dat must exist", asset.exists())
        asset.inputStream().use { CcCedictStore.loadFromGzipStream(it) }

        val hua = CcCedictStore.lookup("花")
        assertNotNull(hua)
        assertEquals("花 must be HSK 2 in official 2025/2026 HSK 3.0", 2, hua!!.hskLevel)
        assertTrue("花 must include 'flower' meaning: ${hua.definition}", hua.definition.contains("flower", ignoreCase = true))
        assertTrue("花 must also include 'spend' meaning: ${hua.definition}", hua.definition.contains("spend", ignoreCase = true))
        assertFalse("花 must not include 'fancy pattern': ${hua.definition}", hua.definition.contains("fancy pattern", ignoreCase = true))

        val cuo = CcCedictStore.lookup("错")
        assertNotNull(cuo)
        assertEquals("错 must be HSK 2 in official 2025/2026 HSK 3.0", 2, cuo!!.hskLevel)
        assertTrue("错 must include 'wrong': ${cuo.definition}", cuo.definition.contains("wrong", ignoreCase = true))
        assertFalse("错 must not include 'interlocking': ${cuo.definition}", cuo.definition.contains("interlocking", ignoreCase = true))
        assertFalse("错 must not include 'to grind': ${cuo.definition}", cuo.definition.contains("to grind", ignoreCase = true))

        val daxue = CcCedictStore.lookup("大学")!!
        assertEquals("dà xué", daxue.pinyin)
        assertTrue(daxue.definition.contains("university", ignoreCase = true))
        assertFalse(daxue.definition.contains("Great Learning", ignoreCase = true))

        val bi = CcCedictStore.lookup("比")!!
        assertEquals("bǐ", bi.pinyin)
        assertTrue(bi.definition.contains("compare", ignoreCase = true))
        assertFalse(bi.definition.contains("Belgium", ignoreCase = true))

        val dai = CcCedictStore.lookup("带")!!
        assertTrue(dai.definition.contains("bring", ignoreCase = true))

        val mian = CcCedictStore.lookup("面")
        assertNotNull(mian)
        assertTrue("面 must include 'face': ${mian!!.definition}", mian.definition.contains("face", ignoreCase = true))
        assertTrue("面 must include 'noodles': ${mian.definition}", mian.definition.contains("noodles", ignoreCase = true))

        val mei = CcCedictStore.lookup("没")
        assertNotNull(mei)
        assertEquals("没 primary pinyin must be méi", "méi", mei!!.pinyin)
        val meiyou = CcCedictStore.lookup("没有")
        assertNotNull(meiyou)
        assertEquals("没有 must be HSK 1 in official 2025/2026 HSK 3.0", 1, meiyou!!.hskLevel)

        // Ensure zero corrupted parenthetical tags remain in the entire lexicon
        var badCount = 0
        GZIPInputStream(asset.inputStream()).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.forEach { line ->
                val parts = line.split('\t')
                val def = parts.getOrNull(2).orEmpty()
                if (def.contains("(CJK)") || def.contains("(used with /)")) {
                    badCount++
                }
            }
        }
        assertEquals("Corrupted dictionary tags must be 0", 0, badCount)
    }

    @Test
    fun sideloadAppCheckTokenValidationAndPriorityWorkCorrectly() {
        val ciUuid = "11111111-2222-4333-8444-555555555555"
        val deviceUuid = "aaaaaaaa-bbbb-4ccc-8ddd-eeeeeeeeeeee"

        assertTrue(isValidAppCheckDebugTokenUuid(ciUuid))
        assertTrue(isValidAppCheckDebugTokenUuid("  ${deviceUuid.uppercase()}  "))
        assertFalse(isValidAppCheckDebugTokenUuid(""))
        assertFalse(isValidAppCheckDebugTokenUuid("not-a-uuid"))
        assertFalse(isValidAppCheckDebugTokenUuid("11111111-2222-4333-8444-55555555555g"))

        // Device-saved token takes precedence over CI build token
        assertEquals(deviceUuid, resolveReleaseDebugToken(ciToken = ciUuid, deviceToken = deviceUuid))
        // Falls back to CI token when no device override is saved
        assertEquals(ciUuid, resolveReleaseDebugToken(ciToken = ciUuid, deviceToken = ""))
        // Ignores malformed tokens cleanly
        assertEquals(ciUuid, resolveReleaseDebugToken(ciToken = ciUuid, deviceToken = "invalid"))
        // Returns null when neither is configured (standard Play/reCAPTCHA release)
        assertNull(resolveReleaseDebugToken(ciToken = "", deviceToken = ""))
        assertNull(resolveReleaseDebugToken(ciToken = "bad-token", deviceToken = "also-bad"))
    }
}
