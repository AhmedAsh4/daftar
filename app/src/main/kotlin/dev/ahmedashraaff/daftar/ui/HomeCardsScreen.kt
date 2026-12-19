package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircleOutline
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber

/**
 * Which tiles Home shows, in what order and size, laid out as Home lays them out. Tap a tile to
 * take it off or put it on; hold one, then drag it to move it. Screen readers get the same moves
 * as actions. Every change is saved at once, a drag when it ends.
 */
@Composable
fun HomeCardsScreen(onBack: () -> Unit) {
    val settings = LocalApp.current.settings
    val haptics = LocalHapticFeedback.current
    var tiles by remember { mutableStateOf(readTiles(settings.homeTiles)) }
    var dragging by remember { mutableStateOf<HomeCard?>(null) }
    // Where the finger has taken the middle of the dragged tile, in the screen's pixels.
    var pointer by remember { mutableStateOf(Offset.Zero) }
    // Where on the tile the finger took hold, from the tile's middle.
    var grab by remember { mutableStateOf(Offset.Zero) }
    val spots = remember { mutableStateMapOf<HomeCard, Spot>() }
    fun save(new: List<Tile>) {
        tiles = new
        settings.homeTiles = writeTiles(new)
    }
    fun drop() {
        dragging = null
        save(tiles)
    }

    Page(stringResource(R.string.home_cards), onBack) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(bottom = 24.dp)) {
            item { Detail(stringResource(R.string.tiles_hint), Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) }
            item {
                Column(
                    Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(stringResource(R.string.on_home), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (tiles.isEmpty()) Detail(stringResource(R.string.no_cards))
                    TileGrid(tiles, lifted = dragging) { tile ->
                        val title = stringResource(tile.card.title)
                        val earlier = stringResource(R.string.move_up, title)
                        val later = stringResource(R.string.move_down, title)
                        val isDragged = dragging == tile.card
                        EditTile(
                            title = title,
                            isOn = true,
                            onClickLabel = stringResource(R.string.hide_card, title),
                            onClick = { save(tiles.removed(tile.card)) },
                            size = if (tile.card.canBeSmall && tile.card.canBeWide) {
                                stringResource(if (tile.isWide) R.string.tile_small else R.string.tile_wide)
                            } else {
                                null
                            },
                            onSize = { save(tiles.resized(tile.card)) },
                            isLifted = isDragged,
                            // The tile's place and its finger are read before it is moved, so a drag reads true as it moves.
                            modifier = Modifier.fillMaxWidth()
                                .onGloballyPositioned { spots[tile.card] = it.boundsInRoot().let { r -> Spot(r.left, r.top, r.right, r.bottom) } }
                                .semantics {
                                    customActions = buildList {
                                        if (tiles.firstOrNull()?.card != tile.card) add(CustomAccessibilityAction(earlier) { save(tiles.moved(tile.card, -1)); true })
                                        if (tiles.lastOrNull()?.card != tile.card) add(CustomAccessibilityAction(later) { save(tiles.moved(tile.card, 1)); true })
                                    }
                                }
                                .pointerInput(tile.card) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { start ->
                                            val spot = spots[tile.card]
                                            if (spot != null) {
                                                grab = start - Offset((spot.right - spot.left) / 2, (spot.bottom - spot.top) / 2)
                                                pointer = Offset((spot.left + spot.right) / 2, (spot.top + spot.bottom) / 2)
                                                dragging = tile.card
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            }
                                        },
                                        onDragEnd = ::drop,
                                        onDragCancel = ::drop,
                                    ) { change, _ ->
                                        val spot = spots[tile.card]
                                        if (dragging == tile.card && spot != null) {
                                            change.consume()
                                            // Where the finger is on screen, wherever the tile's own place has moved to since.
                                            pointer = Offset(spot.left, spot.top) + change.position - grab
                                            val others = tiles.map { if (it.card == tile.card) null else spots[it.card] }
                                            val target = dropIndex(pointer.x, pointer.y, others)
                                            if (target != null) tiles = tiles.movedTo(tile.card, target)
                                        }
                                    }
                                }
                                .graphicsLayer {
                                    val spot = spots[tile.card]
                                    if (isDragged && spot != null) {
                                        translationX = pointer.x - (spot.left + spot.right) / 2
                                        translationY = pointer.y - (spot.top + spot.bottom) / 2
                                    }
                                },
                        )
                    }
                }
            }
            val hidden = HomeCard.entries.filter { card -> tiles.none { it.card == card } }
            if (hidden.isNotEmpty()) {
                item {
                    Text(
                        stringResource(R.string.not_on_home),
                        Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(hidden.chunked(2), key = { row -> "off " + row.joinToString { it.name } }) { row ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { card ->
                            val title = stringResource(card.title)
                            EditTile(
                                title = title,
                                isOn = false,
                                onClickLabel = stringResource(R.string.show_card, title),
                                onClick = { save(tiles.added(card)) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
            if (tiles != DEFAULT_TILES) {
                item {
                    TextButton({ save(DEFAULT_TILES) }, Modifier.padding(horizontal = 4.dp, vertical = 8.dp)) {
                        Text(stringResource(R.string.default_cards))
                    }
                }
            }
        }
    }
}

/**
 * The tiles two to a row, as Home shows them, in one layout rather than a row each, so a tile
 * keeps its place in the composition, and its drag, when it moves to another row.
 */
@Composable
private fun TileGrid(tiles: List<Tile>, lifted: HomeCard?, gap: Dp = 8.dp, item: @Composable (Tile) -> Unit) = Layout(
    content = {
        tiles.forEach { tile ->
            key(tile.card) { Box(Modifier.zIndex(if (lifted == tile.card) 1f else 0f)) { item(tile) } }
        }
    },
    modifier = Modifier.fillMaxWidth(),
) { measurables, constraints ->
    val width = constraints.maxWidth
    val space = gap.roundToPx()
    val half = (width - space) / 2
    val placed = mutableListOf<Triple<Placeable, Int, Int>>()
    var y = 0
    tileRows(tiles).forEach { row ->
        var x = 0
        var height = 0
        row.forEach { tile ->
            val tileWidth = if (tile.isWide) width else half
            val placeable = measurables[tiles.indexOf(tile)].measure(Constraints.fixedWidth(tileWidth))
            placed += Triple(placeable, x, y)
            x += tileWidth + space
            height = maxOf(height, placeable.height)
        }
        y += height + space
    }
    layout(width, (y - space).coerceAtLeast(0)) {
        placed.forEach { (placeable, px, py) -> placeable.place(px, py) }
    }
}

/** One tile on the tiles screen: its name, whether it is on Home, and a button to make it small or wide. */
@Composable
private fun EditTile(
    title: String,
    isOn: Boolean,
    onClickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier,
    size: String? = null,
    onSize: () -> Unit = {},
    isLifted: Boolean = false,
) = Surface(
    modifier.heightIn(min = 64.dp).clip(MaterialTheme.shapes.medium)
        .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick),
    shape = MaterialTheme.shapes.medium,
    color = if (isOn) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background,
    border = when {
        isLifted -> BorderStroke(2.dp, MarigoldAmber)
        isOn -> BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        else -> BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    },
    shadowElevation = if (isLifted) 8.dp else 0.dp,
) {
    Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium,
            color = if (isOn) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (size != null) TextButton(onSize) { Text(size, style = MaterialTheme.typography.labelLarge) }
        Icon(
            if (isOn) Icons.Filled.CheckCircle else Icons.Filled.AddCircleOutline,
            null,
            Modifier.padding(end = 8.dp),
            tint = if (isOn) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

val HomeCard.title get() = when (this) {
    HomeCard.SPENT -> R.string.card_spending
    HomeCard.MONEY_IN -> R.string.came_in
    HomeCard.MONEY_OUT -> R.string.went_out
    HomeCard.LEFT_OVER -> R.string.difference
    HomeCard.CASH -> R.string.cash_in_hand
    HomeCard.NET_WORTH -> R.string.net_worth
    HomeCard.COMPARE -> R.string.card_compare_short
    HomeCard.INSTALLMENTS -> R.string.installments
    HomeCard.TOP_CATEGORIES -> R.string.card_top_categories
    HomeCard.BUDGETS -> R.string.card_budgets
    HomeCard.ACCOUNTS -> R.string.card_accounts
    HomeCard.RECENT -> R.string.recent
}
