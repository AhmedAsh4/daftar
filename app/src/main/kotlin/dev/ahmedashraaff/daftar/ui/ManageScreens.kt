package dev.ahmedashraaff.daftar.ui

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountRow
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.RATE_DIGITS
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

// Lists the user keeps in order: accounts, categories, rates, apps and banks.

@Composable
fun AccountsScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val accounts = observe { accounts() }.orEmpty()
    Page(stringResource(R.string.accounts), onBack, { PlusButton { open(Screen.account(0)) } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(accounts, key = { it.account.id }) { row ->
                Line(row.account.label(resources), detail = stringResource(row.account.type.title), onClick = { open(Screen.account(row.account.id)) }) {
                    row.balanceMinor?.let { Amount(it, row.account.currency) }
                }
            }
        }
    }
}

private val AccountType.title get() = when (this) {
    AccountType.BANK -> R.string.type_bank
    AccountType.CARD -> R.string.type_card
    AccountType.WALLET -> R.string.type_wallet
    AccountType.CASH -> R.string.cash
}

@Composable
fun AccountScreen(id: Long, onBack: () -> Unit) {
    val rows = observe { accounts() } ?: return
    val row = rows.firstOrNull { it.account.id == id }
    if (id != 0L && row == null) return
    AccountForm(row, rows.map { it.account }, onBack)
}

@Composable
private fun AccountForm(row: AccountRow?, all: List<Account>, onBack: () -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val scope = rememberCoroutineScope()
    val old = row?.account
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(old?.type ?: AccountType.BANK) }
    var balance by rememberSaveable { mutableStateOf("") }
    var into by remember { mutableStateOf<Account?>(null) }
    val isCash = old?.type == AccountType.CASH
    val currency = old?.currency ?: "EGP"
    val balanceMinor = readAmount(balance, currency)

    into?.let { target ->
        Ask(
            stringResource(R.string.merge_question, old!!.label(resources), target.label(resources)), stringResource(R.string.merge),
            { scope.launch { app.corrections.mergeAccounts(old.id, target.id); onBack() } },
        ) { into = null }
    }
    FormPage(
        old?.label(resources) ?: stringResource(R.string.account), onBack,
        button = stringResource(R.string.save),
        isButtonOn = (isCash || name.isNotBlank()) && (balance.isBlank() || balanceMinor != null),
        onButton = {
            scope.launch {
                val account = (old ?: Account(name = "", type = type, currency = currency)).copy(name = name.trim(), type = type)
                app.corrections.save(if (balanceMinor != null && !isCash) account.startingAt(balanceMinor) else account)
                if (isCash && balanceMinor != null) app.setCash(row?.balanceMinor ?: 0, balanceMinor)
                onBack()
            }
        },
    ) {
        OutlinedTextField(
            name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.name)) },
            placeholder = { if (isCash) Text(stringResource(R.string.cash)) },
        )
        if (!isCash) {
            Picker(stringResource(R.string.type), AccountType.entries - AccountType.CASH, type, { stringResource(it.title) }, { type = it })
        }
        AmountField(stringResource(R.string.balance_now), balance, { balance = it }, currency = currency)
        val others = all.filter { it.id != old?.id && it.type != AccountType.CASH }
        if (old != null && !isCash && others.isNotEmpty()) {
            Picker(
                stringResource(R.string.merge_into), others, null,
                { it?.label(resources) ?: stringResource(R.string.no_parent) }, { into = it },
            )
        }
    }
}

/** Balance from now on. A balance the bank reports later still wins. */
private fun Account.startingAt(balanceMinor: Long) = copy(
    openingBalanceMinor = balanceMinor, openingAt = System.currentTimeMillis(), reportedBalanceMinor = null, reportedBalanceAt = null,
)

@Composable
fun CategoriesScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val categories = observe { categories() }.orEmpty()
    val inOrder = categories.filter { it.parentId == null }.flatMap { parent -> listOf(parent) + categories.filter { it.parentId == parent.id } }
    Page(stringResource(R.string.categories), onBack, { PlusButton { open(Screen.category(0)) } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(inOrder, key = { it.id }) { category ->
                Line(
                    category.name(resources),
                    Modifier.padding(start = if (category.parentId != null) 24.dp else 0.dp),
                    onClick = { open(Screen.category(category.id)) },
                ) { CategoryIcon(category) }
            }
        }
    }
}

