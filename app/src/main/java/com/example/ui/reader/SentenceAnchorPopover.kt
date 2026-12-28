package com.example.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.AppIcons
import com.example.ui.theme.ReaderPalette
import com.example.util.PlecoLauncher
import kotlinx.coroutines.delay

enum class SentencePopoverTab {
    TRANSLATE,
    REFERENCE
}

/**
 * Compact Readibu-inspired floating sentence callout bubble with a 4-slot bottom bar
 * (Translate, Reference, Audio, Copy), clean translation-only default view,
 * and one-tap external learner references.
 */
@Composable
fun SentenceAnchorPopover(
    sentence: SelectedSentenceDetail,
    anchorRect: Rect,
    containerSize: IntSize,
    safeTopPx: Float,
    safeBottomPx: Float,
    palette: ReaderPalette,
    @Suppress("UNUSED_PARAMETER") useToneColors: Boolean = true,
    onSpeakSentence: () -> Unit,
    onStepClause: (Int) -> Unit,
    onToggleExpandFull: () -> Unit,
    onCopyTranslation: (String) -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember(sentence.sentenceIndex) { mutableStateOf(SentencePopoverTab.TRANSLATE) }
    var justCopied by remember(sentence.chineseText) { mutableStateOf(false) }
    var audioActive by remember(sentence.chineseText) { mutableStateOf(false) }

    LaunchedEffect(justCopied) {
        if (justCopied) {
            delay(1600L)
            justCopied = false
        }
    }

    LaunchedEffect(audioActive) {
        if (audioActive) {
            delay(1100L)
            audioActive = false
        }
    }

    val barBg = if (palette.isDark) Color(0xFF212624) else Color(0xFFF3EFE6)

    AnchoredCalloutBubble(
        anchorRect = anchorRect,
        containerSize = containerSize,
        safeTopPx = safeTopPx,
        safeBottomPx = safeBottomPx,
        palette = palette,
        minWidth = 276.dp,
        maxWidth = 344.dp,
        bottomArrowFillColor = barBg,
        testTag = "sentence_anchor_popover"
    ) { _, borderColor ->
        Column(modifier = Modifier.fillMaxWidth()) {
            // Optional slim clause navigator — shown only for multi-clause sentences
            if (sentence.isMultiClause) {
                ClauseStepperStrip(
                    sentence = sentence,
                    palette = palette,
                    borderColor = borderColor,
                    onStepClause = onStepClause,
                    onToggleExpandFull = onToggleExpandFull
                )
                HorizontalDivider(
                    thickness = 0.75.dp,
                    color = borderColor.copy(alpha = 0.55f)
                )
            }

            // Tab body with crisp cross-fade and bounded vertical scroll
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    fadeIn(tween(150)) togetherWith fadeOut(tween(110))
                },
                label = "sentence_popover_tab_content"
            ) { tab ->
                when (tab) {
                    SentencePopoverTab.TRANSLATE -> TranslateTabBody(
                        sentence = sentence,
                        palette = palette,
                        onOpenReference = { activeTab = SentencePopoverTab.REFERENCE }
                    )

                    SentencePopoverTab.REFERENCE -> ReferenceTabBody(
                        palette = palette,
                        borderColor = borderColor,
                        onOpenPleco = { PlecoLauncher.openSearch(context, sentence.chineseText) },
                        onOpenGoogleTranslate = { PlecoLauncher.openGoogleTranslate(context, sentence.chineseText) },
                        onOpenDeepL = { PlecoLauncher.openDeepL(context, sentence.chineseText) },
                        onOpenMdbg = { PlecoLauncher.openMdbg(context, sentence.chineseText) }
                    )
                }
            }

            HorizontalDivider(
                thickness = 0.75.dp,
                color = borderColor.copy(alpha = 0.65f)
            )

            // Readibu-style 4-slot bottom bar: Translate | Reference | Audio | Copy
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(barBg),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SentenceBarSlot(
                    label = "Translate",
                    icon = AppIcons.Translate,
                    selected = activeTab == SentencePopoverTab.TRANSLATE,
                    palette = palette,
                    testTag = "sentence_tab_translate",
                    modifier = Modifier.weight(1f),
                    onClick = { activeTab = SentencePopoverTab.TRANSLATE }
                )
                SentenceBarSlot(
                    label = "Reference",
                    icon = AppIcons.MenuBookOutlined,
                    selected = activeTab == SentencePopoverTab.REFERENCE,
                    palette = palette,
                    testTag = "sentence_tab_reference",
                    modifier = Modifier.weight(1f),
                    onClick = { activeTab = SentencePopoverTab.REFERENCE }
                )
                SentenceBarSlot(
                    label = "Audio",
                    icon = AppIcons.VolumeUp,
                    selected = false,
                    accentActive = audioActive,
                    palette = palette,
                    testTag = "sentence_speak_button",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        audioActive = true
                        onSpeakSentence()
                    }
                )
                SentenceBarSlot(
                    label = if (justCopied) "Copied" else "Copy",
                    icon = if (justCopied) Icons.Filled.Check else AppIcons.ContentCopy,
                    selected = false,
                    accentActive = justCopied,
                    palette = palette,
                    testTag = "sentence_copy_button",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val copyText = sentence.translatedText?.let { "${sentence.chineseText}\n$it" }
                            ?: sentence.chineseText
                        justCopied = true
                        onCopyTranslation(copyText)
                    }
                )
            }
        }
    }
}

