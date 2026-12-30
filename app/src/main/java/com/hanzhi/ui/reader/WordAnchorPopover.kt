package com.hanzhi.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hanzhi.R
import com.hanzhi.data.local.FlashcardDeckEntity
import com.hanzhi.ui.components.AddToDeckIconButton
import com.hanzhi.ui.components.AppIcons
import com.hanzhi.ui.components.FrequencyBadge
import com.hanzhi.ui.components.HskBadge
import com.hanzhi.ui.components.ToneColoredPinyinText
import com.hanzhi.ui.theme.ReaderPalette
import com.hanzhi.util.PlecoLauncher
import kotlin.math.roundToInt

@Composable
fun AnchoredCalloutBubble(
    anchorRect: Rect,
    containerSize: IntSize,
    safeTopPx: Float,
    safeBottomPx: Float,
    palette: ReaderPalette,
    minWidth: Dp = 216.dp,
    maxWidth: Dp = 324.dp,
    bottomArrowFillColor: Color? = null,
    testTag: String,
    content: @Composable (cardBg: Color, borderColor: Color) -> Unit
) {
    val density = LocalDensity.current
    val arrowHeightDp = 9.dp
    val arrowHalfWidthDp = 10.dp
    val edgeMarginPx = with(density) { 12.dp.toPx() }
    val wordGapPx = with(density) { 4.dp.toPx() }
    val arrowEdgeClampPx = with(density) { 24.dp.toPx() }

    val cardBg: Color = if (palette.isDark) Color(0xFF282E2C) else Color(0xFFFFFCF6)
    val borderColor: Color = if (palette.isDark) Color(0xFF454E4B) else Color(0xFFD5CBBB)

    var popoverSize by remember { mutableStateOf(IntSize.Zero) }
    val measured = popoverSize.width > 0 && popoverSize.height > 0

    val spaceAbove = anchorRect.top - safeTopPx - wordGapPx
    val spaceBelow = (containerSize.height - safeBottomPx) - anchorRect.bottom - wordGapPx
    val placeAbove = if (measured) {
        when {
            spaceAbove >= popoverSize.height -> true
            spaceBelow >= popoverSize.height -> false
            else -> spaceAbove >= spaceBelow
        }
    } else {
        spaceAbove >= spaceBelow
    }

    val maxAllowedX = (containerSize.width - edgeMarginPx - popoverSize.width).coerceAtLeast(edgeMarginPx)
    val popupX = if (measured) {
        (anchorRect.center.x - popoverSize.width / 2f).coerceIn(edgeMarginPx, maxAllowedX)
    } else {
        edgeMarginPx
    }

    val maxAllowedY = (containerSize.height - safeBottomPx - popoverSize.height).coerceAtLeast(safeTopPx)
    val popupY = if (measured) {
        if (placeAbove) {
            (anchorRect.top - wordGapPx - popoverSize.height).coerceAtLeast(safeTopPx)
        } else {
            (anchorRect.bottom + wordGapPx).coerceAtMost(maxAllowedY)
        }
    } else {
        anchorRect.top
    }

    val arrowCenterX = if (measured) {
        (anchorRect.center.x - popupX).coerceIn(
            arrowEdgeClampPx,
            (popoverSize.width - arrowEdgeClampPx).coerceAtLeast(arrowEdgeClampPx)
        )
    } else {
        arrowEdgeClampPx
    }

    val maxCardWidthDp = with(density) {
        ((containerSize.width - edgeMarginPx * 2).coerceAtLeast(minWidth.toPx())).toDp().coerceAtMost(maxWidth)
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(popupX.roundToInt(), popupY.roundToInt()) }
            .onSizeChanged { popoverSize = it }
            .alpha(if (measured) 1f else 0f)
            .widthIn(min = minWidth, max = maxCardWidthDp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag(testTag)
    ) {
        Column(horizontalAlignment = Alignment.Start) {
            if (!placeAbove) {
                PointerArrow(
                    pointingUp = true,
                    centerX = arrowCenterX,
                    fillColor = cardBg,
                    borderColor = borderColor,
                    heightDp = arrowHeightDp,
                    halfWidthDp = arrowHalfWidthDp
                )
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = cardBg,
                shadowElevation = 10.dp,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                content(cardBg, borderColor)
            }

            if (placeAbove) {
                PointerArrow(
                    pointingUp = false,
                    centerX = arrowCenterX,
                    fillColor = bottomArrowFillColor ?: cardBg,
                    borderColor = borderColor,
                    heightDp = arrowHeightDp,
                    halfWidthDp = arrowHalfWidthDp
                )
            }
        }
    }
}

