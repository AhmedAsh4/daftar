package dev.ahmedashraaff.daftar.ui

import android.content.res.Resources
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.ChildCare
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Coffee
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Flight
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Payments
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
import androidx.compose.material.icons.filled.Toll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.digitsOf
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberContainerDark
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberContainerLight
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberLight
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberOnContainerLight
import dev.ahmedashraaff.daftar.ui.theme.PureWhite
import dev.ahmedashraaff.daftar.ui.theme.Slate700
import dev.ahmedashraaff.daftar.ui.theme.SteelBlueOnContainerLight
import dev.ahmedashraaff.daftar.ui.theme.WalletTeal
import dev.ahmedashraaff.daftar.ui.theme.WarmIvory
import java.math.BigDecimal
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

val LocalApp = staticCompositionLocalOf<DaftarApp> { error("Set in DaftarRoot") }

/** Follows something in the database. Null until it has been read. */
@Composable
fun <T> observe(vararg keys: Any?, flow: BooksDao.() -> Flow<T>): T? {
    val app = LocalApp.current
    return remember(*keys) { app.database.books().flow() }.collectAsStateWithLifecycle(null).value
}

/** Follows everything there is, newest first. Null until it has been read. */
@Composable
fun observeHistory(): List<TransactionRow>? {
    val history = LocalApp.current.history
    return history.collectAsStateWithLifecycle(remember { history.replayCache.firstOrNull() }).value
}

/** Works something out off the main thread. Null until then, and what it was before while [keys] have changed. */
@Composable
fun <T> workedOut(vararg keys: Any?, work: () -> T): T? =
    produceState<T?>(null, *keys) { value = withContext(Dispatchers.Default) { work() } }.value

val locale: Locale @Composable get() = LocalConfiguration.current.locales[0]

val isDark: Boolean @Composable get() = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** Labels, details and icons that only support what is next to them. */
val soft: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

/** Shown when the thing a screen is about is gone, for example because it was merged into another. */
@Composable
fun Missing(onBack: () -> Unit) = Page("", onBack) { Centered { Text(stringResource(R.string.nothing_found), color = soft) } }

/** Lets a form do its work once, however often the button is tapped while the screen is leaving. */
@Composable
fun rememberOnce(): (() -> Unit) -> Unit {
    var isDone by remember { mutableStateOf(false) }
    return { work -> if (!isDone) { isDone = true; work() } }
}

/** A tab when there is no way back, otherwise a page over one. */
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    isForm: Boolean = false,
    floatingButton: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    snackbar: SnackbarHostState? = null,
    content: @Composable (PaddingValues) -> Unit,
) = Scaffold(
    topBar = {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = if (onBack == null) 20.dp else 4.dp, end = 6.dp, top = 12.dp, bottom = 4.dp).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onBack != null) {
                IconButton(onBack) {
                    if (isForm) Icon(Icons.Filled.Close, stringResource(R.string.close))
                    else Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back))
                }
            }
            Text(
                title,
                Modifier.weight(1f).padding(horizontal = if (onBack == null) 0.dp else 4.dp)
                    .then(if (title.isEmpty()) Modifier else Modifier.semantics { heading() }),
                style = if (onBack == null) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            actions()
        }
    },
    floatingActionButton = floatingButton,
    bottomBar = bottomBar,
    snackbarHost = { if (snackbar != null) Told(snackbar) },
    content = content,
)

/** What was just done, in a few words, with a way to take it back. */
@Composable
fun Told(snackbar: SnackbarHostState, modifier: Modifier = Modifier) = SnackbarHost(snackbar, modifier) {
    Snackbar(
        it, shape = CircleShape,
        containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
        actionColor = MaterialTheme.colorScheme.onPrimary,
    )
}

/** Says [said] in place of whatever was said before, and takes it back with [onUndo] when asked to. */
suspend fun SnackbarHostState.offerUndo(resources: Resources, said: Int, onUndo: () -> Unit) =
    offer(resources.getString(said), resources.getString(R.string.undo), SnackbarDuration.Short, onUndo)

/** Says [said] in place of whatever was said before, with an [action] that is done only when asked for. */
suspend fun SnackbarHostState.offer(said: String, action: String, duration: SnackbarDuration, onAction: () -> Unit) {
    currentSnackbarData?.dismiss()
    if (showSnackbar(said, action, duration = duration) == SnackbarResult.ActionPerformed) onAction()
}

