package dev.ahmedashraaff.daftar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.GOLD
import dev.ahmedashraaff.daftar.data.digitsOf
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberContainerLight

private val DIGIT_ROWS = listOf(listOf("7", "8", "9"), listOf("4", "5", "6"), listOf("1", "2", "3"), listOf(".", "0", DELETE_KEY))
private val OPERATOR_COLUMN = listOf("÷", "×", "−", "+")
private val KEYPAD_HEIGHT = 300.dp

/** Room kept under a form while the keypad is up, so its last fields can still be scrolled into view. */
val KEYPAD_ROOM = KEYPAD_HEIGHT + 64.dp

/** What the open keypad types into. Only one amount on a screen has the keypad at a time. */
internal class KeypadRequest(val owner: Any, val text: String, val currency: String, val onText: (String) -> Unit, val onDone: () -> Unit)

/** Where a screen shows the keypad: over the bottom of its form, leaving the top of the form in view. */
class KeypadHost {
    internal var request by mutableStateOf<KeypadRequest?>(null)

    /** Kept apart from [request], which changes with every key, so the form redraws only when the keypad comes or goes. */
    var isOpen by mutableStateOf(false)
        internal set
}

val LocalKeypadHost = staticCompositionLocalOf<KeypadHost?> { null }

/**
 * Gives the amounts in [content] a keypad that slides up over the bottom of this box. The form
 * stays where it is; [content] reads [KeypadHost.isOpen] to leave room under its last field.
 */
