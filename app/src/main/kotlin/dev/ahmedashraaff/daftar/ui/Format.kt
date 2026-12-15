package dev.ahmedashraaff.daftar.ui

import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.util.Currency
import java.util.Locale

/** "EGP 1,240.00" in Latin digits, isolated so Arabic text around it cannot reorder it. */
fun formatAmount(amountMinor: Long, currency: String, sign: String = ""): String {
    val digits = Currency.getInstance(currency).defaultFractionDigits
    val number = NumberFormat.getNumberInstance(Locale.US).apply {
        minimumFractionDigits = digits
        maximumFractionDigits = digits
    }.format(BigDecimal.valueOf(amountMinor, digits))
    return "\u2066$sign$currency $number\u2069"
}

fun localDate(epochMillis: Long): LocalDate = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()

/** Dates in the app's language, always with Latin digits. */
fun formatDate(date: LocalDate, locale: Locale): String =
    DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", locale).withDecimalStyle(DecimalStyle.STANDARD).format(date)

/** Keeps a name or number in its own direction inside text of the other direction. */
fun isolate(text: String) = "\u2068$text\u2069"
