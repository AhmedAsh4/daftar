package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R

/** Which cards Home shows, and in what order. Every change is saved at once. */
@Composable
fun HomeCardsScreen(onBack: () -> Unit) {
    val settings = LocalApp.current.settings
    var cards by remember { mutableStateOf(readCards(settings.homeCards)) }
    fun save(new: List<HomeCard>) {
        cards = new
        settings.homeCards = writeCards(new)
    }

    Page(stringResource(R.string.home_cards), onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item { Heading(stringResource(R.string.on_home)) }
            if (cards.isEmpty()) item { Detail(stringResource(R.string.no_cards), Modifier.padding(horizontal = 16.dp)) }
            items(cards, key = { "on ${it.name}" }) { card ->
                val title = stringResource(card.title)
                Line(title, detail = stringResource(card.about), inset = 16.dp) {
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
