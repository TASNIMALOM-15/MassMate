package com.messmate.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Borders ট্যাব (কন্ট্রোলার ও ম্যানেজার): মোট বোর্ডার, সার্চ, ছবিসহ তালিকা, Paid/Due ট্যাগ; ট্যাপে টাকা ইনপুট। */
@Composable
fun BordersScreen(store: AccountStore, receiptUrl: String) {
    LaunchedEffect(store) { store.start() }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val c = store.config
    val acc = c?.let { store.account(it) }
    fun due(m: Member): Long =
        balance(store.openings[m.id] ?: 0L, acc?.bills?.get(m.id)?.total ?: 0L, store.paid(m.id)) + store.adjustment(m.id)

    val all = store.members.filter { it.status == "active" }.sortedBy { it.name.lowercase() }
    val who = all.firstOrNull { it.id == selected }
    if (who != null) {
        BackHandler { selected = null }
        BorderDetail(store, who, receiptUrl, due(who), acc?.bills?.get(who.id)) { selected = null }
        return
    }
    val dueCount = all.count { due(it) > 0 }
    val list = all.filter {
        matches(query, it.display, it.room, it.phone) &&
            (filter == null || (filter == "due") == (due(it) > 0))
    }
    Page {
        StatCard(stringResource(R.string.tab_borders)) {
            Text(stringResource(R.string.total_borders), style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
            Text(all.size.toString(), style = MaterialTheme.typography.displaySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(stringResource(R.string.ov_paid_short) + " " + (all.size - dueCount), Tone.OK)
                StatusPill(stringResource(R.string.due_word) + " " + dueCount, Tone.BAD)
            }
        }
        MonthBar(store.ym) { store.show(it) }
        SearchField(query, { query = it })
        FilterChips(listOf("due" to stringResource(R.string.due_word), "paid" to stringResource(R.string.ov_paid_short)), filter) { filter = it }
        if (list.isEmpty()) EmptyState(stringResource(R.string.nothing))
        list.forEach { m ->
            val d = due(m)
            FlowCard(Modifier.fillMaxWidth(), onClick = { selected = m.id }) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(m, receiptUrl)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(m.display, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        if (m.room.isNotBlank()) Text(stringResource(R.string.room) + " " + m.room, style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
                    }
                    if (d > 0) StatusPill(stringResource(R.string.due_word) + " " + taka(d), Tone.BAD)
                    else StatusPill(stringResource(R.string.ov_paid_short), Tone.OK)
                }
            }
        }
    }
}

@Composable
private fun BorderDetail(store: AccountStore, m: Member, receiptUrl: String, due: Long, bill: Bill?, back: () -> Unit) {
    var amount by rememberSaveable(m.id) { mutableStateOf("") }
    var method by rememberSaveable(m.id) { mutableStateOf("cash") }
    var note by rememberSaveable(m.id) { mutableStateOf("") }
    val paisa = parseMoney(amount)
    val pays = store.payments.filter { it.uid == m.id }
    Page {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(back) { Text("‹ " + stringResource(R.string.tab_borders)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Avatar(m, receiptUrl, 64.dp)
            Column {
                Text(m.display, style = MaterialTheme.typography.titleLarge)
                Text(listOf(m.room, m.phone).filter { it.isNotBlank() }.joinToString(" · "), color = LocalFlowColors.current.semi)
            }
        }
        BadgeCard(rememberDutyStats(m))
        StatCard(stringResource(R.string.summary)) {
            KV(stringResource(R.string.ov_meal_charge), taka(bill?.meal ?: 0L))
            KV(stringResource(R.string.ov_bill), taka(bill?.total ?: 0L))
            KV(stringResource(R.string.ov_paid_short), taka(store.paid(m.id)))
            KV(stringResource(R.string.due_word), taka(maxOf(0L, due)))
        }
        StatCard(stringResource(R.string.add_payment)) {
            OutlinedTextField(amount, { if (it.length <= 12) amount = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(Prefs.symbol.trim()) }, shape = MaterialTheme.shapes.small, colors = flowFieldColors(),
                isError = amount.isNotBlank() && paisa == null,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
            FilterChips(listOf("cash" to stringResource(R.string.cash), "digital" to stringResource(R.string.digital)), method) { method = it ?: "cash" }
            OutlinedTextField(note, { if (it.length <= 80) note = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.description)) }, shape = MaterialTheme.shapes.small, colors = flowFieldColors())
            FlowButton({ store.pay(m.id, m.name, store.ym, paisa!!, method, note.trim()); amount = ""; note = "" },
                Modifier.fillMaxWidth(), enabled = paisa != null && paisa > 0) { Text(stringResource(R.string.save)) }
        }
        StatCard(stringResource(R.string.payment_log)) {
            if (pays.isEmpty()) EmptyState(stringResource(R.string.nothing))
            pays.forEach { p ->
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${p.day}/${p.ym % 100} · " + taka(p.amount), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                        StatusPill(stringResource(if (p.status == "verified") R.string.verified else R.string.req_pending), toneOf(p.status))
                    }
                    Text(stringResource(R.string.entered_by) + ": " + p.createdByName + if (p.note.isNotBlank()) " · " + p.note else "",
                        style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
                }
            }
        }
    }
}
