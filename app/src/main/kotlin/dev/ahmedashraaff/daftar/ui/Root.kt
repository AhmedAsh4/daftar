package dev.ahmedashraaff.daftar.ui

import android.net.Uri
import android.util.Log
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.Theme
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Addresses of screens, which notifications open too. */
object Screen {
    const val HOME = "home"
    const val TRANSACTIONS = "transactions"
    const val REVIEW = "review"
    const val BUDGETS = "budgets"
    const val SETTINGS = "settings"
    const val ACCOUNTS = "accounts"
    const val CATEGORIES = "categories"
    const val RATES = "rates"
    const val BACKUP = "backup"
    const val RESTORE = "restore"
    const val IMPORT = "import"
    const val EXPORT = "export"
    const val MESSAGES = "messages"
    const val MODELS = "models"
    const val BILLS = "bills"
    const val SEARCH = "search"
    const val ASK = "ask"
    const val SPENDING = "spending"
    const val EDIT = "edit/{id}?amount={amount}&account={account}&category={category}"

    fun account(id: Long) = "account/$id"

    /** One category in [month]. Id 0 is what has none. */
    fun spending(categoryId: Long, month: YearMonth) = "spending/$categoryId/$month"
    fun share(messageId: Long) = "share/$messageId"

    /** Id 0 is a new one, here and in the next three. */
    fun edit(transactionId: Long) = "edit/$transactionId"

    /** A new one with what was typed before the whole form was asked for. */
    fun add(amount: String, accountId: Long?, categoryId: Long?) =
        "edit/0?amount=${Uri.encode(amount)}&account=${accountId ?: ""}&category=${categoryId ?: ""}"
    fun accountForm(id: Long) = "account_form/$id"
    fun category(id: Long) = "category/$id"
    fun bill(id: Long) = "bill/$id"
    fun cash(isCounting: Boolean = false, text: String = "") = "cash?counting=$isCounting&text=${Uri.encode(text)}"
}

private class Tab(val route: String, val name: Int, val icon: ImageVector)

private val TABS = listOf(
    Tab(Screen.HOME, R.string.home, Icons.Filled.Home),
    Tab(Screen.TRANSACTIONS, R.string.transactions, Icons.AutoMirrored.Filled.ReceiptLong),
    Tab(Screen.REVIEW, R.string.review, Icons.Filled.Inbox),
    Tab(Screen.BUDGETS, R.string.budgets, Icons.Filled.DonutLarge),
)

/** [route] is a screen a notification asked for. */
@Composable
fun DaftarRoot(route: String?, onRouteOpened: () -> Unit) {
    val app = LocalContext.current.applicationContext as DaftarApp
    var theme by remember { mutableStateOf(app.settings.theme) }
    var isOnboarded by remember { mutableStateOf(app.settings.isOnboarded) }
    val isOpen by produceState<Boolean?>(null) { value = withContext(Dispatchers.IO) { app.canOpenDatabase() } }
    val isDark = theme == Theme.DARK || (theme == Theme.SYSTEM && isSystemInDarkTheme())
    CompositionLocalProvider(LocalApp provides app) {
        DaftarTheme(isDark) {
            SystemBars(isDark)
            when {
                isOpen == null -> Unit
                isOpen == false -> RecoveryScreen()
                !isOnboarded -> OnboardingScreen { app.settings.isOnboarded = true; isOnboarded = true }
                else -> Screens(route, onRouteOpened) { app.settings.theme = it; theme = it }
            }
        }
    }
}

private fun DaftarApp.canOpenDatabase(): Boolean = try {
    database.openHelper.writableDatabase
    true
} catch (e: Throwable) { // A missing native library is an Error, and is just as recoverable for the user.
    Log.e("Daftar", "Could not open the database: ${e.javaClass.simpleName}")
    false
}

