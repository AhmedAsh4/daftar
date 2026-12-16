package dev.ahmedashraaff.daftar.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.YearMonth

/**
 * Something paid off in equal monthly parts, in pounds. This is only the plan: the payments
 * themselves are recorded when the bank reports them, so nothing here counts as spending.
 */
@Entity(tableName = "installments")
data class Installment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val monthlyMinor: Long,
    /** The first payment, as a day since 1970. Later ones fall on the same day of the month. */
    val firstDay: Long,
    val months: Int,
) {
    private fun day(payment: Int): LocalDate = LocalDate.ofEpochDay(firstDay).plusMonths(payment.toLong())

    /** Payments from [today] on. Earlier ones are taken as paid. */
    fun left(today: LocalDate): List<LocalDate> = (0 until months).map(::day).filter { it >= today }

    fun leftMinor(today: LocalDate): Long = left(today).size * monthlyMinor
}

/** What is still to be paid in the month of [today]. */
fun List<Installment>.dueThisMonth(today: LocalDate): Long =
    sumOf { plan -> plan.left(today).count { YearMonth.from(it) == YearMonth.from(today) } * plan.monthlyMinor }
