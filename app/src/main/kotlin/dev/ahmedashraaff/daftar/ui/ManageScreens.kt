package dev.ahmedashraaff.daftar.ui

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountRow
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.GOLD
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.owedMinor
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.worthOf
import dev.ahmedashraaff.daftar.notify.cash
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

// Lists the user keeps in order: accounts, categories, rates, banks and apps.

@Composable
fun AccountsScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val accounts = observe { accounts() }
    val rates = observe { rates() }
    val plans = observe { plans() }
    Page(stringResource(R.string.accounts), onBack, { PlusButton { open(Screen.accountForm(0)) } }) { padding ->
        if (accounts == null || rates == null || plans == null) return@Page
        val prices = rates.associate { it.currency to it.egpRateMicros }
        val owed = plans.owedMinor(prices)
        val worth = worthOf(accounts, prices, owed)
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.net_worth), style = MaterialTheme.typography.bodyMedium, color = soft)
                Money(worth.totalMinor, style = MaterialTheme.typography.displaySmall)
                val unknown = worth.unknown.joinToString(stringResource(R.string.list_comma)) { it.label(resources) }
                if (unknown.isNotEmpty()) Detail(stringResource(R.string.without_accounts, unknown))
            }
            if (worth.missingRates.isNotEmpty()) {
                Block {
                    worth.missingRates.forEach {
                        Line(stringResource(R.string.no_rate_for, currencyName(it, resources)), color = DaftarTheme.semantic.pending, onClick = { open(Screen.RATES) })
                    }
                }
            }
            if (accounts.isNotEmpty()) {
                Block {
                    accounts.forEach { row ->
                        Line(row.account.label(resources), icon = { AccountIcon(row.account.type) }, onClick = { open(Screen.account(row.account.id)) }) {
                            row.balanceMinor?.let { Money(it, row.account.currency) }
                        }
                    }
                }
            }
            if (owed > 0) Block { Line(stringResource(R.string.installments), onClick = { open(Screen.BILLS) }) { Money(-owed) } }
        }
    }
}

