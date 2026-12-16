package dev.ahmedashraaff.daftar.ui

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

/** "EGP 1,240.00" in Latin digits, isolated so Arabic text around it cannot reorder it. */
fun formatAmount(amountMinor: Long, currency: String, sign: String = ""): String {
    val digits = digitsOf(currency)
    val number = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(BigDecimal.valueOf(amountMinor, digits))
    val text = if (currency in GOLD) "$number g" else "$currency $number"
    return "\u2066$sign$text\u2069"
}

fun localDate(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()

/** Dates in the app's language, always with Latin digits. */
fun formatDate(date: LocalDate, locale: Locale): String =
    DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", locale).withDecimalStyle(DecimalStyle.STANDARD).format(date)

/** "December 2026" */
fun formatMonth(month: YearMonth, locale: Locale): String =
    DateTimeFormatter.ofPattern("LLLL yyyy", locale).withDecimalStyle(DecimalStyle.STANDARD).format(month)

/** "21:00", from minutes after midnight. */
fun formatTime(minutes: Int): String = isolate("%02d:%02d".format(Locale.US, minutes / 60, minutes % 60))

/** Keeps a name or number in its own direction inside text of the other direction. */
fun isolate(text: String) = "\u2068$text\u2069"
