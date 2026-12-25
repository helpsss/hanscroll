package com.example.ui.reader

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.PinyinUtils
import com.example.data.dictionary.TextToken
import com.example.data.local.PinyinColorConfig
import com.example.data.local.PinyinMode
import com.example.data.local.ReaderSettings
import com.example.ui.components.toneColorFor
import com.example.ui.theme.FreqCommonColor
import com.example.ui.theme.ReaderPalette
import com.example.ui.theme.hskBadgeColor
import kotlin.math.max

/**
 * Precomputed, UI-thread-free token representation built once on Dispatchers.Default.
 * Also stores each token's exact character offset within its sentence for clause highlighting.
 */
class PreparedToken(
    val token: TextToken,
    val syllables: Array<String>,
    val tones: IntArray,
    val charOffsetInSentence: Int
)

class PreparedParagraph(
    val tokens: List<PreparedToken>,
    val accessibleText: String
) {
    companion object {
        fun from(tokens: List<TextToken>): PreparedParagraph {
            val sb = StringBuilder(tokens.size * 2)
            val prepared = ArrayList<PreparedToken>(tokens.size)
            var currentSentenceIdx = Int.MIN_VALUE
            var offsetInSentence = 0
            for (tok in tokens) {
                if (tok.sentenceIndex != currentSentenceIdx) {
                    currentSentenceIdx = tok.sentenceIndex
                    offsetInSentence = 0
                }
                val startOff = offsetInSentence
                offsetInSentence += tok.text.length
                sb.append(tok.text)

                if (!tok.isCjk) {
                    prepared.add(PreparedToken(tok, EMPTY_STRINGS, EMPTY_INTS, startOff))
                    continue
                }
                val rawPy = tok.entry?.pinyin?.takeIf { it.isNotBlank() } ?: run {
                    val fb = ChineseDictionary.fallbackPinyin(tok.text)
                    if (fb == tok.text) "" else fb
                }
                if (rawPy.isEmpty()) {
                    prepared.add(PreparedToken(tok, EMPTY_STRINGS, EMPTY_INTS, startOff))
                } else {
                    val parts = splitSyllablesFast(rawPy)
                    val tones = IntArray(parts.size) { idx ->
                        PinyinUtils.toneOfSyllable(parts[idx])
                    }
                    prepared.add(PreparedToken(tok, parts, tones, startOff))
                }
            }
            return PreparedParagraph(prepared, sb.toString())
        }

        private val EMPTY_STRINGS = emptyArray<String>()
        private val EMPTY_INTS = IntArray(0)

        private fun splitSyllablesFast(raw: String): Array<String> {
            val list = ArrayList<String>(4)
            var i = 0
            val n = raw.length
            while (i < n) {
                while (i < n && raw[i].isWhitespace()) i++
                val start = i
                while (i < n && !raw[i].isWhitespace()) i++
                if (i > start) list.add(raw.substring(start, i))
            }
            return list.toTypedArray()
        }
    }
}

/**
 * Shared native Android Paint set + width cache reused across every paragraph in a chapter.
 */
class ReaderPaintSet(
    val density: Float,
    val scaledDensity: Float,
    val bodyFontSizeSp: Float,
    val pinyinFontSizeSp: Float,
    val isDark: Boolean,
    val pinyinColors: PinyinColorConfig = PinyinColorConfig()
) {
    val hanziPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = bodyFontSizeSp * scaledDensity
        typeface = Typeface.DEFAULT
    }
    val savedHanziPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = bodyFontSizeSp * scaledDensity
        typeface = Typeface.DEFAULT_BOLD
    }
    val pinyinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = pinyinFontSizeSp * scaledDensity
        typeface = Typeface.DEFAULT
    }
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    val underlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    val hanziAscent: Float
    val hanziDescent: Float
    val hanziHeight: Float
    val pinyinAscent: Float
    val pinyinHeight: Float
    val pinyinSpaceWidth: Float

    private val hanziWidthCache = HashMap<String, Float>(512)
    private val savedWidthCache = HashMap<String, Float>(128)
    private val pinyinWidthCache = HashMap<String, Float>(512)

    val toneColorsArgb: IntArray = IntArray(6) { tone ->
        if (tone in 1..4 || pinyinColors.tone5Argb != 0L) {
            toneColorFor(tone, isDark, pinyinColors).toArgb()
        } else {
            0
        }
    }
    val customSolidPinyinArgb: Int = pinyinColors.solidColorArgb.toInt()

    init {
        val hFm = hanziPaint.fontMetrics
        hanziAscent = hFm.ascent
        hanziDescent = hFm.descent
        hanziHeight = hFm.descent - hFm.ascent

        val pFm = pinyinPaint.fontMetrics
        pinyinAscent = pFm.ascent
        pinyinHeight = pFm.descent - pFm.ascent
        pinyinSpaceWidth = pinyinPaint.measureText(" ")
    }

    fun measureHanzi(text: String, isSaved: Boolean): Float {
        val cache = if (isSaved) savedWidthCache else hanziWidthCache
        cache[text]?.let { return it }
        val w = (if (isSaved) savedHanziPaint else hanziPaint).measureText(text)
        cache[text] = w
        return w
    }

    fun measurePinyinSyllable(syllable: String): Float {
        pinyinWidthCache[syllable]?.let { return it }
        val w = pinyinPaint.measureText(syllable)
        pinyinWidthCache[syllable] = w
        return w
    }
}

