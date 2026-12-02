package com.messmate.app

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
private fun Entry(value: String, label: String, number: Boolean = true, change: (String) -> Unit) =
    FlowTextField(value, { if (it.length <= 100) change(it) }, Modifier.fillMaxWidth(), label = { Text(label) },
        keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Decimal else KeyboardType.Text))

@Composable
private fun KeyValue(label: String, value: String) = Row(Modifier.fillMaxWidth()) {
    Text(label, Modifier.weight(1f))
    Text(value)
}

@Composable
private fun balanceText(v: Long) =
    stringResource(if (v > 0) R.string.due else R.string.advance) + " " + taka(kotlin.math.abs(v))

@Composable
private fun payStatus(s: String) = stringResource(when (s) {
    "verified" -> R.string.verified
    "rejected" -> R.string.req_rejected
    "reversed" -> R.string.st_void
    else -> R.string.req_pending
})

@Composable
fun categoryOf(store: AccountStore, id: String) =
    categoryName(store.categories.firstOrNull { it.id == id } ?: Category(id, id))

@Composable
fun chargeName(store: AccountStore, c: Charge) = if (c.name.isNotBlank()) c.name else categoryOf(store, c.category)

@Composable
private fun Statement(store: AccountStore, c: MonthConfig, a: Account, uid: String) {
    if (store.closing != null) {
        val s = store.closed[uid]
        if (s == null) { Text(stringResource(R.string.not_in_month)); return }
        KeyValue(stringResource(R.string.opening), taka(s.opening))
        KeyValue(stringResource(R.string.meal_share, hundredths(s.weighted.toInt()), taka(store.closing!!.rate)), taka(s.meal))
        KeyValue(stringResource(R.string.fixed_total), taka(s.fixed))
        KeyValue(stringResource(R.string.cat_other), taka(s.other))
        if (s.adjust != 0L) KeyValue(stringResource(R.string.adjustment), taka(s.adjust))
        KeyValue(stringResource(R.string.paid), taka(s.paid))
        Text(balanceText(s.due), style = MaterialTheme.typography.headlineSmall)
        return
    }
    val bill = a.bills[uid]
    if (bill == null) { Text(stringResource(R.string.not_in_month)); return }
    val opening = store.openings[uid] ?: 0L
    val paid = store.paid(uid)
    val adjust = store.adjustment(uid)
    val result = balance(opening, bill.total, paid) + adjust
    KeyValue(stringResource(R.string.opening), taka(opening))
    KeyValue(stringResource(R.string.meal_share, hundredths(bill.weighted.toInt()), taka(a.rate)), taka(bill.meal))
    bill.charges.forEach { KeyValue(chargeName(store, it.first), taka(it.second)) }
    bill.others.forEach { KeyValue(categoryOf(store, it.first), taka(it.second)) }
    store.adjustments.filter { it.uid == uid }.forEach {
        KeyValue(stringResource(R.string.adjustment) + " (${it.refYm % 100}/${it.refYm / 100}): ${it.reason}", taka(it.amount))
    }
    HorizontalDivider()
    KeyValue(stringResource(R.string.total_cost), taka(bill.total))
    KeyValue(stringResource(R.string.paid), taka(paid))
    Text(balanceText(result), style = MaterialTheme.typography.headlineSmall,
        color = if (result > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
}

@Composable
fun HomeAccounts(store: AccountStore, meal: MealStore) {
    LaunchedEffect(store) { store.start() }
    AccountOverview(store, meal)
}

@Composable
fun AccountsTab(store: AccountStore, meal: MealStore) {
    LaunchedEffect(store) { store.start() }
    var reports by remember { mutableStateOf(false) }
    var closingNow by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    if (reports) {
        ReportsScreen(store) { reports = false }
        return
    }
    var paying by remember { mutableStateOf(false) }
    var setup by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    val c = store.config
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MonthBar(store.ym) { store.show(it) }
        FlowButton({ reports = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.reports)) }
        store.closing?.let { k ->
            StatCard(stringResource(R.string.month_closed)) {
                Text("${k.byName} · ${stamp(k.at)}")
                Text(stringResource(R.string.role_meal_manager) + ": " + k.mealManagers.values.joinToString())
                Text(stringResource(R.string.role_market_manager) + ": " + k.marketManagers.values.joinToString())
            }
        }
        val before = store.previousClosing
        if (before != null && store.isManager && !store.accepted &&
            ("meal_manager" in store.me.roles || "market_manager" in store.me.roles)) {
            FlowButton({ store.accept() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.accept_handover)) }
        }
        if (store.me.isController && store.closing == null) {
            FlowOutlinedButton({ adjusting = true }) { Text(stringResource(R.string.add_adjustment)) }
            if (c != null) FlowOutlinedButton({ closingNow = true }) { Text(stringResource(R.string.close_month)) }
        }
        if (store.me.isController && store.closing == null) {
            if (c == null || store.missing().isNotEmpty()) FlowButton({ store.prepareMonth() }, Modifier.fillMaxWidth()) {
                Text(stringResource(if (c == null) R.string.start_month else R.string.add_members, store.missing().size))
            }
            if (c != null) FlowOutlinedButton({ setup = true }) { Text(stringResource(R.string.month_setup)) }
        }
        if (store.closing == null) FlowButton({ paying = true }, Modifier.fillMaxWidth()) {
            Text(stringResource(if (store.isManager) R.string.receive_payment else R.string.report_payment))
        }

        if (c == null) Text(stringResource(R.string.month_not_ready))
        else {
            val a = store.account(c)
            StatCard(stringResource(R.string.my_account)) { Statement(store, c, a, store.me.id) }
            if (c.members[store.me.id] != null) MealHistoryCard(store, meal, a.rate)
            if (store.isManager && store.closing == null) DuesCard(store, c, a)
            StatCard(stringResource(R.string.mess_summary)) {
                KeyValue(stringResource(R.string.meal_cost), taka(a.mealCost))
                KeyValue(stringResource(R.string.total_weighted), hundredths(a.totalWeighted.toInt()))
                KeyValue(stringResource(R.string.meal_rate), taka(a.rate))
                val now = today()
                val upTo = when { store.ym < now.ym -> 31; store.ym == now.ym -> now.day; else -> 0 }
                // person-days that actually had a meal
                val personDays = c.members.keys.sumOf { uid ->
                    store.meals[uid].orEmpty().values.flatMap { days -> days.filter { it.value > 0 && it.key.toInt() <= upTo }.keys }
                        .toSet().size
                }
                KeyValue(stringResource(R.string.planned_budget), taka(c.budget * personDays))
                if (a.undistributed > 0) Text(stringResource(R.string.undistributed, taka(a.undistributed)),
                    color = MaterialTheme.colorScheme.error)
            }
            StatCard(stringResource(R.string.charge_vs_actual)) {
                c.charges.filter { it.active }.groupBy { it.category }.forEach { (category, charges) ->
                    val billed = a.bills.values.sumOf { b -> b.charges.filter { it.first.category == category }.sumOf { it.second } }
                    val actual = store.spentList.filter { it.first == category }.sumOf { it.second }
                    KeyValue("${categoryOf(store, category)}: ${taka(billed)} − ${taka(actual)}", taka(billed - actual))
                }
            }
            if (store.isManager) {
                val received = store.payments.filter { it.status == "verified" }
                fun cashFlow(method: String) = received.filter { it.method == method }.sumOf { it.amount } to
                    store.spentList.filter { it.third == method }.sumOf { it.second }
                StatCard(stringResource(R.string.cash_check)) {
                    val (cashIn, cashOut) = cashFlow("cash")
                    val (digitalIn, digitalOut) = cashFlow("digital")
                    val expected = expectedCash(c.openingCash, cashIn, cashOut)
                    KeyValue(stringResource(R.string.opening_cash), taka(c.openingCash))
                    KeyValue(stringResource(R.string.cash_in), taka(cashIn))
                    KeyValue(stringResource(R.string.cash_out), taka(cashOut))
                    KeyValue(stringResource(R.string.expected_cash), taka(expected))
                    c.actualCash?.let {
                        KeyValue(stringResource(R.string.actual_cash), taka(it))
                        KeyValue(stringResource(R.string.difference), taka(it - expected))
                    }
                    KeyValue(stringResource(R.string.digital) + " +/−", "${taka(digitalIn)} / ${taka(digitalOut)}")
                    KeyValue(stringResource(R.string.req_pending), taka(store.payments.filter { it.status == "pending" }.sumOf { it.amount }))
                }
                StatCard(stringResource(R.string.all_balances)) {
                    c.members.entries.sortedBy { it.value.name }.forEach { (uid, m) ->
                        val bill = a.bills[uid]
                        if (bill != null) Row(Modifier.fillMaxWidth().clickable { viewing = uid }.padding(vertical = 6.dp)) {
                            Text(m.name, Modifier.weight(1f))
                            Text(balanceText(store.closed[uid]?.due
                                ?: (balance(store.openings[uid] ?: 0, bill.total, store.paid(uid)) + store.adjustment(uid))))
                        }
                    }
                }
            }
        }
        if (store.isManager && store.pending.isNotEmpty()) StatCard(stringResource(R.string.req_pending) + " (${store.pending.size})") {
            store.pending.forEach { p -> PaymentRow(p, true) { selected = p.id } }
        }
        StatCard(stringResource(R.string.my_payments)) {
            if (store.myPayments.isEmpty()) Text(stringResource(R.string.nothing))
            store.myPayments.forEach { p -> PaymentRow(p, false) { selected = p.id } }
        }
        if (store.isManager && store.payments.isNotEmpty()) StatCard(stringResource(R.string.all_payments)) {
            var query by rememberSaveable { mutableStateOf("") }
            var status by rememberSaveable { mutableStateOf<String?>(null) }
            SearchField(query, { query = it })
            FilterChips(listOf("verified" to stringResource(R.string.verified), "pending" to stringResource(R.string.req_pending)), status) { status = it }
            val shown = store.payments.filter { (status == null || it.status == status) && matches(query, it.name, it.note, it.method, plain(it.amount)) }
            if (shown.isEmpty()) Text(stringResource(R.string.nothing))
            shown.forEach { p -> PaymentRow(p, true) { selected = p.id } }
        }
    }

    if (paying) PayDialog(store) { paying = false }
    if (closingNow) CloseDialog(store) { closingNow = false }
    if (adjusting) AdjustDialog(store) { adjusting = false }
    if (setup && c != null) MonthSetup(store, c) { setup = false }
    val uid = viewing
    if (uid != null && c != null) AlertDialog(
        onDismissRequest = { viewing = null },
        title = { Text(c.members[uid]?.name.orEmpty()) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { Statement(store, c, store.account(c), uid) } },
        confirmButton = { TextButton({ viewing = null }) { Text(stringResource(R.string.close)) } }
    )
    (store.pending + store.payments + store.myPayments).firstOrNull { it.id == selected }?.let { p ->
        PaymentDialog(store, p) { selected = null }
    }
}

