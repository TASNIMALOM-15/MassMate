package com.messmate.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** প্রোফাইল সুইচ: 0 = বোর্ডার, 1 = ম্যানেজার, 2 = কন্ট্রোলার। */
@Composable
fun modeLabel(m: Int) = stringResource(when (m) { 1 -> R.string.mode_manager; 2 -> R.string.mode_controller; else -> R.string.role_student })

@Composable
fun ModeSwitch(modes: List<Int>, current: Int, pick: (Int) -> Unit) {
    if (modes.size < 2) return
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.switch_profile), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            modes.forEach { m ->
                FilterChip(m == current, { if (m != current) pick(m) }, { Text(modeLabel(m)) }, shape = androidx.compose.foundation.shape.RoundedCornerShape(50))
            }
        }
    }
}

/** আমার সব ধরনের ডিউটি (বাজার, পরিষ্কার ইত্যাদি)। */
@Composable
fun MyDutiesCard(market: MarketStore) {
    val list = market.myAllDuties.filter { it.day >= today().day }
    if (list.isEmpty()) return
    StatCard(stringResource(R.string.my_duties)) {
        for (d in list) KV("${d.day} ${monthTitle(today().ym)}", if (d.type == "bazar") stringResource(R.string.duty_bazar) else d.type)
    }
}

/** কন্ট্রোলারের হোম: যোগ হওয়ার অনুরোধ, বোর্ডার সংখ্যা ও পেমেন্ট লগ (কে কত টাকা দিয়েছে ও কোন ম্যানেজার ইনপুট দিয়েছে)। */
@Composable
fun ControllerHome(vm: AppViewModel, accounts: AccountStore, openMembers: () -> Unit) {
    val members = vm.members.orEmpty()
    val waiting = members.count { it.status == "pending" }
    ActionRow(stringResource(R.string.manage_access), waiting, onClick = openMembers)
    PaymentLog(accounts)
}

@Composable
fun PaymentLog(store: AccountStore) {
    var query by rememberSaveable { mutableStateOf("") }
    StatCard(stringResource(R.string.payment_log)) {
        MonthBar(store.ym) { store.show(it) }
        SearchField(query, { query = it })
        val list = store.payments.filter { it.status != "rejected" && matches(query, it.name, it.createdByName, it.note, plain(it.amount)) }
        if (list.isEmpty()) EmptyState(stringResource(R.string.nothing))
        for (p in list.take(40)) {
            Column(Modifier.padding(vertical = 5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text(taka(p.amount), style = MaterialTheme.typography.titleSmall, color = LocalFlowColors.current.income)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("${p.day}/${p.ym % 100}", style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
                    Text(stringResource(R.string.entered_by) + ": " + p.createdByName, Modifier.weight(1f),
                        style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
                    StatusPill(stringResource(if (p.status == "verified") R.string.verified else R.string.req_pending), toneOf(p.status))
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
        }
    }
}

/** কন্ট্রোলারের ডিউটি তৈরি: ধরন (বাজার / পরিষ্কার / নিজের নাম), তারিখ, বোর্ডার। */
@Composable
fun DutiesScreen(market: MarketStore, vm: AppViewModel) {
    LaunchedEffect(market) { market.start() }
    var type by rememberSaveable { mutableStateOf("bazar") }
    var custom by rememberSaveable { mutableStateOf("") }
    var day by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    val dayNo = day.toIntOrNull()?.takeIf { it in 1..daysIn(market.ym) }
    val label = if (type == "custom") custom.trim() else type
    val boarders = vm.members.orEmpty().filter { it.status == "active" && matches(query, it.name, it.room) }
    Page {
        MonthBar(market.ym) { market.show(it) }
        StatCard(stringResource(R.string.add_duty)) {
            FilterChips(listOf("bazar" to stringResource(R.string.duty_bazar), "cleaning" to stringResource(R.string.duty_cleaning),
                "custom" to stringResource(R.string.duty_custom)), type) { type = it ?: "bazar" }
            if (type == "custom") OutlinedTextField(custom, { if (it.length <= 30) custom = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.duty_name)) }, shape = MaterialTheme.shapes.small, colors = flowFieldColors())
            OutlinedTextField(day, { if (it.length <= 2) day = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text(stringResource(R.string.date_day)) }, shape = MaterialTheme.shapes.small, colors = flowFieldColors(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
            SearchField(query, { query = it })
            val ready = dayNo != null && label.isNotBlank()
            boarders.take(8).forEach { m ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(m.name + if (m.room.isNotBlank()) " · " + m.room else "", Modifier.weight(1f), maxLines = 1)
                    TextButton({ market.assignDuty(dayNo!!, m, if (type == "custom") label else type) }, enabled = ready) { Text(stringResource(R.string.assign)) }
                }
            }
        }
        StatCard(stringResource(R.string.duties_title)) {
            if (market.duties.isEmpty()) EmptyState(stringResource(R.string.nothing))
            market.duties.forEach { d ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${d.day} ${monthTitle(market.ym)} · ${d.name}")
                        Pill(if (d.type == "bazar") stringResource(R.string.duty_bazar) else if (d.type == "cleaning") stringResource(R.string.duty_cleaning) else d.type)
                    }
                    TextButton({ market.removeDuty(d) }) { Text(stringResource(R.string.remove)) }
                }
            }
        }
    }
}
