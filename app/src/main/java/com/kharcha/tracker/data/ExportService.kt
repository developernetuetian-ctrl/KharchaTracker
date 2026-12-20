package com.kharcha.tracker.data

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.kharcha.parser.Analytics
import com.kharcha.parser.Csv
import com.kharcha.parser.TxType
import com.kharcha.parser.Xlsx
import com.kharcha.parser.XlsxSheet
import com.kharcha.tracker.data.db.AppDatabase
import com.kharcha.tracker.data.db.TransactionEntity
import com.kharcha.tracker.util.Money
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ExportService @Inject constructor(private val db: AppDatabase) {
    private val zone = ZoneId.systemDefault()
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(zone)

    private class Lookup(val heads: Map<Long, String>, val subs: Map<Long, String>)

    private suspend fun lookup(): Lookup {
        val cats = db.categoryDao().active() // archived heads still resolve below
        val all = (cats).associate { it.id to it.name }.toMutableMap()
        // include archived heads
        val everything = db.categoryDao().observeAllOnce()
        everything.forEach { all[it.id] = it.name }
        return Lookup(all, db.categoryDao().allSubsOnce().associate { it.id to it.name })
    }

    private val header = listOf("Date", "Type", "Amount", "Currency", "Payee", "Channel", "Head", "Sub-category", "Fixed/Variable", "Need/Want", "Card/Account", "Beneficiary", "Reference", "Status", "Note")

    private fun row(t: TransactionEntity, l: Lookup): List<Any?> = listOf(
        fmt.format(Instant.ofEpochMilli(t.dateTime)), t.type.name, t.amountMinor / 100.0, t.currency, t.payee, t.channel?.name,
        t.categoryId?.let { l.heads[it] }, t.subCategoryId?.let { l.subs[it] }, t.fixedOrVariable?.name, t.needWantSaving?.name,
        t.accountHint, t.beneficiaryAccount, t.reference, t.status.name, t.note,
    )

    suspend fun writeCsv(out: OutputStream, txs: List<TransactionEntity>) {
        val l = lookup()
        Csv.write(out, header, txs.map { row(it, l) })
    }

    suspend fun writeXlsx(out: OutputStream, txs: List<TransactionEntity>) {
        val l = lookup()
        val splits = db.splitDao().all().groupBy { it.transactionId }
        val recs = txs.map { it.toRec(splits[it.id].orEmpty()) }
        val byHead = Analytics.spendByHead(recs)
        val total = byHead.values.sum().coerceAtLeast(1)
        val summary = listOf<List<Any?>>(listOf("Head", "Spent", "% of total")) +
            byHead.entries.sortedByDescending { it.value }.map { listOf(it.key?.let { k -> l.heads[k] } ?: "Uncategorized", it.value / 100.0, Math.round(it.value * 1000.0 / total) / 10.0) }
        val top = listOf<List<Any?>>(header) + txs.filter { it.type == TxType.EXPENSE }.sortedByDescending { it.amountMinor }.take(20).map { row(it, l) }
        val credits = listOf<List<Any?>>(header) + txs.filter { it.type == TxType.INCOME }.map { row(it, l) }
        val rules = listOf<List<Any?>>(listOf("Priority", "Enabled", "Payee equals", "Payee contains", "Card", "Account", "Channel", "Min", "Max", "Keyword", "Head", "Sub", "Mark as")) +
            db.ruleDao().all().map {
                listOf(it.priority, it.enabled, it.payeeEquals, it.payeeContains, it.accountHint, it.beneficiaryAccount, it.channel?.name,
                    it.minAmountMinor?.div(100.0), it.maxAmountMinor?.div(100.0), it.bodyKeyword, it.categoryId?.let { c -> l.heads[c] }, it.subCategoryId?.let { s -> l.subs[s] }, it.setType?.name)
            }
        Xlsx.write(out, listOf(
            XlsxSheet("Transactions", listOf<List<Any?>>(header) + txs.map { row(it, l) }),
            XlsxSheet("Summary by Head", summary), XlsxSheet("Top Expenses", top), XlsxSheet("Credits", credits), XlsxSheet("Rules", rules),
        ))
    }

    suspend fun writePdf(out: OutputStream, title: String, txs: List<TransactionEntity>, currency: String) {
        val l = lookup()
        val splits = db.splitDao().all().groupBy { it.transactionId }
        val recs = txs.map { it.toRec(splits[it.id].orEmpty()) }
        val doc = PdfDocument()
        val body = Paint().apply { textSize = 11f }
        val bold = Paint().apply { textSize = 12f; typeface = Typeface.DEFAULT_BOLD }
        val h1 = Paint().apply { textSize = 20f; typeface = Typeface.DEFAULT_BOLD }
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
        var y = 50f
        fun line(text: String, p: Paint = body, gap: Float = 17f) {
            if (y > 800f) { doc.finishPage(page); page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, ++pageNo).create()); y = 50f }
            page.canvas.drawText(text, 40f, y, p); y += gap
        }
        line(title, h1, 30f)
        line("Spent ${Money.format(Analytics.totalSpent(recs), currency)}   Income ${Money.format(Analytics.totalIncome(recs), currency)}   Net ${Money.format(Analytics.totalIncome(recs) - Analytics.totalSpent(recs), currency)}", bold, 26f)
        line("Spending by head", bold)
        val byHead = Analytics.spendByHead(recs); val total = byHead.values.sum().coerceAtLeast(1)
        byHead.entries.sortedByDescending { it.value }.forEach { line("${(it.key?.let { k -> l.heads[k] } ?: "Uncategorized").take(34).padEnd(36)} ${Money.format(it.value, currency).padStart(16)}   ${"%.1f".format(it.value * 100.0 / total)}%") }
        line("", body, 10f); line("Top payees", bold)
        Analytics.topPayees(recs, 10).forEach { line("${it.first.take(34).padEnd(36)} ${Money.format(it.second, currency).padStart(16)}") }
        line("", body, 10f); line("Largest expenses", bold)
        Analytics.largest(recs, 10).forEach { line("${fmt.format(Instant.ofEpochMilli(it.dateMillis)).take(10)}  ${Analytics.payeeKey(it).take(30).padEnd(32)} ${Money.format(it.amountMinor, currency).padStart(16)}") }
        doc.finishPage(page)
        doc.writeTo(out); doc.close()
    }
}