@Composable
private fun PaymentRow(p: Payment, showName: Boolean, open: () -> Unit) =
    Column(Modifier.fillMaxWidth().clickable(onClick = open).padding(vertical = if (Prefs.compact) 2.dp else 6.dp)) {
        KeyValue((if (showName) p.name + " · " else "") + "${p.day}/${p.ym % 100}", taka(p.amount))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusPill(payStatus(p.status), toneOf(p.status))
            if (p.dispute.isNotEmpty() && p.reply.isEmpty()) StatusPill("?", Tone.WARN)
        }
    }

@Composable
private fun PaymentDialog(store: AccountStore, p: Payment, close: () -> Unit) {
    var text by remember(p.id) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("${p.name} · ${taka(p.amount)}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${p.day} ${monthTitle(p.ym)} · " + stringResource(if (p.method == "cash") R.string.cash else R.string.digital))
                Text(stringResource(R.string.entered_by) + ": ${p.createdByName}, ${stamp(p.at)}")
                if (p.note.isNotBlank()) Text(p.note)
                Text(payStatus(p.status) + if (p.reason.isBlank()) "" else ": ${p.reason}")
                if (p.dispute.isNotEmpty()) Text("❓ ${p.dispute}")
                if (p.reply.isNotEmpty()) Text("↳ ${p.reply}")
                val canDispute = p.uid == store.me.id && p.dispute.isEmpty()
                val canReply = store.isManager && p.dispute.isNotEmpty() && p.reply.isEmpty()
                Entry(text, stringResource(R.string.objection_hint), false) { text = it }
                if (canDispute) TextButton({ store.dispute(p, text.trim()); close() }, enabled = text.isNotBlank()) {
                    Text(stringResource(R.string.raise_objection))
                }
                if (canReply) TextButton({ store.reply(p, text.trim()); close() }, enabled = text.isNotBlank()) {
                    Text(stringResource(R.string.answer))
                }
                if (store.me.isController && p.status == "pending") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowButton({ store.decide(p, "verified"); close() }) { Text(stringResource(R.string.approve)) }
                    FlowOutlinedButton({ store.decide(p, "rejected", text.trim()); close() }) { Text(stringResource(R.string.reject)) }
                }
                if (store.me.isController && p.status == "verified")
                    TextButton({ store.decide(p, "reversed", text.trim()); close() }, enabled = text.isNotBlank()) {
                        Text(stringResource(R.string.reverse))
                    }
            }
        },
        confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } }
    )
}

