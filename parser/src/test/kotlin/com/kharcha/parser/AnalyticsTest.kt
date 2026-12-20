package com.kharcha.parser

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.ZipInputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AnalyticsTest {
    private val zone = ZoneId.of("UTC")
    private fun ms(y: Int, m: Int, d: Int, h: Int = 12) = LocalDateTime.of(y, m, d, h, 0).atZone(zone).toInstant().toEpochMilli()
    private var nextId = 1L
    private fun tx(amount: Long, date: Long, type: TxType = TxType.EXPENSE, payee: String? = "P", cat: Long? = 1, block: (TxRec) -> TxRec = { it }) =
        block(TxRec(nextId++, amount, type, date, payee = payee, categoryId = cat))

    @Test fun periods_calendarMonth() {
        val p = Periods.containing(LocalDate.of(2026, 11, 28), 1)
        assertEquals(LocalDate.of(2026, 11, 1), p.start); assertEquals(LocalDate.of(2026, 12, 1), p.endExclusive)
    }

    @Test fun periods_salaryCycle() {
        assertEquals(LocalDate.of(2026, 10, 25), Periods.containing(LocalDate.of(2026, 11, 24), 25).start)
        assertEquals(LocalDate.of(2026, 11, 25), Periods.containing(LocalDate.of(2026, 11, 25), 25).start)
        assertEquals(LocalDate.of(2026, 10, 25), Periods.shift(Periods.containing(LocalDate.of(2026, 11, 28), 25), -1).start)
    }

    @Test fun spending_excludesOwnTransferAndIncome_refundsSubtract() {
        val l = listOf(
            tx(1000, 0), tx(500, 0, TxType.OWN_TRANSFER), tx(9000, 0, TxType.INCOME), tx(200, 0, TxType.REFUND),
        )
        assertEquals(800, Analytics.totalSpent(l)); assertEquals(9000, Analytics.totalIncome(l))
    }

    @Test fun spendByHead_usesSplits() {
        val split = tx(43936_00, 0, cat = null) { it.copy(splits = listOf(SplitRec(30000_00, 1), SplitRec(13936_00, 2))) }
        val m = Analytics.spendByHead(listOf(split, tx(100, 0, cat = 1), tx(50, 0, cat = null)))
        assertEquals(30000_00 + 100, m[1]); assertEquals(13936_00, m[2]); assertEquals(50, m[null])
    }

    @Test fun topPayees_andLargest() {
        val l = listOf(tx(100, 0, payee = "A"), tx(300, 0, payee = "B"), tx(250, 0, payee = "A"))
        assertEquals(listOf("B" to 300L, "A" to 350L).sortedByDescending { it.second }, Analytics.topPayees(l, 2))
        assertEquals(300, Analytics.largest(l, 1).first().amountMinor)
    }

    @Test fun payeeless_usesCard() {
        assertEquals("Card ••4702", Analytics.payeeKey(tx(1, 0, payee = null) { it.copy(accountHint = "4702") }))
    }

    @Test fun fixedVariableAndNeedWant() {
        val l = listOf(
            tx(100, 0) { it.copy(fixedOrVariable = FixedOrVariable.FIXED, needWantSaving = NeedWantSaving.NEED) },
            tx(200, 0) { it.copy(fixedOrVariable = FixedOrVariable.VARIABLE, needWantSaving = NeedWantSaving.WANT) },
            tx(50, 0),
        )
        assertEquals(Triple(100L, 200L, 50L), Analytics.fixedVsVariable(l))
        assertEquals(100L, Analytics.needWantSaving(l)[NeedWantSaving.NEED])
        assertEquals(50L, Analytics.needWantSaving(l)[null])
    }

    @Test fun channels() {
        val l = listOf(tx(100, 0) { it.copy(channel = Channel.CARD) }, tx(40, 0) { it.copy(channel = Channel.ATM) }, tx(10, 0))
        assertEquals(100L, Analytics.channelBreakdown(l)[Channel.CARD]); assertEquals(10L, Analytics.channelBreakdown(l)[null])
    }

    @Test fun trends_zeroFilled() {
        val p = Period(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 15))
        val l = listOf(tx(100, ms(2026, 11, 2)), tx(50, ms(2026, 11, 3)), tx(70, ms(2026, 11, 12)))
        val d = Analytics.dailyTrend(l, p, zone)
        assertEquals(14, d.size); assertEquals(100L, d[1].second); assertEquals(0L, d[0].second)
        val w = Analytics.weeklyTrend(l, p, zone)
        assertEquals(150L, w.first { it.first == LocalDate.of(2026, 11, 2) }.second) // 2 Nov 2026 is a Monday
        assertEquals(0L, w.first { it.first == LocalDate.of(2026, 10, 26) }.second) // Sun 1 Nov falls in the previous week
    }

    @Test fun smallLeaks() {
        val l = List(4) { tx(300, 0, payee = "Tea Stall") } + List(2) { tx(250, 0, payee = "Bakery") } + tx(900000, 0, payee = "Big")
        val r = Analytics.smallLeaks(l, 100000)
        assertEquals(1, r.size); assertEquals("Tea Stall", r[0].key); assertEquals(4, r[0].count); assertEquals(1200, r[0].totalMinor)
    }

    @Test fun recurring_monthlySimilar() {
        val l = listOf(tx(1000_00, ms(2026, 8, 5), payee = "Gym"), tx(1000_00, ms(2026, 9, 5), payee = "Gym"), tx(1050_00, ms(2026, 10, 6), payee = "Gym"), tx(777_00, ms(2026, 10, 7), payee = "Random"))
        val r = Analytics.recurring(l, zone)
        assertEquals(listOf("Gym"), r.map { it.key })
    }

    @Test fun recurring_dissimilarAmountsNotFlagged() {
        val l = listOf(tx(1000, ms(2026, 8, 5), payee = "X"), tx(5000, ms(2026, 9, 5), payee = "X"), tx(9000, ms(2026, 10, 5), payee = "X"))
        assertTrue(Analytics.recurring(l, zone).isEmpty())
    }

    @Test fun spikes() {
        val r = Analytics.spikes(mapOf(1L to 1600L, 2L to 1000L, 3L to 500L), listOf(mapOf(1L to 1000L, 2L to 1000L), mapOf(1L to 1000L, 2L to 1000L), mapOf(1L to 1000L, 2L to 1000L)))
        assertEquals(listOf(1L), r.map { it.categoryId }); assertEquals(1000L, r[0].averageMinor)
    }

    @Test fun spikes_exactlyAtThresholdIsNotSpike() =
        assertTrue(Analytics.spikes(mapOf(1L to 1500L), listOf(mapOf(1L to 1000L))).isEmpty())

    @Test fun duplicates_within24h() {
        val a = tx(500, ms(2026, 11, 1, 10)); val b = tx(500, ms(2026, 11, 2, 9)); val c = tx(500, ms(2026, 11, 4, 9))
        assertEquals(listOf(DuplicateRec(a.id, b.id)), Analytics.duplicates(listOf(a, b, c)))
    }

    @Test fun balanceGaps_flagsMissingSms() {
        val l = listOf(
            tx(100, 1000) { it.copy(balanceAfterMinor = 900) },
            tx(50, 2000) { it.copy(balanceAfterMinor = 850) },
            tx(25, 3000) { it.copy(balanceAfterMinor = 600) }, // 250 missing
            tx(400, 4000, TxType.INCOME) { it.copy(balanceAfterMinor = 1000) },
        )
        val g = Analytics.balanceGaps(l)
        assertEquals(1, g.size); assertEquals(825, g[0].expectedMinor); assertEquals(600, g[0].actualMinor)
    }

    @Test fun reconcile_summary() {
        val r = Analytics.reconcile(10000, listOf(tx(300, 0), tx(5000, 0, TxType.INCOME)))
        assertEquals(14700, r.closingMinor)
    }

    @Test fun suggestBudgets_roundsAverage() {
        val r = Analytics.suggestBudgets(listOf(mapOf(1L to 100_00L), mapOf(1L to 200_00L), mapOf(1L to 150_00L)))
        assertEquals(150_00L, r[1L])
    }

    // ---- export ----
    @Test fun csvEscaping() = assertEquals("a,\"b,\"\"c\"\"\",d", Csv.row(listOf("a", "b,\"c\"", "d")))

    @Test fun xlsx_isValidZipWithSheets() {
        val out = ByteArrayOutputStream()
        Xlsx.write(out, listOf(XlsxSheet("Transactions", listOf(listOf("Amount", "Payee"), listOf(1950.5, "A & B <x>"))), XlsxSheet("Rules", listOf(listOf("x")))))
        val names = ArrayList<String>(); val contents = HashMap<String, String>()
        ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { z ->
            generateSequence { z.nextEntry }.forEach { names += it.name; contents[it.name] = z.readBytes().toString(Charsets.UTF_8) }
        }
        assertTrue("xl/worksheets/sheet2.xml" in names && "xl/workbook.xml" in names)
        assertTrue(contents["xl/worksheets/sheet1.xml"]!!.contains("<v>1950.5</v>") && contents["xl/worksheets/sheet1.xml"]!!.contains("A &amp; B &lt;x&gt;"))
    }

    // ---- regex suggester ----
    @Test fun suggester_roundTripsRealSms() {
        val sms = "Dear Client, PKR 1581.00 paid on 28-11-26 using Debit Card no. ending with 4702."
        val rule = PatternRule("u", Channel.CARD, Direction.DEBIT, RegexSuggester.suggest(sms))
        val r = BankParsers.create("none", listOf(rule)).parse("Dear Client, PKR 77.50 paid on 01-11-26 using Debit Card no. ending with 1111.", LocalDateTime.of(2026, 11, 2, 9, 0))
        assertTrue(r is ParseResult.Success, "$r")
        assertEquals(7750, (r as ParseResult.Success).tx.amountMinor)
        assertEquals("1111", r.tx.accountHint)
    }
}
