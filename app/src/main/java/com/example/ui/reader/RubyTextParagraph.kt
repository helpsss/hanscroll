package com.example.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.TextToken
import com.example.data.local.PinyinMode
import com.example.data.local.ReaderSettings
import com.example.ui.components.buildToneColoredPinyin
import com.example.ui.theme.ReaderPalette
import com.example.ui.theme.hskBadgeColor
import kotlin.math.ceil
import kotlin.math.max

private class MeasuredTokenSlot(
    val token: TextToken,
    val hitRect: Rect,
    val hanziTopLeft: Offset,
    val hanziLayout: TextLayoutResult,
    val pinyinTopLeft: Offset?,
    val pinyinLayout: TextLayoutResult?,
    val underlineColor: Color?,
    val underlineRect: Rect?
)

private class MeasuredParagraphLayout(
    val slots: List<MeasuredTokenSlot>,
    val totalHeightPx: Float
)

/**
 * High-performance single-Canvas ruby text renderer.
 * Draws an entire paragraph of Hanzi, tone-colored pinyin, HSK/name underlines,
 * and selection/TTS highlights in a single GPU-accelerated pass instead of
 * spawning dozens or hundreds of nested FlowRow/Column/Text composables per paragraph.
 */
@Composable
fun RubyTextParagraph(
    tokens: List<TextToken>,
    settings: ReaderSettings,
    palette: ReaderPalette,
    activeSentenceIndex: Int,
    selectedHanzi: String?,
    selectedSentenceIndex: Int?,
    translatedSentenceIndex: Int?,
    rootCoordinatesProvider: () -> LayoutCoordinates?,
    onWordTap: (TextToken, Rect?) -> Unit,
    onSentenceDoubleTap: (TextToken, Rect?) -> Unit,
    modifier: Modifier = Modifier,
    fontSizeOverrideSp: Float? = null,
    fontWeightOverride: FontWeight? = null,
    textColorOverride: Color? = null,
    forceHidePinyin: Boolean = false
) {
    if (tokens.isEmpty()) return

    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 256)

    val activeFontSizeSp = fontSizeOverrideSp ?: settings.fontSizeSp
    val activeTextColor = textColorOverride ?: palette.text
    val pinyinFontSizeSp = (activeFontSizeSp * 0.42f).coerceIn(9.5f, 14f)
    val anyPinyinVisible = !forceHidePinyin && settings.pinyinMode != PinyinMode.OFF

    val latestRootProvider by rememberUpdatedState(rootCoordinatesProvider)
    val latestOnWordTap by rememberUpdatedState(onWordTap)
    val latestOnSentenceDoubleTap by rememberUpdatedState(onSentenceDoubleTap)
    val accessibleText = remember(tokens) {
        buildString { for (t in tokens) append(t.text) }
    }

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val maxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val verticalGapPx = with(density) {
            ((settings.lineSpacingMultiplier - 1f) * 18f).coerceIn(6f, 24f).dp.toPx()
        }
        val horizontalGapPx = with(density) { if (settings.spacedWords) 6.dp.toPx() else 0f }
        val rubyPadXPx = with(density) { 2.5.dp.toPx() }
        val compactPadXPx = with(density) { 0.5.dp.toPx() }
        val rubyHanziGapPx = with(density) { 1.dp.toPx() }
        val underlineTopGapPx = with(density) { 1.5.dp.toPx() }
        val underlineHeightPx = with(density) { 2.dp.toPx() }
        val padVPx = with(density) { 1.5.dp.toPx() }
        val detectedNameBaseColor = Color(0xFF3E6B89)

        val measured = remember(
            tokens,
            maxWidthPx.toInt(),
            activeFontSizeSp,
            settings.lineSpacingMultiplier,
            settings.pinyinMode,
            settings.toneColorPinyin,
            settings.showHskUnderlines,
            settings.spacedWords,
            palette.isDark,
            activeTextColor,
            palette.secondaryText,
            fontWeightOverride,
            forceHidePinyin
        ) {
            val normalHanziStyle = TextStyle(
                fontSize = activeFontSizeSp.sp,
                lineHeight = (activeFontSizeSp * 1.22f).sp,
                fontWeight = fontWeightOverride ?: FontWeight.Normal,
                color = activeTextColor
            )
            val savedHanziStyle = TextStyle(
                fontSize = activeFontSizeSp.sp,
                lineHeight = (activeFontSizeSp * 1.22f).sp,
                fontWeight = fontWeightOverride ?: FontWeight.Medium,
                color = activeTextColor
            )
            val pinyinBaseStyle = TextStyle(
                fontSize = pinyinFontSizeSp.sp,
                lineHeight = (pinyinFontSizeSp * 1.12f).sp,
                color = palette.secondaryText
            )

            // Reserve consistent ruby row height when any pinyin is visible so baselines align cleanly
            val reservedPinyinHeightPx = if (anyPinyinVisible) {
                textMeasurer.measure(
                    text = AnnotatedString("yĀ"),
                    style = pinyinBaseStyle,
                    maxLines = 1
                ).size.height.toFloat() + rubyHanziGapPx
            } else {
                0f
            }

            class PendingToken(
                val token: TextToken,
                val hanziLayout: TextLayoutResult,
                val pinyinLayout: TextLayoutResult?,
                val slotWidth: Float,
                val padX: Float,
                val underlineColor: Color?,
                val underlineWidth: Float
            )

            val pending = ArrayList<PendingToken>(tokens.size)
            for (token in tokens) {
                val hStyle = if (token.isCjk && token.isSaved) savedHanziStyle else normalHanziStyle
                val hLayout = textMeasurer.measure(
                    text = AnnotatedString(token.text),
                    style = hStyle,
                    maxLines = 1,
                    constraints = Constraints(maxWidth = ceil(maxWidthPx).toInt())
                )

                val hskLevel = token.entry?.hskLevel ?: 0
                val showRuby = token.isCjk && !forceHidePinyin && when (settings.pinyinMode) {
                    PinyinMode.ALWAYS -> true
                    PinyinMode.HSK3_PLUS -> hskLevel >= 3 || hskLevel == 0 || token.isSaved
                    PinyinMode.SAVED_ONLY -> token.isSaved
                    PinyinMode.OFF -> false
                }

                val pLayout = if (showRuby) {
                    val rawPinyin = token.entry?.pinyin ?: run {
                        val fb = ChineseDictionary.fallbackPinyin(token.text)
                        if (fb == token.text) "" else fb
                    }
                    if (rawPinyin.isNotEmpty()) {
                        val annotated = buildToneColoredPinyin(
                            pinyin = rawPinyin,
                            useToneColors = settings.toneColorPinyin,
                            isDark = palette.isDark,
                            fallbackColor = palette.secondaryText
                        )
                        textMeasurer.measure(
                            text = annotated,
                            style = pinyinBaseStyle,
                            maxLines = 1
                        )
                    } else null
                } else null

                val padX = if (!token.isCjk) 0f else if (showRuby || settings.spacedWords) rubyPadXPx else compactPadXPx
                val contentW = max(hLayout.size.width.toFloat(), pLayout?.size?.width?.toFloat() ?: 0f)
                val slotW = contentW + padX * 2f

                val underlineColor = when {
                    token.isCjk && settings.showHskUnderlines && hskLevel in 3..6 && fontWeightOverride == null ->
                        hskBadgeColor(hskLevel).copy(alpha = if (palette.isDark) 0.78f else 0.56f)
                    token.isCjk && token.isDetectedName && fontWeightOverride == null ->
                        detectedNameBaseColor.copy(alpha = if (palette.isDark) 0.82f else 0.58f)
                    else -> null
                }
                val uWidth = (hLayout.size.width.toFloat() * 0.86f).coerceAtLeast(1f)

                pending.add(
                    PendingToken(
                        token = token,
                        hanziLayout = hLayout,
                        pinyinLayout = pLayout,
                        slotWidth = slotW,
                        padX = padX,
                        underlineColor = underlineColor,
                        underlineWidth = uWidth
                    )
                )
            }

            // Lay out pending tokens into wrapped horizontal lines
            val slots = ArrayList<MeasuredTokenSlot>(pending.size)
            val currentLine = ArrayList<PendingToken>()
            var lineX = 0f
            var curY = 0f

            fun flushLine() {
                if (currentLine.isEmpty()) return
                var maxHanziH = 0f
                var hasUnderline = false
                for (item in currentLine) {
                    maxHanziH = max(maxHanziH, item.hanziLayout.size.height.toFloat())
                    if (item.underlineColor != null) hasUnderline = true
                }
                val underlineExtra = if (hasUnderline) underlineTopGapPx + underlineHeightPx else 0f
                val lineHeight = padVPx + reservedPinyinHeightPx + maxHanziH + underlineExtra + padVPx

                var drawX = 0f
                for (item in currentLine) {
                    val slotLeft = drawX
                    val slotW = item.slotWidth
                    val hanziW = item.hanziLayout.size.width.toFloat()
                    val hanziH = item.hanziLayout.size.height.toFloat()
                    val hanziX = slotLeft + (slotW - hanziW) / 2f
                    val hanziY = curY + padVPx + reservedPinyinHeightPx + (maxHanziH - hanziH)

                    val pLayout = item.pinyinLayout
                    val pOffset = if (pLayout != null) {
                        val pX = slotLeft + (slotW - pLayout.size.width.toFloat()) / 2f
                        val pY = curY + padVPx
                        Offset(pX, pY)
                    } else null

                    val uRect = if (item.underlineColor != null) {
                        val uLeft = slotLeft + (slotW - item.underlineWidth) / 2f
                        Rect(
                            left = uLeft,
                            top = hanziY + hanziH + underlineTopGapPx,
                            right = uLeft + item.underlineWidth,
                            bottom = hanziY + hanziH + underlineTopGapPx + underlineHeightPx
                        )
                    } else null

                    slots.add(
                        MeasuredTokenSlot(
                            token = item.token,
                            hitRect = Rect(
                                left = slotLeft,
                                top = curY,
                                right = slotLeft + slotW,
                                bottom = curY + lineHeight
                            ),
                            hanziTopLeft = Offset(hanziX, hanziY),
                            hanziLayout = item.hanziLayout,
                            pinyinTopLeft = pOffset,
                            pinyinLayout = pLayout,
                            underlineColor = item.underlineColor,
                            underlineRect = uRect
                        )
                    )
                    drawX += slotW + horizontalGapPx
                }

                curY += lineHeight + verticalGapPx
                currentLine.clear()
                lineX = 0f
            }

            for (item in pending) {
                val needed = if (currentLine.isEmpty()) item.slotWidth else lineX + horizontalGapPx + item.slotWidth
                if (currentLine.isNotEmpty() && needed > maxWidthPx) {
                    flushLine()
                }
                if (currentLine.isNotEmpty()) lineX += horizontalGapPx
                currentLine.add(item)
                lineX += item.slotWidth
            }
            flushLine()

            val finalHeight = (curY - if (slots.isNotEmpty()) verticalGapPx else 0f).coerceAtLeast(1f)
            MeasuredParagraphLayout(slots = slots, totalHeightPx = finalHeight)
        }

        val heightDp = with(density) { measured.totalHeightPx.toDp() }
        var paragraphCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
        val cornerRadius = with(density) { CornerRadius(5.dp.toPx(), 5.dp.toPx()) }
        val underlineRadius = with(density) { CornerRadius(1.dp.toPx(), 1.dp.toPx()) }
        val latestMeasured by rememberUpdatedState(measured)

        fun findTokenAt(offset: Offset): MeasuredTokenSlot? {
            val slots = latestMeasured.slots
            // Exact hit first
            for (slot in slots) {
                if (slot.token.isCjk && slot.hitRect.contains(offset)) {
                    return slot
                }
            }
            // Forgiving nearest-token fallback on the same vertical line band
            var best: MeasuredTokenSlot? = null
            var bestDistSq = Float.MAX_VALUE
            for (slot in slots) {
                if (!slot.token.isCjk) continue
                if (offset.y >= slot.hitRect.top - 8f && offset.y <= slot.hitRect.bottom + 8f) {
                    val cx = slot.hitRect.center.x
                    val dx = offset.x - cx
                    val dSq = dx * dx
                    if (dSq < bestDistSq && kotlin.math.abs(dx) < 60f) {
                        bestDistSq = dSq
                        best = slot
                    }
                }
            }
            return best
        }

        fun toRootRect(localRect: Rect): Rect? {
            val root = latestRootProvider()
            val local = paragraphCoords
            return if (root != null && root.isAttached && local != null && local.isAttached) {
                val tl = root.localPositionOf(local, localRect.topLeft)
                val br = root.localPositionOf(local, localRect.bottomRight)
                Rect(left = tl.x, top = tl.y, right = br.x, bottom = br.y)
            } else null
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp)
                .semantics { contentDescription = accessibleText }
                .onGloballyPositioned { paragraphCoords = it }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            val hit = findTokenAt(offset) ?: return@detectTapGestures
                            latestOnWordTap(hit.token, toRootRect(hit.hitRect))
                        },
                        onDoubleTap = { offset ->
                            val hit = findTokenAt(offset) ?: return@detectTapGestures
                            latestOnSentenceDoubleTap(hit.token, toRootRect(hit.hitRect))
                        }
                    )
                }
        ) {
            val slots = measured.slots
            for (slot in slots) {
                val token = slot.token
                val isSpeakingSentence = activeSentenceIndex >= 0 && token.sentenceIndex == activeSentenceIndex
                val isTranslatedSentence = translatedSentenceIndex != null && token.sentenceIndex == translatedSentenceIndex
                val isSelected = selectedHanzi != null &&
                    token.isCjk &&
                    token.text == selectedHanzi &&
                    (selectedSentenceIndex == null || token.sentenceIndex == selectedSentenceIndex)

                val bgColor = when {
                    isSelected -> palette.highlightBg
                    isTranslatedSentence || isSpeakingSentence -> palette.activeSentenceBg
                    token.isCjk && token.isSaved -> palette.highlightBg.copy(alpha = 0.55f)
                    else -> Color.Transparent
                }
                if (bgColor != Color.Transparent) {
                    drawRoundRect(
                        color = bgColor,
                        topLeft = slot.hitRect.topLeft,
                        size = Size(slot.hitRect.width, slot.hitRect.height),
                        cornerRadius = cornerRadius
                    )
                }

                val pLayout = slot.pinyinLayout
                val pOffset = slot.pinyinTopLeft
                if (pLayout != null && pOffset != null) {
                    drawText(textLayoutResult = pLayout, topLeft = pOffset)
                }

                drawText(textLayoutResult = slot.hanziLayout, topLeft = slot.hanziTopLeft)

                val uColor = slot.underlineColor
                val uRect = slot.underlineRect
                if (uColor != null && uRect != null) {
                    drawRoundRect(
                        color = uColor,
                        topLeft = uRect.topLeft,
                        size = Size(uRect.width, uRect.height),
                        cornerRadius = underlineRadius
                    )
                }
            }
        }
    }
}