/** A page of fields that scrolls above the keyboard, with its button at the bottom. The keypad of a big amount slides over both and brings the button along. */
@Composable
fun FormPage(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    button: String? = null,
    isButtonOn: Boolean = true,
    onButton: () -> Unit = {},
    second: String? = null,
    onSecond: () -> Unit = {},
    isForm: Boolean = false,
    keypad: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) = KeypadBox(Modifier.fillMaxSize(), { if (button != null) MainButton(button, onButton, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), isButtonOn) }) { slot ->
    Page(
        title, onBack, actions, isForm,
        bottomBar = {
            Column(Modifier.navigationBarsPadding().imePadding().padding(top = 8.dp, bottom = 12.dp)) {
                keypad()
                Buttons(button, isButtonOn, onButton, second, onSecond)
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            content()
            if (slot.isOpen) Spacer(Modifier.height(KEYPAD_ROOM))
        }
    }
}

/** The one thing to do on a page, and under it the way past. */
@Composable
fun Buttons(button: String?, isOn: Boolean, onButton: () -> Unit, second: String?, onSecond: () -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (button != null) MainButton(button, onButton, isOn = isOn)
        if (second != null) {
            TextButton(onSecond, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(second, style = MaterialTheme.typography.titleMedium) }
        }
    }

@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isOn: Boolean = true) = Button(
    onClick,
    modifier.fillMaxWidth().heightIn(min = 56.dp).alpha(if (isOn) 1f else 0.4f),
    enabled = isOn,
    shape = CircleShape,
    colors = ButtonDefaults.buttonColors(
        containerColor = MarigoldAmber, contentColor = DeepInk, disabledContainerColor = MarigoldAmber, disabledContentColor = DeepInk,
    ),
) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }

/** One of the answers inside a card or a sheet. The first is dark, the others grey. */
@Composable
fun Answer(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, isFirst: Boolean = false) = Button(
    onClick,
    modifier.heightIn(min = 48.dp),
    shape = CircleShape,
    colors = ButtonDefaults.buttonColors(
        containerColor = if (isFirst) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (isFirst) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    ),
    contentPadding = PaddingValues(horizontal = 12.dp),
) { Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center) }

@Composable
fun AddButton(onClick: () -> Unit) = FloatingActionButton(
    onClick, Modifier.size(60.dp), shape = CircleShape, containerColor = MarigoldAmber, contentColor = DeepInk,
) { Icon(Icons.Filled.Add, stringResource(R.string.add_transaction), Modifier.size(28.dp)) }

@Composable
fun PlusButton(onClick: () -> Unit) = IconButton(onClick) { Icon(Icons.Filled.Add, stringResource(R.string.add)) }

@Composable
fun Centered(content: @Composable () -> Unit) =
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }

/** The name over a card. [side] is less inside a column that already has a margin. */
@Composable
fun Heading(text: String, side: Dp = 20.dp) = Text(
    text,
    Modifier.padding(start = side, end = side, top = 16.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = soft,
)

@Composable
fun Detail(text: String, modifier: Modifier = Modifier, color: Color = soft) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color)

/** A question that has the page to itself. */
@Composable
fun Question(text: String, detail: String? = null, modifier: Modifier = Modifier) =
    Column(modifier.padding(horizontal = 4.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(text, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodyLarge, color = soft)
    }

/** For a bank's own words, which keep their direction whatever language the app is in. */
val messageStyle: TextStyle
    @Composable get() = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Start)

private val CARD_CORNER = 22.dp

/** Rows that belong together, on one card. */
@Composable
fun Block(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface).padding(vertical = 4.dp),
    content = content,
)

/** The same card for a list that can grow long, so only the rows on screen are made. */
fun <T> LazyListScope.cardItems(all: List<T>, key: (T) -> Any, line: @Composable (T) -> Unit) =
    itemsIndexed(all, key = { _, one -> key(one) }) { index, one ->
        val top = if (index == 0) CARD_CORNER else 0.dp
        val bottom = if (index == all.lastIndex) CARD_CORNER else 0.dp
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                .background(MaterialTheme.colorScheme.surface)
                .padding(top = if (index == 0) 4.dp else 0.dp, bottom = if (index == all.lastIndex) 4.dp else 0.dp),
        ) { line(one) }
    }

