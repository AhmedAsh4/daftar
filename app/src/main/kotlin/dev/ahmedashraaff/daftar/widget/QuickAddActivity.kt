package dev.ahmedashraaff.daftar.widget

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon as Picture
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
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
import dev.ahmedashraaff.daftar.capture.Spoken
import dev.ahmedashraaff.daftar.capture.readAllSpoken
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.Edit
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.inChosenLanguage
import dev.ahmedashraaff.daftar.ui.CategoryGrid
import dev.ahmedashraaff.daftar.ui.CategoryIcon
import dev.ahmedashraaff.daftar.ui.Keypad
import dev.ahmedashraaff.daftar.ui.Line
import dev.ahmedashraaff.daftar.ui.LocalApp
import dev.ahmedashraaff.daftar.ui.MainActivity
import dev.ahmedashraaff.daftar.ui.Money
import dev.ahmedashraaff.daftar.ui.Option
import dev.ahmedashraaff.daftar.ui.RoundIcon
import dev.ahmedashraaff.daftar.ui.Screen
import dev.ahmedashraaff.daftar.ui.Sheet
import dev.ahmedashraaff.daftar.ui.SheetButton
import dev.ahmedashraaff.daftar.ui.Typed
import dev.ahmedashraaff.daftar.ui.TypedAmount
import dev.ahmedashraaff.daftar.ui.VoiceButton
import dev.ahmedashraaff.daftar.ui.formatDay
import dev.ahmedashraaff.daftar.ui.formatMoney
import dev.ahmedashraaff.daftar.ui.isolate
import dev.ahmedashraaff.daftar.ui.label
import dev.ahmedashraaff.daftar.ui.locale
import dev.ahmedashraaff.daftar.ui.name
import dev.ahmedashraaff.daftar.ui.readSum
import dev.ahmedashraaff.daftar.ui.rememberOnce
import dev.ahmedashraaff.daftar.ui.soft
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import dev.ahmedashraaff.daftar.ui.writeAmount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Adds a payment, or several said in one go, over whatever is on the screen: from the widget, from Daftar's icon, or from its own + button.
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
            DaftarTheme(isDark) {
                CompositionLocalProvider(LocalApp provides app) { choices?.let { QuickAdd(app, it, picked, ::openApp, ::finish) } }
            }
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

/** [categories] are the ones to pick from with a tap, out of [all]. */
private class Choices(val categories: List<Category>, val all: List<Category>, val accounts: List<Account>)

private suspend fun DaftarApp.choices(offered: List<Long>): Choices {
    // Cash is what the app cannot see by itself, so it is there from the first time on.
    corrections.cashAccount()
    val categories = database.books().categories().first()
    val top = offered.ifEmpty { HomeWidget.topCategories(this) }
    return Choices(
        top.mapNotNull { id -> categories.firstOrNull { it.id == id } },
        categories,
        database.books().accounts().first().map { it.account }.filter { it.type != AccountType.GOLD },
    )
}

