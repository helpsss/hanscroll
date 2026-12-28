package com.example.data.dictionary

import com.example.data.local.SavedWordEntity

enum class SyntaxPosCategory(
    val shortLabel: String,
    val fullLabel: String
) {
    NOUN("Noun", "Noun"),
    NAME("Name", "Proper Name"),
    PRONOUN("Pron", "Pronoun"),
    VERB("Verb", "Verb"),
    MODAL("Modal", "Modal Verb"),
    ADJECTIVE("Adj", "Adjective"),
    ADVERB("Adv", "Adverb"),
    PARTICLE("Part", "Particle"),
    MEASURE("Meas", "Measure Word"),
    PREPOSITION("Prep", "Preposition"),
    CONJUNCTION("Conj", "Conjunction"),
    TIME("Time", "Time / Place"),
    NUMBER("Num", "Number"),
    IDIOM("Idiom", "Idiom"),
    OTHER("Word", "Expression")
}

data class SyntaxTokenItem(
    val hanzi: String,
    val pinyin: String,
    val shortGloss: String,
    val category: SyntaxPosCategory,
    val startOffset: Int,
    val endOffset: Int
)

data class GrammarNoteItem(
    val pattern: String,
    val matchedText: String,
    val explanation: String
)

data class SentenceSyntaxAnalysis(
    val tokens: List<SyntaxTokenItem> = emptyList(),
    val grammarNotes: List<GrammarNoteItem> = emptyList()
)

/**
 * Instant, 100% offline Mandarin syntax and grammar analyzer powered by HanLP POS tagging,
 * CC-CEDICT primary glosses, and rule-based Chinese grammar construction detection.
 */
object SentenceSyntaxAnalyzer {

    private val modalWords = setOf(
        "可以", "能", "能够", "会", "要", "想", "想要", "应该", "应当", "必须",
        "须", "需", "需要", "敢", "愿", "愿意", "肯", "可能", "值得"
    )

    private val pronounWords = setOf(
        "我", "你", "您", "他", "她", "它", "咱", "咱们", "我们", "你们", "他们", "她们", "它们",
        "自己", "自身", "大家", "别人", "旁人", "彼此", "我等", "吾", "汝", "尔", "其", "此",
        "谁", "什么", "怎么", "怎样", "哪", "哪里", "哪儿", "这", "这个", "这些", "这里", "这儿",
        "那", "那个", "那些", "那里", "那儿", "每", "各", "某", "各位"
    )

    private val particleWords = setOf(
        "的", "得", "了", "着", "过", "吗", "呢", "吧", "啊", "呀", "啦", "嘛", "呗", "罢了", "而已", "之"
    )

    private val prepositionWords = setOf(
        "把", "被", "向", "往", "朝", "从", "自", "自从", "对", "对于", "关于",
        "按", "按照", "比", "跟", "同", "替", "为了", "除了", "沿着", "顺着", "通过", "经", "经过", "由", "于"
    )

    private val conjunctionWords = setOf(
        "和", "与", "及", "以及", "或", "或者", "还是", "但", "但是", "却", "然而", "不过",
        "虽然", "虽", "尽管", "因为", "由于", "所以", "因此", "因而", "如果", "若", "要是", "假如",
        "只要", "只有", "除非", "无论", "不管", "不但", "不仅", "而且", "并且", "并", "而",
        "既", "于是", "然后", "接着", "否则", "哪怕", "即使", "既然"
    )

    private val adverbWords = setOf(
        "不", "没", "没有", "未", "别", "勿", "很", "太", "真", "非常", "十分", "极其", "最", "更", "更加",
        "越", "都", "全", "全部", "也", "就", "才", "再", "又", "已", "已经", "曾经", "正", "正在",
        "刚", "刚刚", "立刻", "马上", "终于", "竟然", "居然", "其实", "果然", "难道", "几乎",
        "大概", "也许", "一定", "必然", "渐渐", "慢慢", "一共", "总共", "仅", "仅仅", "只是", "甚至",
        "隐隐约约", "微微", "缓缓", "忽然", "突然", "连忙", "赶紧"
    )