/** A few choices side by side, the picked one raised. */
@Composable
fun <T> Segments(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) = Row(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp).selectableGroup(),
) {
    options.forEach { (option, name) ->
        val isPicked = option == selected
        Box(
            Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                .then(if (isPicked) Modifier.background(MaterialTheme.colorScheme.surface) else Modifier)
                .selectable(isPicked, role = Role.RadioButton) { if (!isPicked) onPick(option) }
                .heightIn(min = 44.dp).padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (isPicked) FontWeight.SemiBold else FontWeight.Medium),
                color = if (isPicked) MaterialTheme.colorScheme.onSurface else soft, textAlign = TextAlign.Center, maxLines = 1,
            )
        }
    }
}

/** A tappable line: words at the start, a value at the end. */
@Composable
fun Line(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    icon: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    inset: Dp = 18.dp,
    color: Color = Color.Unspecified,
    detailColor: Color = soft,
    detailLines: Int = 2,
    end: @Composable RowScope.() -> Unit = {},
) = Row(
    modifier.fillMaxWidth()
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = 54.dp).padding(start = inset, end = 18.dp, top = 7.dp, bottom = 7.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    icon?.invoke()
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.bodyLarge, color = color)
        if (detail != null) {
            Text(
                detail, style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Start),
                color = detailColor, maxLines = detailLines, overflow = TextOverflow.Ellipsis,
            )
        }
    }
    end()
}

/** A line of a form that opens something to pick from: what it is about, then what was picked. */
@Composable
fun ValueLine(label: String, value: String, onClick: (() -> Unit)?) = Line(label, color = soft, onClick = onClick) { Value(value) }

/** The value of a line. In settings it is only a detail, so there it is [isSoft]. */
@Composable
fun Value(text: String, isSoft: Boolean = false, color: Color = if (isSoft) soft else Color.Unspecified) = Text(
    text, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = color, textAlign = TextAlign.End,
)

/** A line of a form that is typed into. Tapping its label works too. */
@Composable
fun FieldLine(
    label: String,
    text: String,
    onText: (String) -> Unit,
    placeholder: String? = null,
    isWrong: Boolean = false,
    isSecret: Boolean = false,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
) {
    val focus = remember { FocusRequester() }
    // The end of the line, whichever way what is typed reads.
    val end = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Left else TextAlign.Right
    val style = MaterialTheme.typography.bodyLarge.copy(
        color = if (isWrong) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Medium, textAlign = end, textDirection = TextDirection.Content,
    )
    Row(
        Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null) { focus.requestFocus() }
            .heightIn(min = 54.dp).padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = soft)
        BasicTextField(
            text, onText, Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = label },
            textStyle = style,
            keyboardOptions = keyboard,
            singleLine = true,
            visualTransformation = if (isSecret) PasswordVisualTransformation() else VisualTransformation.None,
            cursorBrush = SolidColor(MarigoldAmber),
        ) { field ->
            Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.CenterEnd) {
                if (text.isEmpty() && placeholder != null) Text(placeholder, Modifier.fillMaxWidth(), style = style, color = soft)
                field()
            }
        }
    }
}

/** A field with a card of its own, for more than a few words. */
@Composable
fun cardField() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = MaterialTheme.colorScheme.surface, unfocusedContainerColor = MaterialTheme.colorScheme.surface,
    errorContainerColor = MaterialTheme.colorScheme.surface,
    focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent, errorBorderColor = Color.Transparent,
    focusedPlaceholderColor = soft, unfocusedPlaceholderColor = soft, errorPlaceholderColor = soft,
    cursorColor = MarigoldAmber,
)