@Composable
private fun ClauseStepperStrip(
    sentence: SelectedSentenceDetail,
    palette: ReaderPalette,
    borderColor: Color,
    onStepClause: (Int) -> Unit,
    onToggleExpandFull: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 10.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = { onStepClause(-1) },
            enabled = !sentence.isExpandedFullSentence && sentence.activeClauseIndex > 0,
            modifier = Modifier.testTag("clause_prev_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                contentDescription = "Previous clause",
                tint = if (!sentence.isExpandedFullSentence && sentence.activeClauseIndex > 0) {
                    palette.text
                } else {
                    palette.secondaryText.copy(alpha = 0.32f)
                },
                modifier = Modifier.size(18.dp)
            )
        }

        Text(
            text = if (sentence.isExpandedFullSentence) {
                "Full (${sentence.clauses.size})"
            } else {
                "Clause ${sentence.activeClauseIndex + 1}/${sentence.clauses.size}"
            },
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = palette.secondaryText,
            maxLines = 1
        )

        IconButton(
            onClick = { onStepClause(1) },
            enabled = !sentence.isExpandedFullSentence && sentence.activeClauseIndex < sentence.clauses.lastIndex,
            modifier = Modifier.testTag("clause_next_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = "Next clause",
                tint = if (!sentence.isExpandedFullSentence && sentence.activeClauseIndex < sentence.clauses.lastIndex) {
                    palette.text
                } else {
                    palette.secondaryText.copy(alpha = 0.32f)
                },
                modifier = Modifier.size(18.dp)
            )
        }

        Spacer(Modifier.weight(1f))

        Surface(
            shape = RoundedCornerShape(8.dp),
            color = if (sentence.isExpandedFullSentence) {
                MaterialTheme.colorScheme.primary.copy(alpha = if (palette.isDark) 0.22f else 0.13f)
            } else {
                palette.surface.copy(alpha = 0.7f)
            },
            border = BorderStroke(0.75.dp, borderColor.copy(alpha = 0.7f)),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onToggleExpandFull)
                .testTag("clause_expand_full_button")
        ) {
            Text(
                text = if (sentence.isExpandedFullSentence) "Clause" else "Full",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (sentence.isExpandedFullSentence) {
                    MaterialTheme.colorScheme.primary
                } else {
                    palette.text
                },
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun TranslateTabBody(
    sentence: SelectedSentenceDetail,
    palette: ReaderPalette,
    onOpenReference: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 200.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 15.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        when {
            sentence.isTranslating -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(15.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (sentence.isMultiClause && !sentence.isExpandedFullSentence) {
                            "Translating clause…"
                        } else {
                            "Translating…"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.secondaryText
                    )
                }
            }

            sentence.translatedText != null -> {
                Text(
                    text = sentence.translatedText,
                    fontSize = 16.sp,
                    lineHeight = 23.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.text,
                    modifier = Modifier.testTag("sentence_translated_text")
                )
            }

            else -> {
                Text(
                    text = sentence.errorMessage ?: "Translation unavailable offline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.secondaryText
                )
                Text(
                    text = "Open in Reference apps →",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenReference)
                        .padding(vertical = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun ReferenceTabBody(
    palette: ReaderPalette,
    borderColor: Color,
    onOpenPleco: () -> Unit,
    onOpenGoogleTranslate: () -> Unit,
    onOpenDeepL: () -> Unit,
    onOpenMdbg: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        ReferenceRowItem(
            title = "Pleco Dictionary",
            subtitle = "Search phrase in Pleco",
            icon = AppIcons.MenuBookOutlined,
            palette = palette,
            testTag = "reference_pleco_row",
            onClick = onOpenPleco
        )
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 14.dp),
            thickness = 0.5.dp,
            color = borderColor.copy(alpha = 0.45f)
        )
        ReferenceRowItem(
            title = "Google Translate",
            subtitle = "Compare full sentence translation",
            icon = AppIcons.Translate,
            palette = palette,
            testTag = "reference_google_row",
            onClick = onOpenGoogleTranslate
        )
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 14.dp),
            thickness = 0.5.dp,
            color = borderColor.copy(alpha = 0.45f)
        )
        ReferenceRowItem(
            title = "DeepL Translate",
            subtitle = "Natural literary phrasing",
            icon = AppIcons.Language,
            palette = palette,
            testTag = "reference_deepl_row",
            onClick = onOpenDeepL
        )
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 14.dp),
            thickness = 0.5.dp,
            color = borderColor.copy(alpha = 0.45f)
        )
        ReferenceRowItem(
            title = "MDBG Dictionary",
            subtitle = "Online Chinese word breakdown",
            icon = AppIcons.Public,
            palette = palette,
            testTag = "reference_mdbg_row",
            onClick = onOpenMdbg
        )
    }
}

@Composable
private fun ReferenceRowItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    palette: ReaderPalette,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = palette.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = palette.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = AppIcons.OpenInNew,
            contentDescription = "Open $title",
            tint = palette.secondaryText.copy(alpha = 0.8f),
            modifier = Modifier.size(15.dp)
        )
    }
}

@Composable
private fun SentenceBarSlot(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    palette: ReaderPalette,
    testTag: String,
    modifier: Modifier = Modifier,
    accentActive: Boolean = false,
    onClick: () -> Unit
) {
    val activeBg = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = if (palette.isDark) 0.22f else 0.13f)
    } else {
        Color.Transparent
    }
    val contentTint = when {
        selected || accentActive -> MaterialTheme.colorScheme.primary
        else -> palette.secondaryText
    }

    Box(
        modifier = modifier
            .height(52.dp)
            .background(activeBg)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 2.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentTint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = if (selected || accentActive) FontWeight.SemiBold else FontWeight.Medium,
                color = contentTint,
                maxLines = 1,
                overflow = TextOverflow.Clip
            )
        }
    }
}
