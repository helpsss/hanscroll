package com.example.ui.reader

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.dictionary.ChineseDictionary
import com.example.data.dictionary.TextToken
import com.example.data.local.PinyinMode
import com.example.data.local.ReaderSettings
import com.example.ui.components.buildToneColoredPinyin
import com.example.ui.theme.ReaderPalette
import com.example.ui.theme.hskBadgeColor

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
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
    val activeFontSizeSp = fontSizeOverrideSp ?: settings.fontSizeSp
    val activeTextColor = textColorOverride ?: palette.text
    val pinyinFontSize = (activeFontSizeSp * 0.42f).coerceIn(9.5f, 14f).sp
    val verticalGap = ((settings.lineSpacingMultiplier - 1f) * 18f).coerceIn(6f, 24f).dp
    val horizontalGap = if (settings.spacedWords) 6.dp else 0.dp
    val anyPinyinVisible = !forceHidePinyin && settings.pinyinMode != PinyinMode.OFF

    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(horizontalGap),
        verticalArrangement = Arrangement.spacedBy(verticalGap)
    ) {
        for (token in tokens) {
            val isSpeakingSentence = activeSentenceIndex >= 0 && token.sentenceIndex == activeSentenceIndex
            val isTranslatedSentence = translatedSentenceIndex != null && token.sentenceIndex == translatedSentenceIndex
            val isSelected = selectedHanzi != null &&
                token.isCjk &&
                token.text == selectedHanzi &&
                (selectedSentenceIndex == null || token.sentenceIndex == selectedSentenceIndex)

            if (!token.isCjk) {
                // Non-CJK punctuation or Latin text aligned to the baseline
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (isSpeakingSentence || isTranslatedSentence) palette.activeSentenceBg else Color.Transparent)
                ) {
                    if (anyPinyinVisible) {
                        Text(
                            text = " ",
                            fontSize = pinyinFontSize,
                            lineHeight = pinyinFontSize * 1.15f,
                            color = Color.Transparent
                        )
                    }
                    Text(
                        text = token.text,
                        fontSize = activeFontSizeSp.sp,
                        lineHeight = (activeFontSizeSp * 1.25f).sp,
                        fontWeight = fontWeightOverride ?: FontWeight.Normal,
                        color = activeTextColor
                    )
                }
            } else {
                val hskLevel = token.entry?.hskLevel ?: 0
                val showRuby = !forceHidePinyin && when (settings.pinyinMode) {
                    PinyinMode.ALWAYS -> true
                    PinyinMode.HSK3_PLUS -> hskLevel >= 3 || hskLevel == 0 || token.isSaved
                    PinyinMode.SAVED_ONLY -> token.isSaved
                    PinyinMode.OFF -> false
                }
                val spacedPinyin = if (showRuby) {
                    token.entry?.pinyin ?: run {
                        val fb = ChineseDictionary.fallbackPinyin(token.text)
                        if (fb == token.text) "" else fb
                    }
                } else {
                    ""
                }
                val showHskUnderline = settings.showHskUnderlines && hskLevel in 3..6 && fontWeightOverride == null
                val bgColor = when {
                    isSelected -> palette.highlightBg
                    isTranslatedSentence || isSpeakingSentence -> palette.activeSentenceBg
                    token.isSaved -> palette.highlightBg.copy(alpha = 0.55f)
                    else -> Color.Transparent
                }
                var wordCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }

                val computeAnchor: () -> Rect? = {
                    val root = rootCoordinatesProvider()
                    val local = wordCoordinates
                    if (root != null && root.isAttached && local != null && local.isAttached) {
                        root.localBoundingBoxOf(local, clipBounds = false)
                    } else {
                        null
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(bgColor)
                        .onGloballyPositioned { wordCoordinates = it }
                        .combinedClickable(
                            onClick = { onWordTap(token, computeAnchor()) },
                            onDoubleClick = { onSentenceDoubleTap(token, computeAnchor()) }
                        )
                        .padding(horizontal = if (showRuby || settings.spacedWords) 2.5.dp else 0.5.dp, vertical = 1.dp)
                ) {
                    if (anyPinyinVisible) {
                        val displayPinyin = if (showRuby && spacedPinyin.isNotEmpty()) {
                            buildToneColoredPinyin(
                                pinyin = spacedPinyin,
                                useToneColors = settings.toneColorPinyin,
                                isDark = palette.isDark,
                                fallbackColor = palette.secondaryText
                            )
                        } else {
                            androidx.compose.ui.text.AnnotatedString(" ")
                        }
                        Text(
                            text = displayPinyin,
                            fontSize = pinyinFontSize,
                            lineHeight = pinyinFontSize * 1.15f,
                            textAlign = TextAlign.Center,
                            maxLines = 1
                        )
                    }
                    Text(
                        text = token.text,
                        fontSize = activeFontSizeSp.sp,
                        lineHeight = (activeFontSizeSp * 1.25f).sp,
                        fontWeight = fontWeightOverride ?: if (token.isSaved) FontWeight.Medium else FontWeight.Normal,
                        color = activeTextColor
                    )
                    if (showHskUnderline) {
                        Box(
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .width((token.text.length * activeFontSizeSp * 0.72f).dp)
                                .height(2.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(hskBadgeColor(hskLevel).copy(alpha = if (palette.isDark) 0.75f else 0.55f))
                        )
                    } else if (token.isDetectedName && fontWeightOverride == null) {
                        Box(
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .width((token.text.length * activeFontSizeSp * 0.72f).dp)
                                .height(1.8.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(Color(0xFF3E6B89).copy(alpha = if (palette.isDark) 0.8f else 0.55f))
                        )
                    } else if (token.isDetectedName && fontWeightOverride == null) {
                        Box(
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .width((token.text.length * activeFontSizeSp * 0.72f).dp)
                                .height(1.8.dp)
                                .clip(RoundedCornerShape(1.dp))
                                .background(Color(0xFF3E6B89).copy(alpha = if (palette.isDark) 0.8f else 0.55f))
                        )
                    }
                }
            }
        }
    }
}
