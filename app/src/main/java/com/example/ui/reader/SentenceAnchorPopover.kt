package com.example.ui.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import com.example.data.dictionary.GrammarNoteItem
import com.example.data.dictionary.SentenceSyntaxAnalysis
import com.example.data.dictionary.SyntaxPosCategory
import com.example.data.dictionary.SyntaxTokenItem
import com.example.ui.components.AppIcons
import com.example.ui.components.ToneColoredPinyinText
import com.example.ui.theme.ReaderPalette
import com.example.util.PlecoLauncher
import kotlinx.coroutines.delay

enum class SentencePopoverTab {
    TRANSLATE,
    SYNTAX,
    REFERENCE
}

/**
 * Compact Readibu-inspired floating sentence callout bubble with a 5-slot bottom bar
 * (Translate, Syntax, Reference, Audio, Copy), clean translation-only default view,
 * instant offline POS + grammar analysis, and one-tap external learner references.
 */
@Composable
fun SentenceAnchorPopover(
    sentence: SelectedSentenceDetail,
    anchorRect: Rect,
    containerSize: IntSize,
    safeTopPx: Float,
    safeBottomPx: Float,
    palette: ReaderPalette,
    useToneColors: Boolean,
    onSpeakSentence: () -> Unit,
    onStepClause: (Int) -> Unit,
    onToggleExpandFull: () -> Unit,
    onCopyTranslation: (String) -> Unit
) {
    val context = LocalContext.current
    var activeTab by remember(sentence.sentenceIndex) { mutableStateOf(SentencePopoverTab.TRANSLATE) }
    var selectedTokenIdx by remember(sentence.chineseText) { mutableStateOf<Int?>(null) }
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
        minWidth = 284.dp,
        maxWidth = 348.dp,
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
                    fadeIn(tween(160)) togetherWith fadeOut(tween(120))
                },
                label = "sentence_popover_tab_content"
            ) { tab ->
                when (tab) {
                    SentencePopoverTab.TRANSLATE -> TranslateTabBody(
                        sentence = sentence,
                        palette = palette,
                        onOpenSyntax = { activeTab = SentencePopoverTab.SYNTAX }
                    )

                    SentencePopoverTab.SYNTAX -> SyntaxTabBody(
                        analysis = sentence.syntaxAnalysis,
                        selectedTokenIndex = selectedTokenIdx,
                        onSelectToken = { idx ->
                            selectedTokenIdx = if (selectedTokenIdx == idx) null else idx
                        },
                        palette = palette,
                        borderColor = borderColor,
                        useToneColors = useToneColors
                    )

                    SentencePopoverTab.REFERENCE -> ReferenceTabBody(
                        chineseText = sentence.chineseText,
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

            // Readibu-style 5-slot bottom bar: Translate | Syntax | Reference | Audio | Copy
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
                    onClick = {
                        activeTab = SentencePopoverTab.TRANSLATE
                        selectedTokenIdx = null
                    }
                )
                SentenceBarSlot(
                    label = "Syntax",
                    icon = AppIcons.AccountTree,
                    selected = activeTab == SentencePopoverTab.SYNTAX,
                    palette = palette,
                    testTag = "sentence_tab_syntax",
                    modifier = Modifier.weight(1f),
                    onClick = { activeTab = SentencePopoverTab.SYNTAX }
                )
                SentenceBarSlot(
                    label = "Reference",
                    icon = AppIcons.MenuBookOutlined,
                    selected = activeTab == SentencePopoverTab.REFERENCE,
                    palette = palette,
                    testTag = "sentence_tab_reference",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        activeTab = SentencePopoverTab.REFERENCE
                        selectedTokenIdx = null
                    }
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
    onOpenSyntax: () -> Unit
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
                    text = "Inspect Syntax breakdown →",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onOpenSyntax)
                        .padding(vertical = 4.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyntaxTabBody(
    analysis: SentenceSyntaxAnalysis,
    selectedTokenIndex: Int?,
    onSelectToken: (Int) -> Unit,
    palette: ReaderPalette,
    borderColor: Color,
    useToneColors: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 248.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (analysis.tokens.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 6.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Analyzing syntax…",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondaryText
                )
            }
            return@Column
        }

        // Uniform, compact POS chips in natural reading order
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            analysis.tokens.forEachIndexed { idx, token ->
                val isSelected = selectedTokenIndex == idx
                val accent = posCategoryAccent(token.category, palette.isDark)
                val chipBg = if (isSelected) {
                    accent.copy(alpha = if (palette.isDark) 0.28f else 0.18f)
                } else {
                    accent.copy(alpha = if (palette.isDark) 0.13f else 0.08f)
                }
                val chipBorder = if (isSelected) {
                    accent.copy(alpha = 0.9f)
                } else {
                    accent.copy(alpha = if (palette.isDark) 0.30f else 0.24f)
                }

                Surface(
                    onClick = { onSelectToken(idx) },
                    shape = RoundedCornerShape(8.dp),
                    color = chipBg,
                    border = BorderStroke(if (isSelected) 1.25.dp else 0.75.dp, chipBorder),
                    modifier = Modifier.testTag("syntax_token_$idx")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = token.hanzi,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = palette.text,
                            maxLines = 1
                        )
                        Text(
                            text = token.category.shortLabel,
                            fontSize = 9.5.sp,
                            lineHeight = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Crisp 1-card detail strip when user taps any syntax chip
        val selectedToken: SyntaxTokenItem? = selectedTokenIndex?.let { analysis.tokens.getOrNull(it) }
        AnimatedVisibility(visible = selectedToken != null) {
            selectedToken?.let { tok ->
                val accent = posCategoryAccent(tok.category, palette.isDark)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = palette.surface.copy(alpha = if (palette.isDark) 0.85f else 0.75f),
                    border = BorderStroke(0.75.dp, borderColor.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("syntax_token_detail")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = tok.hanzi,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.text
                            )
                            if (tok.pinyin.isNotBlank()) {
                                ToneColoredPinyinText(
                                    pinyin = tok.pinyin,
                                    style = MaterialTheme.typography.labelMedium,
                                    useToneColors = useToneColors,
                                    isDark = palette.isDark,
                                    fallbackColor = palette.secondaryText,
                                    maxLines = 1
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = accent.copy(alpha = if (palette.isDark) 0.22f else 0.13f)
                            ) {
                                Text(
                                    text = tok.category.fullLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    maxLines = 1
                                )
                            }
                        }
                        if (tok.shortGloss.isNotBlank()) {
                            Text(
                                text = tok.shortGloss,
                                style = MaterialTheme.typography.bodySmall,
                                color = palette.text.copy(alpha = 0.88f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Detected Mandarin grammar patterns
        if (analysis.grammarNotes.isNotEmpty()) {
            HorizontalDivider(
                thickness = 0.75.dp,
                color = borderColor.copy(alpha = 0.5f)
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                analysis.grammarNotes.forEach { note ->
                    GrammarNoteRow(note = note, palette = palette)
                }
            }
        }
    }
}

@Composable
private fun GrammarNoteRow(
    note: GrammarNoteItem,
    palette: ReaderPalette
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(5.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = if (palette.isDark) 0.20f else 0.12f)
            ) {
                Text(
                    text = note.pattern,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
            if (note.matchedText.isNotBlank()) {
                Text(
                    text = note.matchedText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = palette.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = note.explanation,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = palette.secondaryText
        )
    }
}

@Composable
private fun ReferenceTabBody(
    chineseText: String,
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

private fun posCategoryAccent(category: SyntaxPosCategory, isDark: Boolean): Color {
    return when (category) {
        SyntaxPosCategory.NOUN,
        SyntaxPosCategory.NAME,
        SyntaxPosCategory.PRONOUN,
        SyntaxPosCategory.TIME -> if (isDark) Color(0xFF6CC7B0) else Color(0xFF237A67)

        SyntaxPosCategory.VERB,
        SyntaxPosCategory.MODAL -> if (isDark) Color(0xFFF0937E) else Color(0xFFB94A35)

        SyntaxPosCategory.ADJECTIVE,
        SyntaxPosCategory.ADVERB,
        SyntaxPosCategory.IDIOM -> if (isDark) Color(0xFFA9A2EE) else Color(0xFF5D53B8)

        SyntaxPosCategory.PARTICLE,
        SyntaxPosCategory.PREPOSITION,
        SyntaxPosCategory.CONJUNCTION,
        SyntaxPosCategory.MEASURE,
        SyntaxPosCategory.NUMBER -> if (isDark) Color(0xFFE0B46A) else Color(0xFF96681E)

        SyntaxPosCategory.OTHER -> if (isDark) Color(0xFF9EA8A4) else Color(0xFF5D6763)
    }
}
