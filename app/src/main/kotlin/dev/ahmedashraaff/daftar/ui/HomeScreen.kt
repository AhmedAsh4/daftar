package dev.ahmedashraaff.daftar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CloseFullscreen
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.AccountRow
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.BillPlan
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.Free
import dev.ahmedashraaff.daftar.data.Totals
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.coming
import dev.ahmedashraaff.daftar.data.freeOf
import dev.ahmedashraaff.daftar.data.owedMinor
import dev.ahmedashraaff.daftar.data.plans
import dev.ahmedashraaff.daftar.data.sharesOf
import dev.ahmedashraaff.daftar.data.startMillis
import dev.ahmedashraaff.daftar.data.totalsOf
import dev.ahmedashraaff.daftar.data.worthOf
import dev.ahmedashraaff.daftar.notify.cash
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import dev.ahmedashraaff.daftar.widget.moneyOf
import dev.ahmedashraaff.daftar.widget.QuickAddActivity
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlinx.coroutines.flow.map

private const val RECENT = 3

/** Home: the accounts and where this month went, or the tiles the user put there instead. Holding one starts arranging them. */
@Composable
fun HomeScreen(
    isArranging: Boolean,
    onArranging: (Boolean) -> Unit,
    onFilter: (Filter) -> Unit,
    open: (String) -> Unit,
    openTab: (String) -> Unit,
) {
    val app = LocalApp.current
    val context = LocalContext.current
    val access = rememberAccess()
    val askForSms = rememberSmsRequest()
    var tiles by remember { mutableStateOf(readTiles(app.settings.homeTiles)) }
    val today = LocalDate.now()
    val month = YearMonth.from(today)
    val rows = observe(month) { rows(month.startMillis(), month.plusMonths(1).startMillis()) }
    // Read whether a tile shows it or not. Read only once a tile is added, the page would go while it waits, and come back at its top.
    val before = observe(month, today) { comparedRange(month, today).let { (from, until) -> rows(from, until) } }
    val received = observe { moneyIn() }
    val links = observe { repayments() }
    val accounts = observe { accounts() }
    val plans = observe { plans() }
    val categories = observe { categories() }
    val rates = observe { rates() }
    fun save(new: List<Tile>) {
        tiles = new
        app.settings.homeTiles = writeTiles(new)
    }
    BackHandler(isArranging) { onArranging(false) }

    Page(
        stringResource(R.string.app_name),
        actions = {
            if (isArranging) TextButton({ onArranging(false) }) { Text(stringResource(R.string.done), style = MaterialTheme.typography.titleMedium) }
            else IconButton({ open(Screen.SETTINGS) }) { Icon(Icons.Filled.Settings, stringResource(R.string.settings)) }
        },
        floatingButton = {
            if (!isArranging) {
                // The page keeps this 16dp from the end of the screen, so the start needs both margins.
                Row(Modifier.fillMaxWidth().padding(start = 32.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AskBar({ open(Screen.ASK) }, Modifier.weight(1f))
                    AddButton { QuickAddActivity.openOver(context) }
                }
            }
        },
    ) { padding ->
        if (rows == null || before == null || links == null || accounts == null || plans == null || categories == null || rates == null || received == null) {
            return@Page
        }
        val cash = accounts.cash()
        val prices = remember(rates) { rates.associate { it.currency to it.egpRateMicros } }
        val shares = remember(links) { sharesOf(links) }
        val board = Board(
            month = month,
            totals = remember(rows, shares) { totalsOf(rows.map { it.transaction }, shares) },
            rows = rows,
            spentBeforeMinor = remember(before, shares) { totalsOf(before.map { it.transaction }, shares = shares).spentMinor },
            accounts = accounts,
            worthMinor = worthOf(accounts, prices, plans.owedMinor(prices)).totalMinor,
            categories = categories,
            coming = remember(plans) { plans.coming().take(RECENT) },
            free = remember(accounts, received, plans, prices, today) { freeOf(moneyOf(accounts, prices), received, plans, prices, today) },
            isStill = !isArranging,
            onFilter = onFilter,
            open = open,
            openTab = openTab,
        )
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Only what was switched off again is worth a warning. What was never allowed is a choice.
            if (!isArranging && !access.sms && app.settings.hasReadSms) Lost(R.string.lost_sms, askForSms)
            Tiles(tiles, isArranging, { tiles = it }, ::save, { onArranging(true) }) { board.Show(it) }
            if (isArranging) MoreTiles(HomeCard.entries.filter { card -> tiles.none { it.card == card } }) { save(tiles.added(it)) }
        }
    }
}

