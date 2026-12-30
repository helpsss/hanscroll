package com.hanzhi.data.dictionary

import androidx.compose.runtime.Immutable

/**
 * A natural discourse clause inside a Chinese sentence, spanning [startOffset, endOffset).
 */
@Immutable
data class DiscourseClause(
    val index: Int,
    val text: String,
    val startOffset: Int,
    val endOffset: Int
)

@Immutable
data class ClauseSplitResult(
    val fullSentence: String,
    val clauses: List<DiscourseClause>,
    val activeIndex: Int
) {
    val isMultiClause: Boolean get() = clauses.size > 1
    val activeClause: DiscourseClause get() = clauses[activeIndex.coerceIn(0, clauses.lastIndex)]
}

/**
 * Linguistic Chinese Comma Discourse Boundary Classifier.
 */
object ClauseDiscourseSplitter {

    private const val SHORT_SENTENCE_MAX_CJK = 26
    private const val MIN_CLAUSE_CJK = 7
    private const val SOFT_CLAUSE_BUDGET_CJK = 20
    private const val HARD_CLAUSE_BUDGET_CJK = 32
    private const val MAX_CORRELATIVE_SPAN_CJK = 46

    private val discourseShiftStarters = listOf(
        "没想到", "哪知道", "换句话说", "与此同时",
        "然而", "不过", "于是", "接着", "随后", "这时", "此时", "此刻", "突然", "忽然",
        "只是", "至于", "另外", "此外", "同时", "而且", "并且", "况且", "否则", "不然",
        "结果", "幸好", "好在", "谁知", "谁料", "反而", "其实", "事实上", "总而言之",
        "可", "却", "但", "而"
    )

    private val correlativePairs: List<Pair<List<String>, List<String>>> = listOf(
        listOf("虽然", "虽说", "尽管", "纵然") to listOf("但是", "但", "可是", "却", "仍", "还是", "然而"),
        listOf("因为", "由于") to listOf("所以", "因此", "因而", "才"),
        listOf("不仅", "不但", "不只", "非但") to listOf("而且", "还", "也", "反而", "并且"),
        listOf("如果", "假如", "倘若", "要是", "一旦", "若") to listOf("就", "便", "那", "那么", "则"),
        listOf("既") to listOf("又", "也"),
        listOf("无论", "不管", "不论") to listOf("都", "总", "也"),
        listOf("只要") to listOf("就", "便"),
        listOf("只有") to listOf("才"),
        listOf("即使", "哪怕", "就算") to listOf("也", "仍"),
        listOf("与其") to listOf("不如"),
        listOf("宁可", "宁愿") to listOf("也不", "也要"),
        listOf("一边") to listOf("一边"),
        listOf("一面") to listOf("一面"),
        listOf("越") to listOf("越")
    )

    private val openingQuotes = setOf('“', '「', '『', '（', '(')
    private val closingQuotes = setOf('”', '」', '』', '）', ')')

    fun splitAndLocate(
        sentence: String,
        targetToken: String = "",
        approxCharOffset: Int = -1
    ): ClauseSplitResult {
        val clauses = split(sentence)
        if (clauses.size <= 1) {
            return ClauseSplitResult(sentence, clauses, 0)
        }
        val activeIdx = locateClauseIndex(sentence, clauses, targetToken, approxCharOffset)
        return ClauseSplitResult(sentence, clauses, activeIdx)
    }

