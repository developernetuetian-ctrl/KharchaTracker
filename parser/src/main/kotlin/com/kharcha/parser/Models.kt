package com.kharcha.parser

import java.time.LocalDateTime

enum class Direction { DEBIT, CREDIT }

enum class Channel { CARD, ATM, RAAST, IBFT, BILL_PAYMENT, FUNDS_TRANSFER, OTHER }

// Shared with the app's Room entities and the rules engine.
enum class TxType { EXPENSE, INCOME, OWN_TRANSFER, REFUND }
enum class FixedOrVariable { FIXED, VARIABLE }
enum class NeedWantSaving { NEED, WANT, SAVING }

/** Amounts are integer minor units (paisa) to avoid floating-point drift. */
data class ParsedTransaction(
    val amountMinor: Long,
    val currency: String,
    val direction: Direction,
    val dateTime: LocalDateTime,
    val payee: String?,
    val channel: Channel,
    val reference: String?,
    val accountHint: String?,
    val beneficiaryAccount: String?,
    val balanceMinor: Long?,
    val ruleId: String,
)

sealed interface ParseResult {
    data class Success(val tx: ParsedTransaction) : ParseResult
    data class Failure(val reason: String) : ParseResult
}

interface BankParser {
    val id: String
    val displayName: String
    fun parse(body: String, receivedAt: LocalDateTime): ParseResult
}

/**
 * One editable SMS pattern. [regex] uses named groups (letters/digits only):
 * amount, cur, date, time, payee, ref, account, beneficiary, mobile, balance.
 * Only `amount` is strictly needed - if it is missing the engine falls back to the
 * first "PKR/RS <number>" in the message. Matching is case-insensitive, whitespace
 * is collapsed to single spaces first.
 */
data class PatternRule(
    val id: String,
    val channel: Channel,
    val defaultDirection: Direction,
    val regex: String,
    val priority: Int = 0,
    val fixedPayee: String? = null,
)
