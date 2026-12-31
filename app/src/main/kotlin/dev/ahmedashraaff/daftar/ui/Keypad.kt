package dev.ahmedashraaff.daftar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.GOLD
import dev.ahmedashraaff.daftar.data.digitsOf
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber

private val KEY_ROWS = listOf(listOf("7", "8", "9", "÷"), listOf("4", "5", "6", "×"), listOf("1", "2", "3", "−"), listOf(".", "0", DELETE_KEY, "+"))

/** Room kept under a form while the keypad is up, so its last fields can still be scrolled into view. */
val KEYPAD_ROOM = 312.dp

/** What the open keypad types into. Only one amount on a screen has the keypad at a time. */
internal class KeypadRequest(
    val owner: Any,
    val text: String,
    val currency: String,
    val onText: (String) -> Unit,
    val onCurrency: () -> Unit,
    val onDone: () -> Unit,
)

/** Where a screen shows the keypad: over the bottom of its form, leaving the top of the form in view. */
class KeypadHost {
    internal var request by mutableStateOf<KeypadRequest?>(null)

    /** Kept apart from [request], which changes with every key, so the form redraws only when the keypad comes or goes. */
    var isOpen by mutableStateOf(false)
        internal set
}

private val LocalKeypadHost = staticCompositionLocalOf<KeypadHost?> { null }

/**
 * Gives the amount in [content] a keypad that slides up over the bottom of this box. The form
 * stays where it is; [content] reads [KeypadHost.isOpen] to leave room under its last field.
 * [button] is the one of the form, which the keypad covers, so it is under the keys as well.
 */
@Composable
fun KeypadBox(modifier: Modifier = Modifier, button: @Composable () -> Unit = {}, content: @Composable BoxScope.(KeypadHost) -> Unit) {
    val host = remember { KeypadHost() }
    Box(modifier) {
        CompositionLocalProvider(LocalKeypadHost provides host) { content(host) }
        KeypadSlot(host, Modifier.align(Alignment.BottomCenter), button)
    }
}

@Composable
private fun KeypadSlot(host: KeypadHost, modifier: Modifier, button: @Composable () -> Unit) {
    // Keeps the last request while sliding out, so the keys don't vanish mid-slide.
    val last = remember { arrayOfNulls<KeypadRequest>(1) }
    host.request?.let { last[0] = it }
    AnimatedVisibility(host.isOpen, modifier, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        (host.request ?: last[0])?.let { SlidingKeypad(it, button) }
    }
}

/**
 * The amount of a form, big and alone. Tapping it brings up the keypad from [KeypadBox] for typing digits
 * and + − × ÷. It comes up by itself when there is no amount yet. [isAbout] when the amount is only a guess.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeypadAmount(text: String, onText: (String) -> Unit, currency: String, isAbout: Boolean = false, onCurrency: () -> Unit) {
    val host = LocalKeypadHost.current
    val owner = remember { Any() }
    var isOpen by rememberSaveable { mutableStateOf(text.isEmpty()) }

    // Typing elsewhere on the form brings up the phone's keyboard, so the keypad makes way.
    val isTypingElsewhere = WindowInsets.isImeVisible
    LaunchedEffect(isTypingElsewhere) { if (isTypingElsewhere) isOpen = false }
    BackHandler(isOpen && host != null) { isOpen = false }
    SideEffect {
        if (host == null) return@SideEffect
        if (isOpen) {
            host.request = KeypadRequest(owner, text, currency, onText, onCurrency) { isOpen = false }
            host.isOpen = true
        } else if (host.request?.owner === owner) {
            host.request = null
            host.isOpen = false
        }
    }
    DisposableEffect(host) {
        onDispose {
            if (host?.request?.owner === owner) {
                host.request = null
                host.isOpen = false
            }
        }
    }
    TypedAmount(
        text, currency, isTyping = isOpen,
        Modifier.clip(MaterialTheme.shapes.large).clickable(onClickLabel = stringResource(R.string.type_amount), role = Role.Button) { isOpen = true },
        isAbout = isAbout && !isOpen,
    )
}

/** What has been typed so far, with the result under it when it is a sum. */
@Composable
fun TypedAmount(
    text: String,
    currency: String,
    isTyping: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.displayLarge,
    isAbout: Boolean = false,
) {
    val typed = readSum(text, currency)
    val isError = typed == Typed.Wrong || typed == Typed.DividedByZero
    val shown = grouped(text).ifEmpty { "0" }
    val unit = if (currency in GOLD) "g" else currency
    val name = stringResource(R.string.amount)
    Column(modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // A sum reads left to right in Arabic too, or "120+35×2" would come apart.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                Modifier.semantics(mergeDescendants = true) {
                    contentDescription = "$name $shown $unit"
                    liveRegion = LiveRegionMode.Polite
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isAbout) Text("≈", style = style.copy(fontWeight = FontWeight.Medium), color = soft)
                Text(
                    shown,
                    Modifier.weight(1f, fill = false),
                    // A long sum gets smaller before its start is cut off.
                    style = if (shown.length > 9) style.copy(fontSize = style.fontSize * 0.64f, letterSpacing = (-1).sp) else style,
                    color = when {
                        isError -> MaterialTheme.colorScheme.error
                        text.isEmpty() -> soft
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
                // Where the next key goes.
                if (isTyping) Spacer(Modifier.width(3.dp).height(style.fontSize.value.dp * 0.8f).background(MarigoldAmber))
                if (currency != "EGP") Text(unit, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleLarge, color = soft)
            }
        }
        sumNote(typed, currency)?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp), color = if (isError) MaterialTheme.colorScheme.error else soft)
        }
    }
}

