package com.messmate.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
fun ManagerPanel(store: MealStore, back: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    var ym by remember { mutableIntStateOf(today().ym) }
    var editing by remember { mutableStateOf<Member?>(null) }
    BackHandler { if (editing != null) editing = null else back() }
    val members = store.members.filter { it.status == "active" }
    val titles = listOf(R.string.today, R.string.tomorrow, R.string.requests, R.string.summary, R.string.rice, R.string.settings)
    val target = when (tab) { 0 -> today().ym; 1 -> tomorrow().ym; else -> ym }
    LaunchedEffect(target) { store.showMonth(target) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TextButton({ if (editing != null) editing = null else back() }) { Text("‹ " + stringResource(R.string.back)) }
        ScrollableTabRow(tab, edgePadding = 0.dp) {
            titles.forEachIndexed { i, t ->
                Tab(tab == i, { tab = i; editing = null }, text = {
                    Text(stringResource(t) + if (i == 2 && store.pending.isNotEmpty()) " (${store.pending.size})" else "")
                })
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (tab) {
                0 -> DayList(store, members, today())
                1 -> DayList(store, members, tomorrow())
                2 -> Requests(store)
                3 -> {
                    val m = editing
                    MonthBar(ym) { ym = it }
                    if (m == null) Summary(store, members, ym) { editing = it }
                    else {
                        var history by remember { mutableStateOf(false) }
                        Text(m.name, style = MaterialTheme.typography.titleLarge)
                        MealCalendar(store, m.id, ym, store.month[m.id].orEmpty(), true)
                        TextButton({ history = true; store.showLogs(m.id, ym) }) { Text(stringResource(R.string.history)) }
                        if (history) HistoryDialog(store, m.id) { history = false }
                    }
                }
                4 -> { MonthBar(ym) { ym = it }; Rice(store, members, ym) }
                else -> Settings(store, members)
            }
        }
    }
}

@Composable
private fun DayList(store: MealStore, members: List<Member>, day: Day) {
    store.slots.filter { it.enabled }.forEach { s ->
        val eating = members.mapNotNull { m ->
            val n = store.month[m.id]?.count(s.id, day.key) ?: 0
            if (n > 0) m to n else null
        }
        StatCard("${slotName(s)}: ${eating.sumOf { it.second }}") {
            eating.forEach { (m, n) ->
                Text(m.name + (if (m.room.isBlank()) "" else " (${m.room})") + if (n > 1) " × $n" else "")
            }
        }
    }
}

@Composable
private fun Requests(store: MealStore) {
    if (store.pending.isEmpty()) Text(stringResource(R.string.nothing))
    store.pending.forEach { r ->
        StatCard(r.name) {
            Text("${r.day} ${monthTitle(r.ym)} · ${slotName(store.slots.first { it.id == r.slot })} → ${r.count}")
            Text(stamp(r.at), style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowButton({ store.decide(r, true) }) { Text(stringResource(R.string.approve)) }
                FlowOutlinedButton({ store.decide(r, false) }) { Text(stringResource(R.string.reject)) }
            }
        }
    }
}

@Composable
private fun Summary(store: MealStore, members: List<Member>, ym: Int, edit: (Member) -> Unit) {
    val slots = store.slots.filter { it.enabled }
    val all = members.map { store.month[it.id].orEmpty() }
    StatCard(stringResource(R.string.total)) {
        slots.forEach { s -> Text(slotName(s) + ": " + all.sumOf { it.total(s.id) }) }
        Text(stringResource(R.string.weighted, hundredths(all.sumOf { it.weighted(slots) })))
        Text(stringResource(R.string.rice) + ": " + hundredths(all.sumOf { it.rice(ym, store.slots, today()) }))
    }
    members.forEach { m ->
        val meals = store.month[m.id].orEmpty()
        Row(Modifier.fillMaxWidth().clickable { edit(m) }.padding(vertical = 8.dp)) {
            Text(m.name, Modifier.weight(1f))
            Text(slots.joinToString(" / ") { meals.total(it.id).toString() })
        }
        HorizontalDivider()
    }
}

@Composable
private fun NumberField(value: String, label: String, modifier: Modifier = Modifier, change: (String) -> Unit) =
    FlowTextField(value, { if (it.length <= 8) change(it) }, modifier, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))

