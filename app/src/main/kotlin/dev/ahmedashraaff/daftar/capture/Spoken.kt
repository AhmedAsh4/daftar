package dev.ahmedashraaff.daftar.capture

import dev.ahmedashraaff.daftar.data.Account
import dev.ahmedashraaff.daftar.data.AccountType
import dev.ahmedashraaff.daftar.data.Category
import dev.ahmedashraaff.daftar.data.TransactionType
import dev.ahmedashraaff.daftar.data.digitsOf
import dev.ahmedashraaff.daftar.data.starterCategoryId
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month

/**
 * What someone said about one transaction, for the form to show before they save it.
 * Each field is null when it was not said, so the form keeps what it had.
 */
data class Spoken(
    val amountMinor: Long? = null,
    /** Only when a currency was named with the amount. */
    val currency: String? = null,
    val type: TransactionType? = null,
    val accountId: Long? = null,
    /** Where a transfer went. */
    val otherAccountId: Long? = null,
    val merchant: String? = null,
    val categoryId: Long? = null,
    val date: LocalDate? = null,
)

/**
 * Reads a sentence such as "spent 250 EGP on groceries at TEST MARKET yesterday from my card" or
 * "دفعت 50 جنيه كاش للتاكسي". Plain rules, in Egyptian Arabic, English and a mix of the two.
 * The user sees every field before saving, so a field is filled when the words point to it and left alone otherwise.
 */
fun readSpoken(said: String, accounts: List<Account>, categories: List<Category>, today: LocalDate): Spoken =
    readSpoken(wordsOf(said), accounts, categories, today)

/**
 * Reads several payments said in one go, such as "lunch 120, taxi 40 and coffee 35". Each has one amount, and what has
 * none is left out. A day or an account said before the first amount is about every one that names no other.
 */
fun readAllSpoken(said: String, accounts: List<Account>, categories: List<Category>, today: LocalDate): List<Spoken> {
    val tokens = withSmallAmounts(wordsOf(said))
    val (amounts, parts) = splitAtPayments(tokens, accounts, today)
    val first = readSpoken(tokens.take(amounts.firstOrNull() ?: 0), accounts, categories, today)
    return parts.map { readSpoken(it, accounts, categories, today) }.mapIndexed { index, one ->
        val isMove = one.type == TransactionType.TRANSFER || first.type == TransactionType.TRANSFER
        when {
            index == 0 -> one
            else -> one.copy(
                date = one.date ?: first.date,
                accountId = one.accountId ?: first.accountId.takeUnless { isMove },
                // "received 500 from one and 300 from another", but not "received my salary and lunch 120".
                type = one.type ?: first.type.takeIf { it == TransactionType.INCOME && one.accountId == null && parts[index].any { word -> word.key in SOURCE } },
            )
        }
    }.filter { it.amountMinor != null }
}

private fun wordsOf(said: String) = joinNumberWords(corrected(tokenize(said)))

private fun readSpoken(tokens: List<Token>, accounts: List<Account>, categories: List<Category>, today: LocalDate): Spoken {
    val used = BooleanArray(tokens.size)
    val date = readDate(tokens, used, today)
    val isTransfer = tokens.any { it.isAny(TRANSFER) }
    // With two banks, "the bank" could be either. That only matters when money moved: then one side is left to fill in.
    val mentions = readAccounts(tokens, used, accounts.filter { it.type != AccountType.GOLD }).filter { it.accountId != null || isTransfer }
    val (amount, currency) = readAmount(tokens, used)
    val cash = accounts.firstOrNull { it.type == AccountType.CASH }?.id

    var accountId = mentions.firstNotNullOfOrNull { it.accountId }
    var otherId: Long? = null
    val distinct = mentions.distinctBy { it.accountId }
    val type = when {
        tokens.any { it.isAny(WITHDRAW) } && cash != null -> {
            accountId = distinct.firstNotNullOfOrNull { mention -> mention.accountId.takeIf { it != cash } }
            otherId = cash
            TransactionType.TRANSFER
        }
        distinct.size >= 2 && (isTransfer || distinct.any { it.role != Role.NONE }) -> {
            val from = distinct.firstOrNull { it.role == Role.FROM } ?: distinct.first { it.role != Role.TO }
            accountId = from.accountId
            otherId = (distinct.firstOrNull { it.role == Role.TO && it !== from } ?: distinct.first { it !== from }).accountId
            TransactionType.TRANSFER
        }
        distinct.size == 1 && distinct[0].role == Role.TO && isTransfer -> {
            accountId = null
            otherId = distinct[0].accountId
            TransactionType.TRANSFER
        }
        tokens.any { it.isAny(REFUND) } -> TransactionType.REFUND
        tokens.any { it.isAny(INCOME) } || tokens.anyPhrase(INCOME_PHRASES) -> TransactionType.INCOME
        tokens.any { it.isAny(EXPENSE) } -> TransactionType.EXPENSE
        else -> null
    }

    val merchant = if (type == TransactionType.TRANSFER) null else readMerchant(tokens, used, categories, type)
    val categoryId = if (type == null || type == TransactionType.EXPENSE || type == TransactionType.REFUND) {
        readCategory(tokens, used, merchant, categories)
    } else {
        null
    }
    val minor = amount?.let { value ->
        runCatching { value.movePointRight(digitsOf(currency ?: "EGP")).setScale(0, RoundingMode.HALF_UP).longValueExact() }
            .getOrNull()?.takeIf { it > 0 }
    }
    return Spoken(minor, currency, type, accountId, otherId, merchant, categoryId, date)
}

/** A word as said, and [key], the same word in one spelling: lower case, Latin digits, no hamza or vowel marks. */
private class Token(val text: String, val key: String, val endsClause: Boolean, val number: BigDecimal? = null) {
    /** [key], and the same without the "و", "ب", "ل" or "ال" that Arabic joins to the front of a word. */
    val forms: Set<String> = formsOf(key)

    fun isAny(words: Set<String>) = forms.any { it in words }
}

private enum class Role { NONE, FROM, TO }

/** [accountId] is null when a kind of account was said that there are several of, or none. */
private class Mention(val accountId: Long?, val role: Role)

// Several payments in one go.

