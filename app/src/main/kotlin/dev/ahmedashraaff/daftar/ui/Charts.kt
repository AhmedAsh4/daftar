package dev.ahmedashraaff.daftar.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.ahmedashraaff.daftar.ui.theme.DaftarTheme
import dev.ahmedashraaff.daftar.ui.theme.DeepInk
import dev.ahmedashraaff.daftar.ui.theme.MarigoldAmber
import dev.ahmedashraaff.daftar.ui.theme.PureWhite
import dev.ahmedashraaff.daftar.ui.theme.Slate200
import dev.ahmedashraaff.daftar.ui.theme.Slate400
import dev.ahmedashraaff.daftar.ui.theme.Slate500
import dev.ahmedashraaff.daftar.ui.theme.Slate600
import dev.ahmedashraaff.daftar.ui.theme.Slate700
import dev.ahmedashraaff.daftar.ui.theme.WarmIvory
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import kotlin.math.roundToInt

// The shapes behind the Spending page. What the user picked is dark, what it is set against is grey. Amber stays
// for a limit that is nearly spent. In Arabic time runs from right to left, as the calendar and the words do.

/** The other line of a chart, grey but still easy to see on a card. */
val past: Color @Composable get() = if (isDark) Slate500 else Slate400

private val PLOT_HEIGHT = 168.dp

/**
 * What was spent by the end of each day, [now] against [before], on one scale with the [limitMinor]. The line starts on
 * day [from] and stops today. Dragging along it, or a screen reader's volume keys, picks a day to read.
 */
@Composable
fun PaceChart(
    now: List<Long>,
    before: List<Long>,
    limitMinor: Long,
    limitText: String,
    length: Int,
    from: Int,
    picked: Int?,
    name: String,
    answer: String,
    onPick: (Int?) -> Unit,
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val pick by rememberUpdatedState(onPick)
    val current by rememberUpdatedState(picked)
    val ink = MaterialTheme.colorScheme.onSurface
    val grey = past
    val quiet = soft
    val card = MaterialTheme.colorScheme.surface
    val hair = MaterialTheme.colorScheme.outlineVariant
    val top = (maxOf(limitMinor, now.maxOrNull() ?: 0, before.maxOrNull() ?: 0).coerceAtLeast(1) * 1.06f)
    // The part of the plot under an amount, from the bottom.
    fun share(minor: Long) = (minor / top).coerceIn(0f, 1f)

    Column {
        Box(
            Modifier.fillMaxWidth().height(PLOT_HEIGHT)
                .pointerInput(length, isRtl) {
                    detectTapGestures { place -> dayAt(place.x, size.width, length, isRtl).let { pick(if (it == current) null else it) } }
                }
                .pointerInput(length, isRtl) {
                    detectHorizontalDragGestures(onDragStart = { pick(dayAt(it.x, size.width, length, isRtl)) }) { change, _ ->
                        change.consume()
                        pick(dayAt(change.position.x, size.width, length, isRtl))
                    }
                }
                .semantics {
                    contentDescription = name
                    stateDescription = answer
                    progressBarRangeInfo = ProgressBarRangeInfo((picked ?: now.size).toFloat(), 1f..length.toFloat(), length - 2)
                    setProgress { pick(it.roundToInt().coerceIn(1, length)); true }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val foot = size.height - 1.dp.toPx()
                fun spot(day: Int, minor: Long) = Offset(
                    SIDE.toPx() + (day - 1f) / (length - 1) * (size.width - 2 * SIDE.toPx()),
                    foot - share(minor) * (foot - HEAD.toPx()),
                )
                fun line(all: List<Long>, start: Int = 1) = Path().apply {
                    all.forEachIndexed { index, minor ->
                        val (x, y) = spot(index + 1, minor)
                        if (index + 1 == start) moveTo(x, y) else if (index + 1 > start) lineTo(x, y)
                    }
                }
                fun dot(day: Int, all: List<Long>, color: Color, radius: Float) {
                    val place = spot(day, all.getOrNull(day - 1) ?: return)
                    drawCircle(card, radius + 2.dp.toPx(), place)
                    drawCircle(color, radius, place)
                }
                fun pen(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)

                towardsStart(isRtl) {
                    drawLine(hair, Offset(0f, foot), Offset(size.width, foot), 1.dp.toPx())
                    if (before.isNotEmpty()) drawPath(line(before), grey, style = pen(2.dp.toPx()))
                    if (now.size >= from) {
                        val area = line(now, from).apply {
                            lineTo(spot(now.size, 0).x, foot)
                            lineTo(spot(from, 0).x, foot)
                            close()
                        }
                        drawPath(area, ink.copy(alpha = 0.08f))
                    }
                    if (limitMinor > 0) {
                        val y = spot(1, limitMinor).y
                        drawLine(quiet, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx())))
                    }
                    if (now.size >= from) drawPath(line(now, from), ink, style = pen(3.dp.toPx()))
                    if (picked != null) {
                        val x = spot(picked, 0).x
                        drawLine(quiet, Offset(x, 0f), Offset(x, foot), 1.dp.toPx())
                        dot(picked, before, grey, 4.dp.toPx())
                    }
                    dot(picked ?: now.size, now, ink, 5.dp.toPx())
                }
            }
            if (limitMinor > 0) {
                Text(
                    limitText,
                    Modifier.offset(y = HEAD + (PLOT_HEIGHT - HEAD) * (1 - share(limitMinor)) - 19.dp).clearAndSetSemantics {},
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = soft,
                )
            }
        }
        DayTicks(length)
    }
}

