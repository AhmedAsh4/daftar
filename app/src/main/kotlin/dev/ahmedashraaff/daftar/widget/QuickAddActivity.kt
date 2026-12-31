package dev.ahmedashraaff.daftar.widget

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon as Picture
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.Theme
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.inChosenLanguage
import dev.ahmedashraaff.daftar.ui.Keypad
import dev.ahmedashraaff.daftar.ui.MainActivity
import dev.ahmedashraaff.daftar.ui.Option
import dev.ahmedashraaff.daftar.ui.Screen
import dev.ahmedashraaff.daftar.ui.Sheet
import dev.ahmedashraaff.daftar.ui.SheetButton
import dev.ahmedashraaff.daftar.ui.Typed
import dev.ahmedashraaff.daftar.ui.TypedAmount
import dev.ahmedashraaff.daftar.ui.formatMoney
import dev.ahmedashraaff.daftar.ui.label
import dev.ahmedashraaff.daftar.ui.name
import dev.ahmedashraaff.daftar.ui.readSum
import dev.ahmedashraaff.daftar.ui.rememberOnce
import dev.ahmedashraaff.daftar.ui.soft
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Adds one payment over whatever is on the screen: from the widget, from Daftar's icon, or from its own + button.
 * It shows nothing Daftar already knows but the names of categories and accounts, so it opens without unlocking,
 * like an answer on a notification.
 */
class QuickAddActivity : ComponentActivity() {

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.inChosenLanguage())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as DaftarApp
        if (!app.settings.isOnboarded) return openApp()
        if (app.settings.isLocked) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        val offered = intent.getLongArrayExtra(CATEGORIES)?.toList().orEmpty()
        val picked = intent.getLongExtra(CATEGORY, 0)
        setContent {
            val isDark = app.settings.theme == Theme.DARK || (app.settings.theme == Theme.SYSTEM && isSystemInDarkTheme())
            val choices by produceState<Choices?>(null) {
                value = try {
                    withContext(Dispatchers.IO) { app.choices(offered) }
                } catch (_: Exception) {
                    // The app itself says what is wrong with its data, and offers a way out.
                    openApp()
                    null
                }
            }
            DaftarTheme(isDark) { choices?.let { QuickAdd(app, it, picked, ::openApp, ::finish) } }
        }
    }

    private fun openApp(route: String? = null) {
        startActivity(
            Intent(this, MainActivity::class.java).putExtra(MainActivity.ROUTE, route)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }

    companion object {
        /** The category that was tapped, or 0. */
        const val CATEGORY = "category"

        /** The categories on the widget. Without them, the ones it would show. */
        const val CATEGORIES = "categories"

        private const val SHORTCUT = "add"

        /** Opens over [context], which is still there when the sheet has gone. */
        fun openOver(context: Context) =
            context.startActivity(Intent(context, QuickAddActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))

        /** Offers it when Daftar's icon is held, in the language of [context]. */
        fun offerOnIcon(context: Context) {
            val name = context.getString(R.string.add_transaction)
            val intent = Intent(context, QuickAddActivity::class.java).setAction(Intent.ACTION_INSERT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            val shortcut = ShortcutInfo.Builder(context, SHORTCUT).setShortLabel(name).setIntent(intent)
                .setIcon(Picture.createWithResource(context, R.drawable.shortcut_add)).build()
            try {
                context.getSystemService(ShortcutManager::class.java)?.dynamicShortcuts = listOf(shortcut)
            } catch (_: IllegalStateException) {
                // The phone is still locked after a restart. The next opening offers it.
            }
        }
    }
}

private class Choices(val categories: List<Category>, val accounts: List<Account>)

private suspend fun DaftarApp.choices(offered: List<Long>): Choices {
    // Cash is what the app cannot see by itself, so it is there from the first time on.
    corrections.cashAccount()
    val categories = database.books().categories().first()
    val top = offered.ifEmpty { HomeWidget.topCategories(this) }
    return Choices(
        top.mapNotNull { id -> categories.firstOrNull { it.id == id } },
        database.books().accounts().first().map { it.account }.filter { it.type != AccountType.GOLD },
    )
}

@Composable
private fun QuickAdd(app: DaftarApp, choices: Choices, picked: Long, openApp: (String) -> Unit, onClose: () -> Unit) {
    val resources = LocalContext.current.resources
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf(choices.categories.firstOrNull { it.id == picked }?.id) }
    var accountId by rememberSaveable { mutableStateOf(choices.accounts.first { it.type == AccountType.CASH }.id) }
    var isPicking by rememberSaveable { mutableStateOf(false) }
    var savedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var isSaving by rememberSaveable { mutableStateOf(false) }
    val amountMinor = (readSum(text) as? Typed.Value)?.minor?.takeIf { it > 0 }
    val account = choices.accounts.firstOrNull { it.id == accountId }
    val category = choices.categories.firstOrNull { it.id == categoryId }

    fun save(amountMinor: Long) {
        if (isSaving) return
        isSaving = true
        scope.launch {
            // Closing the sheet at once must not lose it.
            savedId = withContext(NonCancellable + Dispatchers.IO) {
                app.corrections.add(Edit(amountMinor, accountId = accountId, categoryId = categoryId, time = System.currentTimeMillis()))
                    .also { app.checkBudgets() }
            }
        }
    }

    Sheet(onClose) { close ->
        val saved = savedId
        when {
            saved != null -> Saved(
                formatMoney(amountMinor ?: 0), listOfNotNull(category?.name(resources), account?.label(resources)).joinToString(" · "),
                onUndo = { close { app.scope.launch { app.corrections.undo(listOf(saved)) } } },
                onDone = { close {} },
            )
            isPicking -> {
                BackHandler { isPicking = false }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    choices.accounts.forEach { Option(it.label(resources), { accountId = it.id; isPicking = false }, it.id == accountId) }
                }
            }
            else -> {
                Chips(choices.categories, categoryId, onMore = { close { openApp(Screen.add(text, accountId, categoryId)) } }) { categoryId = it }
                TypedAmount(text, "EGP", isTyping = true)
                TextButton({ isPicking = true }, Modifier.align(Alignment.CenterHorizontally)) {
                    Text(account?.label(resources).orEmpty(), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = soft)
                    Icon(Icons.Filled.ExpandMore, stringResource(R.string.account), Modifier.size(20.dp), tint = soft)
                }
                Keypad(text, { text = it })
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    SheetButton(stringResource(R.string.save), { amountMinor?.let(::save) }, MarigoldAmber, DeepInk, isOn = amountMinor != null)
                }
            }
        }
    }
}

