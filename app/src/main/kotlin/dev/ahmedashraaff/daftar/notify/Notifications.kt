package dev.ahmedashraaff.daftar.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.net.toUri
import dev.ahmedashraaff.daftar.R
import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.BillPlan
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.OnDay
import dev.ahmedashraaff.daftar.data.TransactionRow
import dev.ahmedashraaff.daftar.data.TransactionState
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.inChosenLanguage
import dev.ahmedashraaff.daftar.ui.MainActivity
import dev.ahmedashraaff.daftar.ui.Screen
import dev.ahmedashraaff.daftar.ui.accountsText
import dev.ahmedashraaff.daftar.ui.formatAmount
import dev.ahmedashraaff.daftar.ui.isolate
import dev.ahmedashraaff.daftar.ui.label
import dev.ahmedashraaff.daftar.ui.name
import dev.ahmedashraaff.daftar.ui.title
import java.time.LocalDate

/** Everything the app says outside its own screens. Amounts and names stay hidden on a locked phone. */
class Notifications(private val app: Context) {

    private val manager = NotificationManagerCompat.from(app)

    /** Strings follow the language chosen in the app, which can change while it runs. */
    private val context get() = app.inChosenLanguage()

    fun createChannels() {
        val context = context
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(TRANSACTIONS, context.getString(R.string.transactions), NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CASH, context.getString(R.string.evening_check_in), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(ALERTS, context.getString(R.string.alerts), NotificationManager.IMPORTANCE_DEFAULT),
            ),
        )
    }

    /**
     * [isAsked] when only the user knows whether the money received was income. [expectedMinor] is what a bill was
     * before, when this payment of it is not the same.
     */
    fun review(row: TransactionRow, isAsked: Boolean = false, expectedMinor: Long? = null) {
        val context = context
        val transaction = row.transaction
        val builder = builder(TRANSACTIONS, row)
            .setContentIntent(open(Screen.edit(transaction.id)))
            .setGroup(TRANSACTIONS)
            .setOnlyAlertOnce(true)
        if (transaction.state == TransactionState.NEEDS_CHECK) {
            builder.setContentText(
                context.getString(if (transaction.duplicateOfId != null) R.string.maybe_same else R.string.looks_like_payment),
            )
            if (transaction.duplicateOfId != null) builder.setContentIntent(open(Screen.REVIEW))
        } else {
            val isSpending = transaction.type == TransactionType.EXPENSE
            builder.setContentText(
                if (expectedMinor != null) context.getString(R.string.was_amount, formatAmount(expectedMinor, transaction.currency))
                else if (isSpending) row.category?.name(context.resources) ?: context.getString(R.string.uncategorised)
                else row.accountsText(context.resources),
            )
            if (isAsked) {
                builder.addAction(0, context.getString(R.string.paying_me_back), act(ActionReceiver.PAID_BACK, transaction.id))
                builder.addAction(0, context.getString(R.string.income), act(ActionReceiver.INCOME, transaction.id))
            } else {
                builder.addAction(0, context.getString(R.string.correct), act(ActionReceiver.CORRECT, transaction.id))
            }
            builder.addAction(0, context.getString(R.string.change), open(Screen.edit(transaction.id)))
            if (isSpending) {
                builder.addAction(0, context.getString(R.string.not_spending), act(ActionReceiver.NOT_SPENDING, transaction.id))
            }
        }
        show(TRANSACTIONS, transaction.id.toInt(), builder)
    }

    /** A bill that Daftar has written down by itself, because nobody else would tell about it. */
    fun billWritten(row: TransactionRow) {
        val context = context
        val id = row.transaction.id
        val builder = builder(TRANSACTIONS, row)
            .setContentText(row.accountsText(context.resources)?.let { context.getString(R.string.written_from, it) } ?: context.getString(R.string.written_down))
            .setSubText(null)
            .setContentIntent(open(Screen.edit(id)))
            .setOnlyAlertOnce(true)
            .addAction(0, context.getString(R.string.correct), act(ActionReceiver.CORRECT, id))
            .addAction(0, context.getString(R.string.change), open(Screen.edit(id)))
            .addAction(0, context.getString(R.string.not_paid), act(ActionReceiver.DID_NOT_HAPPEN, id))
        show(TRANSACTIONS, id.toInt(), builder)
    }

    /** Reminds of a payment of [plan] tomorrow, or asks whether the one due by [today] is paid. */
    fun billDue(plan: BillPlan, category: Category?, account: Account?, today: LocalDate) {
        val context = context
        val bill = plan.bill
        val day = plan.next ?: return
        val name = isolate(bill.label(category, context.resources))
        val amount = formatAmount(bill.amountMinor, bill.currency)
        val isAsked = bill.onDay == OnDay.ASK && day <= today
        val builder = builder(ALERTS)
            .setContentTitle(context.getString(if (isAsked) R.string.did_you_pay else R.string.bill_tomorrow, name, amount))
            .setContentText(account?.let { isolate(it.label(context.resources)) })
            .setContentIntent(open(Screen.bill(bill.id)))
        if (isAsked) {
            builder.addAction(0, context.getString(R.string.paid), act(ActionReceiver.BILL_PAID, bill.id, day))
            builder.addAction(0, context.getString(R.string.not_yet), act(ActionReceiver.BILL_NOT_YET, bill.id, day))
        }
        show(BILL, bill.id.toInt(), builder)
    }

    fun cancelBill(billId: Long) = manager.cancel(BILL, billId.toInt())

    /** Asks what it was instead, in the place of the notification that was answered. */
    fun askNotSpending(row: TransactionRow) {
        val context = context
        val id = row.transaction.id
        val builder = builder(TRANSACTIONS, row)
            .setContentText(context.getString(R.string.what_was_it))
            .setContentIntent(open(Screen.edit(id)))
            .setOnlyAlertOnce(true)
            .addAction(0, context.getString(R.string.moved_between_accounts), act(ActionReceiver.MOVED, id))
            .addAction(0, context.getString(R.string.cash_withdrawal), act(ActionReceiver.WITHDRAWAL, id))
            .addAction(0, context.getString(R.string.did_not_happen), act(ActionReceiver.DID_NOT_HAPPEN, id))
        show(TRANSACTIONS, id.toInt(), builder)
    }

    fun isShown(transactionId: Long) = manager.activeNotifications.any { it.tag == TRANSACTIONS && it.id == transactionId.toInt() }

    fun cancelReview(transactionId: Long) = manager.cancel(TRANSACTIONS, transactionId.toInt())

    fun askAboutCash(cashMinor: Long) {
        val context = context
        val reply = NotificationCompat.Action.Builder(0, context.getString(R.string.answer), replyIntent())
            .addRemoteInput(RemoteInput.Builder(REPLY).setLabel(context.getString(R.string.cash_reply_example)).build())
            .build()
        val builder = builder(CASH)
            .setContentTitle(context.getString(R.string.what_did_you_spend))
            .setContentText(context.getString(R.string.cash_should_be, formatAmount(cashMinor, "EGP")))
            .setContentIntent(open(Screen.cash()))
            .addAction(reply)
            .addAction(0, context.getString(R.string.nothing_today), act(ActionReceiver.CASH_NOTHING))
            .addAction(0, context.getString(R.string.do_not_remember), open(Screen.cash(isCounting = true)))
        show(CASH, 0, builder)
    }

    fun cashSaved(items: List<CashItem>, ids: LongArray) {
        val context = context
        val undo = Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.CASH_UNDO)
            .putExtra(ActionReceiver.TRANSACTIONS, ids)
        val builder = builder(CASH)
            .setContentTitle(context.getString(R.string.saved_amount, formatAmount(items.sumOf { it.amountMinor }, "EGP")))
            .setContentText(items.joinToString("\n") { "${isolate(it.words.orEmpty())} ${formatAmount(it.amountMinor, "EGP")}" })
            .setContentIntent(open(Screen.TRANSACTIONS))
            .setOnlyAlertOnce(true)
            .addAction(0, context.getString(R.string.undo), broadcast(undo))
        show(CASH, 0, builder)
    }

    fun cashNotRead(text: String) {
        val builder = builder(CASH)
            .setContentTitle(context.getString(R.string.could_not_read_reply))
            .setContentText(text)
            .setContentIntent(open(Screen.cash(text = text)))
        show(CASH, 0, builder)
    }

    fun cancelCash() = manager.cancel(CASH, 0)

    fun budgetReached(budgetId: Long, name: String, percent: Int, spentMinor: Long, limitMinor: Long) {
        val context = context
        val builder = builder(ALERTS)
            .setContentTitle(context.getString(if (percent >= 100) R.string.budget_used_up else R.string.budget_almost, isolate(name)))
            .setContentText(
                context.getString(R.string.amount_of_limit, formatAmount(spentMinor, "EGP"), formatAmount(limitMinor, "EGP")),
            )
            .setContentIntent(open(Screen.BUDGETS))
        show("budget", budgetId.toInt(), builder)
    }

    fun accessLost(text: Int) {
        val builder = builder(ALERTS)
            .setContentTitle(context.getString(text))
            .setContentIntent(open(Screen.HOME))
        show("access", text, builder)
    }

    private fun builder(channel: String, row: TransactionRow): NotificationCompat.Builder {
        val context = context
        val transaction = row.transaction
        val amount = formatAmount(transaction.amountMinor, transaction.currency)
        return builder(channel)
            .setContentTitle(context.getString(R.string.amount_and_name, amount, isolate(row.title(context.resources))))
            .setSubText(row.accountsText(context.resources))
            .setWhen(transaction.time)
            .setShowWhen(true)
    }

    private fun builder(channel: String) = NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setColor(app.getColor(R.color.marigold_amber))
        .setAutoCancel(true)
        // A version without amounts would not do: many phones show the full one on the lock screen anyway.
        .setVisibility(NotificationCompat.VISIBILITY_SECRET)

    @SuppressLint("MissingPermission") // Checked here; lint does not see through the version test.
    private fun show(tag: String, id: Int, builder: NotificationCompat.Builder) {
        val isAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (isAllowed) manager.notify(tag, id, builder.build())
    }

    private fun open(route: String): PendingIntent = PendingIntent.getActivity(
        app, 0,
        Intent(app, MainActivity::class.java).putExtra(MainActivity.ROUTE, route).setData("daftar:$route".toUri())
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun act(action: String, transactionId: Long = 0): PendingIntent = broadcast(
        // The address keeps one transaction's buttons apart from another's.
        Intent(app, ActionReceiver::class.java).setAction(action).setData("daftar:$transactionId".toUri())
            .putExtra(ActionReceiver.TRANSACTION, transactionId),
    )

    private fun act(action: String, billId: Long, day: LocalDate): PendingIntent = broadcast(
        Intent(app, ActionReceiver::class.java).setAction(action).setData("daftar:bill/$billId".toUri())
            .putExtra(ActionReceiver.BILL, billId).putExtra(ActionReceiver.DAY, day.toEpochDay()),
    )

    private fun broadcast(intent: Intent) =
        PendingIntent.getBroadcast(app, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Android writes the typed answer into this one, so it cannot be immutable. */
    private fun replyIntent(): PendingIntent = PendingIntent.getBroadcast(
        app, 0, Intent(app, ActionReceiver::class.java).setAction(ActionReceiver.CASH_REPLY),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0,
    )

    companion object {
        const val REPLY = "reply"
        private const val TRANSACTIONS = "transactions"
        private const val CASH = "cash"
        private const val ALERTS = "alerts"
        private const val BILL = "bill"
    }
}
