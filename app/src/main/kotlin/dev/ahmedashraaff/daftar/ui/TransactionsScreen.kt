package dev.ahmedashraaff.daftar.ui

import android.content.res.Resources
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.latinDigits
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType

@Composable
fun TransactionsScreen(open: (String) -> Unit) {
    val resources = LocalContext.current.resources
    val rows = observe { allRows() }
    val categories = observe { categories() }.orEmpty()
    val accounts = observe { accounts() }.orEmpty().map { it.account }
    var words by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf<TransactionType?>(null) }
    var categoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var accountId by rememberSaveable { mutableStateOf<Long?>(null) }

    Page(stringResource(R.string.transactions), floatingButton = { AddButton { open(Screen.edit(0)) } }) { padding ->
        if (rows == null) return@Page
        val found = remember(rows, words, type, categoryId, accountId, resources) {
            rows.filter { row ->
                val transaction = row.transaction
                (type == null || transaction.type == type) &&
                    (categoryId == null || row.isIn(categoryId, categories)) &&
                    (accountId == null || transaction.accountId == accountId || transaction.otherAccountId == accountId) &&
                    row.contains(words, resources)
            }
        }
        val days = remember(found) { found.groupBy { localDate(it.transaction.time) } }
        val language = locale
        Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            OutlinedTextField(
                words, { words = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                placeholder = { Text(stringResource(R.string.search)) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (words.isNotEmpty()) IconButton({ words = "" }) { Icon(Icons.Filled.Clear, stringResource(R.string.clear)) }
                },
                singleLine = true,
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TYPES.forEach { (option, name) -> FilterChip(type == option, { type = option.takeIf { it != type } }, { Text(stringResource(name)) }) }
                MenuChip(R.string.category, categories, categories.firstOrNull { it.id == categoryId }, { it.name(resources) }) { categoryId = it?.id }
                MenuChip(R.string.account, accounts, accounts.firstOrNull { it.id == accountId }, { it.label(resources) }) { accountId = it?.id }
            }
            if (found.isEmpty()) {
                Centered { Text(stringResource(if (rows.isEmpty()) R.string.no_transactions else R.string.nothing_found)) }
                return@Column
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 88.dp)) {
                days.forEach { (day, ofDay) ->
                    item(key = day.toString()) { Heading(formatDate(day, language)) }
                    items(ofDay, key = { it.transaction.id }) {
                        TransactionLine(it, onClick = { open(Screen.edit(it.transaction.id)) })
                    }
                }
            }
        }
    }
}

val TYPES = listOf(
    TransactionType.EXPENSE to R.string.spending,
    TransactionType.INCOME to R.string.received,
    TransactionType.TRANSFER to R.string.transfer_short,
    TransactionType.REFUND to R.string.refund,
)

private fun TransactionRow.isIn(categoryId: Long?, categories: List<Category>) =
    transaction.categoryId == categoryId || categories.any { it.id == transaction.categoryId && it.parentId == categoryId }

/** Matches any part of the names, or an amount written the way someone would type it. */
private fun TransactionRow.contains(words: String, resources: Resources): Boolean {
    val wanted = latinDigits(words.trim()).ifEmpty { return transaction.state != TransactionState.DISMISSED }
    val names = listOfNotNull(
        title(resources), accountsText(resources), category?.nameEn, category?.nameAr, sender,
        writeAmount(transaction.amountMinor, transaction.currency), transaction.currency,
    )
    return names.any { it.contains(wanted, ignoreCase = true) }
}