@Composable
private fun SlidingKeypad(request: KeypadRequest, button: @Composable () -> Unit) = Surface(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
    shadowElevation = 16.dp,
) {
    Column(Modifier.navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(request.onCurrency) {
                Text(request.currency, style = MaterialTheme.typography.labelLarge, color = soft)
                Icon(Icons.Filled.ExpandMore, stringResource(R.string.currency), Modifier.size(18.dp), tint = soft)
            }
            Spacer(Modifier.weight(1f))
            IconButton(request.onDone) { Icon(Icons.Filled.KeyboardArrowDown, stringResource(R.string.close_keypad), Modifier.size(26.dp), tint = soft) }
        }
        Keypad(request.text, request.onText, request.currency)
        button()
    }
}

/** Digits and + − × ÷. Holding delete clears it all. [keys] is behind the operators, which need to stand out from what is behind the keypad. */
@Composable
fun Keypad(text: String, onText: (String) -> Unit, currency: String = "EGP", keys: Color = if (isDark) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.background) {
    val names = mapOf(
        "+" to stringResource(R.string.key_plus),
        "−" to stringResource(R.string.key_minus),
        "×" to stringResource(R.string.key_times),
        "÷" to stringResource(R.string.key_divided_by),
        "." to stringResource(R.string.key_point),
        DELETE_KEY to stringResource(R.string.key_delete),
    )
    // Keys follow the sum, which reads left to right whatever the language.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            KEY_ROWS.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { key ->
                        Key(
                            key, names[key], Modifier.weight(1f), if (key in SUM_KEYS) keys else Color.Transparent,
                            isOn = key != "." || digitsOf(currency) > 0,
                            onLongClick = if (key == DELETE_KEY) ({ onText("") }) else null,
                        ) { onText(typeKey(text, key, currency)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Key(key: String, name: String?, modifier: Modifier, back: Color, isOn: Boolean, onLongClick: (() -> Unit)?, onClick: () -> Unit) = Box(
    modifier.height(52.dp).clip(RoundedCornerShape(14.dp)).background(back)
        .combinedClickable(enabled = isOn, role = Role.Button, onLongClick = onLongClick, onClick = onClick)
        .then(if (name != null) Modifier.semantics { contentDescription = name } else Modifier)
        .alpha(if (isOn) 1f else 0.38f),
    contentAlignment = Alignment.Center,
) {
    if (key == DELETE_KEY) Icon(Icons.AutoMirrored.Filled.Backspace, null, Modifier.size(22.dp))
    else Text(key, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Medium))
}

/**
 * Asks for one number in a sheet: a limit, a rate, a balance. [isGood] says which amounts can be saved.
 * [onRemove] is there only when there is something to take off.
 */
@Composable
fun NumberSheet(
    title: String,
    start: Long?,
    currency: String = "EGP",
    isGood: (Long) -> Boolean = { it > 0 },
    onRemove: (() -> Unit)? = null,
    onClose: () -> Unit,
    onSave: (Long) -> Unit,
) = Sheet(onClose, title) { close ->
    var text by rememberSaveable { mutableStateOf(start?.let { writeAmount(it, currency).replace('-', '−') }.orEmpty()) }
    val amount = readAmount(text, currency)?.takeIf(isGood)
    TypedAmount(text, currency, isTyping = true, style = MaterialTheme.typography.displayLarge.copy(fontSize = 44.sp, lineHeight = 50.sp))
    Keypad(text, { text = it }, currency)
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (onRemove != null) {
            SheetButton(stringResource(R.string.remove), { close(onRemove) }, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface)
        }
        SheetButton(stringResource(R.string.save), { close { onSave(amount!!) } }, MarigoldAmber, DeepInk, isOn = amount != null)
    }
}
