package dev.ahmedashraaff.daftar.data

import java.time.Instant
import java.time.ZoneId

/** Where the payments of one of a file's accounts go. */
sealed interface Target {
    /** Kept without an account, so no balance is touched. For a file that never says which account was used. */
    data object None : Target
    data object New : Target
    data object LeaveOut : Target
    data class Existing(val id: Long) : Target
}

/** What the user decides about a file. [isAll] also takes what may be in Daftar already. */
data class ImportChoices(
    val accounts: Map<String, Target>,
    val categories: Map<FileCategory, Long?>,
    val isAll: Boolean = false,
)

/** What tells one payment from another. A file has no better name for it. */
data class PaymentMark(val second: Long, val amountMinor: Long, val currency: String)

val Transaction.mark get() = PaymentMark(Math.floorDiv(time, 1000L), amountMinor, currency)
val FilePayment.mark get() = PaymentMark(Math.floorDiv(time, 1000L), amountMinor, currency)

/** What Daftar recorded by itself: since when, in all and in each account, and every payment it has. */
class OwnRecord(val start: Long?, val startOf: Map<Long, Long>, val marks: List<PaymentMark>)

/**
 * [withMessages] are the transactions a message told about, and [imported] those that came from a file. The record starts
 * with the first message, since one old payment typed in by hand says nothing about the months after it.
 */
fun ownRecord(transactions: List<Transaction>, withMessages: Set<Long>, imported: (Long) -> Boolean): OwnRecord {
    val own = transactions.filter { it.id in withMessages || !imported(it.id) }
    fun List<Transaction>.start() = (filter { it.id in withMessages }.ifEmpty { this }).minOfOrNull { it.time }
    val byAccount = own.flatMap { one -> setOfNotNull(one.accountId, one.otherAccountId).map { it to one } }.groupBy({ it.first }, { it.second })
    // A file from before fees were split has the bank's total.
    val byId = transactions.associateBy { it.id }
    val totals = transactions.mapNotNull { fee -> byId[fee.feeOfId]?.let { it.mark.copy(amountMinor = it.amountMinor + fee.amountMinor) } }
    return OwnRecord(own.start(), byAccount.mapNotNull { (id, all) -> all.start()?.let { id to it } }.toMap(), transactions.map { it.mark } + totals)
}

/** When the payments of [account] stop being taken: at the start of the day Daftar's own record starts. Null takes them all. */
fun PaymentFile.stopOf(account: String?, choices: ImportChoices, own: OwnRecord, zone: ZoneId = ZoneId.systemDefault()): Long? {
    // Daftar's own file has the same seconds as the record it came from, so what is there already is known exactly.
    if (choices.isAll || source == FileSource.DAFTAR) return null
    val start = when (val target = choices.targetOf(account)) {
        Target.New, Target.LeaveOut -> null
        Target.None -> own.start
        // One account for everything also holds what was paid from the others, whatever it is called.
        is Target.Existing -> if (accounts.size > 1) own.startOf[target.id] else own.start
    } ?: return null
    return Instant.ofEpochMilli(start).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
}

fun ImportChoices.targetOf(account: String?): Target = if (account == null) Target.None else accounts[account] ?: Target.None

/** The payments of the file that will be added. */
fun PaymentFile.toAdd(choices: ImportChoices, own: OwnRecord, zone: ZoneId = ZoneId.systemDefault()): List<FilePayment> {
    // A file without a zone only has the time on the clock, which the hour after summer time ends shows twice.
    val marks = this.zone?.let { written -> own.marks.map { it.copy(second = it.second.asWritten(written)) } } ?: own.marks
    val known = marks.groupingBy { it }.eachCount().toMutableMap()
    val stops = (accounts + null).associateWith { stopOf(it, choices, own, zone) }
    return payments.filter { payment ->
        // Each payment Daftar has stands for one in the file, so two equal ones are only left out twice.
        val count = known[payment.mark] ?: 0
        if (count > 0) { known[payment.mark] = count - 1; return@filter false }
        val sides = if (payment.isMove) listOfNotNull(payment.account, payment.otherAccount) else listOf(payment.account)
        val kept = sides.filter { choices.targetOf(it) != Target.LeaveOut }
        val targets = kept.map { choices.targetOf(it) }
        when {
            kept.isEmpty() -> false
            // A move that touches no account of the user, or stays inside one, says nothing.
            payment.isMove && targets.all { it == Target.None } -> false
            payment.isMove && kept.size == 2 && targets[0] is Target.Existing && targets[0] == targets[1] -> false
            else -> kept.all { side -> stops[side].let { it == null || payment.time < it } }
        }
    }
}

/**
 * The file as the phone meant it that wrote it. An older one does not say in which time zone that was, so it is the one in
 * which most of its payments are in Daftar already. When too few are, there is nothing to go by, and it stays as it is.
 */
fun PaymentFile.inItsZone(own: OwnRecord): PaymentFile {
    val readIn = zone ?: return this
    val known = own.marks.toSet().ifEmpty { return this }
    val from = known.minOf { it.second } - A_DAY
    val until = known.maxOf { it.second } + A_DAY
    val shared = payments.filter { it.mark.second in from..until }
    // Some payments from all over the file are enough, and there are hundreds of zones to try.
    val some = shared.filterIndexed { index, _ -> index % (shared.size / ENOUGH + 1) == 0 }
    fun fitting(other: ZoneId) = some.count { it.movedTo(other, readIn).mark in known }
    val here = fitting(readIn)
    if (here == some.size) return this
    val (best, count) = ZoneId.getAvailableZoneIds().map { ZoneId.of(it) }.map { it to fitting(it) }.maxBy { it.second }
    if (count <= here || count * 2 < some.size) return this
    return copy(payments = payments.map { it.movedTo(best, readIn) }.sortedBy { it.time }, zone = best)
}

/** The same time on the clock of another zone. */
private fun FilePayment.movedTo(zone: ZoneId, from: ZoneId) =
    copy(time = Instant.ofEpochMilli(time).atZone(from).toLocalDateTime().atZone(zone).toInstant().toEpochMilli())

private const val A_DAY = 24 * 60 * 60L
private const val ENOUGH = 200

private fun Long.asWritten(zone: ZoneId) = Instant.ofEpochSecond(this).atZone(zone).toLocalDateTime().atZone(zone).toEpochSecond()

val FilePayment.isMove get() = type == TransactionType.TRANSFER || type == TransactionType.CORRECTION

/** How many of [payments] fall in the time Daftar has a record of. */
fun OwnRecord.overlap(payments: List<FilePayment>): Int = if (start == null) 0 else payments.count { it.time >= start }

/** What to begin with: accounts of the same name, and otherwise a new one. */
fun PaymentFile.suggestedAccounts(existing: List<Account>, cashNames: Set<String>): Map<String, Target> = accounts.associateWith { name ->
    val found = existing.firstOrNull { account -> cashNames.any { account.fileName(it).equals(name, ignoreCase = true) } }
    when {
        // Everything in one account says nothing about where the money was.
        source == FileSource.WALLET && accounts.size == 1 -> Target.None
        found != null -> Target.Existing(found.id)
        else -> Target.New
    }
}

/** The category that means the same, or null when the user has none like it. */
fun FileCategory.matchIn(categories: List<Category>): Long? =
    categories.firstOrNull { it.id == starterId }?.id
        ?: categories.firstOrNull { it.nameEn.equals(name, ignoreCase = true) || it.nameAr == name }?.id

/** Where a category goes that has no match. */
fun List<Category>.other(): Long? = firstOrNull { it.id == STARTER_CATEGORIES.last().id }?.id
