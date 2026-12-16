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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountRow
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.GOLD
import dev.ahmedashraaff.daftar.data.RATE_DIGITS
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.data.worthOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate

// Lists the user keeps in order: accounts, categories, rates, apps and banks.

@Composable
fun AccountsScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val accounts = observe { accounts() }
    val rates = observe { rates() }
    val plans = observe { installments() }
    Page(stringResource(R.string.accounts), onBack, { PlusButton { open(Screen.account(0)) } }) { padding ->
        if (accounts == null || rates == null || plans == null) return@Page
        val owed = plans.sumOf { it.leftMinor(LocalDate.now()) }
        val worth = worthOf(accounts, rates.associate { it.currency to it.egpRateMicros }, owed)
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            item {
                val unknown = worth.unknown.joinToString(stringResource(R.string.list_comma)) { it.label(resources) }
                Line(
                    stringResource(R.string.net_worth),
                    detail = unknown.takeIf { it.isNotEmpty() }?.let { stringResource(R.string.without_accounts, it) },
                ) { Amount(worth.totalMinor) }
            }
            items(worth.missingRates, key = { "rate $it" }) {
                Line(stringResource(R.string.no_rate_for, currencyName(it, resources)), onClick = { open(Screen.RATES) })
            }
            if (owed > 0) {
                item {
                    Line(stringResource(R.string.installments), onClick = { open(Screen.INSTALLMENTS) }) { Amount(-owed) }
                }
            }
            item { HorizontalDivider() }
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
    AccountType.GOLD -> R.string.type_gold
}

@Composable
fun AccountScreen(id: Long, onBack: () -> Unit) {
    val rows = observe { accounts() } ?: return
    val row = rows.firstOrNull { it.account.id == id }
    if (id != 0L && row == null) return Missing(onBack)
    AccountForm(row, rows.map { it.account }, onBack)
}