    private val measureWords = setOf(
        "个", "只", "张", "道", "条", "件", "本", "位", "名", "块", "元", "天", "年", "月",
        "次", "遍", "回", "趟", "声", "句", "步", "口", "双", "对", "群", "批", "排", "座",
        "棵", "朵", "片", "粒", "颗", "滴", "杯", "碗", "瓶", "把", "根", "支", "枝", "架", "辆", "艘"
    )

    private val numberChars = setOf(
        '零', '〇', '一', '二', '两', '三', '四', '五', '六', '七', '八', '九', '十', '百', '千', '万', '亿', '半', '几', '数'
    )

    fun analyze(
        text: String,
        savedWords: Map<String, SavedWordEntity> = emptyMap()
    ): SentenceSyntaxAnalysis {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return SentenceSyntaxAnalysis()

        val (rawTokens, _) = ChineseDictionary.segmentParagraph(cleanText, savedWords, 0)
        val hanLpRaw = HanLpEngine.segment(cleanText).orEmpty()

        // Index HanLP POS tags by exact character start offset AND fallback by surface word
        val posByOffset = HashMap<Int, String>(hanLpRaw.size)
        val posByWord = HashMap<String, String>(hanLpRaw.size)
        var scanPos = 0
        for (ht in hanLpRaw) {
            val found = cleanText.indexOf(ht.word, scanPos)
            val at = if (found >= 0) found else scanPos
            if (ht.nature.isNotBlank()) {
                posByOffset.putIfAbsent(at, ht.nature)
                posByWord.putIfAbsent(ht.word, ht.nature)
            }
            scanPos = (at + ht.word.length).coerceAtMost(cleanText.length)
        }

        val items = ArrayList<SyntaxTokenItem>(rawTokens.size)
        var cursor = 0
        for (tok in rawTokens) {
            val start = cleanText.indexOf(tok.text, cursor).let { if (it >= 0) it else cursor }
            val end = (start + tok.text.length).coerceAtMost(cleanText.length)
            cursor = end

            val isNumericRun = !tok.isCjk && tok.text.any { it.isDigit() }
            if (!tok.isCjk && !isNumericRun) continue

            val surface = tok.text.trim()
            if (surface.isEmpty()) continue

            if (isNumericRun) {
                items.add(
                    SyntaxTokenItem(
                        hanzi = surface,
                        pinyin = "",
                        shortGloss = "number",
                        category = SyntaxPosCategory.NUMBER,
                        startOffset = start,
                        endOffset = end
                    )
                )
                continue
            }

            val entry = tok.entry ?: ChineseDictionary.lookupBase(surface)
                ?.let { ChineseDictionary.resolveContextualReadingAt(surface, cleanText, start, it) }
            val pinyin = entry?.pinyin?.takeIf { it.isNotBlank() }
                ?: ChineseDictionary.fallbackPinyin(surface)
            val shortGloss = cleanShortGloss(entry?.primaryDefinition.orEmpty(), tok.isDetectedName)
            val hanLpTag = posByOffset[start] ?: posByWord[surface].orEmpty()
            val prevCategory = items.lastOrNull()?.category
            val category = classifyPos(
                hanzi = surface,
                pinyin = pinyin,
                shortGloss = shortGloss,
                hanLpNature = hanLpTag,
                isDetectedName = tok.isDetectedName,
                prevCategory = prevCategory,
                fullText = cleanText,
                startOffset = start
            )

            items.add(
                SyntaxTokenItem(
                    hanzi = surface,
                    pinyin = pinyin,
                    shortGloss = shortGloss,
                    category = category,
                    startOffset = start,
                    endOffset = end
                )
            )
        }

        val grammarNotes = detectGrammarNotes(cleanText, items)
        return SentenceSyntaxAnalysis(tokens = items, grammarNotes = grammarNotes)
    }

