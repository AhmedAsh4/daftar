package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import dev.ahmedashraaff.daftar.ui.theme.PureWhite
import kotlinx.coroutines.launch

// What slides up from the bottom instead of a dialog or a menu.

/** Whether the sheet this is in has come all the way up. Another one that opens before that leaves both halfway. */
val LocalIsSheetUp = compositionLocalOf { true }

/**
 * A sheet over the page. [content] gets a way to close it that first slides it out, then does what was picked,
 * so that a page opened from a sheet does not appear under it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, title: String? = null, content: @Composable ColumnScope.(close: (then: () -> Unit) -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val once = rememberOnce()
    ModalBottomSheet(
        onClose, sheetState = state,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        dragHandle = null,
    ) {
        Column(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 16.dp)) {
            if (title != null) {
                Text(
                    title, Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp).semantics { heading() },
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = 18.sp, lineHeight = 24.sp),
                )
            }
            CompositionLocalProvider(LocalIsSheetUp provides (state.currentValue == SheetValue.Expanded)) {
                content { then -> once { scope.launch { state.hide() }.invokeOnCompletion { onClose(); then() } } }
            }
        }
    }
}

/** One thing to pick in a sheet. */
@Composable
fun Option(name: String, onClick: () -> Unit, isPicked: Boolean = false, detail: String? = null, end: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).semantics { selected = isPicked }
        .heightIn(min = 54.dp).padding(horizontal = 24.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(name, style = if (isPicked) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge)
        if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = soft, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    end()
    if (isPicked) Icon(Icons.Filled.Check, null, Modifier.size(22.dp))
}

/** A list to pick one of. */
@Composable
fun <T> PickSheet(title: String?, options: List<T>, selected: T?, name: @Composable (T) -> String, onClose: () -> Unit, onPick: (T) -> Unit) =
    Sheet(onClose, title) { close ->
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
            options.forEach { option -> Option(name(option), { close { onPick(option) } }, option == selected) }
        }
    }

/** Every category as an icon with its name. Picking the picked one again takes it off. */
@Composable
fun CategorySheet(categories: List<Category>, selected: Long?, onClose: () -> Unit, onPick: (Long?) -> Unit) =
    Sheet(onClose, stringResource(R.string.category)) { close ->
        CategoryGrid(categories, selected, Modifier.weight(1f, fill = false)) { close { onPick(it) } }
    }

@Composable
fun CategoryGrid(categories: List<Category>, selected: Long?, modifier: Modifier = Modifier, onPick: (Long?) -> Unit) {
    val resources = LocalContext.current.resources
    LazyVerticalGrid(
        GridCells.Fixed(4), modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(categories, key = { it.id }) { category ->
            val isPicked = category.id == selected
            val color = readable(category.color)
            Column(
                Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { onPick(category.id.takeIf { !isPicked }) }
                    .semantics { this.selected = isPicked }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (isPicked) RoundIcon(category.image, if (isDark) DeepInk else PureWhite, color, 48.dp)
                else RoundIcon(category.image, color, size = 48.dp)
                Text(
                    category.name(resources), Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = if (isPicked) FontWeight.SemiBold else FontWeight.Normal, lineHeight = 16.sp),
                    color = if (isPicked) MaterialTheme.colorScheme.onSurface else soft,
                )
            }
        }
    }
}

/** Asks before something is done. [isBad] is for what cannot be taken back. */
@Composable
fun Ask(question: String, yes: String, onYes: () -> Unit, isBad: Boolean = true, onClose: () -> Unit) = Sheet(onClose, question) { close ->
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SheetButton(stringResource(R.string.cancel), { close {} }, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurface)
        if (isBad) SheetButton(yes, { close(onYes) }, MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError)
        else SheetButton(yes, { close(onYes) }, MarigoldAmber, DeepInk)
    }
}

/** One of the buttons side by side at the bottom of a sheet. */
@Composable
fun RowScope.SheetButton(text: String, onClick: () -> Unit, back: Color, ink: Color, isOn: Boolean = true) = Button(
    onClick, Modifier.weight(1f).heightIn(min = 54.dp).alpha(if (isOn) 1f else 0.4f), enabled = isOn, shape = CircleShape,
    colors = ButtonDefaults.buttonColors(containerColor = back, contentColor = ink, disabledContainerColor = back, disabledContentColor = ink),
    contentPadding = PaddingValues(horizontal = 12.dp),
) { Text(text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