@Composable
private fun Choice(current: String, options: List<Pair<String, String>>, pick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FlowOutlinedButton({ open = true }) { Text((options.firstOrNull { it.first == current }?.second ?: "—") + " ▾") }
        DropdownMenu(open, { open = false }) {
            options.forEach { (id, label) -> DropdownMenuItem({ Text(label) }, { pick(id); open = false }) }
        }
    }
}

@Composable
private fun PayDialog(store: AccountStore, close: () -> Unit) {
    var who by remember { mutableStateOf(if (store.isManager) "" else store.me.id) }
    var amount by remember { mutableStateOf("") }
    var method by remember { mutableStateOf("cash") }
    var note by remember { mutableStateOf("") }
    val paisa = parseMoney(amount)?.takeIf { it > 0 }
    // members who left can still clear an old due
    val people = store.members.filter { it.status == "active" || it.id in store.openings }
    val name = if (who == store.me.id) store.me.name else people.firstOrNull { it.id == who }?.name
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(if (store.isManager) R.string.receive_payment else R.string.report_payment)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(monthTitle(store.ym))
                if (store.isManager) Choice(who, people.map { it.id to it.name }) { who = it }
                Entry(amount, "৳") { amount = it }
                Choice(method, listOf("cash" to stringResource(R.string.cash), "digital" to stringResource(R.string.digital))) { method = it }
                Entry(note, stringResource(R.string.description), false) { note = it }
                if (!store.me.isController) Text(stringResource(R.string.needs_approval), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({ store.pay(who, name!!, store.ym, paisa!!, method, note.trim()); close() },
                enabled = paisa != null && name != null) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun CloseDialog(store: AccountStore, close: () -> Unit) {
    val active = store.members.filter { it.status == "active" }
    var meal by remember { mutableStateOf(active.filter { "meal_manager" in it.roles }.map { it.id }.toSet()) }
    var market by remember { mutableStateOf(active.filter { "market_manager" in it.roles }.map { it.id }.toSet()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    @Composable
    fun people(title: Int, chosen: Set<String>, change: (Set<String>) -> Unit) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        var open by remember { mutableStateOf(false) }
        Box {
            FlowOutlinedButton({ open = true }) {
                Text(active.filter { it.id in chosen }.joinToString { it.name }.ifEmpty { "—" } + " ▾")
            }
            DropdownMenu(open, { open = false }) {
                active.forEach { m ->
                    DropdownMenuItem({ Text((if (m.id in chosen) "✓ " else "") + m.name) },
                        { change(if (m.id in chosen) chosen - m.id else chosen + m.id) })
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(R.string.close_month) + " · " + monthTitle(store.ym)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.close_warning), color = MaterialTheme.colorScheme.error)
                people(R.string.next_meal_manager, meal) { meal = it }
                people(R.string.next_market_manager, market) { market = it }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton({
                busy = true
                scope.launch {
                    try {
                        store.closeMonth(active.filter { it.id in meal }, active.filter { it.id in market })
                        // roles change only after the month is safely closed
                        active.forEach { m ->
                            var roles = m.roles - "meal_manager" - "market_manager"
                            if (m.id in meal) roles = roles + "meal_manager"
                            if (m.id in market) roles = roles + "market_manager"
                            if (roles.toSet() != m.roles.toSet())
                                Repo.updateAccess(m, m.status, roles) { store.error = it }
                        }
                        close()
                    } catch (e: CloseBlocked) { store.error = context.getString(e.reason); close() }
                    catch (e: Exception) { store.error = e.localizedMessage; busy = false }
                }
            }, enabled = !busy) { Text(stringResource(R.string.close_month)) }
        },
        dismissButton = { TextButton(close, enabled = !busy) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun AdjustDialog(store: AccountStore, close: () -> Unit) {
    var who by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var ref by remember { mutableStateOf("${shiftMonth(store.ym, -1)}") }
    val paisa = parseSigned(amount)?.takeIf { it != 0L }
    val month = ref.toIntOrNull()?.takeIf { it % 100 in 1..12 && it > 202000 }
    val name = store.members.firstOrNull { it.id == who }?.name
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.add_adjustment) + " · " + monthTitle(store.ym)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Choice(who, store.members.map { it.id to it.name }) { who = it }
                Entry(amount, stringResource(R.string.adjust_hint), false) { amount = it }
                Entry(ref, stringResource(R.string.adjust_month)) { ref = it }
                Entry(reason, stringResource(R.string.description), false) { reason = it }
            }
        },
        confirmButton = {
            TextButton({ store.adjust(who, name!!, month!!, paisa!!, reason.trim()); close() },
                enabled = name != null && paisa != null && month != null && reason.isNotBlank()) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
    )
}

private data class ChargeDraft(val charge: Charge, val amount: String)

@Composable
private fun MonthSetup(store: AccountStore, c: MonthConfig, close: () -> Unit) {
    var charges by remember { mutableStateOf(c.charges.map { ChargeDraft(it, plain(it.amount)) }) }
    var weights by remember { mutableStateOf(SLOT_IDS.associateWith { hundredths(c.weights[it] ?: 100) }) }
    var budget by remember { mutableStateOf(plain(c.budget)) }
    var dueDay by remember { mutableStateOf("${c.dueDay}") }
    var riceUnit by remember { mutableStateOf(c.riceUnit) }
    var openingCash by remember { mutableStateOf(plain(c.openingCash)) }
    var actualCash by remember { mutableStateOf(c.actualCash?.let { plain(it) } ?: "") }
    var members by remember { mutableStateOf(c.members) }
    var member by remember { mutableStateOf("") }

    val parsedCharges = charges.map { d -> parseMoney(d.amount)?.let { d.charge.copy(amount = it) } }
    val parsedWeights = weights.mapValues { parseHundredths(it.value) }
    val valid = parsedCharges.all { it != null } && parsedWeights.values.all { it != null } &&
        parseMoney(budget) != null && dueDay.toIntOrNull() in 1..31 && parseSigned(openingCash) != null &&
        (actualCash.isBlank() || parseSigned(actualCash) != null)
    val spendable = store.categories.filter { !it.meal }.map { it.id to categoryOf(store, it.id) }

    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.month_setup) + " · " + monthTitle(store.ym)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                charges.forEachIndexed { i, d ->
                    fun set(n: ChargeDraft) { charges = charges.toMutableList().also { it[i] = n } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(d.charge.active, { set(d.copy(charge = d.charge.copy(active = it))) })
                        Text(" " + chargeName(store, d.charge))
                    }
                    Entry(d.amount, "৳") { set(d.copy(amount = it)) }
                    Choice(d.charge.category, spendable) { set(d.copy(charge = d.charge.copy(category = it))) }
                    Choice(d.charge.basis, listOf("member" to stringResource(R.string.per_member), "mess" to stringResource(R.string.whole_mess))) {
                        set(d.copy(charge = d.charge.copy(basis = it)))
                    }
                    if (d.charge.basis == "mess") Choice(d.charge.rule, listOf(
                        "equal" to stringResource(R.string.rule_equal), "meal" to stringResource(R.string.rule_meal),
                        "days" to stringResource(R.string.rule_days), "custom" to stringResource(R.string.rule_custom)
                    )) { set(d.copy(charge = d.charge.copy(rule = it))) }
                    HorizontalDivider()
                }
                TextButton({ charges = charges + ChargeDraft(Charge("f${System.currentTimeMillis()}", category = "other", amount = 0), "0") }) {
                    Text(stringResource(R.string.add_charge))
                }
                DEFAULT_SLOTS.take(3).forEach { s ->
                    Entry(weights.getValue(s.id), stringResource(R.string.weight) + ": " + slotName(s)) { weights = weights + (s.id to it) }
                }
                Entry(budget, stringResource(R.string.daily_budget)) { budget = it }
                Entry(dueDay, stringResource(R.string.due_day)) { dueDay = it }
                Text(stringResource(R.string.rice_unit_label), style = MaterialTheme.typography.labelMedium)
                FilterChips(listOf("pot" to stringResource(R.string.unit_pot), "glass" to stringResource(R.string.unit_glass),
                    "kg" to stringResource(R.string.unit_kg), "g" to stringResource(R.string.unit_g)),
                    riceUnit.takeIf { it in listOf("pot", "glass", "kg", "g") }) { riceUnit = it ?: "pot" }
                Entry(if (riceUnit in listOf("pot", "glass", "kg", "g")) "" else riceUnit, stringResource(R.string.rice_unit_other)) { riceUnit = it.take(12).ifBlank { "pot" } }
                Entry(openingCash, stringResource(R.string.opening_cash)) { openingCash = it }
                Entry(actualCash, stringResource(R.string.actual_cash)) { actualCash = it }
                HorizontalDivider()
                Choice(member, members.entries.sortedBy { it.value.name }.map { it.key to it.value.name }) { member = it }
                members[member]?.let { m ->
                    Entry("${m.days}", stringResource(R.string.member_days)) {
                        members = members + (member to m.copy(days = (it.toIntOrNull() ?: 0).coerceIn(0, 31)))
                    }
                    Entry("${m.custom}", stringResource(R.string.custom_share)) {
                        members = members + (member to m.copy(custom = (it.toLongOrNull() ?: 0L).coerceIn(0L, 1000L)))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(m.hideMoney, { members = members + (member to m.copy(hideMoney = it)) })
                        Text(" " + stringResource(R.string.ov_hide_money))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(m.hideRice, { members = members + (member to m.copy(hideRice = it)) })
                        Text(" " + stringResource(R.string.ov_hide_rice))
                    }
                    var opening by remember(member) { mutableStateOf(plain(store.openings[member] ?: 0)) }
                    Entry(opening, stringResource(R.string.opening_hint), false) { opening = it }
                    val parsed = parseSigned(opening)
                    Row {
                        TextButton({ store.setOpening(member, parsed!!) }, enabled = parsed != null) {
                            Text(stringResource(R.string.save_opening))
                        }
                        TextButton({ members = members - member; member = "" }) { Text(stringResource(R.string.remove)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                store.save(c.copy(
                    members = members, charges = parsedCharges.filterNotNull(),
                    weights = parsedWeights.mapValues { it.value!! }, budget = parseMoney(budget)!!,
                    dueDay = dueDay.toInt(), openingCash = parseSigned(openingCash)!!,
                    actualCash = if (actualCash.isBlank()) null else parseSigned(actualCash),
                    riceUnit = riceUnit.trim().ifBlank { "pot" }
                ))
                close()
            }, enabled = valid) { Text(stringResource(R.string.save)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
    )
}

/** ম্যানেজারের জন্য বকেয়ার তালিকা: কার কত বাকি, এক ট্যাপে SMS রিমাইন্ডার বা পুরো তালিকা শেয়ার। */
@Composable
private fun DuesCard(store: AccountStore, c: MonthConfig, a: Account) {
    val ctx = LocalContext.current
    val dues = c.members.keys.mapNotNull { uid ->
        val bill = a.bills[uid] ?: return@mapNotNull null
        val due = balance(store.openings[uid] ?: 0L, bill.total, store.paid(uid)) + store.adjustment(uid)
        if (due > 0) Triple(uid, c.members[uid]!!.name, due) else null
    }.sortedByDescending { it.third }

    val monthLabel = monthTitle(store.ym)
    val duesTitle = stringResource(R.string.dues_title)

    StatCard(duesTitle) {
        if (dues.isEmpty()) { Text(stringResource(R.string.dues_none)); return@StatCard }
        Text(stringResource(R.string.dues_total, dues.size, taka(dues.sumOf { it.third })), color = MaterialTheme.colorScheme.error)
        dues.forEach { (uid, name, due) ->
            val phone = store.members.firstOrNull { it.id == uid }?.phone.orEmpty()
            val dueText = taka(due)
            val smsBody = stringResource(R.string.dues_sms, name, dueText, monthLabel)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(name, Modifier.weight(1f))
                Text(dueText, color = MaterialTheme.colorScheme.error, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                TextButton({
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + phone))
                        .putExtra("sms_body", smsBody))
                }) { Text(stringResource(R.string.dues_remind)) }
            }
        }
        val all = dues.joinToString("\n") { "${it.second}: ${taka(it.third)}" }
        val shareText = duesTitle + " · " + monthLabel + "\n" + all
        FlowOutlinedButton({
            ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, shareText), null))
        }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.dues_share)) }
    }
}