/** "bread five and milk thirty": a small number is an amount where nothing that there could be five of comes after it. */
private fun withSmallAmounts(tokens: List<Token>): List<Token> = tokens.mapIndexed { index, token ->
    val value = NUMBER_WORDS[token.key]?.takeIf { it in 1..9 && token.number == null && token.key !in AMBIGUOUS }
    val isLast = token.endsClause || tokens.getOrNull(index + 1)?.isJoiner() != false
    if (value != null && isLast && isNamed(tokens, index)) Token(token.text, value.toString(), token.endsClause, BigDecimal(value)) else token
}

/** Whether what a number is about was said right before it. */
private fun isNamed(tokens: List<Token>, index: Int): Boolean {
    val before = tokens.getOrNull(index - 1) ?: return false
    return !before.endsClause && before.number == null && !isStop(before) && !before.isAny(JOINERS)
}

/** Where the amounts are in [tokens], and the words about each. */
private fun splitAtPayments(tokens: List<Token>, accounts: List<Account>, today: LocalDate): Pair<List<Int>, List<List<Token>>> {
    val used = BooleanArray(tokens.size)
    // One day at a time, until there is none left.
    while (readDate(tokens, used, today) != null) Unit
    val isDay = used.copyOf()
    readAccounts(tokens, used, accounts.filter { it.type != AccountType.GOLD })
    val amounts = tokens.indices.filter { isPrice(tokens, used, it) }
    var start = 0
    val cuts = amounts.zipWithNext { amount, next -> endOf(tokens, used, isDay, start, amount, next).also { start = it } }
    val parts = (listOf(0) + cuts + tokens.size).zipWithNext { from, until ->
        tokens.subList(from, until).let { if (from == 0) it else it.withoutJoiner() }
    }
    return amounts to parts
}

/** Not a day, an account's digits, piasters after the pounds, or how many there were: "2 coffees 90", "lunch 80 for 2 people". */
private fun isPrice(tokens: List<Token>, used: BooleanArray, index: Int): Boolean {
    val token = tokens[index]
    val value = token.number?.takeIf { !used[index] && it.signum() > 0 } ?: return false
    val next = tokens.getOrNull(index + 1)
    if (tokens.getOrNull(index - 1)?.key in NOT_AMOUNT || next?.isAny(NOT_MONEY) == true) return false
    if (currencyNear(tokens, used, index) != null || value >= BigDecimal.TEN || isNamed(tokens, index)) return true
    // "8 on the metro", or "120 lunch and 8 metro" with no other amount for it.
    if (next?.key in MORE_WORDS || next?.key?.startsWith("لل") == true) return true
    val isNext = index > 0 && (tokens[index - 1].endsClause || tokens[index - 1].isJoiner())
    val clauseEnd = (index until tokens.size).firstOrNull { tokens[it].endsClause } ?: tokens.lastIndex
    return isNext && (index + 1..clauseEnd).none { tokens[it].number != null && !used[it] }
}

/** Where the payment of [amount], which starts at [start], ends and the one of the [next] amount begins. */
private fun endOf(tokens: List<Token>, used: BooleanArray, isDay: BooleanArray, start: Int, amount: Int, next: Int): Int {
    val between = amount + 1 until next
    val ends = (amount until next).filter { tokens[it].endsClause }
    // "lunch 120" or "120 for lunch": where the name of this one is tells where the next one's is.
    val isNameFirst = (start until amount).any { !used[it] && !isStop(tokens[it]) && !tokens[it].isAny(JOINERS) }
    if (ends.isNotEmpty()) return (if (isNameFirst) ends.first() else ends.last()) + 1
    between.lastOrNull { tokens[it].isAny(DOING) }?.let { return it }
    val joiner = between.lastOrNull { tokens[it].isJoiner() }
    if (!isNameFirst) {
        if (joiner != null) return joiner
        var end = next
        while (end - 1 > amount && (tokens[end - 1].key in BEFORE_AMOUNT || tokens[end - 1].isAny(CURRENCY_WORDS.keys))) end--
        return end
    }
    // After "lunch 120" the next name begins, unless more is said of this one: "from my card", "at TEST SHOP".
    var end = amount + 1
    val hasDay = (start until amount).any { isDay[it] }
    while (end < next) {
        if (isDay[end] && hasDay) break
        else if (used[end]) end++
        else if (tokens[end].key in MORE_WORDS) {
            if (joiner != null) return joiner
            end++
            while (end < next && tokens[end].key in FILLER) end++
            if (end < next) end++
        } else break
    }
    return end
}

private fun Token.isJoiner() = isAny(JOINERS) || isJoined()

/** "وتاكسي", but not "وقود". */
private fun Token.isJoined() = key.length > 3 && key.startsWith("و") && number == null && key !in OWN_WAW

/** Without the "and" it was joined to the one before with. */
private fun List<Token>.withoutJoiner(): List<Token> {
    val rest = dropWhile { it.isAny(JOINERS) }
    val first = rest.firstOrNull()?.takeIf { it.isJoined() && it.text.startsWith("و") } ?: return rest
    return listOf(Token(first.text.drop(1), first.key.drop(1), first.endsClause)) + rest.drop(1)
}

// Reading the sentence into words.

private fun tokenize(said: String): List<Token> {
    val tokens = mutableListOf<Token>()
    said.split(SPACE).filter { it.isNotEmpty() }.forEach { piece ->
        val word = piece.trim(*EDGE_MARKS)
        val ends = piece.last() in CLAUSE_ENDS
        if (word.isEmpty()) {
            if (ends && tokens.isNotEmpty()) tokens[tokens.lastIndex] = tokens.last().ending()
            return@forEach
        }
        val parts = splitWord(word)
        parts.forEachIndexed { index, part ->
            tokens += Token(part, keyOf(part), ends && index == parts.lastIndex, numberIn(part))
        }
    }
    return tokens
}