/** Kept free at either end of the lines, so the dot on the first or last day is whole. */
private val SIDE = 6.dp

/** Kept free over the highest line, for the name of the limit. */
private val HEAD = 10.dp

/** Draws as if the page were read from left to right, and turns it around where it is not. */
private inline fun DrawScope.towardsStart(isRtl: Boolean, crossinline draw: DrawScope.() -> Unit) = scale(if (isRtl) -1f else 1f, 1f) { draw() }

/** The day of a month of [length] days under a finger at [x], in a chart [width] wide. */
fun dayAt(x: Float, width: Int, length: Int, isRtl: Boolean): Int {
    if (width <= 0) return 1
    val along = (if (isRtl) width - x else x) / width
    return (1 + along * (length - 1)).roundToInt().coerceIn(1, length)
}

@Composable
private fun DayTicks(length: Int) {
    val days = listOf(1, 10, 20, length)
    Layout(
        { days.forEach { Text(it.toString(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = soft) } },
        Modifier.fillMaxWidth().padding(top = 6.dp).clearAndSetSemantics {},
    ) { measurables, constraints ->
        val all = measurables.map { it.measure(Constraints()) }
        val side = SIDE.toPx()
        layout(constraints.maxWidth, all.maxOf { it.height }) {
            all.forEachIndexed { index, text ->
                val x = side + (days[index] - 1f) / (length - 1) * (constraints.maxWidth - 2 * side)
                text.placeRelative((x - text.width / 2).roundToInt().coerceIn(0, constraints.maxWidth - text.width), 0)
            }
        }
    }
}

/** What each line of a [PaceChart] is. */
@Composable
fun ChartKey(color: Color, name: String) = Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(14.dp, 3.dp).background(color, CircleShape))
    Text(name, style = MaterialTheme.typography.bodySmall, color = soft)
}

/** One column: its month, what was spent in it, and a word under it while it is not over. */
class MonthColumn(val month: YearMonth, val minor: Long, val note: String?)

/** Months side by side from the same foot, with their amounts over them. */
@Composable
fun MonthColumns(columns: List<MonthColumn>, picked: YearMonth, onPick: (YearMonth) -> Unit) = Row(Modifier.fillMaxWidth().selectableGroup()) {
    val top = columns.maxOf { it.minor }.coerceAtLeast(1)
    columns.forEach { column ->
        val isPicked = column.month == picked
        val weight = if (isPicked) FontWeight.SemiBold else FontWeight.Normal
        val ink = if (isPicked) MaterialTheme.colorScheme.onSurface else soft
        Column(
            Modifier.weight(1f).clip(MaterialTheme.shapes.small).selectable(isPicked, role = Role.Tab) { onPick(column.month) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.height(156.dp), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    formatRounded(column.minor), Modifier.padding(bottom = 5.dp),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = weight), color = ink, maxLines = 1, softWrap = false,
                )
                val share = column.minor.coerceAtLeast(0).toFloat() / top
                Box(
                    Modifier.width(24.dp).height(if (column.minor > 0) (128.dp * share).coerceAtLeast(3.dp) else 0.dp)
                        .background(if (isPicked) MaterialTheme.colorScheme.primary else DaftarTheme.semantic.rest, RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp)),
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
            Text(
                formatShortMonth(column.month, locale), Modifier.padding(top = 7.dp),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = weight), color = ink, maxLines = 1, softWrap = false,
            )
            if (column.note != null) {
                Text(column.note, style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp, fontWeight = FontWeight.Normal), color = soft, textAlign = TextAlign.Center)
            }
        }
    }
}

