package com.kharcha.parser

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class RegexBankParser(
    override val id: String,
    override val displayName: String,
    rules: List<PatternRule>,
) : BankParser {

    private class Compiled(val rule: PatternRule, val regex: Regex)

    private val compiled: List<Compiled> = rules.sortedByDescending { it.priority }.mapNotNull {
        try {
            Compiled(it, Regex(it.regex, setOf(RegexOption.IGNORE_CASE)))
        } catch (e: IllegalArgumentException) {
            null // a broken user rule must never break parsing of the others
        }
    }

    override fun parse(body: String, receivedAt: LocalDateTime): ParseResult {
        val text = body.replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return ParseResult.Failure("Empty message")
        var lastReason = "No pattern matched"

        for (c in compiled) {
            val m = c.regex.find(text) ?: continue
            val balanceMatch = BALANCE.find(text)
            val balanceMinor = (m.named("balance") ?: balanceMatch?.groups?.get(1)?.value)?.let(::toMinor)

            val amountText = m.named("amount")
                ?: AMOUNT_FALLBACK.find(if (balanceMatch != null) text.replace(balanceMatch.value, "") else text)
                    ?.groups?.get(1)?.value
            val amountMinor = amountText?.let(::toMinor)
            if (amountMinor == null || amountMinor <= 0) {
                lastReason = "Pattern '${c.rule.id}' matched but no amount found"
                continue
            }

            val currency = (m.named("cur") ?: CURRENCY_FALLBACK.find(text)?.groupValues?.get(1))
                ?.uppercase()?.let { if (it == "RS") "PKR" else it } ?: "PKR"

            val dateText = m.named("date") ?: ANY_DATE.find(text)?.value
            val date = dateText?.let(::parseDate)?.takeIf { !it.isAfter(receivedAt.toLocalDate().plusDays(1)) }
                ?: receivedAt.toLocalDate()
            val time = m.named("time")?.let(::parseTime)
                ?: if (date == receivedAt.toLocalDate()) receivedAt.toLocalTime().withNano(0) else LocalTime.NOON

            val payee = c.rule.fixedPayee
                ?: PayeeCleaner.clean(m.named("payee"))
                ?: m.named("mobile")

            return ParseResult.Success(
                ParsedTransaction(
                    amountMinor = amountMinor,
                    currency = currency,
                    direction = detectDirection(text, c.rule.defaultDirection),
                    dateTime = LocalDateTime.of(date, time),
                    payee = payee,
                    channel = c.rule.channel,
                    reference = m.named("ref"),
                    accountHint = m.named("account"),
                    beneficiaryAccount = m.named("beneficiary"),
                    balanceMinor = balanceMinor,
                    ruleId = c.rule.id,
                )
            )
        }
        return ParseResult.Failure(lastReason)
    }

    companion object {
        private const val AMT = """\d[\d,]*(?:\.\d+)?"""
        private val AMOUNT_FALLBACK = Regex("""(?:PKR|RS\.?)\s*($AMT)""", RegexOption.IGNORE_CASE)
        private val CURRENCY_FALLBACK = Regex("""\b(PKR|RS)\b\.?\s*\d""", RegexOption.IGNORE_CASE)
        private val BALANCE = Regex(
            """(?:AVAILABLE\s+BAL(?:ANCE)?|AVL\.?\s*BAL(?:ANCE)?|BAL(?:ANCE)?)\s*(?:IS|:|-)?\s*(?:PKR|RS\.?)?\s*($AMT)""",
            RegexOption.IGNORE_CASE,
        )
        private val ANY_DATE = Regex("""\b(?:\d{1,2}[-/]\d{1,2}[-/]\d{2,4}|\d{4}-\d{2}-\d{2})\b""")
        private val CREDIT_WORDS = Regex("""\b(received|credited|deposited)\b""", RegexOption.IGNORE_CASE)
        private val DEBIT_WORDS = Regex("""\b(debited|paid|withdrawn|purchase|sent)\b""", RegexOption.IGNORE_CASE)

        fun toMinor(s: String): Long? = try {
            BigDecimal(s.replace(",", "").trimEnd('.')).movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP).longValueExact()
        } catch (e: NumberFormatException) {
            null
        } catch (e: ArithmeticException) {
            null
        }

        fun parseDate(s: String): LocalDate? = try {
            val t = s.trim()
            Regex("""^(\d{4})[-/](\d{1,2})[-/](\d{1,2})$""").find(t)?.let {
                LocalDate.of(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt())
            } ?: Regex("""^(\d{1,2})[-/](\d{1,2})[-/](\d{2}|\d{4})$""").find(t)?.let {
                val y = it.groupValues[3].toInt().let { v -> if (v < 100) 2000 + v else v }
                LocalDate.of(y, it.groupValues[2].toInt(), it.groupValues[1].toInt())
            }
        } catch (e: DateTimeException) {
            null
        }

        fun parseTime(s: String): LocalTime? = try {
            val p = s.trim().split(":")
            LocalTime.of(p[0].toInt(), p[1].toInt(), p.getOrNull(2)?.toInt() ?: 0)
        } catch (e: Exception) {
            null
        }

        fun detectDirection(text: String, default: Direction): Direction {
            val credit = CREDIT_WORDS.containsMatchIn(text)
            val debit = DEBIT_WORDS.containsMatchIn(text)
            return when {
                credit && !debit -> Direction.CREDIT
                debit && !credit -> Direction.DEBIT
                else -> default
            }
        }

        private fun MatchResult.named(name: String): String? = try {
            (groups as MatchNamedGroupCollection)[name]?.value?.takeIf { it.isNotBlank() }
        } catch (e: IllegalArgumentException) {
            null // group not defined in this pattern
        }
    }
}

/** Removes trailing country/city and reference noise from merchant narrations. */
object PayeeCleaner {
    private val CITIES = setOf(
        "LAHORE", "KARACHI", "ISLAMABAD", "RAWALPINDI", "FAISALABAD", "MULTAN", "PESHAWAR", "QUETTA",
        "HYDERABAD", "GUJRANWALA", "SIALKOT", "SARGODHA", "BAHAWALPUR", "ABBOTTABAD", "GUJRAT", "SUKKUR",
    )

    fun clean(raw: String?): String? {
        var s = raw?.replace(Regex("\\s+"), " ")?.trim() ?: return null
        s = s.trim(' ', ',', '.', ':', ';', '-')
        s = s.replace(Regex("\\s+(PK|PAK|PAKISTAN)$", RegexOption.IGNORE_CASE), "")
        val parts = s.split(" ")
        if (parts.size > 1 && parts.last().uppercase() in CITIES) s = parts.dropLast(1).joinToString(" ")
        s = s.replace(Regex("(\\s+[#*]?\\d{4,})+$"), "").trim()
        return s.ifBlank { null }
    }
}