@Composable
private fun QuickAdd(app: DaftarApp, choices: Choices, picked: Long, openApp: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val resources = context.resources
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableStateOf(choices.categories.firstOrNull { it.id == picked }?.id) }
    val cashId = choices.accounts.first { it.type == AccountType.CASH }.id
    var accountId by rememberSaveable { mutableStateOf<Long?>(cashId) }
    var isPicking by rememberSaveable { mutableStateOf(false) }
    var isPickingCategory by rememberSaveable { mutableStateOf(false) }
    // What was said, and the one of them that is being corrected.
    var heard by rememberSaveable { mutableStateOf(emptyList<Edit>()) }
    var fixing by rememberSaveable { mutableStateOf<Int?>(null) }
    var saved by rememberSaveable { mutableStateOf(emptyList<Edit>()) }
    var savedIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }
    var isSaving by rememberSaveable { mutableStateOf(false) }
    // Until what is being said is on the list, nothing may take the microphone off the screen or save without it.
    var isListening by remember { mutableStateOf(false) }
    val wrong = fixing?.let(heard::getOrNull)
    val currency = wrong?.currency ?: "EGP"
    val account = choices.accounts.firstOrNull { it.id == accountId }

    /** What is on the keypad now. Asked for again when speech ends, long after the microphone was drawn. */
    fun typed(): Edit? {
        val old = fixing?.let(heard::getOrNull)
        val minor = (readSum(text, old?.currency ?: "EGP") as? Typed.Value)?.minor?.takeIf { it > 0 } ?: return null
        return old?.copy(amountMinor = minor, accountId = accountId, categoryId = categoryId)
            ?: Edit(minor, accountId = accountId, categoryId = categoryId, time = System.currentTimeMillis())
    }
    val typed = typed()

    fun save(edits: List<Edit>) {
        if (isSaving) return
        isSaving = true
        scope.launch {
            // Closing the sheet at once must not lose it.
            savedIds = withContext(NonCancellable + Dispatchers.IO) { app.corrections.addAll(edits).also { app.checkBudgets() } }
            saved = edits
        }
    }

    /** Back to an empty keypad. */
    fun startOver() {
        fixing = null
        text = ""
        accountId = cashId
        categoryId = null
    }

    fun hear(said: String) {
        val zone = ZoneId.systemDefault()
        val new = readAllSpoken(said, choices.accounts, choices.all, LocalDate.now(zone)).map { it.toEdit(cashId, zone) }
        if (new.isEmpty()) return Toast.makeText(context, R.string.not_heard, Toast.LENGTH_LONG).show()
        // What was typed before speaking is one of them.
        heard = heard + listOfNotNull(typed().takeIf { heard.isEmpty() }) + new
        startOver()
    }

    fun fix(index: Int) {
        val edit = heard[index]
        text = writeAmount(edit.amountMinor, edit.currency)
        accountId = edit.accountId
        categoryId = edit.categoryId
        fixing = index
    }


    Sheet(onClose) { close ->
        when {
            saved.isNotEmpty() -> Saved(
                saved.singleOrNull()?.let { formatMoney(it.amountMinor, it.currency) }
                    ?: pluralStringResource(R.plurals.payments, saved.size, isolate(saved.size.toString())),
                saved.singleOrNull()?.let { one ->
                    val category = choices.all.firstOrNull { it.id == one.categoryId }?.name(resources)
                    listOfNotNull(category, choices.accounts.firstOrNull { it.id == one.accountId }?.label(resources))
                }.orEmpty().joinToString(" · "),
                onUndo = { close { app.scope.launch { app.corrections.undo(savedIds) } } },
                onDone = { close {} },
            )
            isPicking -> {
                BackHandler { isPicking = false }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    choices.accounts.filter { it.id != wrong?.otherAccountId }.forEach { Option(it.label(resources), { accountId = it.id; isPicking = false }, it.id == accountId) }
                }
            }
            isPickingCategory -> {
                BackHandler { isPickingCategory = false }
                CategoryGrid(choices.all, categoryId, Modifier.weight(1f, fill = false)) { categoryId = it; isPickingCategory = false }
            }
            heard.isNotEmpty() && wrong == null -> {
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                    heard.forEachIndexed { index, edit ->
                        Heard(edit, choices, isOn = !isListening, onFix = { fix(index) }) { heard = heard.filterIndexed { at, _ -> at != index } }
                    }
                }
                Buttons(R.string.save, isOn = !isListening, onSave = { save(heard) }, onBusy = { isListening = it }, onHeard = ::hear)
            }
            else -> {
                BackHandler(wrong != null) { startOver() }
                if (wrong == null || wrong.type == TransactionType.EXPENSE) {
                    // One that was heard may have a category that is not among the usual ones.
                    val other = choices.all.firstOrNull { it.id == categoryId && it !in choices.categories }
                    val shown = if (other == null) choices.categories else listOf(other) + choices.categories.dropLast(1)
                    val more = { if (wrong == null) close { openApp(Screen.add(text, accountId, categoryId)) } else isPickingCategory = true }
                    Chips(shown, categoryId, more) { categoryId = it }
                }
                TypedAmount(text, currency, isTyping = true)
                TextButton({ isPicking = true }, Modifier.align(Alignment.CenterHorizontally), enabled = !isListening) {
                    Text(account?.label(resources) ?: stringResource(R.string.unknown_account), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp), color = soft)
                    Icon(Icons.Filled.ExpandMore, stringResource(R.string.account), Modifier.size(20.dp), tint = soft)
                }
                Keypad(text, { text = it })
                if (wrong == null) {
                    Buttons(R.string.save, isOn = typed != null && !isListening, onSave = { typed?.let { save(listOf(it)) } }, onBusy = { isListening = it }, onHeard = ::hear)
                } else {
                    Buttons(R.string.done, isOn = typed != null, onSave = {
                        if (typed != null) heard = heard.mapIndexed { at, edit -> if (at == fixing) typed else edit }
                        startOver()
                    })
                }
            }
        }
    }
}

