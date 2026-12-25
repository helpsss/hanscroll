package com.example.ui.reader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.data.dictionary.TextToken
import com.example.data.local.ReaderSettings
import com.example.ui.theme.ReaderPalette

/**
 * Non-observable coordinate holder so scrolling never triggers Compose state writes or recompositions.
 */
class CoordsRef(var coords: LayoutCoordinates? = null)

/**
 * Ultra-fast native-Canvas ruby text paragraph.
 * Supports decoupled O(1) saved-word highlighting, continuous word spacing,
 * HSK 3.0 + SUBTLEX-CH underlines, and exact discourse-clause span highlights.
 */
@Composable
fun RubyTextParagraph(
    paragraph: PreparedParagraph,
    maxWidthPx: Float,
    paintSet: ReaderPaintSet,
    settings: ReaderSettings,
    palette: ReaderPalette,
    savedHanziSet: Set<String>,
    activeSentenceIndex: Int,
    selectedHanzi: String?,
    selectedSentenceIndex: Int?,
    translatedSentenceIndex: Int?,
    translatedClauseStart: Int,
    translatedClauseEnd: Int,
    rootCoordsRef: CoordsRef,
    onWordTap: (TextToken, Rect?) -> Unit,
    onSentenceDoubleTap: (TextToken, Rect?, Int) -> Unit,
    modifier: Modifier = Modifier,
    onEmptyTap: () -> Unit = {},
    textColorOverride: Color? = null,
    forceHidePinyin: Boolean = false,
    isTitle: Boolean = false
) {
    if (paragraph.tokens.isEmpty() || maxWidthPx <= 1f) return

    val density = LocalDensity.current
    val textColorArgb = (textColorOverride ?: palette.text).toArgb()
    val secondaryColorArgb = palette.secondaryText.toArgb()
    val highlightBgArgb = palette.highlightBg.toArgb()
    val savedBgArgb = palette.highlightBg.copy(alpha = 0.55f).toArgb()
    val activeSentenceBgArgb = palette.activeSentenceBg.toArgb()
    val cornerRadiusPx = with(density) { 5.dp.toPx() }
    val underlineRadiusPx = with(density) { 1.dp.toPx() }

    val layout = remember(
        paragraph,
        maxWidthPx.toInt(),
        paintSet,
        settings.lineSpacingMultiplier,
        settings.pinyinMode,
        settings.showHskUnderlines,
        settings.underlineHskLevels,
        settings.showCommonFreqUnderlines,
        settings.wordSpacingDp,
        savedHanziSet,
        palette.isDark,
        forceHidePinyin,
        isTitle
    ) {
        ReaderTextEngine.layout(
            paragraph = paragraph,
            maxWidthPx = maxWidthPx,
            paints = paintSet,
            settings = settings,
            palette = palette,
            savedHanziSet = savedHanziSet,
            forceHidePinyin = forceHidePinyin,
            isTitle = isTitle
        )
    }

    val heightDp = with(density) { layout.totalHeightPx.toDp() }
    val coordsRef = remember { CoordsRef() }
    val latestLayout by rememberUpdatedState(layout)
    val latestOnWordTap by rememberUpdatedState(onWordTap)
    val latestOnSentenceDoubleTap by rememberUpdatedState(onSentenceDoubleTap)
    val latestOnEmptyTap by rememberUpdatedState(onEmptyTap)

    fun findSlotIndex(offset: Offset): Int {
        val l = latestLayout
        for (i in 0 until l.count) {
            val tok = l.tokens[i]
            if (tok.isCjk &&
                offset.x >= l.left[i] && offset.x <= l.right[i] &&
                offset.y >= l.top[i] && offset.y <= l.bottom[i]
            ) {
                return i
            }
        }
        // Only snap across a tiny inter-word gap (10px from token edge) — blank space past line end stays blank!
        var best = -1
        var bestEdgeDist = Float.MAX_VALUE
        for (i in 0 until l.count) {
            val tok = l.tokens[i]
            if (!tok.isCjk) continue
            if (offset.y >= l.top[i] - 4f && offset.y <= l.bottom[i] + 4f) {
                val edgeDist = when {
                    offset.x < l.left[i] -> l.left[i] - offset.x
                    offset.x > l.right[i] -> offset.x - l.right[i]
                    else -> 0f
                }
                if (edgeDist < bestEdgeDist && edgeDist <= 10f) {
                    bestEdgeDist = edgeDist
                    best = i
                }
            }
        }
        return best
    }

    fun toRootRect(l: FastParagraphLayout, idx: Int): Rect? {
        val root = rootCoordsRef.coords
        val local = coordsRef.coords
        if (root == null || !root.isAttached || local == null || !local.isAttached) return null
        val tl = root.localPositionOf(local, Offset(l.left[idx], l.top[idx]))
        val br = root.localPositionOf(local, Offset(l.right[idx], l.bottom[idx]))
        return Rect(tl.x, tl.y, br.x, br.y)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(heightDp)
            .semantics { contentDescription = paragraph.accessibleText }
            .onGloballyPositioned { coordsRef.coords = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { offset ->
                        val idx = findSlotIndex(offset)
                        if (idx >= 0) {
                            val l = latestLayout
                            latestOnWordTap(l.tokens[idx], toRootRect(l, idx))
                        } else {
                            latestOnEmptyTap()
                        }
                    },
                    onDoubleTap = { offset ->
                        val idx = findSlotIndex(offset)
                        if (idx >= 0) {
                            val l = latestLayout
                            latestOnSentenceDoubleTap(
                                l.tokens[idx],
                                toRootRect(l, idx),
                                l.charOffsetsInSentence[idx]
                            )
                        } else {
                            latestOnEmptyTap()
                        }
                    }
                )
            }
    ) {
        drawIntoCanvas { canvas ->
            ReaderTextEngine.draw(
                canvas = canvas.nativeCanvas,
                layout = layout,
                paints = paintSet,
                savedHanziSet = savedHanziSet,
                textColorArgb = textColorArgb,
                secondaryColorArgb = secondaryColorArgb,
                highlightBgArgb = highlightBgArgb,
                savedBgArgb = savedBgArgb,
                activeSentenceBgArgb = activeSentenceBgArgb,
                useToneColors = settings.toneColorPinyin,
                activeSentenceIndex = activeSentenceIndex,
                selectedHanzi = selectedHanzi,
                selectedSentenceIndex = selectedSentenceIndex,
                translatedSentenceIndex = translatedSentenceIndex,
                translatedClauseStart = translatedClauseStart,
                translatedClauseEnd = translatedClauseEnd,
                cornerRadiusPx = cornerRadiusPx,
                underlineRadiusPx = underlineRadiusPx
            )
        }
    }
}