/** "للtaxi", "$20", "50ج", "egp250" and "و40" are two words each. */
private fun splitWord(word: String): List<String> {
    if (word.length > 1 && word[0] == 'و' && (word[1].isDigit() || word[1] in "$€£")) return listOf("و") + splitWord(word.drop(1))
    JOINED_PREFIX.matchEntire(word)?.let { return listOf(it.groupValues[1]) + splitWord(it.groupValues[2]) }
    SYMBOL_FIRST.matchEntire(word)?.let { return listOf(it.groupValues[1], it.groupValues[2]) }
    SYMBOL_LAST.matchEntire(word)?.let { return listOf(it.groupValues[1], it.groupValues[2]) }
    NUMBER_THEN_WORD.matchEntire(word)?.let { match ->
        val (number, letters) = match.destructured
        if (keyOf(letters) in CURRENCY_WORDS) return listOf(number, letters)
    }
    WORD_THEN_NUMBER.matchEntire(word)?.let { match ->
        val (letters, number) = match.destructured
        if (keyOf(letters) in CURRENCY_WORDS) return listOf(letters, number)
    }
    return listOf(word)
}

/** The first word is what was done, so there a word that only sounds like it is the verb the speech model missed. */
private fun corrected(tokens: List<Token>): List<Token> {
    val first = tokens.firstOrNull() ?: return tokens
    val verb = MISHEARD_VERBS[first.key] ?: return tokens
    return listOf(Token(verb, keyOf(verb), first.endsClause)) + tokens.drop(1)
}

private fun Token.ending() = Token(text, key, true, number)

/** One spelling for the many ways a word can be written. */
fun keyOf(word: String): String {
    val plain = Normalizer.normalize(latinDigits(word), Normalizer.Form.NFD).replace(MARKS, "")
    return plain.lowercase().replace('ة', 'ه').replace('ى', 'ي').replace("ـ", "")
}

private fun formsOf(key: String): Set<String> {
    val forms = mutableSetOf(key)
    var word = key
    if (word.length > 3 && word.startsWith("و")) {
        word = word.drop(1)
        forms += word
    }
    PROCLITICS.forEach { prefix ->
        if (word.startsWith(prefix) && word.length - prefix.length >= 2) forms += word.drop(prefix.length)
    }
    // "للأهلي" is "ل" and "الأهلي", which is written without its first letter then.
    if (word.startsWith("لل") && word.length > 3) forms += "ال" + word.drop(2)
    return forms
}

private fun numberIn(text: String): BigDecimal? {
    val plain = latinDigits(text).replace('٫', '.').replace("٬", ",").lowercase()
    val thousands = plain.endsWith("k")
    val digits = plain.removeSuffix("k")
    if (!SPOKEN_NUMBER.matches(digits)) return null
    if (',' in digits && !GROUPED.matches(digits)) return null
    val value = digits.replace(",", "").toBigDecimalOrNull() ?: return null
    return if (thousands) value.multiply(BigDecimal(1000)) else value
}

/** "two hundred and fifty", "ميتين وخمسين" or "5 آلاف" become one number. */
private fun joinNumberWords(tokens: List<Token>): List<Token> {
    val out = mutableListOf<Token>()
    var i = 0
    while (i < tokens.size) {
        val end = numberRun(tokens, i)
        if (end == null) {
            out += tokens[i]
            i++
            continue
        }
        val run = tokens.subList(i, end)
        val value = valueOf(run)
        val next = tokens.getOrNull(end)
        // "one coffee" and "ست" (a woman) are not amounts, but "one pound" and "ست تلاف" are.
        val isSure = run.size > 1 || next?.isAny(CURRENCY_WORDS.keys) == true || next?.isAny(TIME_UNITS) == true ||
            value != null && value >= 10 && run[0].key !in AMBIGUOUS
        if (value != null && isSure) {
            out += Token(run.joinToString(" ") { it.text }, value.toString(), run.last().endsClause, BigDecimal(value))
        } else {
            out += run
        }
        i = end
    }
    return out
}

/** Where a spoken number that starts at [start] ends, or null when none starts there. */
private fun numberRun(tokens: List<Token>, start: Int): Int? {
    val first = tokens[start]
    val isScaleNext = !first.endsClause && tokens.getOrNull(start + 1)?.let { isScale(it.key) } == true
    val starts = when {
        first.number != null -> isScaleNext && first.number.scale() <= 0
        first.key == "a" -> isScaleNext
        // The "and" of a new amount: "مية غدا وخمسين تاكسي".
        else -> isNumberWord(first.key) || first.key.startsWith("و") && isNumberWord(first.key.drop(1))
    }
    if (!starts) return null
    var end = start + 1
    while (end < tokens.size && !tokens[end - 1].endsClause) {
        val token = tokens[end]
        val after = tokens.getOrNull(end + 1)
        end = when {
            isNumberWord(token.key) -> end + 1
            token.key.length > 1 && token.key.startsWith("و") && isNumberWord(token.key.drop(1)) -> end + 1
            (token.key == "and" || token.key == "و") && after != null && isNumberWord(after.key) -> end + 2
            else -> break
        }
    }
    return end
}

private fun isScale(key: String) = key in HUNDREDS || key in THOUSANDS || key in MILLIONS || key == "الفين"

private fun isNumberWord(key: String) = key in NUMBER_WORDS || isScale(key)

private fun valueOf(run: List<Token>): Long? {
    var total = 0L
    var current = 0L
    run.forEach { token ->
        val key = if (token.key.length > 1 && token.key.startsWith("و") && token.key !in NUMBER_WORDS) token.key.drop(1) else token.key
        when {
            token.number != null -> current += token.number.toLong()
            key == "a" -> current += 1
            key == "and" || key == "و" -> Unit
            key == "الفين" -> { total += 2000; current = 0 }
            key in HUNDREDS -> current = if (current in 1..99) current * 100 else current + 100
            key in THOUSANDS -> { total += (if (current == 0L) 1 else current) * 1000; current = 0 }
            key in MILLIONS -> { total += (if (current == 0L) 1 else current) * 1_000_000; current = 0 }
            else -> current += NUMBER_WORDS[key] ?: return null
        }
    }
    return total + current
}

// The day.

