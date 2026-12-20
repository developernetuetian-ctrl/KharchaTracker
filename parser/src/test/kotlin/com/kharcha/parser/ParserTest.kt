package com.kharcha.parser

import java.time.LocalDate
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Samples marked REAL come from messages shown by the user. Samples marked SYNTHETIC are built
 * from the user's format descriptions (amount positions etc. are guesses) - replace them with
 * real messages as you collect them.
 */
class ParserTest {
    private val parser = BankParsers.create(BankParsers.GENERIC_PK)
    private val arrival = LocalDateTime.of(2026, 11, 28, 10, 30, 15)

    private fun ok(body: String, at: LocalDateTime = arrival): ParsedTransaction {
        val r = parser.parse(body, at)
        assertIs<ParseResult.Success>(r, "expected success for: $body -> $r")
        return r.tx
    }

    private fun fails(body: String) = assertIs<ParseResult.Failure>(parser.parse(body, arrival))

    // ---- REAL: debit card "ending with" ----
    @Test fun cardEnding_real() {
        val t = ok("Dear Client, PKR 1581.00 paid on 28-11-26 using Debit Card no. ending with 4702.")
        assertEquals(158100, t.amountMinor)
        assertEquals("PKR", t.currency)
        assertEquals(Direction.DEBIT, t.direction)
        assertEquals(Channel.CARD, t.channel)
        assertEquals("4702", t.accountHint)
        assertEquals(LocalDate.of(2026, 11, 28), t.dateTime.toLocalDate())
        assertEquals("card-paid-ending", t.ruleId)
        assertNull(t.payee)
    }

    @Test fun cardEnding_realNoTrailingPeriod() {
        val t = ok("Dear Client, PKR 1581.00 paid on 28-11-26 using Debit Card no. ending with 4702")
        assertEquals(158100, t.amountMinor)
        assertEquals("4702", t.accountHint)
        assertEquals(arrival.toLocalTime(), t.dateTime.toLocalTime()) // no time in SMS -> arrival time
    }

    @Test fun cardEnding_fourDigitYearAndSlashes() {
        val t = ok("Dear Client, PKR 2,500.50 paid on 01/11/2026 using Debit Card no. ending with 0011.")
        assertEquals(250050, t.amountMinor)
        assertEquals(LocalDate.of(2026, 11, 1), t.dateTime.toLocalDate())
    }

    @Test fun cardEnding_postedDaysLater_usesDateInSms() {
        val t = ok("Dear Client, PKR 900.00 paid on 24-11-26 using Debit Card no. ending with 4702.")
        assertEquals(LocalDate.of(2026, 11, 24), t.dateTime.toLocalDate())
    }

    // ---- DC TXN ----
    @Test fun dcTxn_spec() {
        val t = ok("DC TXN PKR 1950.00 ON 25/11/2026 ZERI AND MERI LAHORE PK")
        assertEquals(195000, t.amountMinor)
        assertEquals("ZERI AND MERI", t.payee)
        assertEquals(Channel.CARD, t.channel)
        assertEquals(LocalDate.of(2026, 11, 25), t.dateTime.toLocalDate()) // not the arrival date
    }

    @Test fun dcTxn_commasAndDecimals() {
        val t = ok("DC TXN PKR 43,936.50 ON 25/11/2026 IMTIAZ SUPER MARKET KARACHI PK")
        assertEquals(4393650, t.amountMinor)
        assertEquals("IMTIAZ SUPER MARKET", t.payee)
    }

    @Test fun dcTxn_noSpaceAfterCurrency() {
        assertEquals(195000, ok("DC TXN PKR1950.00 ON 25/11/2026 FOO BAR LAHORE PK").amountMinor)
    }

    @Test fun dcTxn_wholeNumber() {
        assertEquals(500000, ok("DC TXN PKR 5000 ON 25/11/2026 SHELL PETROL PUMP LAHORE PK").amountMinor)
    }

    @Test fun dcTxn_withAvailableBalance() {
        val t = ok("DC TXN PKR 1,000.00 ON 25/11/2026 NAHEED CHEMIST LAHORE PK Avl Bal PKR 12,345.67")
        assertEquals(100000, t.amountMinor)
        assertEquals("NAHEED CHEMIST", t.payee)
        assertEquals(1234567, t.balanceMinor)
    }

    @Test fun dcTxn_multilineBody() {
        assertEquals("FOO BAR", ok("DC TXN PKR 10.00 ON 25/11/2026\nFOO BAR LAHORE PK").payee)
    }

    // ---- ATM (SYNTHETIC amount positions) ----
    @Test fun atm_amountBeforeAt() {
        val t = ok("ATM WDR PKR 10,000.00 AT 12345678 09:55:08")
        assertEquals(1000000, t.amountMinor)
        assertEquals(Channel.ATM, t.channel)
        assertEquals("12345678", t.ref())
        assertEquals(9, t.dateTime.hour); assertEquals(55, t.dateTime.minute); assertEquals(8, t.dateTime.second)
        assertEquals("ATM Cash Withdrawal", t.payee)
    }

    @Test fun atm_amountAfter_viaFallback() {
        assertEquals(500000, ok("ATM WDR AT 99887766 09:55:08 PKR 5,000.00").amountMinor)
    }

    @Test fun atm_noAmount_isFailure() = fails("ATM WDR AT 12345678 09:55:08")

    // ---- Bill payments (SYNTHETIC amount position) ----
    @Test fun bill_lesco() {
        val t = ok("IBK UBPS 1 LINK PAYMENT OF 12345678901234 LAHORE ELECTRIC SUPPLY COMPANY PKR 8,450.00")
        assertEquals(845000, t.amountMinor)
        assertEquals("LAHORE ELECTRIC SUPPLY COMPANY", t.payee)
        assertEquals("12345678901234", t.ref())
        assertEquals(Channel.BILL_PAYMENT, t.channel)
        assertEquals(Direction.DEBIT, t.direction)
    }

