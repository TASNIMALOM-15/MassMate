package com.messmate.app

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import java.io.OutputStream

/** A4 landscape, wraps long cells; Android's text engine draws Bangla correctly. */
private fun writePdf(t: Table, out: OutputStream) {
    val doc = PdfDocument()
    val width = 842
    val height = 595
    val margin = 24
    val column = (width - 2 * margin) / t.headers.size.coerceAtLeast(1)
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9f }
    val bold = TextPaint(paint).apply { typeface = Typeface.DEFAULT_BOLD }
    var number = 1
    var page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, number).create())
    var y = margin

    fun layouts(row: List<Any>, p: TextPaint) = row.map {
        val text = it.toString()
        StaticLayout.Builder.obtain(text, 0, text.length, p, (column - 4).coerceAtLeast(10))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setMaxLines(12).build()
    }
    fun draw(cells: List<StaticLayout>) {
        cells.forEachIndexed { i, cell ->
            page.canvas.save()
            page.canvas.translate((margin + i * column).toFloat(), y.toFloat())
            cell.draw(page.canvas)
            page.canvas.restore()
        }
        y += (cells.maxOfOrNull { it.height } ?: 0) + 4
    }

    draw(listOf(StaticLayout.Builder.obtain(t.title, 0, t.title.length, bold, width - 2 * margin).build()))
    draw(layouts(t.headers, bold))
    t.rows.forEach { row ->
        val cells = layouts(row, paint)
        if (y + (cells.maxOfOrNull { it.height } ?: 0) > height - margin) {
            doc.finishPage(page)
            page = doc.startPage(PdfDocument.PageInfo.Builder(width, height, ++number).create())
            y = margin
            draw(layouts(t.headers, bold))
        }
        draw(cells)
    }
    doc.finishPage(page)
    doc.writeTo(out)
    doc.close()
}

private fun save(context: Context, uri: Uri, t: Table, kind: String) {
    context.contentResolver.openOutputStream(uri)!!.use {
        when (kind) {
            "pdf" -> writePdf(t, it)
            "csv" -> it.write(csv(t))
            else -> it.write(xlsx(t))
        }
    }
}

private val REPORTS = listOf(
    "expense" to R.string.rep_expense, "market" to R.string.rep_market, "member" to R.string.rep_member,
    "meals" to R.string.meals, "rice" to R.string.rice, "fixed" to R.string.rep_fixed,
    "payments" to R.string.rep_payments, "dues" to R.string.rep_dues, "cash" to R.string.cash_check,
    "manager" to R.string.rep_manager, "summary" to R.string.rep_summary
)
private val MANAGER_ONLY = setOf("payments", "dues", "cash", "summary")