/** The categories on the widget side by side, then the whole form. Tapping the picked one takes it off. */
@Composable
private fun Chips(categories: List<Category>, picked: Long?, onMore: () -> Unit, onPick: (Long?) -> Unit) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    val resources = LocalContext.current.resources
    categories.forEach { category ->
        val isPicked = category.id == picked
        Box(
            Modifier.weight(1f).clip(CircleShape)
                .background(if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                .toggleable(isPicked, role = Role.Checkbox) { isOn -> onPick(if (isOn) category.id else null) }
                .heightIn(min = 44.dp).padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                category.name(resources), style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (isPicked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
    Box(
        Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(role = Role.Button, onClick = onMore)
            .size(width = 52.dp, height = 44.dp),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Filled.MoreHoriz, stringResource(R.string.more), Modifier.size(20.dp)) }
}

/** What was saved, with a moment to take it back. It leaves by itself. */
@Composable
private fun ColumnScope.Saved(amount: String, detail: String, onUndo: () -> Unit, onDone: () -> Unit) {
    val accessibility = LocalAccessibilityManager.current
    LaunchedEffect(Unit) {
        delay(accessibility?.calculateRecommendedTimeoutMillis(UNDO_MILLIS, containsIcons = true, containsText = true, containsControls = true) ?: UNDO_MILLIS)
        onDone()
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.CheckCircle, null, Modifier.size(32.dp), tint = DaftarTheme.semantic.income)
        Column(Modifier.weight(1f)) {
            Text(amount, style = MaterialTheme.typography.titleLarge)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = soft)
        }
        Box(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(role = Role.Button, onClick = onUndo)
                .height(48.dp).padding(horizontal = 22.dp),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.undo), style = MaterialTheme.typography.labelLarge) }
    }
}

private const val UNDO_MILLIS = 5_000L