    /**
     * Extracts a natural, concise example clause containing [targetToken] from a potentially
     * very long web-novel sentence so saved flashcards stay readable and translate reliably.
     */
    fun extractConciseExampleClause(
        sentence: String,
        targetToken: String = "",
        maxChars: Int = 46
    ): String {
        val clean = sentence.trim().replace(Regex("\\s+"), " ")
        if (clean.length <= maxChars) return clean

        val split = splitAndLocate(clean, targetToken = targetToken)
        var candidate = split.activeClause.text.trim()
        if (targetToken.isNotEmpty() && !candidate.contains(targetToken)) {
            candidate = clean
        }

        if (candidate.length > maxChars + 6) {
            // Split further on commas/semicolons for ultra-long quoted dialogue
            val rawParts = candidate.split(Regex("(?<=[，,；;：:])"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (rawParts.size > 1) {
                val hitIdx = if (targetToken.isNotEmpty()) {
                    rawParts.indexOfFirst { it.contains(targetToken) }.coerceAtLeast(0)
                } else 0
                val sb = StringBuilder(rawParts[hitIdx])
                // If the single comma-clause is very short, pull one neighboring clause if it fits
                if (sb.length < 14 && hitIdx + 1 < rawParts.size && sb.length + rawParts[hitIdx + 1].length <= maxChars) {
                    sb.append(rawParts[hitIdx + 1])
                } else if (sb.length < 14 && hitIdx - 1 >= 0 && rawParts[hitIdx - 1].length + sb.length <= maxChars) {
                    sb.insert(0, rawParts[hitIdx - 1])
                }
                candidate = sb.toString().trim()
            }
        }

        // Clean trailing comma/semicolon from clipped clause
        candidate = candidate.trimEnd('，', ',', '、', '；', ';', '：', ':').trim()

        // Final fallback if a single unpunctuated clause is still extremely long
        if (candidate.length > maxChars + 10) {
            val tokenIdx = if (targetToken.isNotEmpty()) candidate.indexOf(targetToken) else -1
            if (tokenIdx >= 0) {
                val halfWindow = ((maxChars - targetToken.length) / 2).coerceAtLeast(10)
                val start = (tokenIdx - halfWindow).coerceAtLeast(0)
                val end = (start + maxChars).coerceAtMost(candidate.length)
                val prefix = if (start > 0) "…" else ""
                val suffix = if (end < candidate.length) "…" else ""
                candidate = prefix + candidate.substring(start, end).trim() + suffix
            } else {
                candidate = candidate.take(maxChars).trimEnd() + "…"
            }
        }

        return candidate.ifBlank { clean.take(maxChars) }
    }

    fun split(sentence: String): List<DiscourseClause> {
        if (sentence.isBlank()) {
            return listOf(DiscourseClause(0, sentence, 0, sentence.length))
        }
        val totalCjk = countCjk(sentence, 0, sentence.length)
        if (totalCjk <= SHORT_SENTENCE_MAX_CJK) {
            return listOf(DiscourseClause(0, sentence, 0, sentence.length))
        }

        val breaks = ArrayList<Int>(8)
        var quoteDepth = 0
        var quoteStartIdx = -1
        val posIndex = buildPosSpanMap(sentence)

        var lastBreak = 0
        var i = 0
        val n = sentence.length
        while (i < n) {
            val ch = sentence[i]
            when {
                ch in openingQuotes -> {
                    if (quoteDepth == 0) quoteStartIdx = i
                    quoteDepth++
                }
                ch in closingQuotes -> {
                    quoteDepth = (quoteDepth - 1).coerceAtLeast(0)
                    if (quoteDepth == 0) quoteStartIdx = -1
                }
                ch == '；' || ch == ';' -> {
                    val leftCjk = countCjk(sentence, lastBreak, i)
                    val rightCjk = countCjk(sentence, i + 1, n)
                    if (leftCjk >= MIN_CLAUSE_CJK && rightCjk >= MIN_CLAUSE_CJK) {
                        val breakPos = advancePastClosingQuotes(sentence, i + 1)
                        breaks.add(breakPos)
                        lastBreak = breakPos
                        i = breakPos
                        continue
                    }
                }
                ch == '：' -> {
                    val nextCh = sentence.getOrNull(i + 1)
                    if (nextCh !in openingQuotes) {
                        val leftCjk = countCjk(sentence, lastBreak, i)
                        val rightCjk = countCjk(sentence, i + 1, n)
                        if (leftCjk >= MIN_CLAUSE_CJK && rightCjk >= 12) {
                            val breakPos = i + 1
                            breaks.add(breakPos)
                            lastBreak = breakPos
                            i = breakPos
                            continue
                        }
                    }
                }
                ch == '，' || ch == ',' -> {
                    val insideShortQuote = quoteDepth > 0 && quoteStartIdx >= 0 &&
                        countCjk(sentence, quoteStartIdx, findMatchingQuoteEnd(sentence, quoteStartIdx)) <= 40

                    if (!insideShortQuote) {
                        val leftCjk = countCjk(sentence, lastBreak, i)
                        val rightCjk = countCjk(sentence, i + 1, n)
                        val nextBoundary = findNextMajorPunct(sentence, i + 1)
                        val nextChunkCjk = countCjk(sentence, i + 1, nextBoundary)

                        if (leftCjk >= MIN_CLAUSE_CJK && rightCjk >= MIN_CLAUSE_CJK) {
                            val leftSlice = sentence.substring(lastBreak, i)
                            val rightSlice = sentence.substring(i + 1, nextBoundary).trimStart()
                            val combinedCjk = leftCjk + nextChunkCjk

                            val correlativeBound = isCorrelativeBound(leftSlice, rightSlice) &&
                                combinedCjk <= MAX_CORRELATIVE_SPAN_CJK

                            if (!correlativeBound) {
                                var score = 0
                                if (startsWithDiscourseCue(rightSlice)) score += 3
                                if (hasIndependentClauseBoundary(sentence, lastBreak, i, i + 1, nextBoundary, posIndex)) {
                                    score += 2
                                }
                                if (leftCjk >= HARD_CLAUSE_BUDGET_CJK) {
                                    score += 3
                                } else if (leftCjk >= SOFT_CLAUSE_BUDGET_CJK) {
                                    score += 2
                                } else if (leftCjk >= 13 && nextChunkCjk >= 10) {
                                    score += 1
                                }
                                if (i > 0 && sentence[i - 1] in closingQuotes && leftCjk >= 10) {
                                    score += 2
                                }

                                if (score >= 3) {
                                    val breakPos = advancePastClosingQuotes(sentence, i + 1)
                                    breaks.add(breakPos)
                                    lastBreak = breakPos
                                    i = breakPos
                                    continue
                                }
                            }
                        }
                    }
                }
            }
            i++
        }

        if (breaks.isEmpty()) {
            return listOf(DiscourseClause(0, sentence, 0, sentence.length))
        }

        val result = ArrayList<DiscourseClause>(breaks.size + 1)
        var start = 0
        for (b in breaks) {
            if (b > start) {
                val slice = sentence.substring(start, b)
                if (slice.isNotBlank()) {
                    result.add(DiscourseClause(result.size, slice, start, b))
                }
                start = b
            }
        }
        if (start < n) {
            val tail = sentence.substring(start, n)
            if (tail.isNotBlank()) {
                if (countCjk(tail, 0, tail.length) < 4 && result.isNotEmpty()) {
                    val prev = result.removeAt(result.lastIndex)
                    result.add(prev.copy(text = sentence.substring(prev.startOffset, n), endOffset = n))
                } else {
                    result.add(DiscourseClause(result.size, tail, start, n))
                }
            }
        }
        return if (result.isEmpty()) listOf(DiscourseClause(0, sentence, 0, sentence.length)) else result
    }

    private fun locateClauseIndex(
        sentence: String,
        clauses: List<DiscourseClause>,
        targetToken: String,
        approxCharOffset: Int
    ): Int {
        if (approxCharOffset in 0 until sentence.length) {
            val byOffset = clauses.indexOfFirst { approxCharOffset in it.startOffset until it.endOffset }
            if (byOffset >= 0) return byOffset
        }
        if (targetToken.isNotEmpty()) {
            val byToken = clauses.indexOfFirst { it.text.contains(targetToken) }
            if (byToken >= 0) return byToken
        }
        return 0
    }

    private fun isCorrelativeBound(leftSlice: String, rightSlice: String): Boolean {
        val rightHead = rightSlice.take(8)
        for ((forwardCues, backwardCues) in correlativePairs) {
            val hasForward = forwardCues.any { leftSlice.contains(it) }
            if (!hasForward) continue
            if (backwardCues.any { rightHead.contains(it) }) return true
        }
        return false
    }

    private fun startsWithDiscourseCue(rightSlice: String): Boolean {
        val clean = rightSlice.trimStart { it in openingQuotes || it.isWhitespace() }
        return discourseShiftStarters.any { clean.startsWith(it) }
    }

    private data class PosTokenSpan(val start: Int, val end: Int, val nature: String)

    private fun buildPosSpanMap(sentence: String): List<PosTokenSpan> {
        val tokens = HanLpEngine.segment(sentence) ?: return emptyList()
        val spans = ArrayList<PosTokenSpan>(tokens.size)
        var cursor = 0
        for (tok in tokens) {
            val idx = sentence.indexOf(tok.word, cursor)
            if (idx >= 0) {
                spans.add(PosTokenSpan(idx, idx + tok.word.length, tok.nature))
                cursor = idx + tok.word.length
            }
        }
        return spans
    }

    private fun hasIndependentClauseBoundary(
        sentence: String,
        leftStart: Int,
        commaPos: Int,
        rightStart: Int,
        rightEnd: Int,
        posSpans: List<PosTokenSpan>
    ): Boolean {
        if (posSpans.isEmpty()) {
            val rightClean = sentence.substring(rightStart, rightEnd).trimStart()
            val subjectStarters = setOf('他', '她', '它', '我', '你', '这', '那', '其', '众', '人', '谁')
            return rightClean.firstOrNull() in subjectStarters &&
                countCjk(sentence, leftStart, commaPos) >= 9 &&
                countCjk(sentence, rightStart, rightEnd) >= 9
        }
        var leftHasVerb = false
        var rightHasVerb = false
        var rightStartsWithSubject = false
        var firstRightSeen = false

        for (span in posSpans) {
            if (span.end <= leftStart) continue
            if (span.start >= rightEnd) break
            val nat = span.nature
            if (span.end <= commaPos) {
                if (nat.startsWith("v") || nat == "p") leftHasVerb = true
            } else if (span.start >= rightStart) {
                if (!firstRightSeen && nat != "w") {
                    firstRightSeen = true
                    if (nat.startsWith("r") || nat.startsWith("n") || nat == "t" || nat == "s") {
                        rightStartsWithSubject = true
                    }
                }
                if (nat.startsWith("v")) rightHasVerb = true
            }
        }
        return leftHasVerb && rightHasVerb && rightStartsWithSubject
    }

    private fun countCjk(text: String, start: Int, end: Int): Int {
        var c = 0
        val safeEnd = end.coerceAtMost(text.length)
        for (k in start.coerceAtLeast(0) until safeEnd) {
            if (PinyinUtils.isCjkChar(text[k])) c++
        }
        return c
    }

    private fun findNextMajorPunct(text: String, from: Int): Int {
        for (k in from until text.length) {
            val ch = text[k]
            if (ch == '，' || ch == ',' || ch == '；' || ch == ';' || PinyinUtils.isSentenceEnd(ch)) {
                return k
            }
        }
        return text.length
    }

    private fun findMatchingQuoteEnd(text: String, openIdx: Int): Int {
        var depth = 0
        for (k in openIdx until text.length) {
            val ch = text[k]
            if (ch in openingQuotes) depth++
            else if (ch in closingQuotes) {
                depth--
                if (depth <= 0) return k + 1
            }
        }
        return text.length
    }

    private fun advancePastClosingQuotes(text: String, pos: Int): Int {
        var p = pos
        while (p < text.length && text[p] in closingQuotes) p++
        return p
    }
}