@Composable
private fun Rice(store: MealStore, members: List<Member>, ym: Int) {
    var adding by remember { mutableStateOf<Member?>(null) }
    var reversing by remember { mutableStateOf<RiceEntry?>(null) }
    val entries = store.rice.filter { it.ym == ym }
    members.forEach { m ->
        val deposited = entries.filter { it.uid == m.id }.sumOf { it.amount }
        val used = store.month[m.id].orEmpty().rice(ym, store.slots, today())
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(m.name)
                Text(stringResource(R.string.rice_line, hundredths(deposited), hundredths(used), hundredths(deposited - used)),
                    style = MaterialTheme.typography.bodySmall)
            }
            FlowOutlinedButton({ adding = m }) { Text(stringResource(R.string.deposit)) }
        }
    }
    if (entries.isNotEmpty()) StatCard(stringResource(R.string.history)) {
        val reversed = entries.map { it.reversalOf }.toSet()
        entries.forEach { e ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${stamp(e.at)} · ${e.name}: ${hundredths(e.amount)}", Modifier.weight(1f))
                if (e.reversalOf.isEmpty() && e.id !in reversed)
                    TextButton({ reversing = e }) { Text(stringResource(R.string.reverse)) }
            }
        }
    }
    adding?.let { m ->
        var text by remember { mutableStateOf("") }
        val amount = parseHundredths(text)?.takeIf { it > 0 }
        AlertDialog(
            onDismissRequest = { adding = null },
            title = { Text(m.name) },
            text = { NumberField(text, stringResource(R.string.glasses)) { text = it } },
            confirmButton = {
                TextButton({ store.addRice(m, amount!!); adding = null }, enabled = amount != null) {
                    Text(stringResource(R.string.save))
                }
            },
            dismissButton = { TextButton({ adding = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
    reversing?.let { e ->
        AlertDialog(
            onDismissRequest = { reversing = null },
            title = { Text(stringResource(R.string.reverse)) },
            text = { Text("${e.name}: ${hundredths(e.amount)}") },
            confirmButton = { TextButton({ store.reverseRice(e); reversing = null }) { Text(stringResource(R.string.reverse)) } },
            dismissButton = { TextButton({ reversing = null }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
private fun Settings(store: MealStore, members: List<Member>) {
    var draft by remember(store.slots) { mutableStateOf(store.slots) }
    fun set(s: Slot) { draft = draft.map { if (it.id == s.id) s else it } }
    val controller = store.me.isController
    draft.filter { controller || it.enabled }.forEach { s ->
        StatCard(slotName(s)) {
            if (controller) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(s.enabled, { set(s.copy(enabled = it)) })
                    Text(" " + stringResource(R.string.enabled))
                }
                if (s.id.startsWith("extra")) FlowTextField(s.name, { set(s.copy(name = it.take(20))) },
                    label = { Text(stringResource(R.string.name)) }, singleLine = true)
                var weight by remember(store.slots, s.id) { mutableStateOf(hundredths(s.weight)) }
                var rice by remember(store.slots, s.id) { mutableStateOf(hundredths(s.rice)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(weight, stringResource(R.string.weight), Modifier.weight(1f)) {
                        weight = it; parseHundredths(it)?.let { v -> set(s.copy(weight = v)) }
                    }
                    NumberField(rice, stringResource(R.string.glasses), Modifier.weight(1f)) {
                        rice = it; parseHundredths(it)?.let { v -> set(s.copy(rice = v)) }
                    }
                }
            }
            var time by remember(store.slots, s.id) { mutableStateOf("%02d:%02d".format(java.util.Locale.US, s.minute / 60, s.minute % 60)) }
            val parsed = Regex("([01]?\\d|2[0-3]):([0-5]\\d)").matchEntire(time.trim())
                ?.destructured?.let { (h, m) -> h.toInt() * 60 + m.toInt() }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(s.before == 1, { set(s.copy(before = if (it) 1 else 0)) })
                Text(" " + stringResource(R.string.previous_day))
            }
            FlowTextField(time, {
                time = it.take(5)
                Regex("([01]?\\d|2[0-3]):([0-5]\\d)").matchEntire(time)?.destructured
                    ?.let { (h, m) -> set(s.copy(minute = h.toInt() * 60 + m.toInt())) }
            }, label = { Text(stringResource(R.string.deadline_time)) }, singleLine = true, isError = parsed == null)
        }
    }
    FlowButton({
        if (controller) store.saveTypes(draft)
        if (store.permanentManager) store.saveDeadlines(draft)
    }, enabled = store.permanentManager) { Text(stringResource(R.string.save)) }

    if (store.permanentManager) StatCard(stringResource(R.string.assistants)) {
        var picking by remember { mutableStateOf(false) }
        var days by remember { mutableStateOf("7") }
        val now = System.currentTimeMillis()
        store.delegates.filter { it.until > now }.forEach { d ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${d.name} · ${stamp(d.until)}", Modifier.weight(1f))
                TextButton({ store.revoke(d.uid) }) { Text(stringResource(R.string.remove)) }
            }
        }
        NumberField(days, stringResource(R.string.days)) { days = it }
        val n = days.toIntOrNull()?.takeIf { it in 1..31 }
        Box {
            FlowOutlinedButton({ picking = true }, enabled = n != null) { Text(stringResource(R.string.add_assistant)) }
            DropdownMenu(picking, { picking = false }) {
                members.filter { it.id != store.me.id }.forEach { m ->
                    DropdownMenuItem({ Text(m.name) }, { store.delegate(m, n!!); picking = false })
                }
            }
        }
    }
}