private fun readDate(tokens: List<Token>, used: BooleanArray, today: LocalDate): LocalDate? {
    var date: LocalDate? = null
    fun take(from: Int, until: Int, day: LocalDate?) {
        if (day == null || date != null) return
        (from until until).forEach { used[it] = true }
        date = day
    }
    for (i in tokens.indices) {
        if (used[i]) continue
        val token = tokens[i]
        val next = tokens.getOrNull(i + 1)
        val afterNext = tokens.getOrNull(i + 2)
        when {
            token.key == "day" && next?.key == "before" && afterNext?.key == "yesterday" -> take(i, i + 3, today.minusDays(2))
            token.key == "اول" && next?.isAny(YESTERDAY) == true -> take(i, i + 2, today.minusDays(2))
            token.isAny(YESTERDAY) -> take(i, i + 1, today.minusDays(1))
            token.isAny(TODAY) -> take(i, i + 1, today)
            token.key == "this" && next?.key in setOf("morning", "afternoon", "evening") -> take(i, i + 2, today)
            token.key == "last" && next?.key == "week" -> take(i, i + 2, today.minusWeeks(1))
            token.key == "a" && next?.key == "week" && afterNext?.key == "ago" -> take(i, i + 3, today.minusWeeks(1))
            token.number != null && next?.isAny(TIME_UNITS) == true && afterNext?.key == "ago" ->
                take(i, i + 3, daysAgo(token.number, next, today))
            token.key == "من" && next?.number != null && afterNext?.isAny(TIME_UNITS) == true ->
                take(i, i + 3, daysAgo(next.number, afterNext, today))
            token.key == "من" && next?.key in COUNTED_UNITS -> take(i, i + 2, today.minusDays(COUNTED_UNITS.getValue(next!!.key)))
            token.isAny(WEEK_WORDS) && pastAfter(tokens, i + 1) > 0 -> take(i, i + 1 + pastAfter(tokens, i + 1), today.minusWeeks(1))
            else -> {
                readWeekday(tokens, i, today)?.let { (end, day) -> take(i, end, day) }
                readCalendarDay(tokens, i, today)?.let { (end, day) -> take(i, end, day) }
            }
        }
    }
    return date
}

private fun daysAgo(count: BigDecimal, unit: Token, today: LocalDate): LocalDate? {
    val n = count.toLong().takeIf { count.scale() <= 0 && it in 1..400 } ?: return null
    return if (unit.isAny(WEEK_WORDS)) today.minusWeeks(n) else today.minusDays(n)
}

private fun readWeekday(tokens: List<Token>, start: Int, today: LocalDate): Pair<Int, LocalDate>? {
    var i = start
    val isLast = tokens[i].key == "last"
    if (tokens[i].key in setOf("last", "on", "يوم")) i++
    val day = tokens.getOrNull(i)?.forms?.firstNotNullOfOrNull { WEEKDAYS[it] } ?: return null
    i++
    val past = pastAfter(tokens, i)
    i += past
    val isPast = isLast || past > 0
    var back = (today.dayOfWeek.value - day.value + 7) % 7
    if (back == 0 && isPast) back = 7
    return i to today.minusDays(back.toLong())
}

/** How many words after [index] say "that has passed": "الماضي", "اللي فات". */
private fun pastAfter(tokens: List<Token>, index: Int): Int = when {
    tokens.getOrNull(index)?.isAny(PAST) == true -> 1
    tokens.getOrNull(index)?.key in RELATIVE && tokens.getOrNull(index + 1)?.isAny(PAST) == true -> 2
    else -> 0
}

private fun readCalendarDay(tokens: List<Token>, start: Int, today: LocalDate): Pair<Int, LocalDate>? {
    NUMERIC_DATE.matchEntire(tokens[start].key)?.let { match ->
        val (day, month, year) = match.destructured
        return date(day.toInt(), month.toInt(), year.toIntOrNull(), today)?.let { start + 1 to it }
    }
    var i = start
    if (tokens[i].key in setOf("on", "the", "يوم")) i++
    val first = tokens.getOrNull(i) ?: return null
    val dayFirst = dayOf(first)
    val (day, month, end) = if (dayFirst != null) {
        var j = i + 1
        if (tokens.getOrNull(j)?.key == "of") j++
        val month = tokens.getOrNull(j)?.let { monthOf(it) } ?: return null
        Triple(dayFirst, month, j + 1)
    } else {
        val month = monthOf(first) ?: return null
        var j = i + 1
        if (tokens.getOrNull(j)?.key == "the") j++
        val day = tokens.getOrNull(j)?.let { dayOf(it) } ?: return null
        Triple(day, month, j + 1)
    }
    val year = tokens.getOrNull(end)?.number?.toInt()?.takeIf { it in 2000..2100 }
    return date(day, month.value, year, today)?.let { (if (year != null) end + 1 else end) to it }
}

private fun dayOf(token: Token): Int? =
    (token.number?.takeIf { it.scale() <= 0 }?.toInt() ?: ORDINAL.matchEntire(token.key)?.groupValues?.get(1)?.toInt())
        ?.takeIf { it in 1..31 }

private fun monthOf(token: Token): Month? = token.forms.firstNotNullOfOrNull { MONTHS[it] }

private fun date(day: Int, month: Int, year: Int?, today: LocalDate): LocalDate? {
    val written = runCatching { LocalDate.of(year ?: today.year, month, day) }.getOrNull() ?: return null
    // Nobody adds what they will spend, so a day later this year is from last year.
    return if (year == null && written.isAfter(today)) runCatching { written.minusYears(1) }.getOrNull() else written
}

// The accounts.

