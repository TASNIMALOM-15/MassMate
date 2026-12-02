package com.messmate.app

import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Cells are String or Number. */
data class Table(val title: String, val headers: List<String>, val rows: List<List<Any>>)

fun num(hundred: Long): BigDecimal = BigDecimal.valueOf(hundred, 2)

private fun cellText(v: Any) = if (v is BigDecimal) v.toPlainString() else v.toString()

fun csv(t: Table): ByteArray {
    fun cell(v: Any): String {
        var s = cellText(v)
        // stop spreadsheet apps from running typed text as a formula
        if (v is String && s.isNotEmpty() && s[0] in "=+-@") s = "'$s"
        return "\"" + s.replace("\"", "\"\"") + "\""
    }
    val lines = (listOf<List<Any>>(t.headers) + t.rows).joinToString("\r\n") { row -> row.joinToString(",") { cell(it) } }
    return ("﻿$lines\r\n").toByteArray(Charsets.UTF_8)
}

private fun xml(s: String) = s.filter { it >= ' ' || it == '\n' || it == '\t' }
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** Smallest valid .xlsx: one sheet with inline strings. */
fun xlsx(t: Table): ByteArray {
    val rows = (listOf<List<Any>>(listOf(t.title), t.headers) + t.rows).joinToString("") { row ->
        "<row>" + row.joinToString("") { v ->
            if (v is Number) "<c><v>${cellText(v)}</v></c>"
            else "<c t=\"inlineStr\"><is><t xml:space=\"preserve\">${xml(v.toString())}</t></is></c>"
        } + "</row>"
    }
    val ns = "http://schemas.openxmlformats.org"
    val office = "application/vnd.openxmlformats-officedocument.spreadsheetml"
    val parts = mapOf(
        "[Content_Types].xml" to "<Types xmlns=\"$ns/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/xl/workbook.xml\" ContentType=\"$office.sheet.main+xml\"/>" +
            "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"$office.worksheet+xml\"/></Types>",
        "_rels/.rels" to "<Relationships xmlns=\"$ns/package/2006/relationships\"><Relationship Id=\"rId1\" " +
            "Type=\"$ns/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>",
        "xl/workbook.xml" to "<workbook xmlns=\"$ns/spreadsheetml/2006/main\" xmlns:r=\"$ns/officeDocument/2006/relationships\">" +
            "<sheets><sheet name=\"Report\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
        "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"$ns/package/2006/relationships\"><Relationship Id=\"rId1\" " +
            "Type=\"$ns/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
        "xl/worksheets/sheet1.xml" to "<worksheet xmlns=\"$ns/spreadsheetml/2006/main\"><sheetData>$rows</sheetData></worksheet>"
    )
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        parts.forEach { (name, body) ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(body.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
    return out.toByteArray()
}

/** Frozen result of one member's month. */
data class Snapshot(
    val uid: String, val name: String, val opening: Long, val weighted: Long, val meal: Long,
    val fixed: Long, val other: Long, val adjust: Long, val paid: Long,
    val riceGiven: Long = 0, val riceUsed: Long = 0
) {
    val total get() = meal + fixed + other
    /** Positive = due, negative = advance; carried to the next month. */
    val due get() = balance(opening, total, paid) + adjust
}

/** Everyone with any money in the month is kept, so balances of members who left are still carried. */
fun snapshots(
    account: Account, names: Map<String, String>, openings: Map<String, Long>,
    paid: Map<String, Long>, adjust: Map<String, Long>
): List<Snapshot> = (account.bills.keys + openings.keys + paid.keys + adjust.keys).sorted().map { uid ->
    val bill = account.bills[uid]
    Snapshot(uid, names[uid] ?: uid, openings[uid] ?: 0, bill?.weighted ?: 0, bill?.meal ?: 0,
        bill?.charges?.sumOf { it.second } ?: 0, bill?.others?.sumOf { it.second } ?: 0,
        adjust[uid] ?: 0, paid[uid] ?: 0)
}
