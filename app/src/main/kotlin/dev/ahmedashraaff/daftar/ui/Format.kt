package dev.ahmedashraaff.daftar.ui

import android.content.res.Resources
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.GOLD
import dev.ahmedashraaff.daftar.data.digitsOf
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Locale
import kotlin.math.abs

/** "EGP 1,240.00" in Latin digits, isolated so Arabic text around it cannot reorder it. For notifications, which stand alone. */
fun formatAmount(amountMinor: Long, currency: String, sign: String = ""): String {
    val number = writeNumber(amountMinor, currency, isExact = true)
    val text = if (currency in GOLD) "$number g" else "$currency $number"
    return "\u2066$sign$text\u2069"
}

/** "1,240", "1,240.50" or "62 USD": on screen, pounds go without saying, and so do no piasters. */
fun formatMoney(amountMinor: Long, currency: String = "EGP", sign: String = ""): String {
    val number = writeNumber(abs(amountMinor), currency, isExact = false)
    val unit = if (currency == "EGP") "" else if (currency in GOLD) " g" else " $currency"
    return "\u2066${if (amountMinor < 0) "−" else sign}$number$unit\u2069"
}

private fun writeNumber(amountMinor: Long, currency: String, isExact: Boolean): String {
    val digits = digitsOf(currency)
    val amount = BigDecimal.valueOf(amountMinor, digits)
    val isWhole = amount.stripTrailingZeros().scale() <= 0
    return NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = if (isExact || !isWhole) digits else 0
        maximumFractionDigits = digits
    }.format(amount)
}

fun localDate(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()

/** "Today", "Yesterday", "Tomorrow", or a date such as "Sat 26 Dec". Dates have Latin digits in both languages, and a year when they could be mistaken for another. */
fun formatDay(date: LocalDate, locale: Locale, resources: Resources, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> resources.getString(R.string.today)
    today.minusDays(1) -> resources.getString(R.string.yesterday)
    today.plusDays(1) -> resources.getString(R.string.tomorrow)
    else -> formatWeekday(date, locale, today)
}

/** "Sat 26 Dec", also for today and the days next to it, where a word such as "due" comes before it. */
fun formatWeekday(date: LocalDate, locale: Locale, today: LocalDate = LocalDate.now()): String =
    // In December, the first of January needs no year.
    date.write(if (date.year == today.year || (date > today && date < today.plusMonths(MONTHS_AHEAD))) "EEE d MMM" else "EEE d MMM yyyy", locale)

private const val MONTHS_AHEAD = 10L

/** "5 January", for a day still to come. */
fun formatDate(date: LocalDate, locale: Locale, today: LocalDate = LocalDate.now()): String =
    date.write(if (date.year == today.year) "d MMMM" else "d MMMM yyyy", locale)

/** "December", or "December 2025" in another year. */
fun formatMonth(month: YearMonth, locale: Locale, now: YearMonth = YearMonth.now()): String =
    month.atDay(1).write(if (month.year == now.year) "LLLL" else "LLLL yyyy", locale)

/** "Dec", for under a column. Arabic has no short names for months. */
fun formatShortMonth(month: YearMonth, locale: Locale): String = month.atDay(1).write("LLL", locale)

/** "15 Dec". */
fun formatShortDay(date: LocalDate, locale: Locale): String = date.write("d MMM", locale)

/** "1,240", without piasters, where an amount is there to be compared. */
fun formatRounded(amountMinor: Long): String = formatMoney(Math.round(amountMinor / 100.0) * 100)

private fun LocalDate.write(pattern: String, locale: Locale): String =
    DateTimeFormatter.ofPattern(pattern, locale).withDecimalStyle(DecimalStyle.STANDARD).format(this)

/** "21:00", from minutes after midnight. */
fun formatTime(minutes: Int): String = isolate("%02d:%02d".format(Locale.US, minutes / 60, minutes % 60))

/** Keeps a name or number in its own direction inside text of the other direction. */
fun isolate(text: String) = "\u2068$text\u2069"