private suspend fun build(context: Context, store: AccountStore, kind: String, uid: String, title: String): Table {
    fun s(id: Int) = context.getString(id)
    val c = store.config ?: throw CloseBlocked(R.string.month_not_ready)
    val a = store.account(c)
    val ym = store.ym
    val db = FirebaseFirestore.getInstance()
    fun category(id: String): String {
        val own = store.categories.firstOrNull { it.id == id }?.name.orEmpty()
        if (own.isNotBlank()) return own
        val res = context.resources.getIdentifier("cat_$id", "string", context.packageName)
        return if (res == 0) id else s(res)
    }
    fun name(id: String) = c.members[id]?.name ?: store.members.firstOrNull { it.id == id }?.name ?: store.closed[id]?.name ?: id
    suspend fun expenses() = Tenant.col("expenses").whereEqualTo("ym", ym).get().await().documents
    val head = "$title - ${ym % 100}/${ym / 100}"
    fun table(vararg headers: Int, rows: List<List<Any>>) = Table(head, headers.map { s(it) }, rows)

    // frozen rows for a closed month, live ones otherwise
    fun rows(): List<Snapshot> = if (store.closing != null) store.closed.values.toList() else snapshots(
        a, a.bills.keys.associateWith { name(it) } , store.openings,
        store.payments.filter { it.status == "verified" }.groupBy { it.uid }.mapValues { e -> e.value.sumOf { it.amount } },
        store.adjustments.groupBy { it.uid }.mapValues { e -> e.value.sumOf { it.amount } }
    ).map { it.copy(name = name(it.uid)) }

    return when (kind) {
        "expense" -> {
            val spent = store.spentList.groupBy { it.first }.map { (id, l) -> listOf<Any>(category(id), num(l.sumOf { it.second })) }
            table(R.string.description, R.string.total, rows = spent + listOf(listOf<Any>(s(R.string.total), num(store.spentList.sumOf { it.second }))))
        }
        "market" -> table(R.string.date_day, R.string.description, R.string.product, R.string.shopper, R.string.status, R.string.total,
            rows = expenses().sortedBy { it.getLong("day") ?: 0 }.map { d ->
                val items = (d.get("items") as? List<*>).orEmpty().mapNotNull { it as? Map<*, *> }.joinToString("; ") {
                    "${it["name"]} ${plain((it["qty"] as? Number)?.toLong() ?: 0)} ${it["unit"]}"
                }
                listOf<Any>(d.getLong("day") ?: 0L, category(d.getString("category").orEmpty()), items,
                    d.getString("shopperName").orEmpty(), d.getString("status").orEmpty(), num(d.getLong("total") ?: 0))
            })
        "member" -> {
            val r = (if (store.closing != null) store.closed[uid] else {
                val bill = a.bills[uid]
                Snapshot(uid, name(uid), store.openings[uid] ?: 0, bill?.weighted ?: 0, bill?.meal ?: 0,
                    bill?.charges?.sumOf { it.second } ?: 0, bill?.others?.sumOf { it.second } ?: 0,
                    store.adjustment(uid), store.paid(uid))
            }) ?: throw CloseBlocked(R.string.not_in_month)
            Table("$head - ${name(uid)}", listOf(s(R.string.description), s(R.string.total)), listOf(
                R.string.opening to r.opening, R.string.meals to r.meal, R.string.fixed_total to r.fixed,
                R.string.cat_other to r.other, R.string.adjustment to r.adjust, R.string.paid to r.paid,
                R.string.balance_due to r.due
            ).map { listOf<Any>(s(it.first), num(it.second)) } + listOf(listOf<Any>(s(R.string.total_weighted), num(r.weighted))))
        }
        "meals" -> Table(head, listOf(s(R.string.name), s(R.string.breakfast), s(R.string.lunch), s(R.string.dinner), s(R.string.extra1), s(R.string.extra2)),
            c.members.keys.sortedBy { name(it) }.map { id ->
                val now = today()
                val upTo = when { ym < now.ym -> 31; ym == now.ym -> now.day; else -> 0 }
                listOf<Any>(name(id)) + SLOT_IDS.map { store.meals[id].orEmpty().total(it, upTo) }
            })
        "rice" -> {
            val all = store.me.isController || "meal_manager" in store.me.roles
            val query = Tenant.col("rice_ledger").whereEqualTo("ym", ym)
            val ledger = (if (all) query else query.whereEqualTo("uid", store.me.id)).get().await().documents
            val types = Tenant.col("mess_config").document("meals").get().await()
            val slots = DEFAULT_SLOTS.map { it.copy(rice = (((types.get(it.id) as? Map<*, *>)?.get("rice") as? Number)?.toInt() ?: it.rice)) }
            val ids = if (all) c.members.keys.sortedBy { name(it) } else listOf(store.me.id)
            table(R.string.name, R.string.deposit, R.string.used, R.string.left, rows = ids.map { id ->
                val frozen = store.closed[id]
                val given = frozen?.riceGiven ?: ledger.filter { it.getString("uid") == id }.sumOf { it.getLong("amount") ?: 0L }
                val used = frozen?.riceUsed ?: store.meals[id].orEmpty().rice(ym, slots, today()).toLong()
                listOf<Any>(name(id), num(given), num(used), num(given - used))
            })
        }
        "fixed" -> table(R.string.description, R.string.billed, R.string.actual, R.string.difference,
            rows = c.charges.filter { it.active }.groupBy { it.category }.map { (id, _) ->
                val billed = a.bills.values.sumOf { b -> b.charges.filter { it.first.category == id }.sumOf { it.second } }
                val actual = store.spentList.filter { it.first == id }.sumOf { it.second }
                listOf<Any>(category(id), num(billed), num(actual), num(billed - actual))
            })
        "payments" -> table(R.string.date_day, R.string.name, R.string.total, R.string.method, R.string.status, R.string.entered_by,
            rows = store.payments.sortedBy { it.day }.map { listOf<Any>(it.day, it.name, num(it.amount), it.method, it.status, it.createdByName) })
        "dues" -> table(R.string.name, R.string.opening, R.string.total_cost, R.string.paid, R.string.balance_due,
            rows = rows().sortedBy { it.name }.map { listOf<Any>(it.name, num(it.opening), num(it.total + it.adjust), num(it.paid), num(it.due)) })
        "cash" -> {
            val cashIn = store.payments.filter { it.status == "verified" && it.method == "cash" }.sumOf { it.amount }
            val cashOut = store.spentList.filter { it.third == "cash" }.sumOf { it.second }
            val expected = store.closing?.cashExpected ?: expectedCash(c.openingCash, cashIn, cashOut)
            val actual = store.closing?.cashActual ?: c.actualCash
            val lines = mutableListOf(R.string.opening_cash to c.openingCash, R.string.cash_in to cashIn,
                R.string.cash_out to cashOut, R.string.expected_cash to expected)
            if (actual != null) { lines += R.string.actual_cash to actual; lines += R.string.difference to actual - expected }
            table(R.string.description, R.string.total, rows = lines.map { listOf<Any>(s(it.first), num(it.second)) })
        }
        "manager" -> table(R.string.entered_by, R.string.entries, R.string.total,
            rows = expenses().filter { it.getString("status") == "approved" }.groupBy { it.getString("createdByName").orEmpty() }
                .map { (who, list) -> listOf<Any>(who, list.size, num(list.sumOf { it.getLong("total") ?: 0L })) })
        else -> {
            val billed = rows().sumOf { it.total }
            val spent = store.spentList.sumOf { it.second }
            table(R.string.description, R.string.total, rows = listOf(
                R.string.billed to billed, R.string.actual to spent, R.string.difference to billed - spent,
                R.string.balance_due to rows().sumOf { it.due }
            ).map { listOf<Any>(s(it.first), num(it.second)) })
        }
    }
}