@Composable
fun CategoryScreen(id: Long, onBack: () -> Unit) {
    val all = observe { categories() } ?: return
    val old = all.firstOrNull { it.id == id }
    if (id != 0L && old == null) return
    CategoryForm(old, all, onBack)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryForm(old: Category?, all: List<Category>, onBack: () -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val scope = rememberCoroutineScope()
    var nameEn by rememberSaveable { mutableStateOf(old?.nameEn.orEmpty()) }
    var nameAr by rememberSaveable { mutableStateOf(old?.nameAr.orEmpty()) }
    var icon by rememberSaveable { mutableStateOf(old?.icon ?: "dots") }
    var color by rememberSaveable { mutableStateOf(old?.color ?: STARTER_CATEGORIES.first().color) }
    var parentId by rememberSaveable { mutableStateOf(old?.parentId) }
    var isRemoving by remember { mutableStateOf(false) }

    if (isRemoving && old != null) {
        Ask(
            stringResource(R.string.delete_category_question, isolate(old.name(resources))), stringResource(R.string.remove),
            { scope.launch { app.corrections.deleteCategory(old.id); onBack() } },
        ) { isRemoving = false }
    }
    FormPage(
        old?.name(resources) ?: stringResource(R.string.category), onBack,
        actions = { if (old != null) IconButton({ isRemoving = true }) { Icon(Icons.Filled.Delete, stringResource(R.string.remove)) } },
        button = stringResource(R.string.save), isButtonOn = nameEn.isNotBlank() || nameAr.isNotBlank(),
        onButton = {
            // One name is enough: the other language shows the same until it is filled in.
            val category = Category(
                old?.id ?: 0, nameEn.trim().ifEmpty { nameAr.trim() }, nameAr.trim().ifEmpty { nameEn.trim() }, icon, color, parentId,
            )
            scope.launch { app.database.books().save(category); onBack() }
        },
    ) {
        OutlinedTextField(nameAr, { nameAr = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.name_arabic)) })
        OutlinedTextField(nameEn, { nameEn = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.name_english)) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CATEGORY_ICONS.forEach { (key, image) ->
                val isPicked = key == icon
                IconButton({ icon = key }) {
                    Icon(image, key, tint = if (isPicked) readable(color) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            STARTER_CATEGORIES.distinctBy { it.color }.forEach { ColorDot(it.color, it.name(resources), it.color == color) { color = it.color } }
        }
        // Two levels only, so a category with children stays at the top.
        if (all.none { old != null && it.parentId == old.id }) {
            Picker(
                stringResource(R.string.part_of), listOf<Category?>(null) + all.filter { it.parentId == null && it.id != old?.id },
                all.firstOrNull { it.id == parentId }, { it?.name(resources) ?: stringResource(R.string.no_parent) }, { parentId = it?.id },
            )
        }
    }
}

@Composable
private fun ColorDot(color: Int, name: String, isPicked: Boolean, onClick: () -> Unit) = IconButton(onClick) {
    Surface(Modifier.size(32.dp).semantics { contentDescription = name }, CircleShape, Color(color), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        if (isPicked) Icon(Icons.Filled.Check, null, Modifier.padding(6.dp), tint = Color.White)
    }
}

@Composable
fun RatesScreen(onBack: () -> Unit) {
    val currencies = observe { foreignCurrencies() }
    val rates = observe { rates() }.orEmpty().associate { it.currency to it.egpRateMicros }
    var editing by remember { mutableStateOf<String?>(null) }
    editing?.let { currency -> RateDialog(currency, rates[currency]) { editing = null } }
    Page(stringResource(R.string.exchange_rates), onBack) { padding ->
        if (currencies == null) return@Page
        val all = (currencies + rates.keys).distinct().sorted()
        if (all.isEmpty()) return@Page Centered { Text(stringResource(R.string.no_foreign)) }
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            items(all, key = { it }) { currency ->
                Line(currency, onClick = { editing = currency }) {
                    Text(rates[currency]?.let(::writeRate) ?: stringResource(R.string.add), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

private fun writeRate(micros: Long): String = BigDecimal.valueOf(micros, RATE_DIGITS).stripTrailingZeros().toPlainString()

@Composable
private fun RateDialog(currency: String, old: Long?, onClose: () -> Unit) {
    val app = LocalApp.current
    var text by remember { mutableStateOf(old?.let(::writeRate).orEmpty()) }
    val rate = readRate(text)
    AlertDialog(
        onDismissRequest = onClose,
        text = { AmountField(stringResource(R.string.pounds_for_one, currency), text, { text = it }) },
        confirmButton = {
            TextButton({ onClose(); app.change { corrections.setRate(currency, rate!!) } }, enabled = rate != null) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A rate in millionths, or null when it is not a sensible number. */
private fun readRate(text: String): Long? =
    dev.ahmedashraaff.daftar.capture.latinDigits(text).replace('٫', '.').trim().toBigDecimalOrNull()
        ?.takeIf { it > BigDecimal.ZERO && it < BigDecimal(100_000) }
        ?.movePointRight(RATE_DIGITS)?.toLong()?.takeIf { it > 0 }

/** Apps that could report a payment come first. */
@Composable
fun AppsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val access = rememberAccess()
    Page(stringResource(R.string.notification_apps), onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            if (!access.notifications) {
                item {
                    Line(stringResource(R.string.open_access_settings), icon = Icons.Filled.NotificationsActive, onClick = {
                        context.opening { context.startActivity(notificationAccess(context)) }
                    })
                }
                item { RestrictedSteps() }
            }
            item { AppChoices() }
        }
    }
}

private data class InstalledApp(val packageName: String, val name: String)

@Composable
fun AppChoices(onlyLikely: Boolean = false) {
    val app = LocalApp.current
    var picked by remember { mutableStateOf(app.settings.notificationApps) }
    val apps by produceState<List<InstalledApp>?>(null) { value = withContext(Dispatchers.IO) { app.installedApps() } }
    val shown = apps?.filter { !onlyLikely || it.isLikely || it.packageName in picked } ?: return
    if (shown.isEmpty() && !onlyLikely) Detail(stringResource(R.string.no_apps), Modifier.padding(16.dp))
    shown.forEach { (packageName, name) ->
        Toggle(name, null, packageName in picked) { isOn ->
            picked = if (isOn) picked + packageName else picked - packageName
            app.settings.notificationApps = picked
        }
    }
}

private fun DaftarApp.installedApps(): List<InstalledApp> {
    val launchers = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    return packageManager.queryIntentActivities(launchers, PackageManager.MATCH_ALL)
        .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(packageManager).toString()) }
        .filter { it.packageName != packageName }
        .distinctBy { it.packageName }
        .sortedWith(compareBy({ !it.isLikely }, { it.name.lowercase() }))
}

private val InstalledApp.isLikely get() = LIKELY.containsMatchIn("$name $packageName")

private val LIKELY = Regex("""instapay|telda|klivvr|bank|wallet|cash|\bcib\b|\bnbe\b|\bqnb\b|fawry|valu|بنك|محفظة|كاش""", RegexOption.IGNORE_CASE)

@Composable
fun BanksScreen(onBack: () -> Unit) = Page(stringResource(R.string.supported_banks), onBack) { padding ->
    LazyColumn(Modifier.fillMaxSize().padding(padding)) {
        item { Heading(stringResource(R.string.bank_checked)) }
        items(CHECKED_BANKS) { Line(it) }
        item { Heading(stringResource(R.string.bank_not_checked)) }
        items(UNCHECKED_BANKS) { Line(it) }
    }
}

/** Banks whose parser has read real messages, not only made-up or copied ones. */
private val CHECKED_BANKS = listOf("Crédit Agricole Egypt", "National Bank of Egypt", "Housing and Development Bank", "Egypt Post")
private val UNCHECKED_BANKS = listOf("CIB", "Banque Misr", "Mashreq Egypt", "Arab Bank")

@Composable
fun PlusButton(onClick: () -> Unit) = IconButton(onClick) { Icon(Icons.Filled.Add, stringResource(R.string.add)) }