@Composable
fun WordAnchorPopover(
    word: SelectedWordDetail,
    anchorRect: Rect,
    containerSize: IntSize,
    safeTopPx: Float,
    safeBottomPx: Float,
    palette: ReaderPalette,
    useToneColors: Boolean,
    editableDecks: List<FlashcardDeckEntity>,
    onSpeak: () -> Unit,
    onSaveToDeck: (deckId: String) -> Unit,
    onRemoveSaved: () -> Unit,
    onEditDetails: () -> Unit,
    onInspectCharacter: (CharacterBreakdownItem) -> Unit = {},
    onReturnToParent: () -> Unit = {},
    onMarkAsName: (() -> Unit)? = null,
    onRemoveName: (() -> Unit)? = null,
    onAiExplain: () -> Unit = {}
) {
    val context = LocalContext.current
    AnchoredCalloutBubble(
        anchorRect = anchorRect,
        containerSize = containerSize,
        safeTopPx = safeTopPx,
        safeBottomPx = safeBottomPx,
        palette = palette,
        minWidth = 240.dp,
        maxWidth = 336.dp,
        testTag = "word_anchor_popover"
    ) { _, borderColor ->
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (word.parentWord != null) {
                Row(
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onReturnToParent)
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("popover_back_to_parent"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back to ${word.parentWord.hanzi}",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = word.parentWord.hanzi,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = word.hanzi,
                            fontSize = 21.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text,
                            maxLines = 1
                        )
                        if (word.hskLevel in 1..7) {
                            HskBadge(level = word.hskLevel, compact = true)
                        } else if (word.frequencyTier in 1..3) {
                            FrequencyBadge(tier = word.frequencyTier, compact = true)
                        } else if (word.isDetectedName) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = "Name",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                    ToneColoredPinyinText(
                        pinyin = word.pinyin,
                        style = MaterialTheme.typography.labelLarge,
                        useToneColors = useToneColors,
                        isDark = palette.isDark,
                        fallbackColor = palette.secondaryText,
                        maxLines = 1
                    )
                }

                IconButton(
                    onClick = onSpeak,
                    modifier = Modifier.testTag("popover_speak_button")
                ) {
                    Icon(
                        imageVector = AppIcons.VolumeUp,
                        contentDescription = stringResource(R.string.cd_speak_word),
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                AddToDeckIconButton(
                    isSaved = word.isSaved,
                    savedDeckId = word.savedDeckId,
                    decks = editableDecks,
                    onSelectDeck = onSaveToDeck,
                    onRemove = onRemoveSaved,
                    unsavedTint = palette.secondaryText,
                    savedTint = MaterialTheme.colorScheme.primary,
                    buttonTestTag = "popover_save_button"
                )
                IconButton(
                    onClick = onEditDetails,
                    modifier = Modifier.testTag("popover_edit_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit definition or note",
                        tint = palette.secondaryText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (word.isLookingUpDefinition) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Looking up definition…",
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondaryText
                    )
                }
            } else {
                val primaryDef = word.definition.substringBefore(" | Also:").trim()
                val alternateDef = word.definition.substringAfter(" | Also:", "").trim()
                Text(
                    text = primaryDef,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.text.copy(alpha = 0.9f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(end = 8.dp)
                )
                if (alternateDef.isNotBlank()) {
                    Text(
                        text = "Also: $alternateDef",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.secondaryText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp, end = 8.dp)
                    )
                }
            }

            if (word.personalNote.isNotBlank()) {
                Text(
                    text = "Note: ${word.personalNote}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp, end = 8.dp)
                )
            }

            if (word.characterBreakdown.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, end = 8.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    word.characterBreakdown.forEach { item ->
                        Surface(
                            onClick = { onInspectCharacter(item) },
                            shape = RoundedCornerShape(10.dp),
                            color = palette.surface.copy(alpha = 0.78f),
                            border = BorderStroke(0.75.dp, borderColor.copy(alpha = 0.75f)),
                            modifier = Modifier
                                .widthIn(min = 66.dp, max = 104.dp)
                                .testTag("popover_char_${item.char}")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    text = item.char,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.text,
                                    maxLines = 1
                                )
                                ToneColoredPinyinText(
                                    pinyin = item.pinyin,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    useToneColors = useToneColors,
                                    isDark = palette.isDark,
                                    fallbackColor = palette.secondaryText,
                                    maxLines = 1
                                )
                                Text(
                                    text = item.shortGloss,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                    color = palette.secondaryText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(top = 4.dp, end = 8.dp),
                color = borderColor.copy(alpha = 0.55f)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                val showRemoveName = word.isDetectedName && onRemoveName != null && word.hanzi.length in 2..6
                val showMarkAsName = !word.isDetectedName && onMarkAsName != null && word.hanzi.length in 2..6 && word.hskLevel == 0
                if (showRemoveName) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onRemoveName)
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("popover_remove_name_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (word.isCustomName) "Remove name" else "Not a name",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.secondaryText
                        )
                    }
                } else if (showMarkAsName) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onMarkAsName)
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                            .testTag("popover_mark_name_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Mark as name",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                } else {
                    Text(
                        text = when {
                            word.isLiveTranslation -> "Online · MyMemory"
                            word.hskLevel in 1..7 && word.frequencyTier in 1..3 -> "CC-CEDICT · Frequent"
                            else -> "CC-CEDICT"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.secondaryText.copy(alpha = 0.85f),
                        maxLines = 1
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onAiExplain)
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("popover_ai_explain_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.AutoAwesome,
                            contentDescription = "AI explain ${word.hanzi}",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Explain",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Row(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                PlecoLauncher.openDefinition(context, word.hanzi, word.pinyin)
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("popover_pleco_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Pleco",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = AppIcons.OpenInNew,
                            contentDescription = "Open ${word.hanzi} in Pleco",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PointerArrow(
    pointingUp: Boolean,
    centerX: Float,
    fillColor: Color,
    borderColor: Color,
    heightDp: Dp,
    halfWidthDp: Dp
) {
    val density = LocalDensity.current
    val halfW = with(density) { halfWidthDp.toPx() }
    val strokePx = with(density) { 1.dp.toPx() }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp)
    ) {
        val h = size.height
        val tipY = if (pointingUp) 0f else h
        val baseY = if (pointingUp) h + strokePx else -strokePx
        val cx = centerX.coerceIn(halfW, (size.width - halfW).coerceAtLeast(halfW))

        val fillPath = Path().apply {
            moveTo(cx - halfW, baseY)
            lineTo(cx, tipY)
            lineTo(cx + halfW, baseY)
            close()
        }
        drawPath(fillPath, color = fillColor)

        val borderPath = Path().apply {
            moveTo(cx - halfW, if (pointingUp) h else 0f)
            lineTo(cx, tipY)
            lineTo(cx + halfW, if (pointingUp) h else 0f)
        }
        drawPath(borderPath, color = borderColor, style = Stroke(width = strokePx))
    }
}