/**
 * A month as a calendar, a day darker the more was spent on it. The week starts on Saturday, as it does in Egypt.
 * Days after [today] are faint and cannot be picked. [describe] is what a screen reader says about a day.
 */
@Composable
fun DaysCalendar(
    month: YearMonth,
    today: LocalDate,
    picked: LocalDate?,
    spent: (LocalDate) -> Long,
    describe: @Composable (LocalDate, Long) -> String,
    onPick: (LocalDate?) -> Unit,
) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    val all = (1..month.lengthOfMonth()).map { month.atDay(it) }
    val most = all.maxOf(spent)
    Row(Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        WEEK.forEach {
            Text(
                it.getDisplayName(TextStyle.NARROW_STANDALONE, locale), Modifier.weight(1f),
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal), color = soft, textAlign = TextAlign.Center,
            )
        }
    }
    val places = List(WEEK.indexOf(all[0].dayOfWeek)) { null } + all
    places.chunked(7).forEach { week ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            week.forEach { day ->
                if (day == null) {
                    Spacer(Modifier.weight(1f))
                } else {
                    val amount = spent(day)
                    val shade = shadeOf(amount, most)?.let { shades()[it] }
                    val isLater = day > today
                    val isPicked = day == picked
                    val about = describe(day, amount)
                    Box(
                        Modifier.weight(1f).height(40.dp)
                            .then(if (isPicked) Modifier.border(2.dp, MarigoldAmber, RoundedCornerShape(13.dp)).padding(4.dp) else Modifier)
                            .clip(RoundedCornerShape(if (isPicked) 9.dp else 12.dp))
                            .background(shade?.first ?: Color.Transparent)
                            .clickable(enabled = !isLater, role = Role.Button) { onPick(if (isPicked) null else day) }
                            .semantics { contentDescription = about; selected = isPicked },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            day.dayOfMonth.toString(), Modifier.alpha(if (isLater) 0.45f else 1f).clearAndSetSemantics {},
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (shade != null) FontWeight.SemiBold else FontWeight.Normal),
                            color = shade?.second ?: soft,
                        )
                    }
                }
            }
            repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

private val WEEK = List(7) { DayOfWeek.SATURDAY.plus(it.toLong()) }

/** Which of four shades a day gets, the last for the most, or null for a day that cost nothing. */
fun shadeOf(minor: Long, most: Long): Int? = if (minor <= 0) null else SHADES_FROM.count { minor.toDouble() / most > it }

private val SHADES_FROM = listOf(0.12, 0.3, 0.6)

/** Each shade with the colour a number has on it, from the least to the most. */
@Composable
private fun shades(): List<Pair<Color, Color>> =
    if (isDark) listOf(Slate700 to WarmIvory, Slate500 to PureWhite, Slate400 to DeepInk, WarmIvory to DeepInk)
    else listOf(Slate200 to DeepInk, Slate400 to DeepInk, Slate600 to PureWhite, DeepInk to PureWhite)

/** What the shades of a [DaysCalendar] mean. */
@Composable
fun ShadeKey(less: String, more: String, modifier: Modifier = Modifier) = Row(
    modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically,
) {
    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal)
    Text(less, Modifier.padding(end = 3.dp), style = style, color = soft)
    shades().forEach { (color) -> Box(Modifier.size(14.dp).background(color, RoundedCornerShape(4.dp))) }
    Text(more, Modifier.padding(start = 3.dp), style = style, color = soft)
}

/** A bar as long as [share] of the line, with a mark at [mark] for what it is set against. */
@Composable
fun MarkedBar(share: Float, mark: Float?, color: Color, modifier: Modifier = Modifier) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val ink = MaterialTheme.colorScheme.onSurface
    val card = MaterialTheme.colorScheme.surface
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        towardsStart(isRtl) {
            val thick = 6.dp.toPx()
            drawRoundRect(color, Offset(0f, (size.height - thick) / 2), Size((size.width * share.coerceIn(0f, 1f)).coerceAtLeast(thick), thick), CornerRadius(thick / 2))
            if (mark != null) {
                val width = 2.dp.toPx()
                val x = (size.width * mark.coerceIn(0f, 1f) - width / 2).coerceIn(0f, size.width - width)
                drawRect(card, Offset(x - width, 0f), Size(width * 3, size.height))
                drawRoundRect(ink, Offset(x, 0f), Size(width, size.height), CornerRadius(width / 2))
            }
        }
    }
}