@Composable
private fun Lost(what: Int, onFix: () -> Unit) = Block {
    Line(stringResource(what), icon = { Icon(Icons.Filled.Error, null, tint = MaterialTheme.colorScheme.error) }, onClick = onFix)
}

/**
 * The tiles as Home lays them out. Holding one lifts it, to be dragged to its new place. While [isArranging], each has
 * buttons to change its size and take it off. Screen readers get the same moves as actions. [onMove] follows a
 * drag as it goes, and [onSave] keeps what came of it.
 */
@Composable
private fun Tiles(
    tiles: List<Tile>,
    isArranging: Boolean,
    onMove: (List<Tile>) -> Unit,
    onSave: (List<Tile>) -> Unit,
    onHold: () -> Unit,
    content: @Composable (Tile) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var dragging by remember { mutableStateOf<HomeCard?>(null) }
    // Where the finger has taken the middle of the dragged tile, in the screen's pixels.
    var pointer by remember { mutableStateOf(Offset.Zero) }
    // Where on the tile the finger took hold, from the tile's middle.
    var grab by remember { mutableStateOf(Offset.Zero) }
    val spots = remember { mutableStateMapOf<HomeCard, Spot>() }
    val now by rememberUpdatedState(tiles)
    val move by rememberUpdatedState(onMove)
    val keep by rememberUpdatedState(onSave)
    val hold by rememberUpdatedState(onHold)
    fun drop() {
        dragging = null
        keep(now)
    }

    TileGrid(tiles, lifted = dragging) { tile ->
        val card = tile.card
        val title = stringResource(card.title)
        val earlier = stringResource(R.string.move_up, title)
        val later = stringResource(R.string.move_down, title)
        val isDragged = dragging == card
        Box(
            // The tile's place and its finger are read before it is moved, so a drag reads true as it moves.
            Modifier.fillMaxWidth()
                .onGloballyPositioned { spots[card] = it.boundsInRoot().let { r -> Spot(r.left, r.top, r.right, r.bottom) } }
                .semantics {
                    if (!isArranging) return@semantics
                    customActions = buildList {
                        if (tiles.firstOrNull()?.card != card) add(CustomAccessibilityAction(earlier) { keep(now.moved(card, -1)); true })
                        if (tiles.lastOrNull()?.card != card) add(CustomAccessibilityAction(later) { keep(now.moved(card, 1)); true })
                    }
                }
                .pointerInput(card) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { start ->
                            val spot = spots[card]
                            if (spot != null) {
                                grab = start - Offset((spot.right - spot.left) / 2, (spot.bottom - spot.top) / 2)
                                pointer = Offset((spot.left + spot.right) / 2, (spot.top + spot.bottom) / 2)
                                dragging = card
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                hold()
                            }
                        },
                        onDragEnd = ::drop,
                        onDragCancel = ::drop,
                    ) { change, _ ->
                        val spot = spots[card]
                        if (dragging == card && spot != null) {
                            change.consume()
                            // Where the finger is on screen, wherever the tile's own place has moved to since.
                            pointer = Offset(spot.left, spot.top) + change.position - grab
                            val others = now.map { if (it.card == card) null else spots[it.card] }
                            val target = dropIndex(pointer.x, pointer.y, others)
                            if (target != null) move(now.movedTo(card, target))
                        }
                    }
                }
                .graphicsLayer {
                    val spot = spots[card]
                    if (isDragged && spot != null) {
                        translationX = pointer.x - (spot.left + spot.right) / 2
                        translationY = pointer.y - (spot.top + spot.bottom) / 2
                        alpha = 0.85f
                    }
                },
        ) {
            Box(if (isArranging && tile.card != HomeCard.ACCOUNTS) Modifier.border(2.dp, if (isDragged) MarigoldAmber else MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large) else Modifier) {
                content(tile)
            }
            if (isArranging) {
                Row(Modifier.align(Alignment.TopEnd).offset(x = 6.dp, y = (-10).dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (card.canBeSmall && card.canBeWide) {
                        TileButton(
                            if (tile.isWide) Icons.Filled.CloseFullscreen else Icons.Filled.OpenInFull,
                            stringResource(if (tile.isWide) R.string.make_smaller else R.string.make_bigger, title),
                        ) { onSave(tiles.resized(card)) }
                    }
                    TileButton(Icons.Filled.Remove, stringResource(R.string.hide_card, title)) { onSave(tiles.removed(card)) }
                }
            }
        }
    }
}

