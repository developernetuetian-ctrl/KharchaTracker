package com.kharcha.parser

import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object Csv {
    fun row(cells: List<Any?>): String = cells.joinToString(",") { escape(it?.toString().orEmpty()) }
    fun escape(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun write(out: OutputStream, header: List<String>, rows: List<List<Any?>>) {
        out.write("﻿".toByteArray()) // BOM so Excel reads UTF-8 correctly
        out.write((row(header) + "\r\n").toByteArray())
        rows.forEach { out.write((row(it) + "\r\n").toByteArray()) }
    }
}

class XlsxSheet(val name: String, val rows: List<List<Any?>>)

/** Minimal dependency-free .xlsx writer (inline strings, no styles). Numbers stay numeric. */
object Xlsx {
    fun write(out: OutputStream, sheets: List<XlsxSheet>) {
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) {
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
            val n = sheets.size
            put(
                "[Content_Types].xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
                    (1..n).joinToString("") { """<Override PartName="/xl/worksheets/sheet$it.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""" } + "</Types>",
            )
            put(
                "_rels/.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            )
            put(
                "xl/workbook.xml",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""" +
                    sheets.mapIndexed { i, s -> """<sheet name="${esc(safeName(s.name))}" sheetId="${i + 1}" r:id="rId${i + 1}"/>""" }.joinToString("") + "</sheets></workbook>",
            )
            put(
                "xl/_rels/workbook.xml.rels",
                """<?xml version="1.0" encoding="UTF-8" standalone="yes"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
                    (1..n).joinToString("") { """<Relationship Id="rId$it" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$it.xml"/>""" } + "</Relationships>",
            )
            sheets.forEachIndexed { i, s -> put("xl/worksheets/sheet${i + 1}.xml", sheetXml(s)) }
        }
    }

    private fun sheetXml(s: XlsxSheet): String {
        val sb = StringBuilder("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
        s.rows.forEachIndexed { r, row ->
            sb.append("""<row r="${r + 1}">""")
            row.forEachIndexed { c, v ->
                val ref = col(c) + (r + 1)
                when (v) {
                    null -> {}
                    is Number -> sb.append("""<c r="$ref"><v>$v</v></c>""")
                    else -> sb.append("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${esc(v.toString())}</t></is></c>""")
                }
            }
            sb.append("</row>")
        }
        return sb.append("</sheetData></worksheet>").toString()
    }

    private fun col(i: Int): String {
        var n = i; val sb = StringBuilder()
        do { sb.insert(0, 'A' + n % 26); n = n / 26 - 1 } while (n >= 0)
        return sb.toString()
    }

    private fun safeName(s: String) = s.replace(Regex("[\\[\\]:*?/\\\\]"), "-").take(31)

    private fun esc(s: String) = buildString {
        for (ch in s) when {
            ch == '&' -> append("&amp;"); ch == '<' -> append("&lt;"); ch == '>' -> append("&gt;"); ch == '"' -> append("&quot;")
            ch.code < 32 && ch != '\n' && ch != '\t' && ch != '\r' -> {}
            else -> append(ch)
        }
    }
}

/** Builds a starting-point regex from a raw SMS so the user only has to tweak it. */
object RegexSuggester {
    private val TOKENS = listOf(
        "amount" to Regex("""(?:PKR|RS\.?)\s*\d[\d,]*(?:\.\d+)?""", RegexOption.IGNORE_CASE),
        "date" to Regex("""\b\d{4}-\d{2}-\d{2}\b|\b\d{1,2}[-/]\d{1,2}[-/]\d{2,4}\b"""),
        "time" to Regex("""\b\d{2}:\d{2}(?::\d{2})?\b"""),
        "account" to Regex("""(?<=ending with |ending |ending in )\d{4}\b""", RegexOption.IGNORE_CASE),
        "digits" to Regex("""\b\d{6,}\b"""),
    )

    fun suggest(body: String): String {
        val text = body.replace(Regex("\\s+"), " ").trim()
        data class Hit(val range: IntRange, val name: String)
        val hits = ArrayList<Hit>()
        for ((name, rx) in TOKENS) {
            val m = rx.find(text) ?: continue
            if (name == "digits") rx.findAll(text).forEach { x -> if (hits.none { it.range.overlaps(x.range) }) hits += Hit(x.range, name) }
            else if (hits.none { it.range.overlaps(m.range) }) hits += Hit(m.range, name)
        }
        hits.sortBy { it.range.first }
        val sb = StringBuilder(); var pos = 0
        for (h in hits) {
            sb.append(literal(text.substring(pos, h.range.first)))
            sb.append(
                when (h.name) {
                    "amount" -> """(?<cur>[A-Z]{3})\s*(?<amount>\d[\d,]*(?:\.\d+)?)"""
                    "date" -> """(?<date>\d{1,2}[-/]\d{1,2}[-/]\d{2,4}|\d{4}-\d{2}-\d{2})"""
                    "time" -> """(?<time>\d{2}:\d{2}(?::\d{2})?)"""
                    "account" -> """(?<account>\d{4})"""
                    else -> """\d+"""
                }
            )
            pos = h.range.last + 1
        }
        sb.append(literal(text.substring(pos)))
        return sb.toString()
    }

    private fun IntRange.overlaps(o: IntRange) = first <= o.last && o.first <= last

    private fun literal(s: String) = buildString {
        for (c in s) when {
            c == ' ' -> append("""\s+""")
            c.isLetterOrDigit() -> append(c)
            else -> append('\\').append(c)
        }
    }
}
