// Copied from PennyWise AI (see NOTICE). Modified for Daftar on 2026-12-16: lists Egyptian banks only
// and adds Crédit Agricole Egypt, Housing & Development Bank and Egypt Post.
package com.pennywiseai.parser.core.bank

import com.pennywiseai.parser.core.ParsedTransaction
import dev.ahmedashraaff.daftar.parsers.CreditAgricoleEgyptParser
import dev.ahmedashraaff.daftar.parsers.EgyptPostParser
import dev.ahmedashraaff.daftar.parsers.HousingAndDevelopmentBankParser

/**
 * Factory for creating bank-specific parsers based on SMS sender.
 */
object BankParserFactory {

    private val parsers = listOf(
        CIBEgyptParser(),
        ArabBankParser(),
        NationalBankOfEgyptParser(),
        BanqueMisrParser(),
        MashreqEgyptParser(),
        CreditAgricoleEgyptParser(),
        HousingAndDevelopmentBankParser(),
        EgyptPostParser(),
    )

    /**
     * Returns the appropriate bank parser for the given sender.
     * Returns null if no specific parser is found.
     */
    fun getParser(sender: String): BankParser? {
        return parsers.firstOrNull { it.canHandle(sender) }
    }

    /**
     * Returns every parser whose canHandle matches the sender.
     * Multiple parsers can share a sender (e.g. M-Pesa Kenya/Tanzania/Mozambique);
     * content-aware dispatch in [parse] picks the right one.
     */
    fun getParsers(sender: String): List<BankParser> = parsers.filter { it.canHandle(sender) }

    /**
     * Content-aware dispatch: tries every canHandle-matching parser and returns the
     * first non-null parse(). This un-shadows parsers that share a sender ID — each
     * parser gates its own parse() by message content and returns null otherwise.
     */
    fun parse(smsBody: String, sender: String, timestamp: Long): ParsedTransaction? =
        getParsers(sender).firstNotNullOfOrNull { it.parse(smsBody, sender, timestamp) }

    /**
     * Returns the bank parser for the given bank name.
     * Returns null if no specific parser is found.
     */
    fun getParserByName(bankName: String): BankParser? {
        return parsers.firstOrNull { it.getBankName() == bankName }
    }

    /**
     * Returns all available bank parsers.
     */
    fun getAllParsers(): List<BankParser> = parsers
}