@Composable
fun KeypadBox(modifier: Modifier = Modifier, content: @Composable BoxScope.(KeypadHost) -> Unit) {
    val host = remember { KeypadHost() }
    Box(modifier) {
        CompositionLocalProvider(LocalKeypadHost provides host) { content(host) }
        KeypadSlot(host, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun KeypadSlot(host: KeypadHost, modifier: Modifier) {
    // Keeps the last request while sliding out, so the keys don't vanish mid-slide.
    val last = remember { arrayOfNulls<KeypadRequest>(1) }
    host.request?.let { last[0] = it }
    AnimatedVisibility(host.isOpen, modifier, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        (host.request ?: last[0])?.let { KeypadSheet(it) }
    }
}

/**
 * The amount, big, in a card. Tapping it brings up the keypad from [KeypadBox] for typing digits
 * and + − × ÷; Done puts it away. It comes up by itself when there is no amount yet.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeypadAmount(label: String, text: String, onText: (String) -> Unit, currency: String, isWrong: Boolean?, modifier: Modifier = Modifier) {
    val host = LocalKeypadHost.current
    val owner = remember { Any() }
    var isOpen by rememberSaveable { mutableStateOf(text.isEmpty()) }
    val typed = readSum(text, currency)
    val note = sumNote(typed, currency)
    val isError = isWrong ?: (typed == Typed.Wrong || typed == Typed.DividedByZero)
    val unit = if (currency in GOLD) "g" else currency
    val shown = text.ifEmpty { "0" }

    // Typing elsewhere on the form brings up the phone's keyboard, so the keypad makes way.
    val isTypingElsewhere = WindowInsets.isImeVisible
    LaunchedEffect(isTypingElsewhere) { if (isTypingElsewhere) isOpen = false }
    BackHandler(isOpen && host != null) { isOpen = false }
    SideEffect {
        if (host == null) return@SideEffect
        if (isOpen) {
            host.request = KeypadRequest(owner, text, currency, onText) { isOpen = false }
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

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
                .clickable(onClickLabel = stringResource(R.string.type_amount), role = Role.Button) { isOpen = true },
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                if (isOpen) 2.dp else 1.dp,
                when {
                    isError -> MaterialTheme.colorScheme.error
                    isOpen -> MarigoldAmber
                    else -> MaterialTheme.colorScheme.outlineVariant
                },
            ),
        ) {
            Column(Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(
                        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                            contentDescription = "$label $shown $unit"
                            liveRegion = LiveRegionMode.Polite
                        },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        Text(
                            shown,
                            Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.displaySmall,
                            color = when {
                                isError -> MaterialTheme.colorScheme.error
                                text.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.StartEllipsis,
                        )
                        // Where the next key goes, while the keypad is up.
                        if (isOpen) Spacer(Modifier.width(2.dp).height(32.dp).background(MarigoldAmber))
                        Text(unit, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (note != null) {
                    Text(
                        note,
                        Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (isError) MaterialTheme.colorScheme.error else DaftarTheme.semantic.pending,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
        // A screen with nowhere to slide the keypad up shows it under the amount instead.
        if (host == null && isOpen) {
            Keypad(
                onKey = { onText(typeKey(text, it, currency)) },
                onClear = { onText("") },
                onEquals = (typed as? Typed.Value)?.takeIf { it.isSum }?.let { value -> { onText(writeAmount(value.minor, currency)) } },
                hasDecimals = digitsOf(currency) > 0,
            )
        }
    }
}

@Composable
private fun KeypadSheet(request: KeypadRequest) {
    val typed = readSum(request.text, request.currency)
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 12.dp,
    ) {
        Column {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.keypad_hint),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(request.onDone) { Text(stringResource(R.string.done), style = MaterialTheme.typography.labelLarge) }
            }
            HorizontalDivider()
            Keypad(
                onKey = { request.onText(typeKey(request.text, it, request.currency)) },
                onClear = { request.onText("") },
                onEquals = (typed as? Typed.Value)?.takeIf { it.isSum }
                    ?.let { value -> { request.onText(writeAmount(value.minor, request.currency)) } },
                hasDecimals = digitsOf(request.currency) > 0,
            )
        }
    }
}

@Composable
private fun Keypad(onKey: (String) -> Unit, onClear: () -> Unit, onEquals: (() -> Unit)?, hasDecimals: Boolean) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val digitText = MaterialTheme.colorScheme.onSurface
    val operatorBack = MaterialTheme.colorScheme.surfaceVariant
    val equalsOff = if (isDark) MaterialTheme.colorScheme.surfaceVariant else MarigoldAmberContainerLight
    val equalsText = if (onEquals != null || !isDark) DeepInk else MaterialTheme.colorScheme.onSurfaceVariant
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
        Row(Modifier.fillMaxWidth().height(KEYPAD_HEIGHT)) {
            Column(Modifier.weight(3f).fillMaxHeight()) {
                DIGIT_ROWS.forEach { row ->
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        row.forEach { key ->
                            val isOn = key != "." || hasDecimals
                            Key(
                                key, names[key], digitText, Modifier.weight(1f),
                                onClick = if (isOn) ({ onKey(key) }) else null,
                                onLongClick = if (key == DELETE_KEY) onClear else null,
                            )
                        }
                    }
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight().background(operatorBack)) {
                OPERATOR_COLUMN.forEach { key ->
                    Key(key, names[key], digitText, Modifier.weight(1f), onClick = { onKey(key) })
                }
                Key(
                    "=", stringResource(R.string.key_equals), equalsText,
                    Modifier.weight(1f).background(if (onEquals != null) MarigoldAmber else equalsOff),
                    onClick = onEquals,
                )
            }
        }
    }
}

@Composable
private fun Key(key: String, name: String?, color: Color, modifier: Modifier, onClick: (() -> Unit)?, onLongClick: (() -> Unit)? = null) = Box(
    modifier.fillMaxWidth().fillMaxHeight()
        .combinedClickable(enabled = onClick != null, role = Role.Button, onLongClick = onLongClick) { onClick?.invoke() }
        .then(if (name != null) Modifier.semantics { contentDescription = name } else Modifier)
        .alpha(if (onClick != null) 1f else 0.38f),
    contentAlignment = Alignment.Center,
) {
    if (key == DELETE_KEY) {
        Icon(Icons.AutoMirrored.Filled.Backspace, null, tint = color)
    } else {
        Text(key, style = MaterialTheme.typography.headlineMedium, color = color)
    }
}
