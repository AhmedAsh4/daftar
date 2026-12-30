package dev.ahmedashraaff.daftar.data

import androidx.room.withTransaction
import dev.ahmedashraaff.daftar.Settings

/**
 * One import, kept so that it can be taken back. All of it is saved in one go, so its transactions have the ids from
 * [firstId] to [lastId] and nothing else does: ids are never used twice.
 */
data class Import(val firstId: Long, val lastId: Long, val count: Int, val at: Long, val source: FileSource, val accountIds: List<Long>) {

    operator fun contains(id: Long) = id in firstId..lastId

    fun write() = "$firstId $lastId $count $at $source ${accountIds.joinToString(",")}".trim()

    companion object {
        fun read(text: String): Import? = runCatching {
            val parts = text.split(" ")
            Import(
                parts[0].toLong(), parts[1].toLong(), parts[2].toInt(), parts[3].toLong(), FileSource.valueOf(parts[4]),
                parts.getOrNull(5)?.split(",")?.map { it.toLong() }.orEmpty(),
            )
        }.getOrNull()
    }
}

/** Adds the payments of a file, and takes them back. */
class Imports(private val database: DaftarDatabase, private val settings: Settings) {

    private val dao = database.ledger()

    /** Newest first. */
    val all: List<Import> get() = settings.imports.mapNotNull(Import::read).sortedByDescending { it.at }

    /** Whether transaction [id] came from a file. */
    operator fun contains(id: Long) = all.any { id in it }

    suspend fun ownRecord(): OwnRecord = database.withTransaction {
        val imports = all
        ownRecord(dao.transactions(), dao.idsWithMessages().toSet()) { id -> imports.any { id in it } }
    }

    /** Null when nothing in [file] is new. */
    suspend fun add(file: PaymentFile, choices: ImportChoices): Import? {
        val import = database.withTransaction {
            val payments = file.toAdd(choices, ownRecord()).ifEmpty { return@withTransaction null }
            val now = System.currentTimeMillis()
            val made = file.accounts.filter { choices.targetOf(it) == Target.New && payments.any { payment -> it == payment.account || it == payment.otherAccount } }
                .associateWith { dao.insert(newAccount(it, payments, now)) }
            fun idOf(name: String?): Long? = when (val target = choices.targetOf(name)) {
                is Target.Existing -> target.id
                Target.New -> made[name]
                Target.None, Target.LeaveOut -> null
            }
            val ids = payments.map { payment ->
                val account = idOf(payment.account)
                val other = idOf(payment.otherAccount).takeIf { payment.isMove }
                dao.insert(
                    Transaction(
                        accountId = account, otherAccountId = other,
                        amountMinor = payment.amountMinor, currency = payment.currency,
                        egpRateMicros = if (payment.currency == "EGP") dao.rateOfAccount(account, other) else payment.egpRateMicros ?: dao.rate(payment.currency),
                        type = payment.type, merchant = payment.merchant,
                        categoryId = payment.category?.let { choices.categories[it] }.takeIf { payment.type == TransactionType.EXPENSE || payment.type == TransactionType.REFUND },
                        time = payment.time, state = TransactionState.CONFIRMED,
                    ),
                )
            }
            Import(ids.first(), ids.last(), ids.size, now, file.source, made.values.toList())
        } ?: return null
        settings.imports += import.write()
        return import
    }

    /** Takes back everything [import] added. A payment that a bank message has joined since then stays. */
    suspend fun remove(import: Import) {
        database.withTransaction {
            dao.keepBillsPaid(import.firstId, import.lastId)
            dao.deleteWithoutMessages(import.firstId, import.lastId)
            import.accountIds.forEach { id -> if (!dao.isUsed(id)) dao.account(id)?.let { dao.delete(it) } }
        }
        settings.imports -= import.write()
    }

    /** Holds what its payments add up to, from now on. */
    private suspend fun newAccount(name: String, payments: List<FilePayment>, now: Long): Account {
        val its = payments.filter { it.account == name || it.otherAccount == name }
        val currency = its.groupingBy { it.currency }.eachCount().maxBy { it.value }.key
        val rate = dao.rate(currency)
        val balance = its.sumOf {
            val isIn = it.otherAccount == name || it.type == TransactionType.INCOME || it.type == TransactionType.REFUND
            val amountMinor = convert(it.amountMinor, it.currency, it.egpRateMicros ?: dao.rate(it.currency), currency, rate) ?: 0
            if (isIn) amountMinor else -amountMinor
        }
        return Account(name = name, type = AccountType.BANK, currency = currency, openingBalanceMinor = balance, openingAt = now)
    }
}