/** What was heard as a payment. Without a word on it, it was spent in cash just now, like one that is typed. */
private fun Spoken.toEdit(cashId: Long, zone: ZoneId): Edit {
    val now = Instant.now().atZone(zone)
    val type = type ?: TransactionType.EXPENSE
    return Edit(
        amountMinor ?: 0, currency ?: "EGP", type, if (type == TransactionType.TRANSFER) accountId else accountId ?: cashId, otherAccountId,
        merchant, categoryId, (date?.atTime(now.toLocalTime())?.atZone(zone) ?: now).toInstant().toEpochMilli(),
    )
}

/** Speaking, where it can go on, next to the button that ends it. */
@Composable
private fun Buttons(name: Int, isOn: Boolean, onSave: () -> Unit, onBusy: (Boolean) -> Unit = {}, onHeard: ((String) -> Unit)? = null) = Row(
    Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    if (onHeard != null) {
        Box(Modifier.size(54.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape), contentAlignment = Alignment.Center) { VoiceButton(onBusy, onHeard) }
    }
    SheetButton(stringResource(name), onSave, MarigoldAmber, DeepInk, isOn)
}

/** One payment that was said, to be corrected with a tap or taken out. */
@Composable
private fun Heard(edit: Edit, choices: Choices, isOn: Boolean, onFix: () -> Unit, onRemove: () -> Unit) {
    val resources = LocalContext.current.resources
    val category = choices.all.firstOrNull { it.id == edit.categoryId }
    val isMove = edit.type == TransactionType.TRANSFER
    val isIn = edit.type == TransactionType.INCOME || edit.type == TransactionType.REFUND
    fun nameOf(id: Long?) = choices.accounts.firstOrNull { it.id == id }?.label(resources)
    val kind = when {
        isMove -> stringResource(R.string.transfer_short)
        category != null -> category.name(resources)
        isIn -> stringResource(if (edit.type == TransactionType.REFUND) R.string.refund else R.string.income)
        else -> stringResource(R.string.uncategorised)
    }
    val today = LocalDate.now()
    val day = Instant.ofEpochMilli(edit.time).atZone(ZoneId.systemDefault()).toLocalDate()
    val from = nameOf(edit.accountId)
    val to = nameOf(edit.otherAccountId)
    val accounts = if (from != null && to != null) stringResource(R.string.from_to, from, to) else from ?: to?.let { stringResource(R.string.to_account, it) }
    val title = edit.merchant ?: kind
    Line(
        title,
        detail = listOfNotNull(kind.takeIf { edit.merchant != null }, accounts, formatDay(day, locale, resources).takeIf { day != today }).joinToString(" · "),
        icon = {
            when {
                category != null -> CategoryIcon(category)
                isMove -> RoundIcon(Icons.Filled.SwapHoriz, soft)
                isIn -> RoundIcon(Icons.Filled.SouthWest, DaftarTheme.semantic.income)
                else -> RoundIcon(Icons.Filled.QuestionMark, soft)
            }
        },
        onClick = onFix.takeIf { isOn },
    ) {
        Money(edit.amountMinor, edit.currency, if (isIn) DaftarTheme.semantic.income else Color.Unspecified, if (isIn) "+" else "")
        IconButton(onRemove, enabled = isOn) { Icon(Icons.Filled.Close, stringResource(R.string.remove) + " " + title, Modifier.size(20.dp), tint = soft) }
    }
}

/** The categories on the widget side by side, then a way to the rest. Tapping the picked one takes it off. */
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
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium, color = soft)
        }
        Box(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(role = Role.Button, onClick = onUndo)
                .height(48.dp).padding(horizontal = 22.dp),
            contentAlignment = Alignment.Center,
        ) { Text(stringResource(R.string.undo), style = MaterialTheme.typography.labelLarge) }
    }
}

private const val UNDO_MILLIS = 5_000L
