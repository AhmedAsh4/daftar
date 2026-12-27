package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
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
        if (plans.isEmpty()) return@Page Centered { Text(stringResource(R.string.no_installments), color = soft) }
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.left_to_pay), style = MaterialTheme.typography.bodyMedium, color = soft)
                Money(plans.sumOf { it.leftMinor(today) }, style = MaterialTheme.typography.displaySmall)
            }
            Block {
                plans.sortedBy { it.left(today).firstOrNull() ?: LocalDate.MAX }.forEach { plan ->
                    val left = plan.left(today)
                    val detail = left.firstOrNull()?.let {
                        stringResource(R.string.next_and_left, formatDate(it, locale), pluralStringResource(R.plurals.payments_left, left.size, left.size.toString()))
                    } ?: stringResource(R.string.paid_off)
                    Line(isolate(plan.name), detail = detail, onClick = { open(Screen.installment(plan.id)) }) { Money(plan.monthlyMinor) }
                }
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
    var monthlyMinor by rememberSaveable { mutableStateOf(old?.monthlyMinor) }
    var months by rememberSaveable { mutableStateOf(old?.months?.toString().orEmpty()) }
    var first by rememberSaveable {
        mutableLongStateOf((old?.let { LocalDate.ofEpochDay(it.firstDay) } ?: LocalDate.now()).atTime(12, 0).atZone(zone).toInstant().toEpochMilli())
    }
    var isRemoving by remember { mutableStateOf(false) }
    var isTypingAmount by remember { mutableStateOf(false) }
    val count = latinDigits(months).trim().toIntOrNull()?.takeIf { it in 1..MOST_MONTHS }

    if (isRemoving && old != null) {
        Ask(
            stringResource(R.string.remove_question, isolate(old.name)), stringResource(R.string.remove),
            { once { app.change { database.books().delete(old) }; onBack() } },
        ) { isRemoving = false }
    }
    FormPage(
        old?.name?.let(::isolate) ?: stringResource(R.string.new_installment), onBack,
        actions = { if (old != null) IconButton({ isRemoving = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.remove)) } },
        button = stringResource(R.string.save), isButtonOn = name.isNotBlank() && monthlyMinor != null && count != null,
        onButton = {
            val plan = Installment(old?.id ?: 0, name.trim(), monthlyMinor!!, localDate(first).toEpochDay(), count!!)
            once { app.change { database.books().save(plan) }; onBack() }
        },
    ) {
        Block {
            FieldLine(stringResource(R.string.name), name, { name = it })
            ValueLine(stringResource(R.string.monthly_amount), monthlyMinor?.let { formatMoney(it) }.orEmpty()) { isTypingAmount = true }
            FieldLine(
                stringResource(R.string.number_of_months), months, { months = it }, isWrong = months.isNotBlank() && count == null,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
            DateLine(stringResource(R.string.first_payment), first) { first = it }
        }
    }
    if (isTypingAmount) NumberSheet(stringResource(R.string.monthly_amount), monthlyMinor, onClose = { isTypingAmount = false }) { monthlyMinor = it }
}
