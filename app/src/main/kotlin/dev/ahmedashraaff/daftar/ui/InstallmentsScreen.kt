package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.capture.latinDigits
import dev.ahmedashraaff.daftar.data.Installment
import java.time.LocalDate
import java.time.ZoneId

private const val MOST_MONTHS = 480

@Composable
fun InstallmentsScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val plans = observe { installments() }
    val today = LocalDate.now()
    Page(stringResource(R.string.installments), onBack, { PlusButton { open(Screen.installment(0)) } }) { padding ->
        if (plans == null) return@Page
        if (plans.isEmpty()) return@Page Centered { Text(stringResource(R.string.no_installments)) }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                Line(stringResource(R.string.left_to_pay)) { Amount(plans.sumOf { it.leftMinor(today) }) }
                HorizontalDivider()
            }
            items(plans.sortedBy { it.left(today).firstOrNull() ?: LocalDate.MAX }, key = { it.id }) { plan ->
                val left = plan.left(today)
                val detail = left.firstOrNull()?.let {
                    stringResource(R.string.next_and_left, formatDate(it, locale), pluralStringResource(R.plurals.payments_left, left.size, left.size.toString()))
                } ?: stringResource(R.string.paid_off)
                Line(isolate(plan.name), detail = detail, onClick = { open(Screen.installment(plan.id)) }) { Amount(plan.monthlyMinor) }
            }
        }
    }
}

@Composable
fun InstallmentScreen(id: Long, onBack: () -> Unit) {
    val plans = observe { installments() } ?: return
    val old = plans.firstOrNull { it.id == id }
    if (id != 0L && old == null) return Missing(onBack)
    InstallmentForm(old, onBack)
}

@Composable
private fun InstallmentForm(old: Installment?, onBack: () -> Unit) {
    val app = LocalApp.current
    val once = rememberOnce()
    val zone = ZoneId.systemDefault()
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(old?.let { writeAmount(it.monthlyMinor) }.orEmpty()) }
    var months by rememberSaveable { mutableStateOf(old?.months?.toString().orEmpty()) }
    var first by rememberSaveable {
        mutableLongStateOf((old?.let { LocalDate.ofEpochDay(it.firstDay) } ?: LocalDate.now()).atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
    }
    var isRemoving by remember { mutableStateOf(false) }
    val monthlyMinor = readAmount(amount)?.takeIf { it > 0 }
    val count = latinDigits(months).trim().toIntOrNull()?.takeIf { it in 1..MOST_MONTHS }

    if (isRemoving && old != null) {
        Ask(
            stringResource(R.string.remove_question, isolate(old.name)), stringResource(R.string.remove),
            { once { app.change { database.books().delete(old) }; onBack() } },
        ) { isRemoving = false }
    }
    FormPage(
        old?.name?.let(::isolate) ?: stringResource(R.string.installment), onBack,
        actions = { if (old != null) IconButton({ isRemoving = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.remove)) } },
        button = stringResource(R.string.save), isButtonOn = name.isNotBlank() && monthlyMinor != null && count != null,
        onButton = {
            val plan = Installment(old?.id ?: 0, name.trim(), monthlyMinor!!, localDate(first).toEpochDay(), count!!)
            once { app.change { database.books().save(plan) }; onBack() }
        },
    ) {
        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.name)) })
        AmountField(stringResource(R.string.monthly_amount), amount, { amount = it })
        OutlinedTextField(
            months, { months = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.number_of_months)) },
            isError = months.isNotBlank() && count == null, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Detail(stringResource(R.string.first_payment))
        DateField(first) { first = it }
    }
}