@Composable
private fun Screens(route: String?, onRouteOpened: () -> Unit, onTheme: (Theme) -> Unit) {
    val app = LocalApp.current
    val nav = rememberNavController()
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    val open: (String) -> Unit = nav::openPage
    // A second tap while a screen is leaving must not close the one under it as well.
    val back: () -> Unit = {
        if (nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED && nav.previousBackStackEntry != null) nav.popBackStack()
    }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = YearMonth.parse(monthText)
    val onMonth: (YearMonth) -> Unit = { monthText = it.toString() }
    var filter by rememberSaveable(stateSaver = Filter.SAVER) { mutableStateOf(Filter()) }
    var isArranging by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(route) {
        if (route == null) return@LaunchedEffect
        // The activity can be started by any app, so an address that leads nowhere must not crash it.
        try { if (TABS.any { it.route == route }) nav.openTab(route) else open(route) } catch (_: IllegalArgumentException) {}
        onRouteOpened()
    }

    // Outlives the screen that asked for something, so its answer shows over the next one.
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val resources = LocalContext.current.resources
    val doAndTell: DoAndTell = { said, work ->
        scope.launch {
            val undo = withContext(NonCancellable) { app.work().also { app.checkBudgets() } }
            snackbar.offerUndo(resources, said) { app.change { undo() } }
        }
    }

    // A shop in the wrong category is wrong in all its payments, but only the user knows whether they all belong together.
    val offerTheRest: (LeftBehind) -> Unit = { left ->
        scope.launch {
            val count = left.ids.size
            snackbar.offer(
                resources.getString(R.string.moved_to, isolate(left.name)),
                resources.getQuantityString(R.plurals.change_more, count, isolate(count.toString())), SnackbarDuration.Long,
            ) { doAndTell(R.string.changed) { corrections.recategorise(left.ids, left.fromId, left.toId) } }
        }
    }

    // Every page keeps clear of the phone's own bars by itself.
    Scaffold(
        bottomBar = { if (TABS.any { it.route == current }) TabBar(current, nav::openTab) },
        snackbarHost = { Told(snackbar, Modifier.navigationBarsPadding()) },
        contentWindowInsets = WindowInsets(0),
    ) { padding ->
        val bottom = Modifier.padding(bottom = padding.calculateBottomPadding())
            .then(if (TABS.any { it.route == current }) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)
        NavHost(nav, Screen.HOME, bottom) {
            composable(Screen.HOME) { HomeScreen(isArranging, { isArranging = it }, { filter = it }, open, nav::openTab) }
            composable(Screen.TRANSACTIONS) { TransactionsScreen(filter, { filter = it }, open) }
            composable(Screen.ASK) { AskScreen(open, nav::openTab, back) }
            composable(Screen.SEARCH) { SearchScreen(open, back) }
            composable(Screen.REVIEW) { ReviewScreen(open) }
            composable(Screen.BUDGETS) { BudgetsScreen(month, onMonth) }
            composable(Screen.SPENDING) { SpendingScreen(open, back) }
            composable("spending/{id}/{month}") {
                CategorySpendingScreen(it.id(), it.arguments?.getString("month")?.let { text -> runCatching { YearMonth.parse(text) }.getOrNull() }, open, back)
            }
            composable(Screen.SETTINGS) { SettingsScreen(open, onTheme, { isArranging = true; nav.openTab(Screen.HOME) }, back) }
            composable(Screen.EDIT) {
                EditScreen(it.id(), it.started(), { bill -> open(Screen.bill(bill)) }, offerTheRest, back) { id ->
                    nav.navigate(Screen.edit(id)) { popUpTo(Screen.EDIT) { inclusive = true } }
                }
            }
            composable("cash?counting={counting}&text={text}") {
                CashScreen(it.arguments?.getString("counting") == "true", it.arguments?.getString("text").orEmpty(), back)
            }
            composable(Screen.MESSAGES) { MessagesScreen(open, back) }
            composable("share/{id}") { ShareScreen(it.id(), back) }
            composable(Screen.ACCOUNTS) { AccountsScreen(open, back) }
            composable("account/{id}") { AccountScreen(it.id(), open, back) }
            composable("account_form/{id}") { AccountFormScreen(it.id(), back) }
            composable(Screen.CATEGORIES) { CategoriesScreen(open, back) }
            composable("category/{id}") { CategoryScreen(it.id(), back) }
            composable(Screen.RATES) { RatesScreen(back) }
            composable(Screen.BACKUP) { BackupScreen(open, back) }
            composable(Screen.RESTORE) { RestoreScreen(back) }
            composable(Screen.IMPORT) { ImportScreen(back) }
            composable(Screen.EXPORT) { ExportScreen(back) }
            composable(Screen.MODELS) { ModelsScreen(back) }
            composable(Screen.BILLS) { BillsScreen(open, back) }
            composable("bill/{id}") { BillScreen(it.id(), open, doAndTell, back) }
        }
    }
}

private fun NavBackStackEntry.id(): Long = arguments?.getString("id")?.toLongOrNull() ?: 0

/** What [Screen.add] was given. */
internal fun NavBackStackEntry.started() = Started(
    arguments?.getString("amount").orEmpty(), arguments?.getString("account")?.toLongOrNull(), arguments?.getString("category")?.toLongOrNull(),
)

/** A double tap opens a page once. A form with something in it is a new page, because one that is open keeps what it has. */
internal fun NavHostController.openPage(route: String) = navigate(route) { launchSingleTop = "?amount=" !in route }

/** Shows [route], one of [TABS]. A tab comes back as it was left, but a page that was open over it is closed. */
internal fun NavHostController.openTab(route: String) {
    val here = currentDestination?.route
    if (here == route) return
    val isOnTab = TABS.any { it.route == here }
    // The tab may be waiting under this page. Asking for its saved state would bring this page straight back.
    if (popBackStack(route, inclusive = false, saveState = isOnTab)) return
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = isOnTab }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun TabBar(current: String?, onOpen: (String) -> Unit) {
    val toCheck = billQuestions().orEmpty().size + observe { toReview() }.orEmpty()
        .count { it.transaction.state == TransactionState.NEEDS_CHECK && !it.isHistory }
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        TABS.forEach { tab ->
            NavigationBarItem(
                selected = tab.route == current,
                onClick = { onOpen(tab.route) },
                icon = {
                    BadgedBox({
                        if (tab.route == Screen.REVIEW && toCheck > 0) Badge(containerColor = MarigoldAmber, contentColor = DeepInk) { Text(toCheck.toString()) }
                    }) { Icon(tab.icon, null) }
                },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onSurface, selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = Color.Transparent,
                ),
                label = { Text(stringResource(tab.name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}
