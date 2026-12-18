package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Money
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QuestionMark
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.ShoppingBag
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.SouthWest
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.BooksDao
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.GOLD
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.digitsOf
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import kotlinx.coroutines.flow.Flow
import java.math.BigDecimal
import java.util.Locale

val LocalApp = staticCompositionLocalOf<DaftarApp> { error("Set in DaftarRoot") }

/** Follows something in the database. Null until it has been read. */
@Composable
fun <T> observe(vararg keys: Any?, flow: BooksDao.() -> Flow<T>): T? {
    val app = LocalApp.current
    return remember(*keys) { app.database.books().flow() }.collectAsStateWithLifecycle(null).value
}

val locale: Locale @Composable get() = LocalConfiguration.current.locales[0]

/** Shown when the thing a screen is about is gone, for example because it was merged into another. */
@Composable
fun Missing(onBack: () -> Unit) = Page(stringResource(R.string.nothing_found), onBack) {}

/** Lets a form do its work once, however often the button is tapped while the screen is leaving. */
@Composable
fun rememberOnce(): (() -> Unit) -> Unit {
    var isDone by remember { mutableStateOf(false) }
    return { work -> if (!isDone) { isDone = true; work() } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    floatingButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbar: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    topBar = {
        TopAppBar(
            title = { Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge) },
            navigationIcon = {
                if (onBack != null) {
                    IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
                }
            },
            actions = actions,
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
    },
    floatingActionButton = floatingButton,
    bottomBar = bottomBar,
    snackbarHost = { snackbar?.let { SnackbarHost(it) } },
    content = content,
)

/** A page of fields that scrolls above the keyboard. */
@Composable
fun FormPage(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    button: String? = null,
    isButtonOn: Boolean = true,
    onButton: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) = Page(
    title, onBack, actions,
    bottomBar = {
        if (button != null) {
            MainButton(button, onButton, Modifier.navigationBarsPadding().imePadding().padding(16.dp), isButtonOn)
        }
    },
) { padding ->
    Column(
        Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isOn: Boolean = true) = Button(
    onClick,
    modifier.fillMaxWidth().heightIn(min = 52.dp),
    enabled = isOn,
    colors = ButtonDefaults.buttonColors(containerColor = MarigoldAmber, contentColor = DeepInk),
) { Text(text) }

@Composable
fun SideButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) = OutlinedButton(
    onClick,
    modifier.heightIn(min = 52.dp),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
) { Text(text) }

@Composable
fun Centered(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium,
)

@Composable
fun Detail(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = color)

/** For a bank's own words, which keep their direction whatever language the app is in. */
val messageStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Start)

/** A tappable line: words at the start, a value at the end. */
@Composable
fun Line(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    inset: Dp = 16.dp,
    end: @Composable RowScope.() -> Unit = {},
) = Row(
    modifier.fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = 56.dp).padding(horizontal = inset, vertical = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(16.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    if (icon != null) Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) Detail(detail)
    }
    end()
}

@Composable
fun Amount(amountMinor: Long, currency: String = "EGP", color: Color = Color.Unspecified, sign: String = "") =
    Text(
        formatAmount(amountMinor, currency, sign),
        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
        color = color,
        maxLines = 1,
    )

@Composable
fun TransactionLine(row: TransactionRow, modifier: Modifier = Modifier, onClick: (() -> Unit)?, end: @Composable RowScope.() -> Unit = {}) {
    val resources = LocalContext.current.resources
    val transaction = row.transaction
    val colors = DaftarTheme.semantic
    val isCounted = transaction.state == TransactionState.UNREVIEWED || transaction.state == TransactionState.CONFIRMED
    val (color, sign) = when (transaction.type) {
        TransactionType.EXPENSE -> MaterialTheme.colorScheme.onSurface to ""
        TransactionType.INCOME, TransactionType.REFUND -> colors.income to "+"
        TransactionType.TRANSFER -> colors.transfer to ""
        TransactionType.CORRECTION -> MaterialTheme.colorScheme.onSurfaceVariant to if (transaction.accountId == null) "+" else "-"
    }
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TypeIcon(row)
        Column(Modifier.weight(1f)) {
            Text(
                row.title(resources), style = MaterialTheme.typography.bodyLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val place = if (transaction.state == TransactionState.DISMISSED) stringResource(R.string.did_not_happen)
                else row.accountsText(resources)
            if (place != null) Detail(place)
        }
        Amount(transaction.amountMinor, transaction.currency, if (isCounted) color else colors.pending, sign)
        end()
    }
}