/** One account: what it holds, then everything that happened on it. */
@Composable
fun AccountScreen(id: Long, open: (String) -> Unit, onBack: () -> Unit) {
    val accounts = observe { accounts() } ?: return
    val rows = observe { allRows() } ?: return
    val row = accounts.firstOrNull { it.account.id == id } ?: return Missing(onBack)
    val account = row.account
    val look = account.type.look()
    val own = remember(rows, id) {
        rows.filter { it.transaction.state != TransactionState.DISMISSED && (it.transaction.accountId == id || it.transaction.otherAccountId == id) }
    }
    Page("", onBack, { IconButton({ open(Screen.accountForm(id)) }) { Icon(Icons.Filled.Edit, stringResource(R.string.change)) } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
            item {
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(look.back).padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            account.label(LocalContext.current.resources), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = look.ink,
                        )
                        row.balanceMinor?.let { Money(it, account.currency, look.ink, style = MaterialTheme.typography.displaySmall) }
                    }
                    if (account.type == AccountType.CASH) {
                        Answer(stringResource(R.string.count_cash), { open(Screen.cash(isCounting = true)) }, Modifier.fillMaxWidth().heightIn(min = 52.dp))
                    }
                }
            }
            days(own, open)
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
fun AccountFormScreen(id: Long, onBack: () -> Unit) {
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
    // Null until the user says what it is.
    var balanceMinor by rememberSaveable { mutableStateOf<Long?>(null) }
    var limitMinor by rememberSaveable { mutableStateOf(old?.creditLimitMinor) }
    var into by remember { mutableStateOf<Account?>(null) }
    var picking by remember { mutableStateOf<Int?>(null) }
    val isCash = old?.type == AccountType.CASH
    var currency by rememberSaveable { mutableStateOf(old?.currency ?: "EGP") }
    val isGold = type == AccountType.GOLD
    val balance = if (isGold) R.string.weight_now else R.string.balance_now
    val others = all.filter { it.id != old?.id && it.type != AccountType.CASH && it.currency == old?.currency }
    val newBalance = balanceMinor

    FormPage(
        old?.label(resources) ?: stringResource(R.string.new_account), onBack,
        button = stringResource(R.string.save),
        isButtonOn = isCash || name.isNotBlank(),
        onButton = {
            once {
                app.change {
                    val account = (old ?: Account(name = "", type = type, currency = currency)).copy(name = name.trim(), type = type)
                    val id = corrections.save(account)
                    corrections.setCreditLimit(id, limitMinor.takeIf { type == AccountType.CARD })
                    // Last, because what the user says it holds now wins over what the last message said.
                    if (newBalance != null && !isCash) corrections.setBalance(id, newBalance)
                    if (isCash && newBalance != null) setCash(row?.balanceMinor ?: 0, newBalance, isSpent = false)
                }
                onBack()
            }
        },
    ) {
        Block {
            FieldLine(stringResource(R.string.name), name, { name = it }, placeholder = if (isCash) stringResource(R.string.cash) else null)
            // Grams cannot become pounds later, so gold is chosen at the start.
            if (!isCash && old?.type != AccountType.GOLD) ValueLine(stringResource(R.string.type), stringResource(type.title)) { picking = R.string.type }
            if (old == null) {
                ValueLine(stringResource(if (isGold) R.string.purity else R.string.currency), currencyName(currency, resources)) { picking = R.string.currency }
            }
            ValueLine(stringResource(balance), (newBalance ?: row?.balanceMinor)?.let { formatMoney(it, currency) }.orEmpty()) { picking = balance }
            if (type == AccountType.CARD) {
                ValueLine(stringResource(R.string.credit_limit), limitMinor?.let { formatMoney(it, currency) }.orEmpty()) { picking = R.string.credit_limit }
            }
        }
        if (type == AccountType.CARD) Detail(stringResource(R.string.credit_limit_why), Modifier.padding(horizontal = 4.dp))
        if (links.isNotEmpty()) {
            Column {
                Heading(stringResource(R.string.messages_from), side = 4.dp)
                Block {
                    links.forEach { link ->
                        Line(isolate("${senderName(link.name)} ${link.last4}".trim())) {
                            IconButton({ app.change { database.books().delete(link) } }) {
                                Icon(Icons.Filled.Close, stringResource(R.string.remove), Modifier.size(20.dp), tint = soft)
                            }
                        }
                    }
                }
            }
        }
        if (old != null && !isCash && others.isNotEmpty()) Block { Line(stringResource(R.string.merge_into), onClick = { picking = R.string.merge_into }) }
    }

    val close = { picking = null }
    when (picking) {
        R.string.type -> PickSheet(
            stringResource(R.string.type), AccountType.entries - AccountType.CASH - (if (old != null) setOf(AccountType.GOLD) else emptySet()), type,
            { stringResource(it.title) }, close,
        ) {
            if ((it == AccountType.GOLD) != isGold) {
                currency = if (it == AccountType.GOLD) GOLD.keys.elementAt(1) else CURRENCIES.first()
                balanceMinor = null
            }
            type = it
        }
        R.string.currency -> PickSheet(
            stringResource(if (isGold) R.string.purity else R.string.currency), if (isGold) GOLD.keys.toList() else CURRENCIES, currency,
            { currencyName(it, resources) }, close,
        ) { currency = it }
        // A card or an account can be overdrawn. Cash and gold cannot.
        balance -> NumberSheet(
            stringResource(balance), newBalance ?: row?.balanceMinor, currency, { it >= 0 || !(isCash || isGold) }, onClose = close,
        ) { balanceMinor = it }
        R.string.credit_limit -> NumberSheet(
            stringResource(R.string.credit_limit), limitMinor, currency, onRemove = { limitMinor = null }.takeIf { limitMinor != null }, onClose = close,
        ) { limitMinor = it }
        R.string.merge_into -> PickSheet(stringResource(R.string.merge_into), others, null, { it.label(resources) }, close) { into = it }
    }
    into?.let { target ->
        Ask(
            stringResource(R.string.merge_question, old!!.label(resources), target.label(resources)), stringResource(R.string.merge),
            { once { app.change { corrections.mergeAccounts(old.id, target.id) }; onBack() } },
        ) { into = null }
    }
}