private fun readAccounts(tokens: List<Token>, used: BooleanArray, accounts: List<Account>): List<Mention> {
    val found = mutableListOf<Pair<Int, Long?>>()
    // By name, then by the last four digits, then by kind.
    val names = accounts.associateWith(::namesOf)
    for (i in tokens.indices) {
        if (used[i]) continue
        val matches = names.mapNotNull { (account, phrases) ->
            phrases.firstNotNullOfOrNull { phrase -> phraseAt(tokens, used, i, phrase) }?.let { account to it }
        }
        if (matches.isEmpty()) continue
        val length = matches.maxOf { it.second }
        val best = matches.filter { it.second == length }.map { it.first }
        val account = best.singleOrNull() ?: pickByKind(best, tokens, i + length)
        (i until i + length).forEach { used[it] = true }
        account?.let { found += i to it.id }
    }
    for (i in tokens.indices) {
        val last4 = tokens[i].key.takeIf { !used[i] && it.length == 4 && it.all(Char::isDigit) } ?: continue
        accounts.singleOrNull { it.last4 == last4 }?.let {
            used[i] = true
            found += i to it.id
        }
    }
    for (i in tokens.indices) {
        if (used[i]) continue
        WALLET_PHRASES.firstNotNullOfOrNull { phraseAt(tokens, used, i, it) }?.let { length ->
            (i until i + length).forEach { used[it] = true }
            accounts.singleOrNull { it.type == AccountType.WALLET }?.let { found += i to it.id }
        }
    }
    for (i in tokens.indices) {
        if (used[i]) continue
        val kind = kindOf(tokens[i]) ?: continue
        used[i] = true
        // "debit card" or "bank account" is one account, named by its first word. "للكاش" starts a new one, and so
        // does "كاش": a speech model drops that "to".
        var j = i + 1
        while (j < tokens.size && !used[j] && KIND_WORDS.any { (other, words) -> other != AccountType.CASH && tokens[j].key in words }) used[j++] = true
        // With no card set up, "card" is the bank account the card draws on.
        val account = accounts.singleOrNull { it.type == kind }
            ?: if (kind == AccountType.CARD && accounts.none { it.type == AccountType.CARD }) {
                accounts.singleOrNull { it.type == AccountType.BANK && it.last4 != null }
            } else {
                null
            }
        // "card" right after a card's name says nothing new.
        val isRepeated = if (account == null) i > 0 && used[i - 1] else found.any { it.first == i - 1 && it.second == account.id }
        if (!isRepeated) found += i to account?.id
    }
    return found.sortedBy { it.first }.distinctBy { it.second }.map { (index, id) -> Mention(id, roleAt(tokens, index)) }
}

/** The words of [account]'s name that tell it apart, and what people call its bank. */
private fun namesOf(account: Account): List<List<String>> {
    val words = account.name.split(NOT_WORD).map(::keyOf).filter { it.isNotEmpty() }
    val own = words.filter { it !in NAME_FILLER }
    return buildList {
        if (own.isNotEmpty()) add(own)
        BANK_NAMES.filter { (word, _) -> word in words }.forEach { (_, said) -> addAll(said.map { it.split(" ") }) }
    }
}

/** How many tokens [phrase] takes when it is said at [start], or null. */
private fun phraseAt(tokens: List<Token>, used: BooleanArray, start: Int, phrase: List<String>): Int? {
    phrase.forEachIndexed { offset, word ->
        val token = tokens.getOrNull(start + offset) ?: return null
        if (used[start + offset] || word !in token.forms) return null
    }
    return phrase.size
}

private fun kindOf(token: Token): AccountType? = KIND_WORDS.entries.firstOrNull { token.isAny(it.value) }?.key

/** Of accounts at one bank, the one whose kind is said right after its name. */
private fun pickByKind(accounts: List<Account>, tokens: List<Token>, after: Int): Account? {
    val kind = tokens.drop(after).take(2).firstNotNullOfOrNull(::kindOf)
    return accounts.singleOrNull { it.type == kind }
}

private fun roleAt(tokens: List<Token>, index: Int): Role {
    if (tokens[index].forms.any { it != tokens[index].key } && TO_PREFIX.any { tokens[index].key.startsWith(it) }) return Role.TO
    var i = index - 1
    while (i >= 0 && tokens[i].key in FILLER) i--
    val before = tokens.getOrNull(i)?.key ?: return Role.NONE
    return when (before) {
        in FROM_WORDS -> Role.FROM
        in TO_WORDS -> Role.TO
        else -> Role.NONE
    }
}

// The amount.

private fun readAmount(tokens: List<Token>, used: BooleanArray): Pair<BigDecimal?, String?> {
    data class Candidate(val value: BigDecimal, val currency: String?)
    val candidates = mutableListOf<Candidate>()
    for (i in tokens.indices) {
        val value = tokens[i].number?.takeIf { !used[i] && it.signum() > 0 } ?: continue
        if (tokens.getOrNull(i - 1)?.key in NOT_AMOUNT) continue
        val currency = currencyNear(tokens, used, i)
        used[i] = true
        candidates += Candidate(value, currency)
    }
    val chosen = candidates.firstOrNull { it.currency != null } ?: candidates.maxByOrNull { it.value }
    return chosen?.value to chosen?.currency
}

/** The currency named right after the number at [index], or right before it. */
private fun currencyNear(tokens: List<Token>, used: BooleanArray, index: Int): String? {
    fun at(i: Int): String? = tokens.getOrNull(i)?.takeIf { !used[i] }?.let { token -> token.forms.firstNotNullOfOrNull { CURRENCY_WORDS[it] } }
    var after = index + 1
    while (tokens.getOrNull(after)?.key in CURRENCY_FILLER) after++
    at(after)?.let { currency -> (index + 1..after).forEach { used[it] = true }; return currency }
    at(index - 1)?.let { currency -> used[index - 1] = true; return currency }
    return null
}

// Where, and what for.

private fun readMerchant(tokens: List<Token>, used: BooleanArray, categories: List<Category>, type: TransactionType?): String? {
    class Run(val start: Int, val end: Int, val before: String?)
    val runs = mutableListOf<Run>()
    var i = 0
    while (i < tokens.size) {
        if (used[i] || isStop(tokens[i])) {
            i++
            continue
        }
        val start = i
        while (i < tokens.size && !used[i] && !isStop(tokens[i])) {
            i++
            if (tokens[i - 1].endsClause) break
        }
        var before = start - 1
        while (before >= 0 && tokens[before].key in FILLER) before--
        // In "للتاكسي" the "to" is part of the word.
        val isJoined = tokens[start].key.startsWith("لل") && tokens[start].key.length > 3
        runs += Run(start, i, if (isJoined) "لل" else tokens.getOrNull(before)?.key)
    }
    val names = categories.flatMap { listOf(keyOf(it.nameEn), keyOf(it.nameAr)) }.toSet()
    val usable = runs.filter { run ->
        run.end - run.start <= MERCHANT_WORDS && tokens.subList(run.start, run.end).joinToString(" ") { it.key } !in names
    }
    val places = if (type == TransactionType.INCOME) FROM_WORDS + PLACE_WORDS else PLACE_WORDS + TO_WORDS
    val run = usable.firstOrNull { it.before in places } ?: usable.firstOrNull() ?: return null
    val words = tokens.subList(run.start, run.end).map { it.text }.toMutableList()
    if (run.before == "لل" && words[0].startsWith("لل")) words[0] = words[0].drop(2)
    return words.joinToString(" ").trim().ifEmpty { null }
}