/**
 * Compact, primitive-backed geometry for one wrapped paragraph.
 * Drawing reads directly from arrays with zero per-frame allocations.
 */
class FastParagraphLayout(
    val count: Int,
    val tokens: Array<TextToken>,
    val charOffsetsInSentence: IntArray,
    val syllables: Array<Array<String>>,
    val tones: Array<IntArray>,
    val showRuby: BooleanArray,
    val left: FloatArray,
    val top: FloatArray,
    val right: FloatArray,
    val bottom: FloatArray,
    val hanziX: FloatArray,
    val hanziBaselineY: FloatArray,
    val pinyinStartX: FloatArray,
    val pinyinBaselineY: FloatArray,
    val syllableWidths: Array<FloatArray>,
    val underlineColorArgb: IntArray,
    val underlineLeft: FloatArray,
    val underlineRight: FloatArray,
    val underlineTop: FloatArray,
    val underlineBottom: FloatArray,
    val totalHeightPx: Float
)

object ReaderTextEngine {

    private val DETECTED_NAME_DARK = android.graphics.Color.argb(210, 120, 178, 214)
    private val DETECTED_NAME_LIGHT = android.graphics.Color.argb(150, 62, 107, 137)

    fun layout(
        paragraph: PreparedParagraph,
        maxWidthPx: Float,
        paints: ReaderPaintSet,
        settings: ReaderSettings,
        palette: ReaderPalette,
        savedHanziSet: Set<String>,
        forceHidePinyin: Boolean,
        isTitle: Boolean
    ): FastParagraphLayout {
        val list = paragraph.tokens
        val n = list.size
        val density = paints.density

        val verticalGapPx = ((settings.lineSpacingMultiplier - 1f) * 18f).coerceIn(6f, 24f) * density
        // Continuous customizable word spacing (0..10 dp, default 2.5 dp)
        val horizontalGapPx = settings.wordSpacingDp.coerceIn(0f, 10f) * density
        val rubyPadXPx = 2.0f * density
        val compactPadXPx = 0.5f * density
        val rubyHanziGapPx = 1f * density
        val underlineTopGapPx = 1.5f * density
        val underlineHeightPx = 2f * density
        val padVPx = 1.5f * density

        val anyPinyinVisible = !forceHidePinyin && settings.pinyinMode != PinyinMode.OFF
        val reservedPinyinH = if (anyPinyinVisible) paints.pinyinHeight + rubyHanziGapPx else 0f
        val maxHanziH = paints.hanziHeight

        val tokens = Array(n) { list[it].token }
        val charOffsets = IntArray(n) { list[it].charOffsetInSentence }
        val syllables = Array(n) { list[it].syllables }
        val tones = Array(n) { list[it].tones }
        val showRuby = BooleanArray(n)
        val slotW = FloatArray(n)
        val hanziW = FloatArray(n)
        val pinyinW = FloatArray(n)
        val sylWidths = Array(n) { FloatArray(0) }
        val uColor = IntArray(n)

        val spaceW = paints.pinyinSpaceWidth
        val nameArgb = if (palette.isDark) DETECTED_NAME_DARK else DETECTED_NAME_LIGHT
        val uAlpha = if (palette.isDark) 0.78f else 0.56f
        val freqUnderlineArgb = FreqCommonColor.copy(alpha = if (palette.isDark) 0.62f else 0.42f).toArgb()

        for (i in 0 until n) {
            val pt = list[i]
            val tok = pt.token
            val isSaved = tok.isCjk && (tok.isSaved || savedHanziSet.contains(tok.text))
            val hw = paints.measureHanzi(tok.text, isSaved)
            hanziW[i] = hw

            val hskLevel = tok.entry?.hskLevel ?: 0
            val freqTier = tok.entry?.frequencyTier ?: 0
            val ruby = tok.isCjk && !forceHidePinyin && pt.syllables.isNotEmpty() && when (settings.pinyinMode) {
                PinyinMode.ALWAYS -> true
                PinyinMode.HSK3_PLUS -> hskLevel >= 3 || hskLevel == 0 || isSaved
                PinyinMode.SAVED_ONLY -> isSaved
                PinyinMode.OFF -> false
            }
            showRuby[i] = ruby

            var pw = 0f
            if (ruby) {
                val arr = FloatArray(pt.syllables.size)
                for (s in pt.syllables.indices) {
                    val sw = paints.measurePinyinSyllable(pt.syllables[s])
                    arr[s] = sw
                    pw += sw
                    if (s > 0) pw += spaceW
                }
                sylWidths[i] = arr
            }
            pinyinW[i] = pw

            val padX = if (!tok.isCjk) 0f else if (ruby) rubyPadXPx else compactPadXPx
            slotW[i] = max(hw, pw) + padX * 2f

            uColor[i] = when {
                !isTitle && tok.isCjk && settings.showHskUnderlines && hskLevel in settings.underlineHskLevels ->
                    hskBadgeColor(hskLevel).copy(alpha = uAlpha).toArgb()
                !isTitle && tok.isCjk && settings.showCommonFreqUnderlines && hskLevel == 0 && freqTier in 1..3 && tok.text.length >= 2 ->
                    freqUnderlineArgb
                !isTitle && tok.isCjk && tok.isDetectedName ->
                    nameArgb
                else -> 0
            }
        }

        val left = FloatArray(n)
        val top = FloatArray(n)
        val right = FloatArray(n)
        val bottom = FloatArray(n)
        val hanziX = FloatArray(n)
        val hanziBaselineY = FloatArray(n)
        val pinyinStartX = FloatArray(n)
        val pinyinBaselineY = FloatArray(n)
        val uLeft = FloatArray(n)
        val uRight = FloatArray(n)
        val uTop = FloatArray(n)
        val uBottom = FloatArray(n)

        var lineStart = 0
        var lineX = 0f
        var curY = 0f

        fun flush(from: Int, toExclusive: Int) {
            if (from >= toExclusive) return
            var hasUnderline = false
            for (k in from until toExclusive) {
                if (uColor[k] != 0) {
                    hasUnderline = true
                    break
                }
            }
            val underlineExtra = if (hasUnderline) underlineTopGapPx + underlineHeightPx else 0f
            val lineHeight = padVPx + reservedPinyinH + maxHanziH + underlineExtra + padVPx
            val hBaseline = curY + padVPx + reservedPinyinH - paints.hanziAscent
            val pBaseline = curY + padVPx - paints.pinyinAscent

            var x = 0f
            for (k in from until toExclusive) {
                val w = slotW[k]
                left[k] = x
                top[k] = curY
                right[k] = x + w
                bottom[k] = curY + lineHeight

                hanziX[k] = x + (w - hanziW[k]) * 0.5f
                hanziBaselineY[k] = hBaseline

                if (showRuby[k]) {
                    pinyinStartX[k] = x + (w - pinyinW[k]) * 0.5f
                    pinyinBaselineY[k] = pBaseline
                }

                if (uColor[k] != 0) {
                    val uw = max(1f, hanziW[k] * 0.86f)
                    val ul = x + (w - uw) * 0.5f
                    val ut = curY + padVPx + reservedPinyinH + maxHanziH + underlineTopGapPx
                    uLeft[k] = ul
                    uRight[k] = ul + uw
                    uTop[k] = ut
                    uBottom[k] = ut + underlineHeightPx
                }

                // Only apply customizable inter-word spacing after CJK tokens (not after opening quotes/punctuation)
                val gapAfter = if (tokens[k].isCjk && k + 1 < toExclusive && tokens[k + 1].isCjk) horizontalGapPx else 0f
                x += w + gapAfter
            }
            curY += lineHeight + verticalGapPx
        }

        val safeMaxW = maxWidthPx.coerceAtLeast(40f)
        for (i in 0 until n) {
            val gapBefore = if (i > lineStart && tokens[i - 1].isCjk && tokens[i].isCjk) horizontalGapPx else 0f
            val needed = if (i == lineStart) slotW[i] else lineX + gapBefore + slotW[i]
            if (i > lineStart && needed > safeMaxW) {
                flush(lineStart, i)
                lineStart = i
                lineX = 0f
            }
            if (i > lineStart) lineX += gapBefore
            lineX += slotW[i]
        }
        flush(lineStart, n)

        val totalH = (curY - if (n > 0) verticalGapPx else 0f).coerceAtLeast(1f)
        return FastParagraphLayout(
            count = n,
            tokens = tokens,
            charOffsetsInSentence = charOffsets,
            syllables = syllables,
            tones = tones,
            showRuby = showRuby,
            left = left,
            top = top,
            right = right,
            bottom = bottom,
            hanziX = hanziX,
            hanziBaselineY = hanziBaselineY,
            pinyinStartX = pinyinStartX,
            pinyinBaselineY = pinyinBaselineY,
            syllableWidths = sylWidths,
            underlineColorArgb = uColor,
            underlineLeft = uLeft,
            underlineRight = uRight,
            underlineTop = uTop,
            underlineBottom = uBottom,
            totalHeightPx = totalH
        )
    }