@Composable
private fun AccountForm(row: AccountRow?, all: List<Account>, onBack: () -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val once = rememberOnce()
    val old = row?.account
    val links = observe(old?.id) { links(old?.id ?: 0) }.orEmpty()
    var name by rememberSaveable { mutableStateOf(old?.name.orEmpty()) }
    var type by rememberSaveable { mutableStateOf(old?.type ?: AccountType.BANK) }
    var balance by rememberSaveable { mutableStateOf("") }
    var into by remember { mutableStateOf<Account?>(null) }
    val isCash = old?.type == AccountType.CASH
    var currency by rememberSaveable { mutableStateOf(old?.currency ?: "EGP") }
    val isGold = type == AccountType.GOLD
    // A card or an account can be overdrawn. Cash and gold cannot.
    val balanceMinor = readAmount(balance, currency)?.takeIf { it >= 0 || !(isCash || isGold) }

    into?.let { target ->
        Ask(
            stringResource(R.string.merge_question, old!!.label(resources), target.label(resources)), stringResource(R.string.merge),
            { once { app.change { corrections.mergeAccounts(old.id, target.id) }; onBack() } },
        ) { into = null }
    }
    FormPage(
        old?.label(resources) ?: stringResource(R.string.account), onBack,
        button = stringResource(R.string.save),
        isButtonOn = (isCash || name.isNotBlank()) && (balance.isBlank() || balanceMinor != null),
        onButton = {
            once {
                app.change {
                    val account = (old ?: Account(name = "", type = type, currency = currency)).copy(name = name.trim(), type = type)
                    corrections.save(if (balanceMinor != null && !isCash) account.startingAt(balanceMinor) else account)
                    if (isCash && balanceMinor != null) setCash(row?.balanceMinor ?: 0, balanceMinor, isSpent = false)
                }
                onBack()
            }
        },
    ) {
        OutlinedTextField(
            name, { name = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(stringResource(R.string.name)) },
            placeholder = { if (isCash) Text(stringResource(R.string.cash)) },
        )
        // Grams cannot become pounds later, so gold is chosen at the start.
        if (!isCash && old?.type != AccountType.GOLD) {
            val types = AccountType.entries - AccountType.CASH - (if (old != null) setOf(AccountType.GOLD) else emptySet())
            Picker(stringResource(R.string.type), types, type, { stringResource(it.title) }, {
                if ((it == AccountType.GOLD) != isGold) currency = if (it == AccountType.GOLD) GOLD.keys.elementAt(1) else CURRENCIES.first()
                type = it
            })
        }
        if (old == null) {
            Picker(
                stringResource(if (isGold) R.string.purity else R.string.currency), if (isGold) GOLD.keys.toList() else CURRENCIES, currency,
                { currencyName(it, resources) }, { currency = it },
            )
        }
        AmountField(
            stringResource(if (isGold) R.string.weight_now else R.string.balance_now), balance, { balance = it }, currency = currency,
            isWrong = balance.isNotBlank() && balanceMinor == null,
        )
        if (links.isNotEmpty()) {
            Text(stringResource(R.string.messages_from), Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            links.forEach { link ->
                Line(isolate("${senderName(link.name)} ${link.last4}".trim()), inset = 0.dp) {
                    IconButton({ app.change { database.books().delete(link) } }) { Icon(Icons.Filled.Close, stringResource(R.string.remove)) }
                }
            }
        }
        val others = all.filter { it.id != old?.id && it.type != AccountType.CASH && it.currency == old?.currency }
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
    if (id != 0L && old == null) return Missing(onBack)
    CategoryForm(old, all, onBack)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryForm(old: Category?, all: List<Category>, onBack: () -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val once = rememberOnce()
    var nameEn by rememberSaveable { mutableStateOf(old?.nameEn.orEmpty()) }
    var nameAr by rememberSaveable { mutableStateOf(old?.nameAr.orEmpty()) }
    var icon by rememberSaveable { mutableStateOf(old?.icon ?: "dots") }
    var color by rememberSaveable { mutableStateOf(old?.color ?: STARTER_CATEGORIES.first().color) }
    var parentId by rememberSaveable { mutableStateOf(old?.parentId) }
    var isRemoving by remember { mutableStateOf(false) }

    if (isRemoving && old != null) {
        Ask(
            stringResource(R.string.delete_category_question, isolate(old.name(resources))), stringResource(R.string.remove),
            { once { app.change { corrections.deleteCategory(old.id) }; onBack() } },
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
            once { app.change { database.books().save(category) }; onBack() }
        },
    ) {
        OutlinedTextField(nameAr, { nameAr = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.name_arabic)) })
        OutlinedTextField(nameEn, { nameEn = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.name_english)) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CATEGORY_ICONS.forEach { (key, image) ->
                val isPicked = key == icon
                val name = STARTER_CATEGORIES.firstOrNull { it.icon == key }?.name(resources) ?: key
                IconButton({ icon = key }, Modifier.semantics { selected = isPicked }) {
                    Icon(image, name, tint = if (isPicked) readable(color) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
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
private fun ColorDot(color: Int, name: String, isPicked: Boolean, onClick: () -> Unit) = IconButton(onClick, Modifier.semantics { selected = isPicked }) {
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
                Line(currencyName(currency, LocalContext.current.resources), onClick = { editing = currency }) {
                    Text(rates[currency]?.let { writeRate(it, digits = 2) } ?: stringResource(R.string.add), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

private fun writeRate(micros: Long, digits: Int = RATE_DIGITS): String =
    BigDecimal.valueOf(micros, RATE_DIGITS).setScale(digits, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

@Composable
private fun RateDialog(currency: String, old: Long?, onClose: () -> Unit) {
    val app = LocalApp.current
    var text by remember { mutableStateOf(old?.let(::writeRate).orEmpty()) }
    val rate = readRate(text)
    AlertDialog(
        onDismissRequest = onClose,
        text = { AmountField(if (currency in GOLD) stringResource(R.string.pounds_for_gram, currencyName(currency, LocalContext.current.resources)) else stringResource(R.string.pounds_for_one, currency), text, { text = it }, isWrong = text.isNotBlank() && rate == null) },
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
        Toggle(name, null, packageName in picked, inset = if (onlyLikely) 0.dp else 16.dp) { isOn ->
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
