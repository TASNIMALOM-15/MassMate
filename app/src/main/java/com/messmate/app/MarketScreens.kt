package com.messmate.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun categoryName(c: Category) = c.name.ifBlank {
    stringResource(when (c.id) {
        "bazar" -> R.string.cat_bazar
        "rent" -> R.string.cat_rent
        "electricity" -> R.string.cat_electricity
        "wifi" -> R.string.cat_wifi
        "maid" -> R.string.cat_maid
        "bhushi" -> R.string.cat_bhushi
        "maintenance" -> R.string.cat_maintenance
        "cleaning" -> R.string.cat_cleaning
        else -> R.string.cat_other
    })
}

@Composable
private fun categoryLabel(store: MarketStore, id: String) =
    categoryName(store.config.categories.firstOrNull { it.id == id } ?: Category(id, id))

@Composable
private fun statusText(s: String) = stringResource(when (s) {
    "approved" -> R.string.req_approved
    "pending" -> R.string.req_pending
    "rejected" -> R.string.req_rejected
    "void" -> R.string.st_void
    else -> R.string.st_replaced
})

@Composable
private fun Input(value: String, label: Int, modifier: Modifier = Modifier.fillMaxWidth(), number: Boolean = false, change: (String) -> Unit) =
    FlowTextField(value, { if (it.length <= 300) change(it) }, modifier, label = { Text(stringResource(label), maxLines = 1) },
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text))

@Composable
private fun <T> Picker(current: String, options: List<T>, label: @Composable (T) -> String, pick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FlowOutlinedButton({ open = true }) { Text("$current ▾") }
        DropdownMenu(open, { open = false }) {
            options.forEach { o -> DropdownMenuItem({ Text(label(o)) }, { pick(o); open = false }) }
        }
    }
}