    fun draw(
        canvas: android.graphics.Canvas,
        layout: FastParagraphLayout,
        paints: ReaderPaintSet,
        savedHanziSet: Set<String>,
        textColorArgb: Int,
        secondaryColorArgb: Int,
        highlightBgArgb: Int,
        savedBgArgb: Int,
        activeSentenceBgArgb: Int,
        useToneColors: Boolean,
        activeSentenceIndex: Int,
        selectedHanzi: String?,
        selectedSentenceIndex: Int?,
        translatedSentenceIndex: Int?,
        translatedClauseStart: Int,
        translatedClauseEnd: Int,
        cornerRadiusPx: Float,
        underlineRadiusPx: Float
    ) {
        val n = layout.count
        val hPaint = paints.hanziPaint
        val sPaint = paints.savedHanziPaint
        val pPaint = paints.pinyinPaint
        val bgPaint = paints.bgPaint
        val uPaint = paints.underlinePaint
        val toneColors = paints.toneColorsArgb
        val spaceW = paints.pinyinSpaceWidth
        val hasClauseRange = translatedClauseEnd > translatedClauseStart

        hPaint.color = textColorArgb
        sPaint.color = textColorArgb

        for (i in 0 until n) {
            val tok = layout.tokens[i]
            val sentIdx = tok.sentenceIndex
            val isSaved = tok.isCjk && (tok.isSaved || savedHanziSet.contains(tok.text))
            val isSpeaking = activeSentenceIndex >= 0 && sentIdx == activeSentenceIndex
            val isTranslated = translatedSentenceIndex != null && sentIdx == translatedSentenceIndex && (
                !hasClauseRange || run {
                    val tokStart = layout.charOffsetsInSentence[i]
                    val tokEnd = tokStart + tok.text.length
                    tokEnd > translatedClauseStart && tokStart < translatedClauseEnd
                }
            )
            val isSelected = selectedHanzi != null &&
                tok.isCjk &&
                tok.text == selectedHanzi &&
                (selectedSentenceIndex == null || sentIdx == selectedSentenceIndex)

            val bgArgb = when {
                isSelected -> highlightBgArgb
                isTranslated || isSpeaking -> activeSentenceBgArgb
                isSaved -> savedBgArgb
                else -> 0
            }
            if (bgArgb != 0) {
                bgPaint.color = bgArgb
                canvas.drawRoundRect(
                    layout.left[i],
                    layout.top[i],
                    layout.right[i],
                    layout.bottom[i],
                    cornerRadiusPx,
                    cornerRadiusPx,
                    bgPaint
                )
            }

            if (layout.showRuby[i]) {
                val syls = layout.syllables[i]
                val ts = layout.tones[i]
                val sw = layout.syllableWidths[i]
                var px = layout.pinyinStartX[i]
                val py = layout.pinyinBaselineY[i]
                val solidArgb = if (paints.customSolidPinyinArgb != 0) paints.customSolidPinyinArgb else secondaryColorArgb
                for (s in syls.indices) {
                    val t = ts[s]
                    val tc = if (t in 1..5) toneColors[t] else 0
                    pPaint.color = if (useToneColors && tc != 0) tc else solidArgb
                    canvas.drawText(syls[s], px, py, pPaint)
                    px += sw[s] + spaceW
                }
            }

            canvas.drawText(
                tok.text,
                layout.hanziX[i],
                layout.hanziBaselineY[i],
                if (isSaved) sPaint else hPaint
            )

            val uc = layout.underlineColorArgb[i]
            if (uc != 0) {
                uPaint.color = uc
                canvas.drawRoundRect(
                    layout.underlineLeft[i],
                    layout.underlineTop[i],
                    layout.underlineRight[i],
                    layout.underlineBottom[i],
                    underlineRadiusPx,
                    underlineRadiusPx,
                    uPaint
                )
            }
        }
    }
}