@Composable
fun ReportsScreen(store: AccountStore, back: () -> Unit) {
    val context = LocalContext.current
    var table by remember { mutableStateOf<Table?>(null) }
    var request by remember { mutableStateOf<Pair<String, String>?>(null) } // kind to title
    var member by remember { mutableStateOf(store.me.id) }
    var picking by remember { mutableStateOf(false) }
    BackHandler(onBack = back)

    fun write(uri: Uri?, kind: String) {
        val t = table
        if (uri != null && t != null) {
            try { save(context, uri, t, kind) } catch (e: Exception) { store.error = e.localizedMessage }
        }
    }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { write(it, "pdf") }
    val csvFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { write(it, "csv") }
    val excel = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { write(it, "xlsx") }

    LaunchedEffect(request, member, store.config, store.closing, store.meals, store.spentList, store.payments,
        store.openings, store.closed, store.adjustments) {
        val (kind, title) = request ?: return@LaunchedEffect
        table = null
        if (store.config == null) return@LaunchedEffect
        try { table = build(context, store, kind, member, title) }
        catch (e: CloseBlocked) { store.error = context.getString(e.reason) }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) { store.error = e.localizedMessage }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(back) { Text("‹ " + stringResource(R.string.back)) }
        MonthBar(store.ym) { table = null; store.show(it) }
        if (store.config == null) Text(stringResource(R.string.month_not_ready))
        REPORTS.filter { store.isManager || it.first !in MANAGER_ONLY }.forEach { (kind, label) ->
            val title = stringResource(label)
            FilterChip(request?.first == kind, { request = kind to title }, { Text(title) })
        }
        if (store.isManager && request?.first == "member") Box {
            FlowOutlinedButton({ picking = true }) {
                Text((store.members.firstOrNull { it.id == member }?.name ?: store.me.name) + " ▾")
            }
            DropdownMenu(picking, { picking = false }) {
                store.members.forEach { m -> DropdownMenuItem({ Text(m.name) }, { member = m.id; picking = false }) }
            }
        }
        table?.let { t ->
            val file = "MessMate-${request?.first}-${store.ym}"
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowButton({ pdf.launch("$file.pdf") }) { Text("PDF") }
                FlowButton({ csvFile.launch("$file.csv") }) { Text("CSV") }
                FlowButton({ excel.launch("$file.xlsx") }) { Text("Excel") }
            }
            Text(t.title, style = MaterialTheme.typography.titleMedium)
            Column(Modifier.horizontalScroll(rememberScrollState())) {
                (listOf<List<Any>>(t.headers) + t.rows).forEachIndexed { i, row ->
                    Row {
                        row.forEach { cell ->
                            Text(cell.toString(), Modifier.width(110.dp).padding(4.dp),
                                fontWeight = if (i == 0) FontWeight.Bold else null)
                        }
                    }
                    HorizontalDivider(Modifier.width((110 * t.headers.size).dp))
                }
            }
        }
    }
}
