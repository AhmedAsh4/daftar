package dev.ahmedashraaff.daftar.online

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import dev.ahmedashraaff.daftar.DaftarApp
import dev.ahmedashraaff.daftar.data.CurrencyRate
import dev.ahmedashraaff.daftar.data.GOLD
import dev.ahmedashraaff.daftar.data.RATE_DIGITS
import dev.ahmedashraaff.daftar.ui.CURRENCIES
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.IOException
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.time.Duration

/** Brings the exchange rates and the price of gold up to date. */
class RateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {

    override suspend fun doWork(): Result {
        val rates = try {
            readRates(withContext(Dispatchers.IO) { fetchRates() })
        } catch (e: IOException) {
            Log.w("Daftar", "Could not fetch the rates: ${e.javaClass.simpleName}")
            return Result.retry()
        }
        val app = applicationContext as DaftarApp
        val known = app.database.books().rates().first().associateBy { it.currency }
        rates.filter { (currency, rate) -> isBelievable(rate, known[currency], System.currentTimeMillis()) }
            .forEach { (currency, rate) -> app.corrections.setRate(currency, rate) }
        return Result.success()
    }

    companion object {
        fun runDaily(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "rates",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<RateWorker>(Duration.ofDays(1))
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build(),
            )
        }
    }
}

/** Past payments keep the rate they got, so a mistake in the file must not reach them. No currency doubles within a month. */
fun isBelievable(rate: Long, known: CurrencyRate?, now: Long): Boolean =
    known == null || now - known.setAt > Duration.ofDays(30).toMillis() || rate in known.egpRateMicros / 2..known.egpRateMicros * 2

/** Millionths of a pound for one unit of each currency, and for a gram of gold of each purity. [published] says how much one pound buys. */
fun readRates(published: String): Map<String, Long> {
    fun egpFor(code: String): BigDecimal? =
        Regex(""""$code"\s*:\s*([0-9.]+(?:[eE][+-]?[0-9]+)?)""").find(published)?.groupValues?.get(1)?.toBigDecimalOrNull()
            ?.takeIf { it > BigDecimal.ZERO }?.let { BigDecimal.ONE.divide(it, MathContext.DECIMAL64) }

    val gram = egpFor("xau")?.divide(GRAMS_IN_OUNCE, MathContext.DECIMAL64)
    val gold = GOLD.mapValues { (_, karat) -> gram?.multiply(BigDecimal(karat))?.divide(BigDecimal(24), MathContext.DECIMAL64) }
    return ((CURRENCIES - "EGP").associateWith { egpFor(it.lowercase()) } + gold)
        .mapNotNull { (currency, rate) ->
            rate?.takeIf { it < MOST }?.movePointRight(RATE_DIGITS)?.setScale(0, RoundingMode.HALF_UP)?.toLong()
                ?.takeIf { it > 0 }?.let { currency to it }
        }.toMap()
}

private val GRAMS_IN_OUNCE = BigDecimal("31.1034768")

/** More pounds than that for one dollar or gram is a mistake in the file. */
private val MOST = BigDecimal(100_000)
