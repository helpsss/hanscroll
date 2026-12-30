package com.hanzhi.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.hanzhi.data.local.DeckIds
import com.hanzhi.data.local.FlashcardDeckEntity

/**
 * Positions the deck picker menu directly above its anchor `+` button so the bottom row
 * (`Reading & Saved`) sits right over the `+` icon for effortless quick double-tap saving.
 */
private class AboveAnchorPopupPositionProvider(
    private val verticalGapPx: Int,
    private val edgeMarginPx: Int
) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset {
        val preferredX = anchorBounds.right - popupContentSize.width
        val maxX = (windowSize.width - popupContentSize.width - edgeMarginPx).coerceAtLeast(edgeMarginPx)
        val x = preferredX.coerceIn(edgeMarginPx, maxX)

        val aboveY = anchorBounds.top - popupContentSize.height - verticalGapPx
        val belowY = anchorBounds.bottom + verticalGapPx
        val y = when {
            aboveY >= edgeMarginPx -> aboveY
            belowY + popupContentSize.height <= windowSize.height - edgeMarginPx -> belowY
            else -> aboveY.coerceAtLeast(edgeMarginPx)
        }
        return IntOffset(x, y)
    }
}

/**
 * Orders editable decks for the anchored popup:
 * - Premade decks (HSK 1-7-9, Kangxi Radicals) are strictly excluded.
 * - Custom decks appear above.
 * - Default catch-all deck (`Reading & Saved`, `DeckIds.SAVED`) is ALWAYS pinned to the bottom
 *   row immediately above the `+` button for quick double-tap saving.
 */
fun orderEditableDecksForPopup(decks: List<FlashcardDeckEntity>): List<FlashcardDeckEntity> {
    val editable = decks.filter { it.isEditableDeck }
    val savedDeck = editable.firstOrNull { it.id == DeckIds.SAVED }
        ?: FlashcardDeckEntity(
            id = DeckIds.SAVED,
            name = "Reading & Saved",
            description = "Saved vocabulary"
        )
    val customDecks = editable.filter { it.id != DeckIds.SAVED }
    return customDecks + savedDeck
}

/**
 * Compact `+` / `✓` flashcard save icon button with an anchored deck-picker popup above it.
 */
@Composable
fun AddToDeckIconButton(
    isSaved: Boolean,
    savedDeckId: String?,
    decks: List<FlashcardDeckEntity>,
    onSelectDeck: (deckId: String) -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    unsavedTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    savedTint: Color = MaterialTheme.colorScheme.primary,
    buttonTestTag: String = "add_to_deck_button"
) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = modifier) {
        IconButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.testTag(buttonTestTag)
        ) {
            Icon(
                imageVector = if (isSaved) Icons.Filled.CheckCircle else Icons.Filled.Add,
                contentDescription = if (isSaved) "Saved to flashcards — choose deck or remove" else "Add to flashcard deck",
                tint = if (isSaved) savedTint else unsavedTint,
                modifier = Modifier.size(22.dp)
            )
        }

        if (expanded) {
            DeckPickerPopup(
                isSaved = isSaved,
                savedDeckId = savedDeckId,
                decks = decks,
                onSelectDeck = { deckId ->
                    expanded = false
                    onSelectDeck(deckId)
                },
                onRemove = {
                    expanded = false
                    onRemove()
                },
                onDismiss = { expanded = false }
            )
        }
    }
}

@Composable
fun DeckPickerPopup(
    isSaved: Boolean,
    savedDeckId: String?,
    decks: List<FlashcardDeckEntity>,
    onSelectDeck: (deckId: String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val orderedDecks = remember(decks) { orderEditableDecksForPopup(decks) }
    val positionProvider = remember(density) {
        AboveAnchorPopupPositionProvider(
            verticalGapPx = with(density) { 4.dp.roundToPx() },
            edgeMarginPx = with(density) { 10.dp.roundToPx() }
        )
    }

    Popup(
        popupPositionProvider = positionProvider,
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            shadowElevation = 10.dp,
            modifier = Modifier
                .widthIn(min = 196.dp, max = 256.dp)
                .testTag("deck_picker_popup")
        ) {
            Column(
                modifier = Modifier
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 4.dp)
            ) {
                if (isSaved) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(onClick = onRemove)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("deck_picker_remove_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Remove from flashcards",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }

                orderedDecks.forEachIndexed { index, deck ->
                    val isCurrentDeck = isSaved && savedDeckId == deck.id
                    val isDefaultDeck = deck.id == DeckIds.SAVED
                    if (isDefaultDeck && index > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable {
                                if (isCurrentDeck) {
                                    onRemove()
                                } else {
                                    onSelectDeck(deck.id)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .testTag("deck_picker_item_${deck.id}"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isCurrentDeck) Icons.Filled.Check else Icons.Filled.Add,
                            contentDescription = null,
                            tint = if (isCurrentDeck || isDefaultDeck) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = deck.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isDefaultDeck || isCurrentDeck) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isCurrentDeck) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (isCurrentDeck) {
                                Text(
                                    text = "Saved · tap to remove",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