@Composable
fun CategoriesScreen(open: (String) -> Unit, onBack: () -> Unit) {
    val resources = LocalContext.current.resources
    val categories = observe { categories() }.orEmpty()
    val inOrder = categories.filter { it.parentId == null }.flatMap { parent -> listOf(parent) + categories.filter { it.parentId == parent.id } }
    Page(stringResource(R.string.categories), onBack, { PlusButton { open(Screen.category(0)) } }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
            cardItems(inOrder, key = { it.id }) { category ->
                Line(
                    category.name(resources), icon = { CategoryIcon(category) }, inset = if (category.parentId != null) 46.dp else 18.dp,
                    onClick = { open(Screen.category(category.id)) },
                )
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

@Composable
private fun CategoryForm(old: Category?, all: List<Category>, onBack: () -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val once = rememberOnce()
    var nameEn by rememberSaveable { mutableStateOf(old?.nameEn.orEmpty()) }
    var nameAr by rememberSaveable { mutableStateOf(old?.nameAr.orEmpty()) }
    var icon by rememberSaveable { mutableStateOf(old?.icon ?: "dots") }
    var color by rememberSaveable { mutableStateOf(old?.color ?: COLORS.first().color) }
    var parentId by rememberSaveable { mutableStateOf(old?.parentId) }
    var isRemoving by remember { mutableStateOf(false) }
    var isPickingParent by remember { mutableStateOf(false) }

    FormPage(
        old?.name(resources) ?: stringResource(R.string.new_category), onBack,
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
        Block {
            FieldLine(stringResource(R.string.name_english), nameEn, { nameEn = it })
            FieldLine(stringResource(R.string.name_arabic), nameAr, { nameAr = it })
            // Two levels only, so a category with children stays at the top.
            if (all.none { old != null && it.parentId == old.id }) {
                ValueLine(stringResource(R.string.part_of), all.firstOrNull { it.id == parentId }?.name(resources) ?: stringResource(R.string.no_parent)) {
                    isPickingParent = true
                }
            }
        }
        InFives(CATEGORY_ICONS.toList()) { (key, image) ->
            val isPicked = key == icon
            val name = STARTER_CATEGORIES.firstOrNull { it.icon == key }?.name(resources) ?: key
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(if (isPicked) Color(color) else MaterialTheme.colorScheme.surfaceVariant)
                    .selectable(isPicked, role = Role.RadioButton) { icon = key },
                contentAlignment = Alignment.Center,
            ) { Icon(image, name, Modifier.size(22.dp), tint = if (isPicked) Color.White else MaterialTheme.colorScheme.onSurface) }
        }
        InFives((COLORS + listOfNotNull(old)).distinctBy { it.color }) { ColorDot(it.color, it.name(resources), it.color == color) { color = it.color } }
    }

    if (isPickingParent) {
        PickSheet(
            stringResource(R.string.part_of), listOf<Category?>(null) + all.filter { it.parentId == null && it.id != old?.id },
            all.firstOrNull { it.id == parentId }, { it?.name(resources) ?: stringResource(R.string.no_parent) }, { isPickingParent = false },
        ) { parentId = it?.id }
    }
    if (isRemoving && old != null) {
        Ask(
            stringResource(R.string.delete_category_question, isolate(old.name(resources))), stringResource(R.string.remove),
            { once { app.change { corrections.deleteCategory(old.id) }; onBack() } },
        ) { isRemoving = false }
    }
}

/** The starter categories whose colours are easiest to tell apart, which name the colours too. */
private val COLORS = listOf(1, 2, 3, 5, 7, 8, 9, 10, 11, 15).map { STARTER_CATEGORIES[it - 1] }

/** Things to pick from on a card, five to a row. */
@Composable
private fun <T> InFives(all: List<T>, one: @Composable (T) -> Unit) = Block {
    all.chunked(5).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
            row.forEach { Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { one(it) } }
            if (row.size < 5) Spacer(Modifier.weight((5 - row.size).toFloat()))
        }
    }
}

@Composable
private fun ColorDot(color: Int, name: String, isPicked: Boolean, onClick: () -> Unit) = Box(
    Modifier.size(44.dp).clip(CircleShape).selectable(isPicked, role = Role.RadioButton, onClick = onClick).semantics { contentDescription = name },
    contentAlignment = Alignment.Center,
) {
    if (isPicked) Box(Modifier.size(38.dp).border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape))
    Box(Modifier.size(28.dp).background(Color(color), CircleShape))
}