private fun isStop(token: Token) = token.number != null || token.forms.any { it in STOP } || token.key in PLACE_WORDS ||
    token.key in PURPOSE_WORDS || token.key in FROM_WORDS || token.key in TO_WORDS || token.text.all { !it.isLetterOrDigit() }

private fun readCategory(tokens: List<Token>, used: BooleanArray, merchant: String?, categories: List<Category>): Long? {
    val known = categories.map { it.id }.toSet()
    // A category called by its name.
    for (i in tokens.indices) {
        categories.firstOrNull { category ->
            namesOf(category).filter { keyOf(it) !in VAGUE_NAMES }.any { name ->
                val words = name.split(NOT_WORD).map(::keyOf).filter { it.isNotEmpty() }
                words.isNotEmpty() && words.withIndex().all { (offset, word) ->
                    val token = tokens.getOrNull(i + offset) ?: return@all false
                    word in token.forms || "${word}s" in token.forms || (word.endsWith("ies") && word.dropLast(3) + "y" in token.forms)
                }
            }
        }?.let { return it.id }
    }
    merchant?.let(::starterCategoryId)?.takeIf { it in known }?.let { return it }
    for (token in tokens) {
        SPOKEN_CATEGORIES.firstOrNull { (_, words) -> token.isAny(words) }?.let { (name, _) ->
            categories.firstOrNull { it.nameEn == name }?.let { return it.id }
        }
    }
    val words = tokens.filterIndexed { index, _ -> !used[index] }.joinToString(" ") { it.text }
    return starterCategoryId(words)?.takeIf { it in known }
}

/** A category's names, and each part of a name such as "Gifts and charity" or "مطاعم وكافيهات". */
private fun namesOf(category: Category): List<String> = listOf(category.nameEn, category.nameAr).flatMap { name ->
    listOf(name) + name.split(NAME_PARTS).map { it.trim() }.filter { it.isNotEmpty() && it != name.trim() && keyOf(it) !in THING_PARTS }
}

/** Parts of a category name that are also things people buy: "a phone case" is not a phone bill. */
private val THING_PARTS = setOf("phone", "موبايل")

private val NAME_PARTS = Regex("""\s+and\s+|\s+و(?=\S)""", RegexOption.IGNORE_CASE)

// Words.

private const val MERCHANT_WORDS = 4

private val SPACE = Regex("""\s+""")
private val CLAUSE_ENDS = setOf(',', '،', '.', ';', '؛', '!', '?', '؟')
private val EDGE_MARKS = charArrayOf(',', '،', '.', ';', '؛', '!', '?', '؟', ':', '"', '\'', '(', ')', '«', '»', '“', '”')
private val JOINED_PREFIX = Regex("""^(و?(?:بال|لل|ال|ب|ل))([a-zA-Z0-9٠-٩$€£].*)$""")
private val SYMBOL_FIRST = Regex("""^([$€£])(.+)$""")
private val SYMBOL_LAST = Regex("""^(.+?)([$€£])$""")
private val NUMBER_THEN_WORD = Regex("""^([0-9٠-٩][0-9٠-٩.,٫٬]*)(\p{L}[\p{L}.]*)$""")
private val WORD_THEN_NUMBER = Regex("""^(\p{L}+)([0-9٠-٩][0-9٠-٩.,٫٬]*)$""")
private val MARKS = Regex("""[\p{M}\u0640\u200b-\u200f\u202a-\u202e\u2066-\u2069\u061c]""")
private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
private val SPOKEN_NUMBER = Regex("""\d[\d,]*(?:\.\d+)?""")
private val GROUPED = Regex("""\d{1,3}(?:,\d{3})+(?:\.\d+)?""")
private val NUMERIC_DATE = Regex("""(\d{1,2})[/\-](\d{1,2})(?:[/\-](\d{4}))?""")
private val ORDINAL = Regex("""(\d{1,2})(?:st|nd|rd|th)""")

/** The "and", "with", "to" and "the" that Arabic joins to a word. */
private val PROCLITICS = listOf("بال", "لل", "وال", "ال", "ب", "ل", "ف", "ع")
private val TO_PREFIX = listOf("لل", "ل")

private val NUMBER_WORDS: Map<String, Long> = mapOf(
    "zero" to 0, "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8,
    "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12, "thirteen" to 13, "fourteen" to 14, "fifteen" to 15,
    "sixteen" to 16, "seventeen" to 17, "eighteen" to 18, "nineteen" to 19, "twenty" to 20, "thirty" to 30, "forty" to 40,
    "fifty" to 50, "sixty" to 60, "seventy" to 70, "eighty" to 80, "ninety" to 90,
    "واحد" to 1, "واحده" to 1, "اتنين" to 2, "اثنين" to 2, "اثنان" to 2, "تلاته" to 3, "تلات" to 3, "ثلاثه" to 3, "ثلاث" to 3,
    "اربعه" to 4, "اربع" to 4, "خمسه" to 5, "خمس" to 5, "سته" to 6, "ست" to 6, "سبعه" to 7, "سبع" to 7, "تمانيه" to 8,
    "تمنيه" to 8, "ثمانيه" to 8, "تمن" to 8, "تسعه" to 9, "تسع" to 9, "عشره" to 10, "عشر" to 10,
    "حداشر" to 11, "احداشر" to 11, "اتناشر" to 12, "اثناشر" to 12, "تلتاشر" to 13, "اربعتاشر" to 14, "اربعطاشر" to 14,
    "خمستاشر" to 15, "خمسطاشر" to 15, "ستاشر" to 16, "سطاشر" to 16, "سبعتاشر" to 17, "سبعطاشر" to 17, "تمنتاشر" to 18,
    "تمنطاشر" to 18, "تسعتاشر" to 19, "تسعطاشر" to 19,
    "عشرين" to 20, "تلاتين" to 30, "ثلاثين" to 30, "اربعين" to 40, "خمسين" to 50, "ستين" to 60, "سبعين" to 70,
    "تمانين" to 80, "ثمانين" to 80, "تسعين" to 90,
    "ميتين" to 200, "مئتين" to 200, "مائتين" to 200, "مايتين" to 200, "تلتميه" to 300, "تلاتميه" to 300, "ثلاثمائه" to 300,
    "ثلاثمئه" to 300, "ربعميه" to 400, "اربعميه" to 400, "اربعمائه" to 400, "خمسميه" to 500, "خمسمائه" to 500,
    "ستميه" to 600, "ستمائه" to 600, "سبعميه" to 700, "سبعمائه" to 700, "تمنميه" to 800, "تمانميه" to 800,
    "ثمانمائه" to 800, "تسعميه" to 900, "تسعمائه" to 900,
)