@Composable
private fun TypeIcon(row: TransactionRow) {
    val category = row.category
    when {
        category != null -> CategoryIcon(category)
        row.transaction.type == TransactionType.TRANSFER || row.transaction.type == TransactionType.CORRECTION ->
            RoundIcon(if (row.otherType == AccountType.CASH) Icons.Filled.Money else Icons.Filled.SwapHoriz, DaftarTheme.semantic.transfer)
        row.transaction.type == TransactionType.INCOME -> RoundIcon(Icons.Filled.SouthWest, DaftarTheme.semantic.income)
        else -> RoundIcon(Icons.Filled.QuestionMark, MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Colour and shape only repeat the words next to them, so a screen reader skips both. */
@Composable
fun RoundIcon(icon: ImageVector, color: Color) =
    Box(Modifier.size(36.dp).background(color.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(20.dp), tint = color)
    }

@Composable
fun CategoryIcon(category: Category) = RoundIcon(CATEGORY_ICONS[category.icon] ?: Icons.Filled.MoreHoriz, readable(category.color))

/** Category colours were picked for white; on ink they need more light. */
@Composable
fun readable(color: Int): Color {
    val isDark = MaterialTheme.colorScheme.background.red < 0.5f
    return if (isDark) lerp(Color(color), Color.White, 0.4f) else Color(color)
}

val CATEGORY_ICONS: Map<String, ImageVector> = linkedMapOf(
    "cart" to Icons.Filled.ShoppingCart, "food" to Icons.Filled.Restaurant, "car" to Icons.Filled.DirectionsCar,
    "fuel" to Icons.Filled.LocalGasStation, "bill" to Icons.Filled.Receipt, "phone" to Icons.Filled.PhoneAndroid,
    "home" to Icons.Filled.Home, "bag" to Icons.Filled.ShoppingBag, "health" to Icons.Filled.LocalHospital,
    "school" to Icons.Filled.School, "play" to Icons.Filled.PlayArrow, "repeat" to Icons.Filled.Autorenew,
    "plane" to Icons.Filled.Flight, "gift" to Icons.Filled.CardGiftcard, "people" to Icons.Filled.People,
    "bank" to Icons.Filled.AccountBalance, "dots" to Icons.Filled.MoreHoriz,
)

/**
 * An amount, or a sum such as "120+35" whose result is the amount. With [withKeys], + − × ÷ and =
 * sit under it, because a number keyboard has no + key. A sum shows its result as it is typed.
 */
@Composable
fun AmountField(
    label: String,
    text: String,
    onText: (String) -> Unit,
    modifier: Modifier = Modifier,
    currency: String = "EGP",
    isBig: Boolean = false,
    isWrong: Boolean? = null,
    withKeys: Boolean = isBig,
) = Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val typed = readSum(text, currency)
    val note = sumNote(typed, currency)
    // Remembers where the cursor is, so a key goes where the user is typing.
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val shown = if (field.text == text) field else TextFieldValue(text, TextRange(text.length))
    fun change(value: TextFieldValue) {
        field = value
        if (value.text != text) onText(value.text)
    }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val style = if (isBig) MaterialTheme.typography.displaySmall else MaterialTheme.typography.bodyLarge
    OutlinedTextField(
        shown, ::change, Modifier.fillMaxWidth(),
        label = { Text(label) },
        suffix = { Text(if (currency in GOLD) "g" else currency) },
        supportingText = if (note != null) { { Text(note) } } else null,
        isError = isWrong ?: (typed == Typed.Wrong || typed == Typed.DividedByZero),
        // A sum reads left to right in Arabic too, or "120+35×2" would come apart.
        textStyle = style.copy(textDirection = TextDirection.Ltr, textAlign = if (isRtl) TextAlign.Right else TextAlign.Left),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
    )
    if (withKeys) {
        SumKeys(
            onKey = { key ->
                val at = shown.selection
                val after = shown.text.replaceRange(at.min, at.max, key)
                change(TextFieldValue(after, TextRange(at.min + key.length)))
            },
            onEquals = (typed as? Typed.Value)?.takeIf { it.isSum }?.let { value ->
                {
                    val result = writeAmount(value.minor, currency)
                    change(TextFieldValue(result, TextRange(result.length)))
                }
            },
        )
    }
}

/** "= EGP 155.00" under a sum, or why it cannot be worked out. Nothing under a single amount. */
@Composable
private fun sumNote(typed: Typed, currency: String): String? = when (typed) {
    is Typed.Value -> if (typed.isSum) "= " + formatAmount(typed.minor, currency) else null
    Typed.DividedByZero -> stringResource(R.string.divided_by_zero)
    Typed.Wrong -> stringResource(R.string.not_an_amount)
    Typed.Empty, Typed.Unfinished -> null
}

@Composable
private fun SumKeys(onKey: (String) -> Unit, onEquals: (() -> Unit)?) {
    val names = listOf(R.string.key_plus, R.string.key_minus, R.string.key_times, R.string.key_divided_by).map { stringResource(it) }
    // Keys follow the sum, which reads left to right whatever the language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SUM_KEYS.forEachIndexed { index, key ->
                SumKey(key, names[index], Modifier.weight(1f)) { onKey(key) }
            }
            SumKey("=", stringResource(R.string.key_equals), Modifier.weight(1f), onEquals)
        }
    }
}

