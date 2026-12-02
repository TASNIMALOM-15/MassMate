package com.messmate.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun slotName(s: Slot) = s.name.ifBlank {
    stringResource(when (s.id) {
        "breakfast" -> R.string.breakfast
        "lunch" -> R.string.lunch
        "dinner" -> R.string.dinner
        "extra1" -> R.string.extra1
        else -> R.string.extra2
    })
}

@Composable
fun monthTitle(ym: Int) = stringArrayResource(R.array.months)[ym % 100 - 1] + " " + ym / 100

fun stamp(at: Long): String = SimpleDateFormat("d/M h:mm a", Locale.getDefault()).format(Date(at))

@Composable
fun MonthBar(ym: Int, change: (Int) -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    TextButton({ change(shiftMonth(ym, -1)) }) { Text("‹") }
    Text(monthTitle(ym), Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    TextButton({ change(shiftMonth(ym, 1)) }) { Text("›") }
}

/** Calendar for one person. [override] = manager editing someone: deadlines do not apply. */
@Composable
fun MealCalendar(store: MealStore, uid: String, ym: Int, meals: Meals, override: Boolean) {
    val slots = store.slots.filter { it.enabled }
    var multi by remember(ym, uid) { mutableStateOf(false) }
    var selected by remember(ym, uid) { mutableStateOf(setOf<Int>()) }
    var editing by remember(ym, uid) { mutableStateOf<Int?>(null) }
    var bulk by remember { mutableStateOf(false) }
    val now = today()
    fun open(day: Int, s: Slot) = override || isOpen(Day(ym, day), s)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(multi, { multi = it; selected = emptySet() })
        Text(" " + stringResource(R.string.multi_select), Modifier.weight(1f))
        TextButton({
            multi = true
            selected = (1..daysIn(ym)).filter { d -> slots.any { open(d, it) } }.toSet()
        }) { Text(stringResource(R.string.whole_month)) }
    }
    Row { stringArrayResource(R.array.weekdays).forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center) } }
    val cells = List(firstColumn(ym)) { 0 } + (1..daysIn(ym)).toList()
    cells.chunked(7).forEach { week ->
        Row {
            week.forEach { day ->
                if (day == 0) Spacer(Modifier.weight(1f)) else {
                    val key = Day(ym, day).key
                    val on = slots.sumOf { meals.count(it.id, key) }
                    Column(
                        Modifier.weight(1f).padding(2.dp).clip(RoundedCornerShape(8.dp))
                            .background(
                                if (day in selected) MaterialTheme.colorScheme.tertiaryContainer
                                else if (on > 0) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.dp, if (Day(ym, day) == now) MaterialTheme.colorScheme.primary else Color.Transparent, RoundedCornerShape(8.dp))
                            .clickable {
                                if (!multi) { editing = day }
                                else { selected = if (day in selected) selected - day else selected + day }
                            }
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("$day")
                        // one mark per meal type: filled = on
                        Text(slots.joinToString("") { if (meals.count(it.id, key) > 0) "●" else "○" },
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
        }
    }
    if (multi && selected.isNotEmpty()) FlowButton({ bulk = true }, Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.change_days, selected.size))
    }

    if (bulk) {
        var picked by remember { mutableStateOf(slots.map { it.id }.toSet()) }
        fun apply(count: Int) {
            store.setMeals(uid, ym, slots.filter { it.id in picked }.associate { s ->
                s.id to selected.filter { open(it, s) }.associate { Day(ym, it).key to count }
            })
            bulk = false; multi = false; selected = emptySet()
        }
        AlertDialog(
            onDismissRequest = { bulk = false },
            title = { Text(stringResource(R.string.change_days, selected.size)) },
            text = {
                Column {
                    slots.forEach { s ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(s.id in picked, { picked = if (it) picked + s.id else picked - s.id })
                            Text(slotName(s))
                        }
                    }
                    if (!override) Text(stringResource(R.string.locked_skipped), style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = { FlowButton({ apply(1) }) { Text("ON") } },
            dismissButton = { FlowOutlinedButton({ apply(0) }) { Text("OFF") } }
        )
    }

    editing?.let { day ->
        val d = Day(ym, day)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("$day ${monthTitle(ym)}") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    slots.forEach { s ->
                        val current = meals.count(s.id, d.key)
                        var value by remember(day, s.id, current) { mutableIntStateOf(current) }
                        val direct = open(day, s)
                        val waiting = !override && store.myRequests.any {
                            it.status == "pending" && it.ym == ym && it.day == d.key && it.slot == s.id
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(slotName(s), Modifier.weight(1f))
                            TextButton({ value-- }, enabled = value > 0) { Text("−") }
                            Text("$value")
                            TextButton({ value++ }, enabled = value < 10) { Text("+") }
                        }
                        if (waiting) Text(stringResource(R.string.req_pending), color = MaterialTheme.colorScheme.tertiary)
                        else if (value != current) FlowButton({
                            if (direct) store.setMeals(uid, ym, mapOf(s.id to mapOf(d.key to value)))
                            else store.request(d, s.id, value)
                        }) { Text(stringResource(if (direct) R.string.save else R.string.send_request)) }
                        else if (!direct) Text(stringResource(R.string.deadline_passed), style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = { TextButton({ editing = null }) { Text(stringResource(R.string.close)) } }
        )
    }
}

@Composable
fun StatCard(title: String, content: @Composable ColumnScope.() -> Unit) = FlowCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        content()
    }
}

@Composable
fun HomeMeals(store: MealStore) {
    val now = today()
    val month = store.mine[now.ym].orEmpty()
    val slots = store.slots.filter { it.enabled }
    StatCard(stringResource(R.string.today_meals)) {
        slots.forEach { s ->
            val n = month.count(s.id, now.key)
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(slotName(s), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Pill(if (n == 0) "OFF" else "ON ($n)", n > 0)
            }
        }
    }
    StatCard(stringResource(R.string.month_meals)) {
        Text("${slots.sumOf { month.total(it.id) }}  ·  " + stringResource(R.string.weighted, hundredths(month.weighted(slots))))
        val deposited = store.myRice.sumOf { it.amount }
        val used = store.closedRice.values.sum().toInt() +
            store.mine.filterKeys { it !in store.closedRice }.entries.sumOf { it.value.rice(it.key, store.slots, now) }
        Text(stringResource(R.string.rice_line, hundredths(deposited), hundredths(used), hundredths(deposited - used)))
    }
}

@Composable
fun MealsTab(store: MealStore, openManager: () -> Unit) {
    var ym by remember { mutableIntStateOf(today().ym) }
    var history by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (store.isManager) FlowButton(openManager, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.manager_panel) + if (store.pending.isNotEmpty()) " (${store.pending.size})" else "")
        }
        MonthBar(ym) { ym = it }
        val meals = store.mine[ym].orEmpty()
        MealCalendar(store, store.me.id, ym, meals, false)
        StatCard(monthTitle(ym)) {
            store.slots.filter { it.enabled }.forEach { KV(slotName(it), meals.total(it.id).toString()) }
        }
        val enabled = store.slots.filter { it.enabled }
        if (enabled.any { meals.total(it.id) > 0 }) StatCard(stringResource(R.string.meal_stats)) {
            DonutChart(enabled.map { slotName(it) to meals.total(it.id).toLong() }, enabled.sumOf { meals.total(it.id) }.toString())
            BarChart((1..daysIn(ym)).map { d -> d.toString() to enabled.sumOf { meals.count(it.id, Day(ym, d).key) }.toLong() })
        }
        val requests = store.myRequests.filter { it.ym == ym }
        if (requests.isNotEmpty()) StatCard(stringResource(R.string.requests)) {
            requests.forEach { r ->
                Text("${r.day}: ${slotName(store.slots.first { it.id == r.slot })} → ${r.count} · " + stringResource(
                    when (r.status) {
                        "approved" -> R.string.req_approved
                        "rejected" -> R.string.req_rejected
                        else -> R.string.req_pending
                    }))
            }
        }
        TextButton({ history = true; store.showLogs(store.me.id, ym) }) { Text(stringResource(R.string.history)) }
    }
    if (history) HistoryDialog(store, store.me.id) { history = false }
}

@Composable
fun HistoryDialog(store: MealStore, uid: String, close: () -> Unit) = AlertDialog(
    onDismissRequest = close,
    title = { Text(stringResource(R.string.history)) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (store.logs.isEmpty()) Text(stringResource(R.string.nothing))
            store.logs.forEach { log ->
                val who = if (log.by == uid) stringResource(R.string.by_self)
                else store.members.firstOrNull { it.id == log.by }?.name ?: stringResource(R.string.role_meal_manager)
                Column {
                    Text("${stamp(log.at)} · $who")
                    store.slots.forEach { s ->
                        val c = log.changes[s.id].orEmpty()
                        if (c.isNotEmpty()) Text(slotName(s) + ": " + c.toSortedMap().entries.joinToString { "${it.key}→${it.value}" },
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    },
    confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } }
)