/** Number words that also mean something else: "ست" is a woman, "تمن" a price. */
private val AMBIGUOUS = setOf("ست", "تمن", "سبع", "تسع", "عشر", "خمس", "one", "واحد")
private val HUNDREDS = setOf("hundred", "ميه", "مايه", "مائه", "مئه", "ميت")
private val THOUSANDS = setOf("thousand", "الف", "الاف", "تلاف", "k")
private val MILLIONS = setOf("million", "مليون")

private val CURRENCY_WORDS: Map<String, String> = buildMap {
    listOf("egp", "le", "l.e", "pound", "pounds", "جنيه", "جنيهات", "جنيها", "ج", "جم", "ج.م", "بوند").forEach { put(it, "EGP") }
    listOf("usd", "$", "dollar", "dollars", "bucks", "دولار", "دولارات").forEach { put(it, "USD") }
    listOf("eur", "€", "euro", "euros", "يورو").forEach { put(it, "EUR") }
    listOf("gbp", "£", "sterling", "استرليني").forEach { put(it, "GBP") }
    listOf("sar", "riyal", "riyals", "ريال", "ريالات").forEach { put(it, "SAR") }
    listOf("aed", "dirham", "dirhams", "درهم", "دراهم").forEach { put(it, "AED") }
    listOf("kwd", "dinar", "dinars", "دينار").forEach { put(it, "KWD") }
    listOf("qar").forEach { put(it, "QAR") }
    listOf("lira", "liras", "ليره").forEach { put(it, "TRY") }
}
private val CURRENCY_FILLER = setOf("us", "egyptian", "مصري", "امريكي")

/** After a number, these say it is not pounds. */
private val NOT_MONEY = setOf(
    "piaster", "piasters", "piastre", "piastres", "قرش", "قروش", "kilo", "kilos", "kg", "gram", "grams", "liter", "liters", "litre", "litres",
    "people", "persons", "pieces", "times", "months", "hours", "كيلو", "جرام", "لتر", "افراد", "اشخاص", "قطع", "مرات", "شهور", "ساعات",
)
private val SOURCE = setOf("from", "من")
private val NOT_AMOUNT = setOf("ending", "ends", "number", "رقم", "منتهي", "اخره")

private val TIME_UNITS = setOf("day", "days", "يوم", "ايام", "week", "weeks", "اسبوع", "اسابيع")
private val WEEK_WORDS = setOf("week", "weeks", "اسبوع", "اسابيع")
private val COUNTED_UNITS = mapOf("يومين" to 2L, "اسبوعين" to 14L, "اسبوع" to 7L)
private val YESTERDAY = setOf("yesterday", "امبارح", "مبارح", "امس", "البارحه")
private val TODAY = setOf("today", "tonight", "النهارده", "النهارد", "انهارده", "اليوم", "النهاردا")
private val PAST = setOf("فات", "فاتت", "الماضي", "الماضيه")
private val RELATIVE = setOf("اللي", "الي")

private val WEEKDAYS: Map<String, DayOfWeek> = buildMap {
    listOf(
        // Only with "ال": "اتنين" is also two.
        DayOfWeek.MONDAY to "monday الاتنين الاثنين",
        DayOfWeek.TUESDAY to "tuesday التلات الثلاثاء الثلاثا",
        DayOfWeek.WEDNESDAY to "wednesday الاربع الاربعاء الاربعا",
        DayOfWeek.THURSDAY to "thursday الخميس",
        DayOfWeek.FRIDAY to "friday الجمعه",
        DayOfWeek.SATURDAY to "saturday السبت",
        DayOfWeek.SUNDAY to "sunday الاحد الحد",
    ).forEach { (day, words) -> words.split(" ").forEach { put(it, day) } }
}

private val MONTHS: Map<String, Month> = buildMap {
    val english = listOf("january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december")
    val arabic = listOf("يناير", "فبراير", "مارس", "ابريل", "مايو", "يونيو", "يوليو", "اغسطس", "سبتمبر", "اكتوبر", "نوفمبر", "ديسمبر")
    Month.entries.forEachIndexed { index, month ->
        put(english[index], month)
        put(arabic[index], month)
        // "may" is also a verb, so only the long names stand for themselves.
        if (english[index].length > 4) put(english[index].take(3), month)
    }
    put("sept", Month.SEPTEMBER)
}

private val WITHDRAW = setOf("withdrew", "withdraw", "withdrawal", "withdrawn", "atm", "سحبت", "سحب", "اسحب")
private val TRANSFER = setOf("transfer", "transferred", "moved", "move", "حولت", "حول", "نقلت", "تحويل")
private val REFUND = setOf("refund", "refunded", "returned", "رجعولي", "رجعلي", "استرجعت", "استرداد", "مرتجع")
private val INCOME = setOf(
    "received", "receive", "salary", "earned", "income", "قبضت", "استلمت", "جالي", "جاتلي", "جاني", "وصلني", "وصلي",
    "اتحولي", "حولولي", "مرتب", "مرتبي", "راتب", "كسبت", "عيديه",
)

/** What TinyASR wrote for a verb at the start of a sentence. The last one is "spent": it writes English in Arabic letters. */
private val MISHEARD_VERBS = mapOf("رفعت" to "دفعت", "هبطت" to "قبضت", "سبنت" to "صرفت")

private val INCOME_PHRASES = listOf(listOf("got", "paid"))
private val EXPENSE = setOf(
    "spent", "spend", "paid", "pay", "bought", "buy", "sent", "gave", "دفعت", "صرفت", "اشتريت", "جبت", "ادفع", "بعت", "اديت",
)