@Composable
private fun ExpenseRow(store: MarketStore, e: Expense, open: () -> Unit) = FlowCard(Modifier.fillMaxWidth().clickable(onClick = open)) {
    val compact = Prefs.compact
    Column(Modifier.padding(horizontal = 12.dp, vertical = if (compact) 6.dp else 12.dp)) {
        Row {
            Text((if (Prefs.groupByDate) "" else "${e.day}/${e.ym % 100} · ") + categoryLabel(store, e.category) +
                if (compact) " · " + e.shopperName else "", Modifier.weight(1f), maxLines = 1,
                style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge)
            Text(taka(e.total), style = MaterialTheme.typography.titleSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = LocalFlowColors.current.expense)
        }
        if (!compact) Text(e.shopperName + " · " + e.items.joinToString { it.name }, maxLines = 1, style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
        if (e.status != "approved") { Spacer(Modifier.height(4.dp)); StatusPill(statusText(e.status), toneOf(e.status)) }
        if (e.mismatch) Text(stringResource(R.string.mismatch), color = MaterialTheme.colorScheme.error)
        val open_ = store.objections.count { it.expenseId == e.id && it.reply.isEmpty() }
        if (open_ > 0) Text(stringResource(R.string.objections) + ": $open_", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
fun HomeMarket(store: MarketStore) {
    val now = today()
    val next = store.myDuties.firstOrNull { it >= now.day }
    if (next != null) StatCard(stringResource(R.string.my_duty)) { Text("$next ${monthTitle(now.ym)}") }
    StatCard(stringResource(R.string.recent_market)) {
        if (store.recent.isEmpty()) Text(stringResource(R.string.nothing))
        store.recent.forEach { Text("${it.day}/${it.ym % 100} · ${categoryLabel(store, it.category)} · ${taka(it.total)}") }
    }
}

@Composable
fun MarketTab(store: MarketStore) {
    var adding by remember { mutableStateOf(false) }
    var correcting by remember { mutableStateOf<Expense?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var roster by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var onlyMine by remember { mutableStateOf(false) }
    LaunchedEffect(store) { store.start() }

    if (adding) {
        val done = { adding = false; correcting = null }
        BackHandler(onBack = done)
        ExpenseForm(store, correcting, done)
        return
    }
    val duty = store.duties.any { it.uid == store.me.id }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MonthBar(store.ym) { store.show(it) }
        val counted = store.expenses.counted()
        StatCard(stringResource(R.string.total) + ": " + taka(store.expenses.sum())) {
            val mealIds = store.config.categories.filter { it.meal }.map { it.id }
            Text(stringResource(R.string.meal_cost) + ": " + taka(counted.filter { it.category in mealIds }.sumOf { it.total }))
            val byCat = counted.groupBy { it.category }.map { (id, list) -> categoryLabel(store, id) to list.sumOf { it.total } }
            if (byCat.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                DonutChart(byCat, taka(counted.sumOf { it.total }))
                Spacer(Modifier.height(4.dp))
            }
            byCat.forEach { (name, v) -> KV(name, taka(v)) }
            Text(stringResource(R.string.cash) + ": " + taka(counted.filter { it.payment == "cash" }.sumOf { it.total }) +
                " · " + stringResource(R.string.digital) + ": " + taka(counted.filter { it.payment == "digital" }.sumOf { it.total }))
        }
        if (counted.isNotEmpty()) StatCard(stringResource(R.string.daily_spending)) {
            val last = daysIn(store.ym)
            val perDay = counted.groupBy { it.day }.mapValues { e -> e.value.sumOf { it.total } }
            var view by rememberSaveable { mutableIntStateOf(0) }
            ChartToggle(listOf(stringResource(R.string.chart_daily), stringResource(R.string.chart_total)), view) { view = it }
            val daily = (1..last).map { it.toString() to (perDay[it] ?: 0L) }
            if (view == 0) BarChart(daily, format = { taka(it) })
            else {
                var run = 0L
                LineChart(daily.map { (d, v) -> run += v; d to run }, format = { taka(it) })
            }
        }
        if (store.isManager || duty) FlowButton({ adding = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.add_expense)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FlowOutlinedButton({ roster = true }) { Text(stringResource(R.string.roster)) }
            if (store.me.isController) FlowOutlinedButton({ settings = true }) { Text(stringResource(R.string.settings)) }
        }
        if (store.me.isController && store.pending.isNotEmpty()) {
            Text(stringResource(R.string.req_pending) + " (${store.pending.size})", style = MaterialTheme.typography.titleMedium)
            store.pending.forEach { e -> ExpenseRow(store, e) { if (e.ym != store.ym) store.show(e.ym); selected = e.id } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(onlyMine, { onlyMine = it })
            Text(" " + stringResource(R.string.only_mine))
        }
        var query by rememberSaveable { mutableStateOf("") }
        var catFilter by rememberSaveable { mutableStateOf<String?>(null) }
        var payFilter by rememberSaveable { mutableStateOf<String?>(null) }
        SearchField(query, { query = it })
        FilterChips(store.config.categories.map { it.id to categoryLabel(store, it.id) }, catFilter) { catFilter = it }
        FilterChips(listOf("cash" to stringResource(R.string.cash), "digital" to stringResource(R.string.digital)), payFilter) { payFilter = it }
        val labels = store.expenses.map { it.category }.distinct().associateWith { categoryLabel(store, it) }
        val list = store.expenses.filter {
            (!onlyMine || it.shopperId == store.me.id) && (catFilter == null || it.category == catFilter) &&
                (payFilter == null || it.payment == payFilter) &&
                matches(query, it.note, labels[it.category].orEmpty(), it.shopperName, it.createdByName, plain(it.total),
                    it.items.joinToString(" ") { i -> i.name })
        }
        if (list.isEmpty()) EmptyState(stringResource(R.string.nothing))
        if (Prefs.groupByDate) list.groupBy { it.day }.forEach { (day, rows) ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("$day ${monthTitle(store.ym)}", Modifier.weight(1f))
                Text(taka(rows.counted().sumOf { it.total }), style = MaterialTheme.typography.labelLarge, color = LocalFlowColors.current.semi)
            }
            rows.forEach { e -> ExpenseRow(store, e) { selected = e.id } }
        } else list.forEach { e -> ExpenseRow(store, e) { selected = e.id } }
    }
    store.expenses.firstOrNull { it.id == selected }?.let { e ->
        Detail(store, e, { selected = null }) { correcting = e; selected = null; adding = true }
    }
    if (roster) Roster(store) { roster = false }
    if (settings) MarketSettings(store) { settings = false }
}

@Composable
private fun Detail(store: MarketStore, e: Expense, close: () -> Unit, correct: () -> Unit) {
    var text by remember(e.id) { mutableStateOf("") }
    var image by remember(e.id) { mutableStateOf<Bitmap?>(null) }
    var loading by remember(e.id) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = close,
        title = { Text("${categoryLabel(store, e.category)} · ${taka(e.total)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${e.day} ${monthTitle(e.ym)} · " + stringResource(if (e.payment == "cash") R.string.cash else R.string.digital))
                Text(stringResource(R.string.shopper) + ": " + e.shopperName)
                Text(stringResource(R.string.entered_by) + ": ${e.createdByName}, ${stamp(e.at)}")
                e.items.forEach { Text("${it.name}: ${plain(it.qty)} ${it.unit} × ${taka(it.price)} = ${taka(it.total)}") }
                if (e.note.isNotBlank()) Text(e.note)
                Text(statusText(e.status) + if (e.reason.isBlank()) "" else ": ${e.reason}")
                if (e.replaces.isNotEmpty()) {
                    val old = store.expenses.firstOrNull { it.id == e.replaces }
                    Text(stringResource(R.string.correction_of, old?.let { taka(it.total) } ?: "?"))
                }
                if (e.mismatch) Text(stringResource(R.string.mismatch), color = MaterialTheme.colorScheme.error)
                if (e.receiptId.isEmpty()) Text(stringResource(R.string.no_receipt))
                else if (image == null) FlowOutlinedButton({
                    loading = true
                    scope.launch {
                        try { image = Receipts.load(store.config.receiptUrl, e.receiptId) }
                        catch (x: Exception) { store.error = x.localizedMessage }
                        loading = false
                    }
                }, enabled = !loading) { Text(stringResource(R.string.view_receipt)) }
                image?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth) }

                HorizontalDivider()
                store.objections.filter { it.expenseId == e.id }.forEach { o ->
                    Text("❓ ${o.name}: ${o.text}")
                    if (o.reply.isNotEmpty()) Text("↳ ${o.repliedByName}: ${o.reply}")
                    else if (store.isManager) {
                        var reply by remember(o.id) { mutableStateOf("") }
                        Input(reply, R.string.answer) { reply = it }
                        TextButton({ store.answer(o, reply.trim()) }, enabled = reply.isNotBlank()) { Text(stringResource(R.string.answer)) }
                    }
                }
                Input(text, R.string.objection_hint) { text = it }
                TextButton({ store.object_(e, text.trim()); text = "" }, enabled = text.isNotBlank()) {
                    Text(stringResource(R.string.raise_objection))
                }

                if (store.me.isController && e.status == "pending") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowButton({ store.decide(e, "approved"); close() }) { Text(stringResource(R.string.approve)) }
                    FlowOutlinedButton({ store.decide(e, "rejected", text.trim()); close() }) { Text(stringResource(R.string.reject)) }
                }
                if (e.status == "approved") {
                    if (store.isManager) FlowOutlinedButton(correct) { Text(stringResource(R.string.correct)) }
                    if (store.me.isController) {
                        Text(stringResource(R.string.void_hint), style = MaterialTheme.typography.bodySmall)
                        TextButton({ store.decide(e, "void", text.trim()); close() }, enabled = text.isNotBlank()) {
                            Text(stringResource(R.string.void_entry))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } }
    )
}

private data class Line(val name: String = "", val qty: String = "1", val unit: String = "kg", val price: String = "") {
    fun item(): Item? {
        val q = parseMoney(qty)
        val p = parseMoney(price)
        return if (name.isBlank() || q == null || q == 0L || p == null || p == 0L) null else Item(name.trim(), q, unit, p)
    }
}

@Composable
private fun ExpenseForm(store: MarketStore, original: Expense?, done: () -> Unit) {
    val now = today()
    val month = original?.ym ?: store.ym
    val ownDuties = store.duties.filter { it.uid == store.me.id }
    var day by remember {
        mutableStateOf((original?.day ?: if (!store.isManager) ownDuties.firstOrNull()?.day ?: 1
        else if (month == now.ym) now.day else 1).toString())
    }
    var category by remember { mutableStateOf(original?.category ?: "bazar") }
    var payment by remember { mutableStateOf(original?.payment ?: "cash") }
    var note by remember { mutableStateOf(original?.note ?: "") }
    var shopper by remember { mutableStateOf((original?.shopperId ?: store.me.id) to (original?.shopperName ?: store.me.name)) }
    var lines by remember {
        mutableStateOf(original?.items?.map { Line(it.name, plain(it.qty), it.unit, plain(it.price)) } ?: listOf(Line()))
    }
    var photo by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { photo = it }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val items = lines.mapNotNull { it.item() }
    val total = items.sumOf { it.total }
    val dayNumber = day.toIntOrNull()?.takeIf { d ->
        d in 1..daysIn(month) && (store.isManager || ownDuties.any { it.day == d })
    }
    val receiptNeeded = store.config.receiptUrl.isNotEmpty() && total > store.config.receiptLimit
    val hasReceipt = photo != null || !original?.receiptId.isNullOrEmpty()
    val valid = dayNumber != null && items.size == lines.size && total > 0 && (!receiptNeeded || hasReceipt)

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TextButton(done) { Text("‹ " + stringResource(R.string.back)) }
        Text(stringResource(if (original == null) R.string.add_expense else R.string.correct) + " · " + monthTitle(month),
            style = MaterialTheme.typography.titleLarge)
        Input(day, R.string.date_day, number = true) { day = it }
        if (store.isManager) {
            Picker(categoryLabel(store, category), store.config.categories, { categoryName(it) }) { category = it.id }
            Picker(shopper.second, store.members.filter { it.status == "active" }, { it.name }) { shopper = it.id to it.name }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            listOf("cash" to R.string.cash, "digital" to R.string.digital).forEach { (id, label) ->
                RadioButton(payment == id, { payment = id })
                Text(stringResource(label))
            }
        }
        lines.forEachIndexed { i, line ->
            fun set(l: Line) { lines = lines.toMutableList().also { it[i] = l } }
            Card {
                Column(Modifier.padding(8.dp)) {
                    Input(line.name, R.string.product) { set(line.copy(name = it)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Input(line.qty, R.string.quantity, Modifier.weight(1f), true) { set(line.copy(qty = it)) }
                        Picker(line.unit, listOf("kg", "g", "L", "pcs", "month"), { it }) { set(line.copy(unit = it)) }
                        Input(line.price, R.string.unit_price, Modifier.weight(1f), true) { set(line.copy(price = it)) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(line.item()?.let { taka(it.total) } ?: "—", Modifier.weight(1f))
                        if (lines.size > 1) TextButton({ lines = lines.filterIndexed { j, _ -> j != i } }) {
                            Text(stringResource(R.string.remove))
                        }
                    }
                }
            }
        }
        if (lines.size < 50) TextButton({ lines = lines + Line() }) { Text(stringResource(R.string.add_item)) }
        Input(note, R.string.description) { note = it }
        if (store.config.receiptUrl.isNotEmpty()) FlowOutlinedButton({
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }) { Text(stringResource(if (photo == null) R.string.add_receipt else R.string.receipt_chosen)) }
        if (receiptNeeded && !hasReceipt) Text(stringResource(R.string.receipt_required), color = MaterialTheme.colorScheme.error)
        if (total > store.config.approvalLimit && !store.me.isController) Text(stringResource(R.string.needs_approval))
        Text(stringResource(R.string.total) + ": " + taka(total), style = MaterialTheme.typography.titleLarge)
        FlowButton({
            busy = true
            scope.launch {
                try {
                    val receipt = photo?.let { Receipts.upload(context, store.config.receiptUrl, it) }
                        ?: original?.receiptId.orEmpty()
                    store.add(month, dayNumber!!, category, items, payment, note.trim(), shopper.first, shopper.second, receipt, original)
                    done()
                } catch (x: Exception) { store.error = x.localizedMessage }
                busy = false
            }
        }, Modifier.fillMaxWidth(), enabled = valid && !busy) { Text(stringResource(R.string.save)) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun Roster(store: MarketStore, close: () -> Unit) {
    var day by remember { mutableStateOf("") }
    val number = day.toIntOrNull()?.takeIf { it in 1..daysIn(store.ym) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.roster) + " · " + monthTitle(store.ym)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (store.duties.isEmpty()) Text(stringResource(R.string.nothing))
                store.duties.filter { it.type == "bazar" }.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${d.day}: ${d.name}", Modifier.weight(1f))
                        if (store.isManager) TextButton({ store.removeDuty(d) }) { Text(stringResource(R.string.remove)) }
                    }
                }
                if (store.isManager) {
                    Input(day, R.string.date_day, number = true) { day = it }
                    if (number != null) Picker(stringResource(R.string.assign), store.members.filter { it.status == "active" }, { it.name }) {
                        store.assignDuty(number, it)
                    }
                }
            }
        },
        confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun MarketSettings(store: MarketStore, close: () -> Unit) {
    val c = store.config
    var approval by remember { mutableStateOf(plain(c.approvalLimit)) }
    var receipt by remember { mutableStateOf(plain(c.receiptLimit)) }
    var url by remember { mutableStateOf(c.receiptUrl) }
    var newName by remember { mutableStateOf("") }
    var newMeal by remember { mutableStateOf(false) }
    val a = parseMoney(approval)
    val r = parseMoney(receipt)
    val urlOk = url.isBlank() || url.trim().startsWith("https://script.google.com/")
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.settings)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Input(approval, R.string.approval_limit, number = true) { approval = it }
                Input(receipt, R.string.receipt_limit, number = true) { receipt = it }
                Input(url, R.string.script_url) { url = it }
                HorizontalDivider()
                Input(newName, R.string.new_category) { newName = it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(newMeal, { newMeal = it })
                    Text(stringResource(R.string.in_meal_rate))
                }
            }
        },
        confirmButton = {
            TextButton({
                val added = if (newName.isBlank()) emptyList()
                else listOf(Category("c${System.currentTimeMillis()}", newName.trim().take(30), newMeal))
                store.saveConfig(MarketConfig(a!!, r!!, url.trim(), c.categories + added))
                close()
            }, enabled = a != null && r != null && urlOk) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
    )
}
