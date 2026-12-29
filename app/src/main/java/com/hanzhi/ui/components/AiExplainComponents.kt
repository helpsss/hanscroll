package com.hanzhi.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hanzhi.ai.AiExplainMode
import com.hanzhi.ai.AiExplainRequest
import com.hanzhi.ai.AiExplainState

/**
 * Renders lightweight markdown-style Gemini output (headings, bullets, bold, italic, inline code)
 * cleanly without leaking raw `*`, `**`, `` ` ``, or `###` tokens onto screen.
 */
@Composable
fun AiFormattedResponseText(
    rawText: String,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    headingColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val lines = remember(rawText) {
        rawText.replace("\r\n", "\n").split("\n")
    }
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        lines.forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                Spacer(Modifier.height(2.dp))
                return@forEach
            }
            when {
                trimmed.startsWith("###") || trimmed.startsWith("##") || trimmed.startsWith("# ") -> {
                    val heading = trimmed.trimStart('#').trim()
                        .replace("**", "")
                        .replace("*", "")
                        .replace("`", "")
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = headingColor,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ") -> {
                    val body = trimmed.drop(2).trim()
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "•",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = headingColor
                        )
                        Text(
                            text = parseInlineMarkdown(body, textColor),
                            style = MaterialTheme.typography.bodyMedium,
                            lineHeight = 22.sp,
                            color = textColor,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                else -> {
                    Text(
                        text = parseInlineMarkdown(trimmed, textColor),
                        style = MaterialTheme.typography.bodyMedium,
                        lineHeight = 22.sp,
                        color = textColor
                    )
                }
            }
        }
    }
}

internal fun parseInlineMarkdown(line: String, baseColor: Color): AnnotatedString {
    return buildAnnotatedString {
        var idx = 0
        val n = line.length
        while (idx < n) {
            val ch = line[idx]
            when {
                // ***bold italic***
                line.startsWith("***", idx) -> {
                    val close = line.indexOf("***", idx + 3)
                    if (close > idx + 3) {
                        withStyle(
                            SpanStyle(
                                fontWeight = FontWeight.SemiBold,
                                fontStyle = FontStyle.Italic,
                                color = baseColor
                            )
                        ) {
                            append(line.substring(idx + 3, close).replace("`", ""))
                        }
                        idx = close + 3
                    } else {
                        // Streaming partial token: skip marker rather than leaking raw asterisks
                        idx += 3
                    }
                }

                // **bold**
                line.startsWith("**", idx) -> {
                    val close = line.indexOf("**", idx + 2)
                    if (close > idx + 2) {
                        val inner = line.substring(idx + 2, close)
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = baseColor)) {
                            append(parseInlineMarkdown(inner, baseColor))
                        }
                        idx = close + 2
                    } else {
                        idx += 2
                    }
                }

                // *italic* (must not start with whitespace)
                ch == '*' -> {
                    if (idx + 1 < n && !line[idx + 1].isWhitespace()) {
                        val close = findClosingSingleStar(line, idx + 1)
                        if (close > idx + 1) {
                            val inner = line.substring(idx + 1, close)
                            withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = baseColor)) {
                                append(inner.replace("`", ""))
                            }
                            idx = close + 1
                        } else {
                            // Unclosed single asterisk (e.g. mid-stream): strip marker
                            idx += 1
                        }
                    } else {
                        append(ch)
                        idx += 1
                    }
                }

                // `inline code`
                ch == '`' -> {
                    val close = line.indexOf('`', idx + 1)
                    if (close > idx + 1) {
                        withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = baseColor)) {
                            append(line.substring(idx + 1, close))
                        }
                        idx = close + 1
                    } else {
                        idx += 1
                    }
                }

                else -> {
                    val next = findNextMarkdownMarker(line, idx)
                    append(line.substring(idx, next))
                    idx = next
                }
            }
        }
    }
}

private fun findClosingSingleStar(line: String, start: Int): Int {
    var i = start
    while (i < line.length) {
        if (line[i] == '*') {
            val prevIsStar = i > 0 && line[i - 1] == '*'
            val nextIsStar = i + 1 < line.length && line[i + 1] == '*'
            if (!prevIsStar && !nextIsStar && !line[i - 1].isWhitespace()) {
                return i
            }
        }
        i++
    }
    return -1
}

