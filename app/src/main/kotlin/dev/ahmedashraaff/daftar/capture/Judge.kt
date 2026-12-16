package dev.ahmedashraaff.daftar.capture

import dev.ahmedashraaff.daftar.data.LedgerDao
import dev.ahmedashraaff.daftar.data.Message
import dev.ahmedashraaff.daftar.parsers.readBankMessage
import java.time.Instant

/**
 * Decides about messages no parser could read, with a [classifier] that learns from what the user has answered.
 * The answers are the ledger itself, so there is nothing else to store, back up or undo.
 */
class Judge(private val dao: LedgerDao, private val classifier: Classifier) {

    private var learnedFrom: String? = null

    /** Runs inside the transaction that records the message, so never twice at once. */
    suspend fun looksLikePayment(text: String): Boolean {
        val answers = dao.answers()
        if (answers != learnedFrom) {
            classifier.learnFrom(lessons())
            learnedFrom = answers
        }
        return classifier.looksLikePayment(text)
    }

    private suspend fun lessons(): List<Pair<String, Boolean>> {
        // A payment a bank did report can be dismissed too, when it never went through. That says nothing about its words.
        val refused = dao.answered(isDismissed = true, MOST_READ).filterNot { it.isReadByParser }.take(MOST_OF_EACH)
        if (refused.isEmpty()) return emptyList()
        // What the user confirmed comes first. Bank messages are far more common and would crowd it out.
        val (parsed, confirmed) = dao.answered(isDismissed = false, MOST_READ).partition { it.isReadByParser }
        return refused.map { it.text to false } + (confirmed + parsed).take(MOST_OF_EACH).map { it.text to true }
    }

    private val Message.isReadByParser get() = readBankMessage(text, sender, Instant.ofEpochMilli(arrivedAt)) != null

    private companion object {
        const val MOST_READ = 3000
        const val MOST_OF_EACH = 300
    }
}
