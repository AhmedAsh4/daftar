package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberContainerDark
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberContainerLight
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberLight
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmberOnContainerLight

private val DIGIT_ROWS = listOf(listOf("7", "8", "9"), listOf("4", "5", "6"), listOf("1", "2", "3"), listOf(".", "0", DELETE_KEY))
private val OPERATOR_COLUMN = listOf("÷", "×", "−", "+")
private val KEYPAD_HEIGHT = 300.dp

/**
 * The big amount with a calculator keypad under it, in place of the phone's keyboard: digits on
 * one side and ÷ × − + = down the other, as in most money apps. The sum always reads left to right.
 */
@Composable
fun KeypadAmount(label: String, text: String, onText: (String) -> Unit, currency: String, isWrong: Boolean?, modifier: Modifier = Modifier) {
    val typed = readSum(text, currency)
    val note = sumNote(typed, currency)
    val isError = isWrong ?: (typed == Typed.Wrong || typed == Typed.DividedByZero)
    val unit = if (currency in GOLD) "g" else currency
    val shown = text.ifEmpty { "0" }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) {
                    contentDescription = "$label $shown $unit"
                    liveRegion = LiveRegionMode.Polite
                },
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
            ) {
                Text(
                    shown,
                    Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.displayMedium,
                    color = when {
                        isError -> MaterialTheme.colorScheme.error
                        text.isEmpty() -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.onSurface
                    },
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.StartEllipsis,
                )
                Text(unit, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.headlineSmall)
            }
        }
        if (note != null) {
            Text(
                note,
                Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.bodyLarge,
                color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
            )
        }
        Keypad(
            onKey = { onText(typeKey(text, it, currency)) },
            onClear = { onText("") },
            onEquals = (typed as? Typed.Value)?.takeIf { it.isSum }?.let { value -> { onText(writeAmount(value.minor, currency)) } },
            hasDecimals = digitsOf(currency) > 0,
        )
    }
}

@Composable
private fun Keypad(onKey: (String) -> Unit, onClear: () -> Unit, onEquals: (() -> Unit)?, hasDecimals: Boolean) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val digitBack = MaterialTheme.colorScheme.surfaceVariant
    val digitText = MaterialTheme.colorScheme.onSurface
    val operatorBack = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else MarigoldAmberContainerLight
    val operatorText = if (isDark) MarigoldAmberLight else MarigoldAmberOnContainerLight
    val back = if (isDark) MarigoldAmberContainerDark else MarigoldAmberContainerLight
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
        Row(Modifier.fillMaxWidth().height(KEYPAD_HEIGHT).clip(MaterialTheme.shapes.large)) {
            Column(Modifier.weight(3f).fillMaxHeight().background(digitBack)) {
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
                    Key(key, names[key], operatorText, Modifier.weight(1f), onClick = { onKey(key) })
                }
                Key(
                    "=", stringResource(R.string.key_equals), DeepInk,
                    Modifier.weight(1f).background(if (onEquals != null) MarigoldAmber else back),
                    onClick = onEquals,
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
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
