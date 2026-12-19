package dev.ahmedashraaff.daftar.ui

import android.net.Uri
import android.util.Log
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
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
import dev.ahmedashraaff.daftar.data.Outcome
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.YearMonth

/** Addresses of screens, which notifications open too. */
object Screen {
    const val HOME = "home"
    const val TRANSACTIONS = "transactions"
    const val REVIEW = "review"
    const val BUDGETS = "budgets"
    const val SETTINGS = "settings"
    const val ACCOUNTS = "accounts"
    const val CATEGORIES = "categories"
    const val APPS = "apps"
    const val RATES = "rates"
    const val BANKS = "banks"
    const val BACKUP = "backup"
    const val RESTORE = "restore"
    const val SHARE = "share"
    const val MODELS = "models"
    const val INSTALLMENTS = "installments"
    const val HOME_CARDS = "home_cards"

    /** Id 0 is a new one, here and in the next three. */
    fun edit(transactionId: Long) = "edit/$transactionId"
    fun account(id: Long) = "account/$id"
    fun category(id: Long) = "category/$id"
    fun installment(id: Long) = "installment/$id"
    fun messages(outcome: Outcome) = "messages/$outcome"
    fun cash(isCounting: Boolean = false, text: String = "") = "cash?counting=$isCounting&text=${Uri.encode(text)}"
}

private class Tab(val route: String, val name: Int, val icon: ImageVector)

private val TABS = listOf(
    Tab(Screen.HOME, R.string.home, Icons.Filled.Home),
    Tab(Screen.TRANSACTIONS, R.string.transactions, Icons.AutoMirrored.Filled.ReceiptLong),
    Tab(Screen.REVIEW, R.string.review, Icons.Filled.Inbox),
    Tab(Screen.BUDGETS, R.string.budgets, Icons.Filled.DonutLarge),
    Tab(Screen.SETTINGS, R.string.settings, Icons.Filled.Settings),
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
    val nav = rememberNavController()
    val current = nav.currentBackStackEntryAsState().value?.destination?.route
    val open: (String) -> Unit = { nav.navigate(it) { launchSingleTop = true } }
    // A second tap while a screen is leaving must not close the one under it as well.
    val back: () -> Unit = {
        if (nav.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED && nav.previousBackStackEntry != null) nav.popBackStack()
    }
    var monthText by rememberSaveable { mutableStateOf(YearMonth.now().toString()) }
    val month = YearMonth.parse(monthText)
    val onMonth: (YearMonth) -> Unit = { monthText = it.toString() }

    LaunchedEffect(route) {
        if (route == null) return@LaunchedEffect
        // The activity can be started by any app, so an address that leads nowhere must not crash it.
        try { if (TABS.any { it.route == route }) nav.openTab(route) else open(route) } catch (_: IllegalArgumentException) {}
        onRouteOpened()
    }

    Scaffold(bottomBar = { if (TABS.any { it.route == current }) TabBar(current, nav::openTab) }) { padding ->
        val bottom = Modifier.padding(bottom = padding.calculateBottomPadding())
            .then(if (TABS.any { it.route == current }) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier)
        NavHost(nav, Screen.HOME, bottom) {
            composable(Screen.HOME) { HomeScreen(month, onMonth, open, nav::openTab) }
            composable(Screen.TRANSACTIONS) { TransactionsScreen(open) }
            composable(Screen.REVIEW) { ReviewScreen(open) }
            composable(Screen.BUDGETS) { BudgetsScreen(month, onMonth) }
            composable(Screen.SETTINGS) { SettingsScreen(open, onTheme) }
            composable("edit/{id}") { EditScreen(it.id(), back) { id -> nav.navigate(Screen.edit(id)) { popUpTo("edit/{id}") { inclusive = true } } } }
            composable("cash?counting={counting}&text={text}") {
                CashScreen(it.arguments?.getString("counting") == "true", it.arguments?.getString("text").orEmpty(), back)
            }
            composable("messages/{outcome}") {
                val name = it.arguments?.getString("outcome")
                MessagesScreen(Outcome.entries.firstOrNull { outcome -> outcome.name == name } ?: Outcome.UNSURE, open, back)
            }
            composable(Screen.ACCOUNTS) { AccountsScreen(open, back) }
            composable("account/{id}") { AccountScreen(it.id(), back) }
            composable(Screen.CATEGORIES) { CategoriesScreen(open, back) }
            composable("category/{id}") { CategoryScreen(it.id(), back) }
            composable(Screen.APPS) { AppsScreen(back) }
            composable(Screen.RATES) { RatesScreen(back) }
            composable(Screen.BANKS) { BanksScreen(back) }
            composable(Screen.BACKUP) { BackupScreen(back) }
            composable(Screen.RESTORE) { RestoreScreen(back) }
            composable(Screen.SHARE) { ShareScreen(back) }
            composable(Screen.MODELS) { ModelsScreen(back) }
            composable(Screen.INSTALLMENTS) { InstallmentsScreen(open, back) }
            composable("installment/{id}") { InstallmentScreen(it.id(), back) }
            composable(Screen.HOME_CARDS) { HomeCardsScreen(back) }
        }
    }
}

private fun NavBackStackEntry.id(): Long = arguments?.getString("id")?.toLongOrNull() ?: 0

private fun NavHostController.openTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun TabBar(current: String?, onOpen: (String) -> Unit) {
    val toCheck = observe { toReview() }.orEmpty()
        .count { it.transaction.state == TransactionState.NEEDS_CHECK && !it.isHistory }
    NavigationBar {
        TABS.forEach { tab ->
            NavigationBarItem(
                selected = tab.route == current,
                onClick = { onOpen(tab.route) },
                icon = {
                    BadgedBox({ if (tab.route == Screen.REVIEW && toCheck > 0) Badge { Text(toCheck.toString()) } }) {
                        Icon(tab.icon, null)
                    }
                },
                colors = NavigationBarItemDefaults.colors(selectedTextColor = MaterialTheme.colorScheme.onSurface),
                label = { Text(stringResource(tab.name), maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }
    }
}

@Composable
fun AddButton(onClick: () -> Unit) =
    FloatingActionButton(onClick, containerColor = MarigoldAmber, contentColor = DeepInk) {
        Icon(Icons.Filled.Add, stringResource(R.string.add_transaction))
    }
