package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.ahmedashraaff.daftar.R

/**
 * Which cards Home shows, and in what order. Every change is saved at once, a drag when it ends.
 * Cards move by dragging the handle, or with the arrows, which screen readers can reach.
 */
@Composable
fun HomeCardsScreen(onBack: () -> Unit) {
    val settings = LocalApp.current.settings
    val haptics = LocalHapticFeedback.current
    var cards by remember { mutableStateOf(readCards(settings.homeCards)) }
    var dragging by remember { mutableStateOf<HomeCard?>(null) }
    var offset by remember { mutableFloatStateOf(0f) }
    val heights = remember { mutableMapOf<HomeCard, Int>() }
    fun save(new: List<HomeCard>) {
        cards = new
        settings.homeCards = writeCards(new)
    }
    fun drop() {
        dragging = null
        offset = 0f
        save(cards)
    }

    Page(stringResource(R.string.home_cards), onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { Heading(stringResource(R.string.on_home)) }
            if (cards.isEmpty()) item { Detail(stringResource(R.string.no_cards), Modifier.padding(horizontal = 16.dp)) }
            item {
                // One column rather than a row per card, so a card being dragged can pass over the others.
                Column {
                    cards.forEach { card ->
                        key(card) {
                            val title = stringResource(card.title)
                            val isDragged = dragging == card
                            Line(
                                title,
                                Modifier.zIndex(if (isDragged) 1f else 0f)
                                    .graphicsLayer { translationY = if (isDragged) offset else 0f }
                                    .background(if (isDragged) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent)
                                    .onSizeChanged { heights[card] = it.height },
                                detail = stringResource(card.about),
                            ) {
                                Icon(
                                    Icons.Filled.DragHandle,
                                    null,
                                    Modifier.pointerInput(card) {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                dragging = card
                                                offset = 0f
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            },
                                            onDragEnd = ::drop,
                                            onDragCancel = ::drop,
                                        ) { change, amount ->
                                            change.consume()
                                            val (moved, left) = cards.dragged(card, offset + amount, heights)
                                            cards = moved
                                            offset = left
                                        }
                                    }.size(48.dp).padding(12.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                IconButton({ save(cards.moved(card, -1)) }, enabled = cards.first() != card) {
                                    Icon(Icons.Filled.KeyboardArrowUp, stringResource(R.string.move_up, title))
                                }
                                IconButton({ save(cards.moved(card, 1)) }, enabled = cards.last() != card) {
                                    Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.move_down, title))
                                }
                                IconButton({ save(cards - card) }) {
                                    Icon(Icons.Filled.RemoveCircleOutline, stringResource(R.string.hide_card, title))
                                }
                            }
                        }
                    }
                }
            }
            val hidden = HomeCard.entries - cards.toSet()
            if (hidden.isNotEmpty()) {
                item { Heading(stringResource(R.string.not_on_home)) }
                items(hidden, key = { "off ${it.name}" }) { card ->
                    val title = stringResource(card.title)
                    Line(title, detail = stringResource(card.about), onClick = { save(cards + card) }) {
                        Icon(Icons.Filled.AddCircleOutline, stringResource(R.string.show_card, title))
                    }
                }
            }
            if (cards != DEFAULT_CARDS) {
                item {
                    TextButton({ save(DEFAULT_CARDS) }, Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.default_cards))
                    }
                }
            }
        }
    }
}

private val HomeCard.title get() = when (this) {
    HomeCard.SPENDING -> R.string.card_spending
    HomeCard.CASH_FLOW -> R.string.card_cash_flow
    HomeCard.COMPARE -> R.string.card_compare
    HomeCard.TOP_CATEGORIES -> R.string.card_top_categories
    HomeCard.BUDGETS -> R.string.card_budgets
    HomeCard.ACCOUNTS -> R.string.card_accounts
    HomeCard.NET_WORTH -> R.string.card_net_worth
    HomeCard.INSTALLMENTS -> R.string.installments
    HomeCard.RECENT -> R.string.recent
}

private val HomeCard.about get() = when (this) {
    HomeCard.SPENDING -> R.string.about_spending
    HomeCard.CASH_FLOW -> R.string.about_cash_flow
    HomeCard.COMPARE -> R.string.about_compare
    HomeCard.TOP_CATEGORIES -> R.string.about_top_categories
    HomeCard.BUDGETS -> R.string.about_budgets
    HomeCard.ACCOUNTS -> R.string.about_accounts
    HomeCard.NET_WORTH -> R.string.about_net_worth
    HomeCard.INSTALLMENTS -> R.string.about_installments
    HomeCard.RECENT -> R.string.about_recent
}
