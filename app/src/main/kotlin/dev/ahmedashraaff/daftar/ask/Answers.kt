package dev.ahmedashraaff.daftar.ask

import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.DayFinder
import dev.ahmedashraaff.daftar.data.STARTER_CATEGORIES
import dev.ahmedashraaff.daftar.data.Share
import dev.ahmedashraaff.daftar.data.Transaction
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.egpMinor
import dev.ahmedashraaff.daftar.data.isCounted
import dev.ahmedashraaff.daftar.data.totalsOf
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** What Daftar takes a question to mean. It is all that an answer is worked out from. [than] is only there to compare with. */
data class Asked(val kind: Kind, val dates: Dates, val categoryId: Long? = null, val name: String? = null, val than: Dates? = null) {

    /** The same about something else. What the new kind has no use for goes. */
    fun about(kind: Kind, today: LocalDate): Asked = when (kind) {
        Kind.BALANCES -> Asked(kind, dates)
        Kind.BY_CATEGORY -> Asked(kind, dates)
        // All time has nothing before it.
        Kind.COMPARE -> during(if (dates == Dates.ALL_TIME) datesOf(YearMonth.from(today)) else dates).copy(kind = kind)
        Kind.RECEIVED -> copy(kind = kind, categoryId = null, than = null)
        Kind.SPENT, Kind.BIGGEST -> copy(kind = kind, than = null)
    }

    /** The same on other days, compared with those just before them. */
    fun during(dates: Dates) = copy(dates = dates, than = dates.before())
}

/** What [form] asks on [today], or null when it names a day or a category that there is not. */
fun ask(form: Form, categories: List<Category>, today: LocalDate): Asked? {
    val dates = datesOf(form.on ?: "this month", today) ?: return null
    val than = form.than?.let { datesOf(it, today) ?: return null }
    val named = form.category?.let { name -> categories.firstOrNull { it.id == starterId(name) } ?: return null }
    // The model only knows the starter categories. One that the user made comes as a name.
    val own = form.name?.let { name -> categories.firstOrNull { isSameName(name, it.nameEn) || isSameName(name, it.nameAr) } }
    val asked = Asked(form.kind, dates, (own ?: named)?.id, form.name.takeIf { own == null }, than)
    // "November against December" is about December.
    return if (than != null && than.from > dates.from) asked.copy(dates = than, than = dates) else asked
}

private fun starterId(name: String) = STARTER_CATEGORIES.first { it.nameEn == name }.id

sealed interface Answer {
    /** [rows] are what [minor] adds up, newest first, or the biggest payments, biggest first. */
    data class Payments(val minor: Long, val rows: List<TransactionRow>, override val unchecked: Long, override val unpriced: Set<String>) : Answer

    /** [before] ends as many days in as [now] has had. [since] is when the record starts, where that is too late to compare with. */
    data class Compared(
        val now: Dates, val nowMinor: Long, val before: Dates, val beforeMinor: Long, val since: LocalDate?,
        override val unchecked: Long, override val unpriced: Set<String>,
    ) : Answer

    /** Spending by category without its parent, null being none. */
    data class Categories(val minor: Long, val byCategory: Map<Long?, Long>, override val unchecked: Long, override val unpriced: Set<String>) : Answer

    /** [isElsewhere] when there is something on other days. */
    data class Nothing(val isElsewhere: Boolean) : Answer {
        override val unchecked get() = 0L
        override val unpriced get() = emptySet<String>()
    }

    /** Payments nobody has checked yet, which are in no other number. */
    val unchecked: Long

    /** Currencies without a rate, whose payments are in no number either. */
    val unpriced: Set<String>
}

/**
 * Answers from [rows], everything there is. The sums are those of [totalsOf], so they agree with Home, Budgets and
 * Spending about what counts. Balances are not among the payments: the page has those.
 */
fun answer(
    asked: Asked, rows: List<TransactionRow>, shares: List<Share>, categories: List<Category>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(),
): Answer {
    val about = rowsAbout(asked, rows, categories)
    val finder = DayFinder(zone)
    fun dayOf(row: TransactionRow) = finder.dayOf(row.transaction.time)
    fun on(dates: Dates) = about.filter { dayOf(it) in dates }
    fun totals(of: List<TransactionRow>) = totalsOf(of.map { it.transaction }, shares = shares)
    val here = on(asked.dates)
    val nothing = Answer.Nothing(isElsewhere = about.size > here.size)

    if (asked.kind == Kind.RECEIVED) {
        val counted = here.filter { it.transaction.isCounted }
        val waiting = here - counted.toSet()
        if (counted.isEmpty() && waiting.isEmpty()) return nothing
        return Answer.Payments(counted.sum(), counted, waiting.sum(), counted.unpriced())
    }
    if (here.isEmpty() && asked.kind != Kind.COMPARE) return nothing
    val totals = totals(here)
    val counted = here.filter { it.transaction.isCounted }
    val unpriced = totals.foreignSpending.keys
    return when (asked.kind) {
        Kind.COMPARE -> {
            val now = asked.dates
            val before = (asked.than ?: now.before()).asFarAs(now, today)
            val then = on(before)
            if (here.isEmpty() && then.isEmpty()) return nothing
            val old = totals(then)
            val since = rows.minByOrNull { it.transaction.time }?.let(::dayOf)?.takeIf { it > before.from }
            Answer.Compared(
                now, totals.spentMinor, before, old.spentMinor, since,
                totals.uncountedMinor + old.uncountedMinor, unpriced + old.foreignSpending.keys,
            )
        }
        Kind.BY_CATEGORY -> Answer.Categories(totals.spentMinor, totals.byCategory, totals.uncountedMinor, unpriced)
        Kind.BIGGEST -> {
            val biggest = counted.filter { it.transaction.type == TransactionType.EXPENSE }.sortedByDescending { it.transaction.egpMinor() ?: -1 }
            if (biggest.isEmpty() && totals.uncountedMinor == 0L) nothing
            else Answer.Payments(totals.spentMinor, biggest, totals.uncountedMinor, unpriced)
        }
        else -> Answer.Payments(totals.spentMinor, counted, totals.uncountedMinor, unpriced)
    }
}

/** Everything of the right kind, category and name, on any day. */
private fun rowsAbout(asked: Asked, rows: List<TransactionRow>, categories: List<Category>): List<TransactionRow> {
    val family = asked.categoryId?.let { id -> categories.filter { it.id == id || it.parentId == id }.map { it.id } }
    val ofType = rows.filter {
        val type = it.transaction.type
        it.transaction.state != TransactionState.DISMISSED && !it.isRepeat && (family == null || it.transaction.categoryId in family) &&
            if (asked.kind != Kind.RECEIVED) type == TransactionType.EXPENSE || type == TransactionType.REFUND
            // Someone who paid you back sent you money all the same. Without a name it is income, as on Home.
            else type == TransactionType.INCOME || (type == TransactionType.REFUND && asked.name != null)
    }
    val name = asked.name ?: return ofType
    val meant = namesMeant(name, ofType.mapNotNull { it.payee })
    return ofType.filter { it.payee in meant }
}

/** It may be another payment heard about twice, and that one is there already. */
private val TransactionRow.isRepeat get() = transaction.state == TransactionState.NEEDS_CHECK && transaction.duplicateOfId != null

private val TransactionRow.payee get() = transaction.merchant ?: sender

private fun List<TransactionRow>.sum() = sumOf { it.transaction.egpMinor() ?: 0 }

private fun List<TransactionRow>.unpriced() = map(TransactionRow::transaction).filter { it.egpMinor() == null }.mapTo(mutableSetOf(), Transaction::currency)