@Composable
private fun TileButton(icon: ImageVector, name: String, onClick: () -> Unit) = Box(
    Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Icon(icon, name, Modifier.size(17.dp), tint = MaterialTheme.colorScheme.onPrimary) }

/**
 * The tiles two to a row, in one layout rather than a row each, so a tile keeps its place in the
 * composition, and its drag, when it moves to another row.
 */
@Composable
private fun TileGrid(tiles: List<Tile>, lifted: HomeCard?, item: @Composable (Tile) -> Unit) = Layout(
    content = {
        tiles.forEach { tile ->
            key(tile.card) { Box(Modifier.zIndex(if (lifted == tile.card) 1f else 0f)) { item(tile) } }
        }
    },
    modifier = Modifier.fillMaxWidth(),
) { measurables, constraints ->
    val width = constraints.maxWidth
    val space = 12.dp.roundToPx()
    val below = 16.dp.roundToPx()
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
        y += height + below
    }
    layout(width, (y - below).coerceAtLeast(0)) {
        placed.forEach { (placeable, px, py) -> placeable.placeRelative(px, py) }
    }
}

/** What is not on Home, to be put there with a tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MoreTiles(cards: List<HomeCard>, onAdd: (HomeCard) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    cards.forEach { card ->
        val title = stringResource(card.title)
        Row(
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)
                .clickable(onClickLabel = stringResource(R.string.show_card, title), role = Role.Button) { onAdd(card) }
                .heightIn(min = 44.dp).padding(start = 12.dp, end = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp))
            Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp))
        }
    }
}

val HomeCard.title get() = when (this) {
    HomeCard.ACCOUNTS -> R.string.accounts
    HomeCard.SPENT -> R.string.card_spending
    HomeCard.RECENT -> R.string.recent
    HomeCard.NET_WORTH -> R.string.net_worth
    HomeCard.MONEY_IN -> R.string.received
    HomeCard.COMPARE -> R.string.card_compare_short
    HomeCard.CASH -> R.string.cash_in_hand
    HomeCard.TOP_CATEGORIES -> R.string.card_top_categories
    HomeCard.COMING_UP -> R.string.coming_up
    HomeCard.FREE -> R.string.free_until_payday
}

/** Everything the tiles are made from, read once for all of them. They open nothing unless [isStill], while they are being arranged. */
private class Board(
    val month: YearMonth,
    val totals: Totals,
    val rows: List<TransactionRow>,
    val spentBeforeMinor: Long,
    val accounts: List<AccountRow>,
    val worthMinor: Long,
    val categories: List<Category>,
    val coming: List<BillPlan>,
    val free: Free,
    val isStill: Boolean,
    val onFilter: (Filter) -> Unit,
    val open: (String) -> Unit,
    val openTab: (String) -> Unit,
) {
    private fun tap(work: () -> Unit): (() -> Unit)? = work.takeIf { isStill }

    @Composable
    fun Show(tile: Tile) {
        when (tile.card) {
            HomeCard.ACCOUNTS -> Accounts()
            HomeCard.SPENT ->
                if (tile.isWide) Ring() else Small(stringResource(R.string.card_spending), formatMoney(totals.spentMinor), tap { open(Screen.SPENDING) })
            HomeCard.RECENT -> TileCard {
                Title(tile.card)
                if (rows.isEmpty()) Text(stringResource(R.string.no_transactions), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = soft)
                rows.take(RECENT).forEach { TransactionLine(it, isSameDay = false, onClick = tap { open(Screen.edit(it.transaction.id)) }) }
            }
            HomeCard.NET_WORTH -> Small(stringResource(R.string.net_worth), formatMoney(worthMinor), tap { open(Screen.ACCOUNTS) })
            HomeCard.MONEY_IN -> Small(
                stringResource(R.string.received), formatMoney(totals.receivedMinor, sign = "+"),
                tap { onFilter(Filter(type = TransactionType.INCOME)); openTab(Screen.TRANSACTIONS) }, DaftarTheme.semantic.income,
            )
            HomeCard.COMPARE -> {
                val change = percentChange(totals.spentMinor, spentBeforeMinor)
                Small(
                    stringResource(R.string.vs_month, formatMonth(month.minusMonths(1), locale)),
                    change?.let { isolate((if (it > 0) "+" else if (it < 0) "−" else "") + abs(it) + "%") } ?: "–",
                    tap { open(Screen.SPENDING) },
                    when {
                        change == null || change == 0 -> Color.Unspecified
                        change > 0 -> MaterialTheme.colorScheme.error
                        else -> DaftarTheme.semantic.income
                    },
                )
            }
            HomeCard.CASH -> {
                val cash = accounts.cash()
                Small(stringResource(R.string.cash_in_hand), formatMoney(cash?.balanceMinor ?: 0), tap { cash?.let { open(Screen.account(it.account.id)) } })
            }
            HomeCard.TOP_CATEGORIES -> TileCard {
                Title(tile.card)
                val top = spending()
                if (top.isEmpty()) Text(stringResource(R.string.no_transactions), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = soft)
                top.forEach { (category, amount) ->
                    Line(
                        category.name(LocalContext.current.resources), icon = { CategoryIcon(category) }, inset = 16.dp,
                        onClick = tap { onFilter(Filter(categoryId = category.id)); openTab(Screen.TRANSACTIONS) },
                    ) { Money(amount) }
                }
            }
            HomeCard.COMING_UP -> TileCard {
                Title(tile.card, tap { open(Screen.BILLS) })
                if (coming.isEmpty()) Text(stringResource(R.string.no_bills), Modifier.padding(horizontal = 16.dp, vertical = 10.dp), color = soft)
                coming.forEach { BillLine(it, categories, color = soft, onClick = tap { open(Screen.bill(it.bill.id)) }) }
            }
            // Without a salary or a bill it would only repeat the accounts.
            HomeCard.FREE -> if (free.isPayday || free.bills > 0 || !isStill) FreeMoney()
        }
    }

    /** The three categories most was spent on. What has no category has nothing to name it by, so it is left to the rest. */
    private fun spending(): List<Pair<Category, Long>> =
        topSpending(byParent(totals.byCategory, categories).filterKeys { it != null })
            .mapNotNull { (id, amount) -> categories.firstOrNull { it.id == id }?.let { it to amount } }

    @Composable
    private fun FreeMoney() = TileCard(tap { open(Screen.BILLS) }) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val style = MaterialTheme.typography.bodyMedium
            Text(stringResource(if (free.isPayday) R.string.free_until_payday_on else R.string.free_until, formatShortDay(free.until, locale)), style = style, color = soft)
            Money(free.minor, "EGP", if (free.minor < 0) MaterialTheme.colorScheme.error else Color.Unspecified, style = MaterialTheme.typography.headlineMedium)
            Text(
                if (free.bills == 0) stringResource(R.string.no_bills_before)
                else pluralStringResource(R.plurals.after_bills, free.bills, isolate(free.bills.toString()), formatMoney(free.billsMinor)),
                style = style, color = soft,
            )
        }
    }

    /** Two accounts to a row, each in the colour of its kind. One that never reported a balance is only in the full list. */
    @Composable
    private fun Accounts() = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val known = accounts.filter { it.balanceMinor != null }
            .sortedBy { if (it.account.type == AccountType.GOLD) 2 else if (it.account.type == AccountType.CASH) 1 else 0 }
        if (known.isNotEmpty()) Title(HomeCard.ACCOUNTS)
        known.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { AccountTile(it, Modifier.weight(1f), tap { open(Screen.account(it.account.id)) }) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    /** The month as a ring: the three biggest categories in their colours, everything else in grey. */
    @Composable
    private fun Ring() = TileCard(tap { open(Screen.SPENDING) }) {
        Title(HomeCard.SPENT)
        val top = spending()
        val total = totals.spentMinor
        val named = top.map { (category, amount) -> readable(category.color) to amount }
        val rest = DaftarTheme.semantic.rest
        val none = MaterialTheme.colorScheme.surfaceVariant
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp, if (top.isEmpty()) Alignment.CenterHorizontally else Alignment.Start),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(164.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val line = 15.dp.toPx()
                    val square = Size(size.width - line, size.height - line)
                    fun part(color: Color, from: Float, sweep: Float) =
                        drawArc(color, from - 90f, sweep, useCenter = false, topLeft = Offset(line / 2, line / 2), size = square, style = Stroke(line))
                    // Money back can make the parts more than the whole.
                    val whole = maxOf(total, named.sumOf { it.second }).toFloat()
                    if (whole <= 0f) {
                        part(none, 0f, 360f)
                    } else {
                        val gap = if (named.size + (if (whole > named.sumOf { it.second }) 1 else 0) > 1) 2f else 0f
                        var from = 0f
                        named.forEach { (color, amount) ->
                            val sweep = amount / whole * 360f
                            part(color, from, (sweep - gap).coerceAtLeast(0.5f))
                            from += sweep
                        }
                        if (360f - from > gap) part(rest, from, 360f - from - gap)
                    }
                }
                Column(Modifier.padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(formatMonth(month, locale), style = MaterialTheme.typography.bodyMedium, color = soft)
                    val text = formatMoney(total)
                    Text(text, style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (text.length > 10) 20.sp else 25.sp), maxLines = 1)
                }
            }
            if (top.isNotEmpty()) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    top.forEach { (category, _) ->
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(9.dp).background(readable(category.color), CircleShape))
                            Text(category.name(LocalContext.current.resources), style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AccountTile(row: AccountRow, modifier: Modifier, onClick: (() -> Unit)?) {
    val look = row.account.type.look()
    Column(
        modifier.clip(MaterialTheme.shapes.medium).background(look.back)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            row.account.label(LocalContext.current.resources),
            style = MaterialTheme.typography.bodySmall, color = look.ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Money(row.balanceMinor ?: 0, row.account.currency, look.ink, style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, lineHeight = 26.sp))
    }
}

@Composable
private fun TileCard(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surface)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(vertical = 8.dp),
    content = content,
)

/** What a tile shows, over its content. */
@Composable
private fun Title(card: HomeCard, onClick: (() -> Unit)? = null) = Text(
    stringResource(card.title),
    Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(horizontal = 16.dp, vertical = 8.dp),
    style = MaterialTheme.typography.bodyMedium, color = soft,
)

/** One number with its name over it. */
@Composable
private fun Small(label: String, value: String, onClick: (() -> Unit)?, color: Color = Color.Unspecified) = TileCard(onClick) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            value, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold), color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