@Composable
private fun SumKey(key: String, name: String, modifier: Modifier, onClick: (() -> Unit)?) = OutlinedButton(
    { onClick?.invoke() },
    modifier.heightIn(min = 48.dp).semantics { contentDescription = name },
    enabled = onClick != null,
    shape = MaterialTheme.shapes.small,
    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    contentPadding = PaddingValues(0.dp),
) { Text(key, style = MaterialTheme.typography.titleLarge) }

/**
 * What was typed into an [AmountField], in either kind of digits, or null when it is not an amount.
 * A comma only separates thousands, so "12,50" is refused instead of becoming 1250.
 * A sum such as "120+35" is worked out; see [readSum].
 */
fun readAmount(text: String, currency: String = "EGP"): Long? = (readSum(text, currency) as? Typed.Value)?.minor

/** The amount as someone would type it: "245" or "245.50". */
fun writeAmount(amountMinor: Long, currency: String = "EGP"): String {
    val amount = BigDecimal.valueOf(amountMinor, digitsOf(currency))
    return if (amount.stripTrailingZeros().scale() <= 0) amount.toBigInteger().toString() else amount.toPlainString()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> Picker(label: String, options: List<T>, selected: T, name: @Composable (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    var isOpen by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(isOpen, { isOpen = it }, modifier) {
        OutlinedTextField(
            name(selected), {}, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            readOnly = true, singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(isOpen) },
        )
        ExposedDropdownMenu(isOpen, { isOpen = false }) {
            options.forEach { option ->
                DropdownMenuItem({ Text(name(option)) }, { onPick(option); isOpen = false })
            }
        }
    }
}

/** A filter that opens a list. Picking the same one again, or the first entry, clears it. */
@Composable
fun <T> MenuChip(label: Int, options: List<T>, selected: T?, name: (T) -> String, onPick: (T?) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        FilterChip(
            selected != null, { isOpen = true }, { Text(selected?.let(name) ?: stringResource(label)) },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null) },
        )
        DropdownMenu(isOpen, { isOpen = false }) {
            DropdownMenuItem({ Text(stringResource(R.string.filter_all)) }, { onPick(null); isOpen = false })
            options.forEach { DropdownMenuItem({ Text(name(it)) }, { onPick(it.takeIf { it != selected }); isOpen = false }) }
        }
    }
}

/** Asks before something that cannot be taken back. */
@Composable
fun Ask(question: String, yes: String, onYes: () -> Unit, onClose: () -> Unit) = AlertDialog(
    onDismissRequest = onClose,
    text = { Text(question, style = MaterialTheme.typography.bodyLarge) },
    confirmButton = { TextButton({ onClose(); onYes() }) { Text(yes) } },
    dismissButton = { TextButton(onClose) { Text(stringResource(R.string.cancel)) } },
)
