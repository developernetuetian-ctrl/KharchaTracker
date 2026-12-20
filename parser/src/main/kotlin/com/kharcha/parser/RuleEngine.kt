package com.kharcha.parser

/** What a rule can see about a transaction. */
data class TxFacts(
    val payee: String?,
    val beneficiaryAccount: String?,
    val accountHint: String?,
    val channel: Channel?,
    val amountMinor: Long,
    val body: String?,
)

data class RuleActions(
    val categoryId: Long? = null,
    val subCategoryId: Long? = null,
    val setType: TxType? = null,
    val fixedOrVariable: FixedOrVariable? = null,
    val needWantSaving: NeedWantSaving? = null,
)

/** All non-null match fields must match (AND). A rule with no match fields never matches. */
data class RuleSpec(
    val id: Long,
    val priority: Int = 0,
    val enabled: Boolean = true,
    val payeeContains: String? = null,
    val payeeEquals: String? = null,
    val beneficiaryAccount: String? = null,
    val accountHint: String? = null,
    val channel: Channel? = null,
    val minAmountMinor: Long? = null,
    val maxAmountMinor: Long? = null,
    val bodyKeyword: String? = null,
    val actions: RuleActions = RuleActions(),
)

object RuleEngine {
    /** Highest priority wins; ties go to the lower (older) id. */
    fun firstMatch(rules: List<RuleSpec>, facts: TxFacts): RuleSpec? =
        rules.asSequence().filter { it.enabled }
            .sortedWith(compareByDescending<RuleSpec> { it.priority }.thenBy { it.id })
            .firstOrNull { matches(it, facts) }

    fun matches(r: RuleSpec, f: TxFacts): Boolean {
        val hasCriteria = listOf(
            r.payeeContains, r.payeeEquals, r.beneficiaryAccount, r.accountHint,
            r.channel, r.minAmountMinor, r.maxAmountMinor, r.bodyKeyword,
        ).any { it != null && it != "" }
        if (!hasCriteria) return false

        r.payeeContains?.takeIf { it.isNotBlank() }?.let {
            if (f.payee?.contains(it.trim(), ignoreCase = true) != true) return false
        }
        r.payeeEquals?.takeIf { it.isNotBlank() }?.let {
            if (f.payee?.trim().equals(it.trim(), ignoreCase = true).not()) return false
        }
        r.beneficiaryAccount?.takeIf { it.isNotBlank() }?.let {
            if (norm(f.beneficiaryAccount) != norm(it)) return false
        }
        r.accountHint?.takeIf { it.isNotBlank() }?.let {
            if (norm(f.accountHint) != norm(it)) return false
        }
        r.channel?.let { if (f.channel != it) return false }
        r.minAmountMinor?.let { if (f.amountMinor < it) return false }
        r.maxAmountMinor?.let { if (f.amountMinor > it) return false }
        r.bodyKeyword?.takeIf { it.isNotBlank() }?.let {
            if (f.body?.contains(it.trim(), ignoreCase = true) != true) return false
        }
        return true
    }

    private fun norm(s: String?) = s?.filterNot { it.isWhitespace() }?.uppercase()
}