@Composable
fun Toggle(title: String, isChecked: Boolean, detail: String? = null, isOn: Boolean = true, onChange: (Boolean) -> Unit) = Line(
    title,
    Modifier.toggleable(isChecked, enabled = isOn, role = Role.Switch, onValueChange = onChange),
    detail,
) {
    Switch(
        isChecked, null, enabled = isOn,
        // Something in the thumb keeps it one size, on or off.
        thumbContent = {},
        colors = SwitchDefaults.colors(
            checkedThumbColor = PureWhite, checkedTrackColor = MarigoldAmber, checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = if (isDark) soft else PureWhite, uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
fun Money(
    amountMinor: Long,
    currency: String = "EGP",
    color: Color = Color.Unspecified,
    sign: String = "",
    style: TextStyle = MaterialTheme.typography.titleMedium,
) = Text(formatMoney(amountMinor, currency, sign), style = style, color = color, maxLines = 1)

/** One transaction. [onClick] is null where it is only shown. */
@Composable
fun TransactionLine(row: TransactionRow, modifier: Modifier = Modifier, isSameDay: Boolean = true, onClick: (() -> Unit)?) {
    val resources = LocalContext.current.resources
    val transaction = row.transaction
    val colors = DaftarTheme.semantic
    val isCounted = transaction.state == TransactionState.UNREVIEWED || transaction.state == TransactionState.CONFIRMED
    val color = when (transaction.type) {
        TransactionType.EXPENSE, TransactionType.TRANSFER -> Color.Unspecified
        TransactionType.INCOME, TransactionType.REFUND -> colors.income
        TransactionType.CORRECTION -> soft
    }
    val isNamedRefund = transaction.type == TransactionType.REFUND && transaction.merchant != null
    val detail = when {
        transaction.state == TransactionState.DISMISSED -> stringResource(R.string.did_not_happen)
        !isSameDay -> formatDay(localDate(transaction.time), locale, resources)
        isNamedRefund -> stringResource(R.string.refund)
        else -> row.category?.name(resources).takeIf { transaction.type == TransactionType.EXPENSE } ?: row.accountsText(resources)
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
                row.shortTitle(resources),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium),
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (detail != null) Detail(detail)
        }
        Money(transaction.amountMinor, transaction.currency, if (isCounted) color else colors.pending, row.sign)
    }
}

@Composable
private fun TypeIcon(row: TransactionRow) {
    val category = row.category
    when (row.transaction.type) {
        TransactionType.INCOME, TransactionType.REFUND -> RoundIcon(row.image, DaftarTheme.semantic.income)
        TransactionType.TRANSFER, TransactionType.CORRECTION -> RoundIcon(row.image, soft)
        TransactionType.EXPENSE -> if (category != null) CategoryIcon(category) else RoundIcon(row.image, soft)
    }
}

/** The kind of transaction, or what it was for. */
val TransactionRow.image: ImageVector get() = when (transaction.type) {
    TransactionType.INCOME, TransactionType.REFUND -> Icons.Filled.SouthWest
    TransactionType.TRANSFER, TransactionType.CORRECTION -> if (otherType == AccountType.CASH) Icons.Filled.Payments else Icons.Filled.SwapHoriz
    TransactionType.EXPENSE -> category?.image ?: Icons.Filled.QuestionMark
}

/** Colour and shape only repeat the words next to them, so a screen reader skips both. */
@Composable
fun RoundIcon(icon: ImageVector, color: Color, back: Color = color.copy(alpha = if (isDark) 0.2f else 0.12f), size: Dp = 40.dp) =
    Box(Modifier.size(size).background(back, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(if (size > 40.dp) 22.dp else 20.dp), tint = color)
    }

@Composable
fun CategoryIcon(category: Category) = RoundIcon(category.image, readable(category.color))

val Category.image: ImageVector get() = CATEGORY_ICONS[icon] ?: Icons.Filled.MoreHoriz

@Composable
fun readable(color: Int): Color = if (isDark) onDark(color) else Color(color)

/** Category colours were picked for white; on ink they need more light. */
fun onDark(color: Int): Color = lerp(Color(color), Color.White, 0.4f)

val CATEGORY_ICONS: Map<String, ImageVector> = linkedMapOf(
    "cart" to Icons.Filled.ShoppingCart, "food" to Icons.Filled.Restaurant, "car" to Icons.Filled.DirectionsCar,
    "fuel" to Icons.Filled.LocalGasStation, "bill" to Icons.Filled.Receipt, "phone" to Icons.Filled.PhoneAndroid,
    "home" to Icons.Filled.Home, "bag" to Icons.Filled.ShoppingBag, "health" to Icons.Filled.LocalHospital,
    "school" to Icons.Filled.School, "play" to Icons.Filled.PlayArrow, "repeat" to Icons.Filled.Autorenew,
    "plane" to Icons.Filled.Flight, "gift" to Icons.Filled.CardGiftcard, "people" to Icons.Filled.People,
    "bank" to Icons.Filled.AccountBalance, "coffee" to Icons.Filled.Coffee, "sport" to Icons.Filled.FitnessCenter,
    "child" to Icons.Filled.ChildCare, "clothes" to Icons.Filled.Checkroom, "dots" to Icons.Filled.MoreHoriz,
)

/** How each kind of account looks: its card, what is written on it, and its icon. */
class AccountLook(val back: Color, val ink: Color, val icon: ImageVector)

@Composable
fun AccountType.look(): AccountLook = when (this) {
    AccountType.BANK -> AccountLook(if (isDark) Slate700 else DeepInk, WarmIvory, Icons.Filled.AccountBalance)
    AccountType.CARD -> AccountLook(SteelBlueOnContainerLight, PureWhite, Icons.Filled.CreditCard)
    AccountType.WALLET -> AccountLook(WalletTeal, PureWhite, Icons.Filled.AccountBalanceWallet)
    AccountType.CASH -> AccountLook(MarigoldAmber, DeepInk, Icons.Filled.Payments)
    AccountType.GOLD ->
        if (isDark) AccountLook(MarigoldAmberContainerDark, MarigoldAmberLight, Icons.Filled.Toll)
        else AccountLook(MarigoldAmberContainerLight, MarigoldAmberOnContainerLight, Icons.Filled.Toll)
}

/** An account's icon in a list, where the card colour itself would be too dark or too light to see. */
@Composable
fun AccountIcon(type: AccountType) {
    val look = type.look()
    val color = when (type) {
        AccountType.BANK -> MaterialTheme.colorScheme.onSurface
        AccountType.GOLD -> DaftarTheme.semantic.pending
        else -> if (isDark) lerp(look.back, Color.White, 0.5f) else look.back
    }
    RoundIcon(look.icon, color, MaterialTheme.colorScheme.surfaceVariant)
}

/** How much of a limit is spent: amber from 80%, red once it is all gone. */
@Composable
fun LimitBar(spentMinor: Long, limitMinor: Long, height: Dp = 8.dp) {
    val share = if (limitMinor > 0) spentMinor.toFloat() / limitMinor else 0f
    Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        Box(
            Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(height).clip(CircleShape).background(
                when {
                    share > 1f -> MaterialTheme.colorScheme.error
                    share >= 0.8f -> MarigoldAmber
                    else -> MaterialTheme.colorScheme.primary
                },
            ),
        )
    }
}

