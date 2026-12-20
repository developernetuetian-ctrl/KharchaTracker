package com.kharcha.parser

/**
 * Registry of built-in parsers. To add a bank: create a `List<PatternRule>` below,
 * register it in [available] and [create]. See README "Adding a bank parser".
 */
object BankParsers {
    data class Info(val id: String, val name: String)

    const val GENERIC_PK = "generic-pk"

    val available = listOf(Info(GENERIC_PK, "Generic Pakistan bank SMS"))

    /** [userRules] (from the ParserRule table) always win over built-ins. */
    fun create(id: String, userRules: List<PatternRule> = emptyList()): BankParser {
        val builtIn = when (id) {
            GENERIC_PK -> DefaultPatterns.GENERIC_PK
            else -> DefaultPatterns.GENERIC_PK
        }
        val name = available.firstOrNull { it.id == id }?.name ?: id
        return RegexBankParser(id, name, userRules.map { it.copy(priority = it.priority + 1000) } + builtIn)
    }
}

/**
 * Built-in patterns. Every pattern is an ordinary regex string - edit freely.
 * Formats marked ASSUMED were only partially shown in the spec and must be confirmed
 * against real messages from your banks.
 */
object DefaultPatterns {
    private const val AMT = """\d[\d,]*(?:\.\d+)?"""
    private const val DATE = """\d{1,2}[-/]\d{1,2}[-/]\d{2,4}"""
    private const val IBAN = """PK\d{2}[A-Z]{4}[A-Z0-9]{16}"""
    private const val STOP = """(?=\s+(?:AVL|AVAILABLE|BAL)\b|\s*$)"""

    val GENERIC_PK: List<PatternRule> = listOf(
        // "Dear Client, PKR 1581.00 paid on 28-11-26 using Debit Card no. ending with 4702."  (SEEN)
        PatternRule(
            id = "card-paid-ending",
            channel = Channel.CARD,
            defaultDirection = Direction.DEBIT,
            priority = 90,
            regex = """(?<cur>[A-Z]{3})\s*(?<amount>$AMT)\s+paid\s+on\s+(?<date>$DATE)\s+using\s+(?:debit\s+|credit\s+)?card\s+no\.?\s+ending\s+(?:with\s+)?(?<account>\d{4})""",
        ),
        // "DC TXN PKR 1950.00 ON 25/11/2026 ZERI AND MERI LAHORE PK"  (SEEN)
        PatternRule(
            id = "dc-txn",
            channel = Channel.CARD,
            defaultDirection = Direction.DEBIT,
            priority = 80,
            regex = """\bDC\s+TXN\s+(?<cur>[A-Z]{3})\s*(?<amount>$AMT)\s+ON\s+(?<date>$DATE)\s+(?<payee>.+?)$STOP""",
        ),
        // Raast out: "PK-019-261122-155736056-... <IBAN> <mobile>,<my IBAN> PKR1300.0,2026-11-22 15:57:36"  (SEEN, ref tail elided)
        PatternRule(
            id = "raast-out",
            channel = Channel.RAAST,
            defaultDirection = Direction.DEBIT,
            priority = 85,
            regex = """(?<ref>PK-\d{3}-\d{6}-[\w-]+).*?(?<beneficiary>$IBAN)(?:\s+(?<mobile>(?:\+?92|0)3\d{9}))?\s*,\s*(?<account>$IBAN)\s+(?<cur>[A-Z]{3})\s*(?<amount>$AMT)\s*,\s*(?<date>\d{4}-\d{2}-\d{2})\s+(?<time>\d{2}:\d{2}:\d{2})""",
        ),
        // "ATM WDR AT <atm id> 09:55:08"  (SEEN, amount position ASSUMED: before "AT" or anywhere as "PKR <n>")
        PatternRule(
            id = "atm-wdr",
            channel = Channel.ATM,
            defaultDirection = Direction.DEBIT,
            priority = 70,
            fixedPayee = "ATM Cash Withdrawal",
            regex = """\bATM\s+WDR\b(?:\s+(?<cur>[A-Z]{3})\s*(?<amount>$AMT))?\s+AT\s+(?<ref>\S+)(?:\s+(?<time>\d{2}:\d{2}(?::\d{2})?))?""",
        ),
        // "IBK UBPS 1 LINK PAYMENT OF <consumer no> LAHORE ELECTRIC SUPPLY COMPANY"  (SEEN, amount ASSUMED elsewhere)
        PatternRule(
            id = "bill-ubps",
            channel = Channel.BILL_PAYMENT,
            defaultDirection = Direction.DEBIT,
            priority = 70,
            regex = """\bUBPS\b.*?\bPAYMENT\s+OF\s+(?<ref>\d+)\s+(?<payee>.+?)(?=\s+(?:PKR|RS\.?)\s*\d|\s+(?:AVL|AVAILABLE|BAL)\b|\s*$)""",
        ),
        // "IBFT 02/11/2026 ... <sender name>"  (SEEN partially; ASSUMED incoming, name last)
        PatternRule(
            id = "ibft",
            channel = Channel.IBFT,
            defaultDirection = Direction.CREDIT,
            priority = 50,
            regex = """\bIBFT\b\s+(?<date>$DATE)\s+(?:.*?\s)?(?<payee>[A-Za-z][A-Za-z .'&-]*?)\s*$""",
        ),
        // "FUNDS TRANSFER" (SEEN as a label only; ASSUMED incoming, optional "FROM/BY/TO <name>")
        PatternRule(
            id = "funds-transfer",
            channel = Channel.FUNDS_TRANSFER,
            defaultDirection = Direction.CREDIT,
            priority = 40,
            regex = """\bFUNDS\s+TRANSFER\b(?:\s+(?:FROM|BY|TO)\s+(?<payee>[A-Za-z][A-Za-z .'&-]*?))?(?=\s*(?:[.,]|\bPKR\b|\bRS\b|\bAVL\b|\bAVAILABLE\b|\bBAL\b|$))""",
        ),
    )
}