/** What someone did, which begins another payment. "salary" and the like are what it was. */
private val DOING = WITHDRAW + TRANSFER + REFUND + EXPENSE + INCOME - setOf("salary", "income", "مرتب", "مرتبي", "راتب", "عيديه", "refund", "تحويل")

/** What comes between two payments. */
private val JOINERS = setOf("and", "then", "also", "plus", "و", "ثم", "بعدين", "بعدها", "كمان")

/** Words whose "و" is not an "and". */
private val OWN_WAW = setOf("وقود", "وجبه", "وجبات", "ورق", "ورده", "ورود", "ورشه", "وليد", "وائل", "وسام", "وفاء", "والد", "والده", "والدي", "والدتي", "واحد", "واحده", "وصله")
private val BEFORE_AMOUNT = setOf("ب", "about", "around", "another", "حوالي")

private fun List<Token>.anyPhrase(phrases: List<List<String>>) =
    indices.any { i -> phrases.any { phrase -> phrase.withIndex().all { (o, w) -> getOrNull(i + o)?.key == w } } }

private val KIND_WORDS: Map<AccountType, Set<String>> = linkedMapOf(
    AccountType.CASH to setOf("cash", "كاش", "نقدي", "نقدا"),
    AccountType.CARD to setOf("card", "visa", "mastercard", "credit", "كارت", "فيزا", "كريديت", "ماستركارد"),
    AccountType.WALLET to setOf("wallet", "محفظه"),
    AccountType.BANK to setOf("bank", "account", "debit", "حساب", "حسابي", "بنك"),
)
private val WALLET_PHRASES = listOf("vodafone cash", "فودافون كاش", "etisalat cash", "اتصالات كاش", "orange cash", "اورنج كاش", "we pay")
    .map { it.split(" ") }

/** Category names that are also everyday words. */
private val VAGUE_NAMES = setOf("other", "اخري")

/** Words in a bank's name that do not tell it apart from others. */
private val NAME_FILLER = setOf("bank", "of", "egypt", "the", "and", "card", "account", "بنك", "البنك", "مصر", "حساب", "كارت")

/** What people call a bank, keyed by a word of the name Daftar gives it. */
private val BANK_NAMES: List<Pair<String, List<String>>> = listOf(
    "national" to listOf("nbe", "الاهلي", "ahly", "el ahly"),
    "agricole" to listOf("ca", "كريدي", "اجريكول", "credit agricole"),
    "housing" to listOf("hdb", "التعمير", "الاسكان"),
    "post" to listOf("البريد", "بريد", "post"),
    "misr" to listOf("بنك مصر", "banque misr", "bank misr", "مصر"),
    "cib" to listOf("cib", "سي اي بي"),
    "mashreq" to listOf("mashreq", "المشرق", "مشرق"),
    "arab" to listOf("البنك العربي", "arab bank"),
).map { (word, said) -> word to said.map(::keyOf) }

private val FILLER = setOf("my", "the", "a", "an", "our", "own", "ال")
private val FROM_WORDS = setOf("from", "من", "out")
private val TO_WORDS = setOf("to", "into", "الى", "علي", "لل", "ل")
private val PLACE_WORDS = setOf("at", "in", "inside", "عند", "في", "ف", "من", "from")
private val PURPOSE_WORDS = setOf("on", "for", "عشان", "علشان", "ع", "علي")
private val MORE_WORDS = PLACE_WORDS + PURPOSE_WORDS + TO_WORDS + setOf("with", "using", "via", "by", "مع", "ب")
private val STOP: Set<String> = buildSet {
    addAll(WITHDRAW + TRANSFER + REFUND + INCOME + EXPENSE + FILLER)
    addAll(
        listOf(
            "i", "i've", "ive", "me", "we", "just", "some", "about", "around", "another", "and", "then", "also", "with", "using", "via", "by", "of",
            "it", "this", "that", "was", "is", "got", "money", "back", "worth", "total", "today", "yesterday", "ago", "there",
            "انا", "احنا", "ده", "دي", "دا", "حوالي", "بس", "كمان", "و", "ثم", "بعدين", "بعدها", "يعني", "مثلا", "النهارده", "امبارح", "فلوس", "بتاع", "بتاعه",
            "تقريبا", "مع", "ب", "عن", "فيه", "ليه", "لي", "ليا", "مني", "فات", "فاتت", "اللي",
        ),
    )
}

/** Words said about what money went on, beyond the ones [starterCategoryId] knows from bank messages. */
private val SPOKEN_CATEGORIES: List<Pair<String, Set<String>>> = listOf(
    "Transport" to "taxi cab bus metro train microbus tuktuk toktok uber careem تاكسي ميكروباص مترو اتوبيس قطر مواصلات توكتوك اوبر كريم",
    "Eating out" to "lunch dinner breakfast food coffee cafe restaurant sandwich sandwiches pizza burger shawarma koshary كشري غدا غداء " +
        "عشا عشاء فطار فطور اكل قهوه شاي سندوتش ساندوتش سندوتشات شاورما مطعم كافيه فول طعميه",
    "Groceries" to "groceries grocery supermarket كارفور vegetables fruit fruits milk bread eggs خضار خضروات فاكهه عيش لبن بيض سوبرماركت بقاله فراخ لحمه",
    "Fuel" to "fuel petrol benzine gas بنزين سولار",
    "Health" to "medicine medicines pharmacy doctor dentist clinic دوا دواء صيدليه دكتور كشف تحاليل",
    "Bills" to "electricity water bill كهربا كهرباء مياه فاتوره",
    "Phone and internet" to "recharge internet شحن انترنت باقه",
    "Shopping" to "clothes shoes shirt ملابس هدوم جزمه قميص",
    "Home" to "rent furniture ايجار",
    "Entertainment" to "cinema movie movies سينما فيلم",
    "Gifts and charity" to "gift gifts donation charity هديه صدقه تبرع زكاه",
    "Education" to "course courses books tuition كورس دروس درس كتب",
    "Travel" to "flight hotel طياره فندق",
    "Bank fees" to "fee fees رسوم",
).map { (name, words) -> name to words.split(" ").map(::keyOf).toSet() }