/** The mark over the app's name, where nothing else says whose page it is. */
@Composable
fun Logo(modifier: Modifier = Modifier) = Column(
    modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
) {
    Image(painterResource(R.drawable.logo), null, Modifier.size(76.dp))
    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
}

/** "= 155" under a sum, or why it cannot be worked out. Nothing under a single amount. */
@Composable
fun sumNote(typed: Typed, currency: String): String? = when (typed) {
    is Typed.Value -> if (typed.isSum) "= " + formatMoney(typed.minor, currency) else null
    Typed.DividedByZero -> stringResource(R.string.divided_by_zero)
    Typed.Wrong -> stringResource(R.string.not_an_amount)
    Typed.Empty, Typed.Unfinished -> null
}

/**
 * A typed amount, in either kind of digits, or null when it is not one.
 * A comma only separates thousands, so "12,50" is refused instead of becoming 1250.
 * A sum such as "120+35" is worked out; see [readSum].
 */
fun readAmount(text: String, currency: String = "EGP"): Long? = (readSum(text, currency) as? Typed.Value)?.minor

/** The amount as someone would type it: "245" or "245.50". */
fun writeAmount(amountMinor: Long, currency: String = "EGP"): String {
    val digits = digitsOf(currency)
    var whole = amountMinor
    repeat(digits) {
        if (whole % 10 != 0L) return BigDecimal.valueOf(amountMinor, digits).toPlainString()
        whole /= 10
    }
    return whole.toString()
}
