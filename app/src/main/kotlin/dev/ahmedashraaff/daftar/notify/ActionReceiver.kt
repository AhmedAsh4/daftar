package dev.ahmedashraaff.daftar.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.RemoteInput
import dev.ahmedashraaff.daftar.DaftarApp
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Answers given on a notification, without opening the app. Not exported. */
class ActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as DaftarApp
        val pending = goAsync()
        app.scope.launch {
            try {
                app.answer(intent)
            } catch (e: Exception) {
                Log.e("Daftar", "Could not save an answer: ${e.javaClass.simpleName}")
            } finally {
                pending.finish()
            }
        }
    }

    private suspend fun DaftarApp.answer(intent: Intent) {
        val id = intent.getLongExtra(TRANSACTION, 0)
        when (intent.action) {
            CORRECT -> corrections.confirm(listOf(id))
            NOT_SPENDING -> {
                database.books().row(id).first()?.let(notifications::askNotSpending)
                return
            }
            MOVED -> corrections.makeTransfer(id, toAccountId = null)
            WITHDRAWAL -> corrections.makeWithdrawal(id)
            DID_NOT_HAPPEN -> corrections.dismiss(listOf(id))
            PAID_BACK, INCOME -> {
                corrections.settleReceived(id, isPaidBack = intent.action == PAID_BACK).forEach(notifications::cancelReview)
                checkBudgets()
            }
            BILL_PAID, BILL_NOT_YET -> {
                val billId = intent.getLongExtra(BILL, 0)
                val day = LocalDate.ofEpochDay(intent.getLongExtra(DAY, 0))
                if (intent.action == BILL_PAID) corrections.payBill(billId, day) else corrections.notYet(billId)
                notifications.cancelBill(billId)
                checkBudgets()
                return
            }
            CASH_REPLY -> {
                saveReply(RemoteInput.getResultsFromIntent(intent)?.getCharSequence(Notifications.REPLY)?.toString().orEmpty())
                return
            }
            CASH_NOTHING -> {
                CheckIn.answered(settings)
                notifications.cancelCash()
                return
            }
            CASH_UNDO -> {
                corrections.undo(intent.getLongArrayExtra(TRANSACTIONS)?.toList().orEmpty())
                notifications.cancelCash()
                return
            }
        }
        notifications.cancelReview(id)
    }

    private suspend fun DaftarApp.saveReply(text: String) {
        val items = readCashReply(text) ?: return notifications.cashNotRead(text)
        val ids = saveCash(items)
        notifications.cashSaved(items, ids.toLongArray())
    }

    companion object {
        const val CORRECT = "correct"
        const val NOT_SPENDING = "notSpending"
        const val MOVED = "moved"
        const val WITHDRAWAL = "withdrawal"
        const val DID_NOT_HAPPEN = "didNotHappen"
        const val PAID_BACK = "paidBack"
        const val INCOME = "income"
        const val CASH_REPLY = "cashReply"
        const val CASH_NOTHING = "cashNothing"
        const val CASH_UNDO = "cashUndo"
        const val BILL_PAID = "billPaid"
        const val BILL_NOT_YET = "billNotYet"
        const val TRANSACTION = "transaction"
        const val TRANSACTIONS = "transactions"
        const val BILL = "bill"
        const val DAY = "day"
    }
}

/** Books each item as confirmed cash spending. Returns the new transactions, without bills that were written down already. */
suspend fun DaftarApp.saveCash(items: List<CashItem>): List<Long> {
    val now = System.currentTimeMillis()
    val ids = items.mapNotNull { corrections.addCash(it.amountMinor, it.words, now) }
    CheckIn.answered(settings)
    checkBudgets()
    return ids
}