@Composable
fun RatesScreen(onBack: () -> Unit) {
    val app = LocalApp.current
    val resources = LocalContext.current.resources
    val currencies = observe { foreignCurrencies() }
    val rates = observe { rates() }.orEmpty().associate { it.currency to it.egpRateMicros }
    var editing by remember { mutableStateOf<String?>(null) }
    Page(stringResource(R.string.exchange_rates), onBack) { padding ->
        if (currencies == null) return@Page
        val all = (currencies + rates.keys).distinct().sorted()
        if (all.isEmpty()) return@Page Centered { Text(stringResource(R.string.no_foreign), color = soft) }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp)) {
            cardItems(all, key = { it }) { currency ->
                Line(currencyName(currency, resources), onClick = { editing = currency }) {
                    val rate = rates[currency]
                    if (rate != null) Money(piasters(rate)) else Value(stringResource(R.string.add), isSoft = true)
                }
            }
        }
    }
    editing?.let { currency ->
        val old = rates[currency]?.let(::piasters)
        NumberSheet(
            if (currency in GOLD) stringResource(R.string.pounds_for_gram, currencyName(currency, resources)) else stringResource(R.string.pounds_for_one, currency),
            old, isGood = { it in 1..<MOST_FOR_ONE }, onClose = { editing = null },
        ) {
            // A fetched rate has more digits than are shown, which saving it unchanged must not cut off.
            if (it != old) app.change { corrections.setRate(currency, it * MICROS_IN_PIASTER) }
        }
    }
}

/** A rate, in millionths of a pound, to the nearest piaster. */
private fun piasters(micros: Long) = (micros + MICROS_IN_PIASTER / 2) / MICROS_IN_PIASTER

private const val MICROS_IN_PIASTER = 10_000L

/** Nothing costs 100,000 pounds for one, so that is a slip. */
private const val MOST_FOR_ONE = 100_000_00L

/** Where payments are read from: the apps the user picked, and the banks whose messages Daftar knows. */
@Composable
fun SourcesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val access = rememberAccess()
    var isShowingAll by rememberSaveable { mutableStateOf(false) }
    Page(stringResource(R.string.banks_and_apps), onBack) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Heading(stringResource(R.string.notification_apps), side = 4.dp)
            if (!access.notifications) {
                Block(Modifier.padding(bottom = 16.dp)) {
                    Line(stringResource(R.string.open_access_settings), onClick = { context.opening { context.startActivity(notificationAccess(context)) } })
                    RestrictedLine()
                }
            }
            Block {
                AppChoices(onlyLikely = !isShowingAll)
                if (!isShowingAll) Line(stringResource(R.string.other_apps), color = soft, onClick = { isShowingAll = true })
            }
            Heading(stringResource(R.string.bank_checked), side = 4.dp)
            Block { CHECKED_BANKS.forEach { Line(it) } }
            Heading(stringResource(R.string.bank_not_checked), side = 4.dp)
            Block { UNCHECKED_BANKS.forEach { Line(it) } }
        }
    }
}

private data class InstalledApp(val packageName: String, val name: String)

/** A switch for each installed app. Apps that could report a payment come first, and are the only ones with [onlyLikely]. */
@Composable
fun AppChoices(onlyLikely: Boolean = false) {
    val app = LocalApp.current
    var picked by remember { mutableStateOf(app.settings.notificationApps) }
    val apps by produceState<List<InstalledApp>?>(null) { value = withContext(Dispatchers.IO) { app.installedApps() } }
    val shown = apps?.filter { !onlyLikely || it.isLikely || it.packageName in picked } ?: return
    if (shown.isEmpty() && !onlyLikely) Line(stringResource(R.string.no_apps), color = soft)
    shown.forEach { (packageName, name) ->
        Toggle(name, packageName in picked) { isOn ->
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

/** Banks whose parser has read real messages, not only made-up or copied ones. */
private val CHECKED_BANKS = listOf("Crédit Agricole Egypt", "National Bank of Egypt", "Housing and Development Bank", "Egypt Post")
private val UNCHECKED_BANKS = listOf("CIB", "Banque Misr", "Mashreq Egypt", "Arab Bank")