    private fun cleanShortGloss(rawPrimary: String, isDetectedName: Boolean): String {
        if (rawPrimary.isBlank()) {
            return if (isDetectedName) "character name" else ""
        }
        val withoutAlso = rawPrimary.substringBefore(" | Also:").trim()
        val parts = withoutAlso.split(';')
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("CL:", ignoreCase = true) }
        val chosen = parts.firstOrNull() ?: withoutAlso
        val trimmed = chosen
            .replace(Regex("\\s*\\(abbr\\.[^)]*\\)"), "")
            .replace(Regex("\\s*\\(lit\\.[^)]*\\)"), "")
            .trim()
            .ifBlank { chosen }
        return if (trimmed.length > 48) trimmed.take(47).trimEnd() + "…" else trimmed
    }

    private fun classifyPos(
        hanzi: String,
        pinyin: String,
        shortGloss: String,
        hanLpNature: String,
        isDetectedName: Boolean,
        prevCategory: SyntaxPosCategory?,
        fullText: String,
        startOffset: Int
    ): SyntaxPosCategory {
        // 1. High-precision contextually disambiguated single characters
        when (hanzi) {
            "只" -> return if (pinyin == "zhī") SyntaxPosCategory.MEASURE else SyntaxPosCategory.ADVERB
            "地" -> return if (pinyin == "dì") SyntaxPosCategory.NOUN else SyntaxPosCategory.PARTICLE
            "得" -> return when (pinyin) {
                "děi" -> SyntaxPosCategory.MODAL
                "dé" -> SyntaxPosCategory.VERB
                else -> SyntaxPosCategory.PARTICLE
            }
            "还" -> return if (pinyin == "huán") SyntaxPosCategory.VERB else SyntaxPosCategory.ADVERB
            "为" -> return if (pinyin == "wèi") SyntaxPosCategory.PREPOSITION else SyntaxPosCategory.VERB
            "将" -> return if (pinyin == "jiàng") SyntaxPosCategory.NOUN else SyntaxPosCategory.PREPOSITION
            "在" -> {
                val nextChar = fullText.getOrNull(startOffset + 1)
                val looksLikePlacePreposition = nextChar != null && nextChar in setOf('耳', '家', '这', '那', '屋', '心', '手', '眼', '天', '地', '山', '水', '河', '房', '门', '床')
                return if (looksLikePlacePreposition) SyntaxPosCategory.PREPOSITION else SyntaxPosCategory.PREPOSITION
            }
        }

        // 2. Explicit closed-class function word sets
        if (hanzi in modalWords) return SyntaxPosCategory.MODAL
        if (hanzi in pronounWords) return SyntaxPosCategory.PRONOUN
        if (hanzi in particleWords) return SyntaxPosCategory.PARTICLE
        if (hanzi in prepositionWords) return SyntaxPosCategory.PREPOSITION
        if (hanzi in conjunctionWords) return SyntaxPosCategory.CONJUNCTION
        if (hanzi in adverbWords) return SyntaxPosCategory.ADVERB
        if (hanzi.all { it in numberChars }) return SyntaxPosCategory.NUMBER
        if (prevCategory == SyntaxPosCategory.NUMBER && hanzi in measureWords) return SyntaxPosCategory.MEASURE
        if (isDetectedName) return SyntaxPosCategory.NAME

        // 3. HanLP POS nature mapping
        val tag = hanLpNature.lowercase()
        if (tag.isNotEmpty()) {
            when {
                tag.startsWith("nr") || tag.startsWith("ns") || tag.startsWith("nt") -> return SyntaxPosCategory.NAME
                tag.startsWith("r") -> return SyntaxPosCategory.PRONOUN
                tag.startsWith("t") || tag.startsWith("f") || tag.startsWith("s") -> return SyntaxPosCategory.TIME
                tag == "i" || tag == "l" -> return SyntaxPosCategory.IDIOM
                tag.startsWith("v") -> return SyntaxPosCategory.VERB
                tag.startsWith("a") || tag == "b" || tag == "z" -> return SyntaxPosCategory.ADJECTIVE
                tag.startsWith("d") -> return SyntaxPosCategory.ADVERB
                tag.startsWith("q") -> return SyntaxPosCategory.MEASURE
                tag.startsWith("p") -> return SyntaxPosCategory.PREPOSITION
                tag.startsWith("c") -> return SyntaxPosCategory.CONJUNCTION
                tag.startsWith("u") || tag.startsWith("y") || tag.startsWith("e") || tag.startsWith("o") -> return SyntaxPosCategory.PARTICLE
                tag.startsWith("m") -> return SyntaxPosCategory.NUMBER
                tag.startsWith("n") -> return SyntaxPosCategory.NOUN
            }
        }

        // 4. Gloss-driven fallback when HanLP tag is absent
        val glossLower = shortGloss.lowercase()
        return when {
            glossLower.startsWith("to ") -> SyntaxPosCategory.VERB
            glossLower.contains("measure word") || glossLower.contains("classifier") -> SyntaxPosCategory.MEASURE
            glossLower.contains("particle") -> SyntaxPosCategory.PARTICLE
            hanzi.length == 4 -> SyntaxPosCategory.IDIOM
            else -> SyntaxPosCategory.NOUN
        }
    }

    private fun detectGrammarNotes(
        text: String,
        tokens: List<SyntaxTokenItem>
    ): List<GrammarNoteItem> {
        val notes = ArrayList<GrammarNoteItem>(4)
        val seenPatterns = HashSet<String>()

        fun addNote(pattern: String, matched: String, explanation: String) {
            if (notes.size < 4 && seenPatterns.add(pattern)) {
                notes.add(GrammarNoteItem(pattern = pattern, matchedText = matched, explanation = explanation))
            }
        }

        // 1. Correlative conjunction pairs
        data class CorrelativeRule(val a: List<String>, val b: List<String>, val label: String, val desc: String)
        val correlatives = listOf(
            CorrelativeRule(listOf("虽然", "虽"), listOf("但是", "但", "却"), "虽然…但是…", "Concessive pair: \"although…, yet…\"."),
            CorrelativeRule(listOf("因为", "由于"), listOf("所以", "因此"), "因为…所以…", "Cause-and-effect: \"because…, therefore…\"."),
            CorrelativeRule(listOf("不但", "不仅"), listOf("而且", "还", "也"), "不但…而且…", "Additive pair: \"not only…, but also…\"."),
            CorrelativeRule(listOf("如果", "要是", "假如", "若"), listOf("就", "那么", "便"), "如果…就…", "Conditional clause: \"if…, then…\"."),
            CorrelativeRule(listOf("只要"), listOf("就"), "只要…就…", "Sufficient condition: \"as long as…, then…\"."),
            CorrelativeRule(listOf("只有"), listOf("才"), "只有…才…", "Necessary condition: \"only if…, then…\"."),
            CorrelativeRule(listOf("无论", "不管"), listOf("都", "也"), "无论…都…", "Unconditional: \"no matter…, always…\"."),
            CorrelativeRule(listOf("即使", "哪怕"), listOf("也"), "即使…也…", "Hypothetical concession: \"even if…, still…\"."),
            CorrelativeRule(listOf("既"), listOf("又", "也"), "既…又…", "Parallel qualities: \"both… and…\"."),
            CorrelativeRule(listOf("除了"), listOf("以外", "之外", "还", "也", "都"), "除了…以外", "Exclusion / inclusion: \"except for / besides…\".")
        )
        for (rule in correlatives) {
            val aHit = rule.a.firstOrNull { text.contains(it) }
            if (aHit != null) {
                val aPos = text.indexOf(aHit)
                val bHit = rule.b.firstOrNull { text.indexOf(it, aPos + aHit.length) >= 0 }
                if (bHit != null) {
                    addNote(rule.label, "$aHit…$bHit", rule.desc)
                }
            }
        }

        // 2. V/Adj + 得 + Complement (degree or result complement)
        val deIdx = tokens.indexOfFirst { it.hanzi == "得" && it.category == SyntaxPosCategory.PARTICLE }
        if (deIdx > 0 && deIdx + 1 < tokens.size) {
            val prev = tokens[deIdx - 1]
            val next = tokens[deIdx + 1]
            val excerpt = "${prev.hanzi}得${next.hanzi}"
            addNote(
                "V + 得 + Complement",
                excerpt,
                "Links a verb or adjective to its degree or resulting state (\"so ${prev.shortGloss.ifBlank { "much" }} that…\")."
            )
        }

        // 3. 把 / literary 将 disposal construction
        val baToken = tokens.firstOrNull { (it.hanzi == "把" || it.hanzi == "将") && it.category == SyntaxPosCategory.PREPOSITION }
        if (baToken != null) {
            val hasFollowingVerb = tokens.any { it.startOffset > baToken.startOffset && it.category == SyntaxPosCategory.VERB }
            if (hasFollowingVerb) {
                val label = if (baToken.hanzi == "把") "把 + Object + Verb" else "将 + Object + Verb"
                val desc = if (baToken.hanzi == "把") {
                    "Fronts the direct object before the verb to emphasize how it is handled or changed."
                } else {
                    "Literary equivalent of 把 — fronts the object before the action verb."
                }
                addNote(label, "${baToken.hanzi}…", desc)
            }
        }

        // 4. 被 passive voice
        val beiToken = tokens.firstOrNull { it.hanzi == "被" && it.category == SyntaxPosCategory.PREPOSITION }
        if (beiToken != null) {
            addNote("被 Passive", "被…", "Passive voice marker indicating the subject undergoes the action.")
        }

        // 5. 比 comparison
        val biToken = tokens.firstOrNull { it.hanzi == "比" && it.category == SyntaxPosCategory.PREPOSITION }
        if (biToken != null) {
            addNote("A + 比 + B", "比", "Comparative structure expressing \"A is more [adj] than B\".")
        }

        // 6. Aspect markers (了 / 着 / 过)
        val leIdx = tokens.indexOfFirst { it.hanzi == "了" && it.category == SyntaxPosCategory.PARTICLE }
        if (leIdx > 0) {
            val prev = tokens[leIdx - 1]
            val isSentenceFinal = leIdx == tokens.lastIndex
            val desc = if (isSentenceFinal) {
                "Marks a new situation, change of state, or completed event."
            } else {
                "Aspect particle after a verb marking completion of \"${prev.hanzi}\"."
            }
            addNote("了 Aspect", "${prev.hanzi}了", desc)
        }

        val zheIdx = tokens.indexOfFirst { it.hanzi == "着" && it.category == SyntaxPosCategory.PARTICLE }
        if (zheIdx > 0) {
            val prev = tokens[zheIdx - 1]
            addNote("V + 着", "${prev.hanzi}着", "Durative aspect marking an ongoing state or accompanying posture.")
        }

        val guoIdx = tokens.indexOfFirst { it.hanzi == "过" && it.category == SyntaxPosCategory.PARTICLE }
        if (guoIdx > 0) {
            val prev = tokens[guoIdx - 1]
            addNote("V + 过", "${prev.hanzi}过", "Experiential aspect indicating having done \"${prev.hanzi}\" at least once before.")
        }

        // 7. Numeral + Measure Word phrase
        for (i in 0 until tokens.size - 1) {
            if (tokens[i].category == SyntaxPosCategory.NUMBER && tokens[i + 1].category == SyntaxPosCategory.MEASURE) {
                val nounAfter = tokens.getOrNull(i + 2)?.takeIf { it.category == SyntaxPosCategory.NOUN }
                val matched = buildString {
                    append(tokens[i].hanzi)
                    append(tokens[i + 1].hanzi)
                    if (nounAfter != null) append(nounAfter.hanzi)
                }
                addNote(
                    "Num + Measure Word",
                    matched,
                    "Quantifier phrase pairing \"${tokens[i].hanzi}\" with classifier \"${tokens[i + 1].hanzi}\"."
                )
                break
            }
        }

        // 8. Structural 地 (adverbial) and 的 (attributive) when room remains
        val diIdx = tokens.indexOfFirst { it.hanzi == "地" && it.category == SyntaxPosCategory.PARTICLE }
        if (diIdx > 0) {
            val prev = tokens[diIdx - 1]
            addNote("Adj + 地 + Verb", "${prev.hanzi}地", "Turns \"${prev.hanzi}\" into an adverbial modifier describing how the verb is performed.")
        }

        val modalTok = tokens.firstOrNull { it.category == SyntaxPosCategory.MODAL }
        if (modalTok != null && notes.size < 3) {
            addNote(
                "Modal Verb (${modalTok.hanzi})",
                modalTok.hanzi,
                "Expresses ability, permission, intention, or obligation (${modalTok.shortGloss.ifBlank { "modal" }})."
            )
        }

        val structuralDe = tokens.indexOfFirst { it.hanzi == "的" && it.category == SyntaxPosCategory.PARTICLE }
        if (structuralDe > 0 && notes.size < 2) {
            val prev = tokens[structuralDe - 1]
            addNote(
                "Modifier + 的",
                "${prev.hanzi}的",
                "Structural particle linking a descriptor or possessor to the following noun (or emphasizing state)."
            )
        }

        return notes
    }
}