private fun findNextMarkdownMarker(line: String, start: Int): Int {
    var i = start
    while (i < line.length) {
        val c = line[i]
        if (c == '*' || c == '`') return i
        i++
    }
    return line.length
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiExplainSheet(
    request: AiExplainRequest,
    state: AiExplainState,
    isDark: Boolean,
    useToneColors: Boolean = true,
    onSwitchMode: (AiExplainMode) -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.testTag("ai_explain_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = AppIcons.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = request.mode.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("ai_explain_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close explanation"
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = request.subject,
                        fontSize = if (request.mode == AiExplainMode.SENTENCE) 18.sp else 24.sp,
                        lineHeight = if (request.mode == AiExplainMode.SENTENCE) 26.sp else 32.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (request.pinyin.isNotBlank()) {
                        ToneColoredPinyinText(
                            pinyin = request.pinyin,
                            style = MaterialTheme.typography.bodyMedium,
                            useToneColors = useToneColors,
                            isDark = isDark,
                            fallbackColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }
            }

            if (request.mode != AiExplainMode.SENTENCE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = request.mode == AiExplainMode.WORD_OR_IDIOM,
                        onClick = { onSwitchMode(AiExplainMode.WORD_OR_IDIOM) },
                        label = { Text("Usage & Idiom") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("ai_mode_word_idiom")
                    )
                    FilterChip(
                        selected = request.mode == AiExplainMode.CHARACTER_ETYMOLOGY,
                        onClick = { onSwitchMode(AiExplainMode.CHARACTER_ETYMOLOGY) },
                        label = { Text("Character Origin") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("ai_mode_etymology")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 120.dp, max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AiExplainStateBody(
                    state = state,
                    onRetry = onRetry
                )
            }
        }
    }
}

@Composable
fun AiExplainInlinePanel(
    activeMode: AiExplainMode?,
    state: AiExplainState,
    onSelectMode: (AiExplainMode) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val usageSelected = activeMode == AiExplainMode.WORD_OR_IDIOM
            val etymologySelected = activeMode == AiExplainMode.CHARACTER_ETYMOLOGY
            if (usageSelected) {
                FilledTonalButton(
                    onClick = { onSelectMode(AiExplainMode.WORD_OR_IDIOM) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dict_ai_explain_usage")
                ) {
                    Icon(AppIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Usage & Idiom", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                OutlinedButton(
                    onClick = { onSelectMode(AiExplainMode.WORD_OR_IDIOM) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dict_ai_explain_usage")
                ) {
                    Icon(AppIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Usage & Idiom", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (etymologySelected) {
                FilledTonalButton(
                    onClick = { onSelectMode(AiExplainMode.CHARACTER_ETYMOLOGY) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dict_ai_explain_etymology")
                ) {
                    Icon(AppIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Char Origin", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            } else {
                OutlinedButton(
                    onClick = { onSelectMode(AiExplainMode.CHARACTER_ETYMOLOGY) },
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("dict_ai_explain_etymology")
                ) {
                    Icon(AppIcons.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Char Origin", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        AnimatedVisibility(visible = state !is AiExplainState.Idle) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dict_ai_explain_card")
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.AutoAwesome,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = activeMode?.label ?: "AI Tutor",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    AiExplainStateBody(
                        state = state,
                        onRetry = onRetry
                    )
                }
            }
        }
    }
}

@Composable
private fun AiExplainStateBody(
    state: AiExplainState,
    onRetry: () -> Unit
) {
    when (state) {
        is AiExplainState.Idle -> Unit

        is AiExplainState.Loading -> {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(vertical = 8.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Generating explanation…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        is AiExplainState.Streaming -> {
            AiFormattedResponseText(rawText = state.text)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(12.dp),
                    strokeWidth = 1.75.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Writing…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        is AiExplainState.Success -> {
            AiFormattedResponseText(rawText = state.text)
        }

        is AiExplainState.Error -> {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedButton(
                    onClick = onRetry,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("ai_explain_retry_button")
                ) {
                    Text("Retry")
                }
            }
        }
    }
}