    @Test fun bill_sngpl() {
        val t = ok("PKR 2,310.00 IBK UBPS 1 LINK PAYMENT OF 5566778899 SUI NORTHERN GAS")
        assertEquals("SUI NORTHERN GAS", t.payee)
        assertEquals(231000, t.amountMinor)
    }

    @Test fun bill_ptcl() {
        val t = ok("IBK UBPS 1 LINK PAYMENT OF 0423456789 PTCL PKR 3,999.00")
        assertEquals("PTCL", t.payee)
    }

    // ---- Raast (REAL shape, SYNTHETIC identifiers) ----
    @Test fun raast_withMobile() {
        val t = ok("PK-019-261122-155736056-0001 PK36SCBL0000001123456702 03001234567,PK12ABCD0000001234567890 PKR1300.0,2026-11-22 15:57:36")
        assertEquals(130000, t.amountMinor)
        assertEquals(Channel.RAAST, t.channel)
        assertEquals(Direction.DEBIT, t.direction)
        assertEquals("PK36SCBL0000001123456702", t.beneficiaryAccount)
        assertEquals("PK12ABCD0000001234567890", t.accountHint)
        assertEquals("03001234567", t.payee)
        assertEquals(LocalDateTime.of(2026, 11, 22, 15, 57, 36), t.dateTime)
        assertEquals("PK-019-261122-155736056-0001", t.ref())
    }

    @Test fun raast_commaAmount() {
        val t = ok("PK-019-261122-155736056-0002 PK36SCBL0000001123456702 03001234567,PK12ABCD0000001234567890 PKR12,500.50,2026-11-22 15:57:36")
        assertEquals(1250050, t.amountMinor)
    }

    @Test fun raast_noMobile() {
        val t = ok("PK-019-261122-155736056-0003 PK36SCBL0000001123456702,PK12ABCD0000001234567890 PKR700.0,2026-11-22 08:01:02")
        assertEquals(70000, t.amountMinor)
        assertNull(t.payee)
    }

    // ---- IBFT / Funds transfer (SYNTHETIC) ----
    @Test fun ibft_incoming() {
        val t = ok("PKR 25,000.00 IBFT 02/11/2026 123456 ALI RAZA")
        assertEquals(2500000, t.amountMinor)
        assertEquals(Direction.CREDIT, t.direction)
        assertEquals("ALI RAZA", t.payee)
        assertEquals(LocalDate.of(2026, 11, 2), t.dateTime.toLocalDate())
        assertEquals(Channel.IBFT, t.channel)
    }

    @Test fun fundsTransfer_incoming() {
        val t = ok("FUNDS TRANSFER FROM SARA KHAN PKR 15,000.00 received")
        assertEquals(Direction.CREDIT, t.direction)
        assertEquals(Channel.FUNDS_TRANSFER, t.channel)
        assertEquals("SARA KHAN", t.payee)
        assertEquals(1500000, t.amountMinor)
    }

    @Test fun fundsTransfer_debitKeywordOverridesDefault() {
        assertEquals(Direction.DEBIT, ok("PKR 1,000.00 sent via FUNDS TRANSFER").direction)
    }

    // ---- Edge cases ----
    @Test fun indianStyleGrouping() {
        assertEquals(10000000, ok("DC TXN PKR 1,00,000.00 ON 25/11/2026 BIG SHOP LAHORE PK").amountMinor)
    }

    @Test fun otpMessage_isFailure() = fails("Your OTP is 123456. Do not share it with anyone.")
    @Test fun emptyBody_isFailure() = fails("   ")
    @Test fun promoMessage_isFailure() = fails("Get 20% cashback on your next purchase with our card!")

    @Test fun invalidDateFallsBackToArrival() {
        val t = ok("DC TXN PKR 10.00 ON 45/13/2026 SHOP LAHORE PK")
        assertEquals(arrival.toLocalDate(), t.dateTime.toLocalDate())
    }

    // ---- User-defined rule + payee cleaner ----
    @Test fun userRuleWinsOverBuiltIn() {
        val rule = PatternRule(
            id = "user-1", channel = Channel.OTHER, defaultDirection = Direction.DEBIT,
            regex = """SPENT\s+(?<amount>[\d,.]+)\s+AT\s+(?<payee>.+)""",
        )
        val t = (BankParsers.create(BankParsers.GENERIC_PK, listOf(rule)).parse("Spent 1,250.75 at Cafe Zouk", arrival) as ParseResult.Success).tx
        assertEquals(125075, t.amountMinor)
        assertEquals("Cafe Zouk", t.payee)
        assertEquals("user-1", t.ruleId)
    }

    @Test fun brokenUserRuleIsIgnored() {
        val bad = PatternRule("bad", Channel.OTHER, Direction.DEBIT, regex = "(unclosed")
        val p = BankParsers.create(BankParsers.GENERIC_PK, listOf(bad))
        assertIs<ParseResult.Success>(p.parse("DC TXN PKR 1.00 ON 25/11/2026 X LAHORE PK", arrival))
    }

    @Test fun payeeCleaner() {
        assertEquals("ZERI AND MERI", PayeeCleaner.clean("ZERI AND MERI LAHORE PK"))
        assertEquals("SHOP", PayeeCleaner.clean("SHOP 123456"))
        assertNull(PayeeCleaner.clean("  "))
        assertNull(PayeeCleaner.clean(null))
    }

    private fun ParsedTransaction.ref() = reference
}
