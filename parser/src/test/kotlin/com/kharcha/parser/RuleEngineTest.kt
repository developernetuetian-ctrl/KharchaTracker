package com.kharcha.parser

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuleEngineTest {
    private val f = TxFacts("ZERI AND MERI", "PK36SCBL0000001123456702", "4702", Channel.CARD, 195000, "DC TXN PKR 1950.00 ...")
    private fun r(id: Long = 1, prio: Int = 0, enabled: Boolean = true, cat: Long = 10, block: (RuleSpec) -> RuleSpec = { it }) =
        block(RuleSpec(id = id, priority = prio, enabled = enabled, actions = RuleActions(categoryId = cat)))

    @Test fun payeeContains_caseInsensitive() =
        assertTrue(RuleEngine.matches(r { it.copy(payeeContains = "zeri") }, f))

    @Test fun payeeContains_missPayee() =
        assertFalse(RuleEngine.matches(r { it.copy(payeeContains = "foo") }, f))

    @Test fun payeeEquals_exactOnly() {
        assertTrue(RuleEngine.matches(r { it.copy(payeeEquals = "zeri and meri") }, f))
        assertFalse(RuleEngine.matches(r { it.copy(payeeEquals = "zeri") }, f))
    }

    @Test fun nullPayee_neverMatchesPayeeRule() =
        assertFalse(RuleEngine.matches(r { it.copy(payeeContains = "x") }, f.copy(payee = null)))

    @Test fun beneficiaryAccount_ignoresSpacesAndCase() =
        assertTrue(RuleEngine.matches(r { it.copy(beneficiaryAccount = "pk36 scbl 0000001123456702") }, f))

    @Test fun cardLast4() {
        assertTrue(RuleEngine.matches(r { it.copy(accountHint = "4702") }, f))
        assertFalse(RuleEngine.matches(r { it.copy(accountHint = "1111") }, f))
    }

    @Test fun channel() {
        assertTrue(RuleEngine.matches(r { it.copy(channel = Channel.CARD) }, f))
        assertFalse(RuleEngine.matches(r { it.copy(channel = Channel.ATM) }, f))
    }

    @Test fun amountRangeInclusive() {
        assertTrue(RuleEngine.matches(r { it.copy(minAmountMinor = 195000, maxAmountMinor = 195000) }, f))
        assertFalse(RuleEngine.matches(r { it.copy(minAmountMinor = 195001) }, f))
        assertFalse(RuleEngine.matches(r { it.copy(maxAmountMinor = 194999) }, f))
    }

    @Test fun bodyKeyword() {
        assertTrue(RuleEngine.matches(r { it.copy(bodyKeyword = "dc txn") }, f))
        assertFalse(RuleEngine.matches(r { it.copy(bodyKeyword = "atm") }, f))
    }

    @Test fun allFieldsMustMatch() {
        assertTrue(RuleEngine.matches(r { it.copy(accountHint = "4702", minAmountMinor = 100000, maxAmountMinor = 200000) }, f))
        assertFalse(RuleEngine.matches(r { it.copy(accountHint = "4702", maxAmountMinor = 100) }, f))
    }

    @Test fun emptyRuleMatchesNothing() = assertFalse(RuleEngine.matches(r(), f))

    @Test fun priorityThenId_andDisabledSkipped() {
        val a = r(id = 1, prio = 0, cat = 1) { it.copy(accountHint = "4702") }
        val b = r(id = 2, prio = 5, cat = 2) { it.copy(accountHint = "4702") }
        val c = r(id = 3, prio = 9, cat = 3, enabled = false) { it.copy(accountHint = "4702") }
        assertEquals(2, RuleEngine.firstMatch(listOf(a, b, c), f)?.id)
        val d = r(id = 4, prio = 5, cat = 4) { it.copy(accountHint = "4702") }
        assertEquals(2, RuleEngine.firstMatch(listOf(d, b), f)?.id)
    }

    @Test fun noMatch_returnsNull() = assertNull(RuleEngine.firstMatch(listOf(r { it.copy(payeeContains = "zzz") }), f))
}
