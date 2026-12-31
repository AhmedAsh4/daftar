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

    /** Whether a parser reads a stored message, by its id. A message never changes, so each is looked at once. */
    private val isRead = HashMap<Long, Boolean>()

    /** What the lessons of last time came down to, by the id of their message. */
    private var words = emptyMap<Long, IntArray>()

    @Volatile private var isOutdated = false

    /** Runs inside the transaction that records the message, so never twice at once. */
    suspend fun looksLikePayment(text: String): Boolean {
        if (isOutdated) {
            isOutdated = false
            learnedFrom = null
            isRead.clear()
            words = emptyMap()
        }
        val answers = dao.answers()
        if (answers != learnedFrom) {
            classifier.learn(lessons())
            learnedFrom = answers
        }
        return classifier.looksLikePayment(text)
    }

    /** Forgets what it knows about stored messages, because some were not stored after all and their ids will be given again. */
    fun forget() {
        isOutdated = true
    }

    private suspend fun lessons(): List<Classifier.Lesson> {
        val dismissed = dao.answered(isDismissed = true, MOST_READ)
        // A payment a bank did report can be dismissed too, when it never went through. That says nothing about its words.
        val refused = dismissed.filterNot(readByParser(dismissed)::contains).take(MOST_OF_EACH)
        if (refused.isEmpty()) return emptyList()
        // What the user confirmed comes first. Bank messages are far more common and would crowd it out.
        val counted = dao.answered(isDismissed = false, MOST_READ)
        val (parsed, confirmed) = counted.partition(readByParser(counted)::contains)
        val chosen = (confirmed + parsed).take(MOST_OF_EACH)
        val known = words
        val new = (refused + chosen).filter { it !in known }.chunked(AT_ONCE).flatMap { dao.messages(it) }.associate { it.id to classifier.wordsOf(it.text) }
        // Only what is taught now is kept, so that this does not grow.
        words = (refused + chosen).associateWith { known[it] ?: new.getValue(it) }
        return refused.map { Classifier.Lesson(words.getValue(it), false) } + chosen.map { Classifier.Lesson(words.getValue(it), true) }
    }

    /** Which of the messages with these [ids] a parser reads. */
    private suspend fun readByParser(ids: List<Long>): Set<Long> {
        ids.filter { it !in isRead }.chunked(AT_ONCE).forEach { some ->
            dao.messages(some).forEach { isRead[it.id] = readBankMessage(it.text, it.sender, Instant.ofEpochMilli(it.arrivedAt)) != null }
        }
        return ids.filterTo(HashSet()) { isRead[it] == true }
    }

    private companion object {
        const val MOST_READ = 3000
        const val MOST_OF_EACH = 300

        /** SQLite took no more than 999 values once. */
        const val AT_ONCE = 500
    }
}
