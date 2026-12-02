package com.messmate.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Flow-স্টাইল Insights: মাসের খরচের সারাংশ, ক্যাটাগরি, দৈনিক ও ক্রমযোজিত ভিউ, শীর্ষ বাজারকারী। */
@Composable
fun InsightsScreen(store: MarketStore, back: () -> Unit) {
    BackHandler(onBack = back)
    LaunchedEffect(store) { store.start() }
    val list = store.expenses.counted()
    val total = list.sumOf { it.total }
    val days = if (store.ym == today().ym) today().day else daysIn(store.ym)
    val daily = (1..daysIn(store.ym)).map { d -> d to list.filter { it.day == d }.sumOf { it.total } }
    val top = daily.maxByOrNull { it.second }?.takeIf { it.second > 0 }
    val byCat = list.groupBy { it.category }.map { (id, e) ->
        (store.config.categories.firstOrNull { it.id == id } ?: Category(id, id)) to e.sumOf { it.total }
    }.sortedByDescending { it.second }
    val mealSpend = byCat.filter { it.first.meal }.sumOf { it.second }
    var view by rememberSaveable { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cancel)) }
            Text(stringResource(R.string.insights), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MonthBar(store.ym) { store.show(it) }
            FlowCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.total_spent), style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
                    Text(taka(total), style = MaterialTheme.typography.displaySmall, color = LocalFlowColors.current.expense)
                }
            }
            BudgetCard(store, total, byCat.associate { it.first.id to it.second })
            SpendingCalendar(store.ym, daily, list)
            StatCard(stringResource(R.string.summary)) {
                KV(stringResource(R.string.daily_avg), taka(if (days > 0) total / days else 0))
                KV(stringResource(R.string.top_day), top?.let { "${it.first} · ${taka(it.second)}" } ?: "—")
                KV(stringResource(R.string.entries), list.size.toString())
                KV(stringResource(R.string.ins_meal_share), if (total > 0) "${mealSpend * 100 / total}%" else "—")
            }
            val prev = store.prevExpenses.counted()
            val prevTotal = prev.sumOf { it.total }
            StatCard(stringResource(R.string.vs_last_month) + " · " + monthTitle(shiftMonth(store.ym, -1))) {
                if (prev.isEmpty()) Text(stringResource(R.string.no_prev_data), color = LocalFlowColors.current.semi)
                else {
                    KV(stringResource(R.string.last_month), taka(prevTotal))
                    KV(stringResource(R.string.this_month), taka(total))
                    Delta(total - prevTotal, prevTotal, taka(total - prevTotal))
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                    val prevCat = prev.groupBy { it.category }.mapValues { e -> e.value.sumOf { it.total } }
                    val ids = (byCat.map { it.first.id } + prevCat.keys).distinct()
                    ids.map { id ->
                        val c = store.config.categories.firstOrNull { it.id == id } ?: Category(id, id)
                        Triple(c, byCat.firstOrNull { it.first.id == id }?.second ?: 0L, prevCat[id] ?: 0L)
                    }.sortedByDescending { kotlin.math.abs(it.second - it.third) }.take(5).forEach { (c, now, was) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(categoryName(c), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
                            Text(taka(now), style = MaterialTheme.typography.labelLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
                            Spacer(Modifier.width(8.dp))
                            Delta(now - was, was, null)
                        }
                    }
                }
            }
            StatCard(stringResource(R.string.by_category)) {
                if (byCat.isEmpty()) EmptyState(stringResource(R.string.nothing))
                else {
                    DonutChart(byCat.map { categoryName(it.first) to it.second }, taka(total), ::taka)
                }
            }
            StatCard(stringResource(R.string.spending_trend)) {
                ChartToggle(listOf(stringResource(R.string.chart_daily), stringResource(R.string.chart_total)), view) { view = it }
                val pts = daily.map { it.first.toString() to it.second }
                if (view == 0) BarChart(pts, format = ::taka)
                else LineChart(pts.runningFold("" to 0L) { a, p -> p.first to a.second + p.second }.drop(1), format = ::taka)
            }
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val tick = rememberTick()
            val share = stringResource(R.string.share_summary)
            val categoryLines = buildList { for (entry in byCat.take(3)) add(categoryName(entry.first) + ": " + taka(entry.second)) }
            val body = monthTitle(store.ym) + "\n" + stringResource(R.string.total_spent) + ": " + taka(total) + "\n" +
                stringResource(R.string.daily_avg) + ": " + taka(if (days > 0) total / days else 0) + "\n" +
                categoryLines.joinToString("\n") +
                (if (Prefs.monthlyBudget > 0) "\n" + stringResource(R.string.budget) + ": " + taka(total) + " / " + taka(Prefs.monthlyBudget) else "")
            val shoppers = list.groupBy { it.shopperName.ifBlank { it.createdByName } }
                .map { it.key to it.value.sumOf { e -> e.total } }.sortedByDescending { it.second }.take(5)
            if (shoppers.isNotEmpty()) StatCard(stringResource(R.string.top_shoppers)) {
                shoppers.forEach { (n, v) -> KV(n, taka(v)) }
            }
            FlowButton({
                tick()
                ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, body), share))
            }, Modifier.fillMaxWidth()) { Text(share) }
        }
    }
}

/** পরিবর্তনের ট্যাগ: খরচ বাড়লে লাল, কমলে সবুজ। */
@Composable
private fun Delta(diff: Long, base: Long, amount: String?) {
    val c = LocalFlowColors.current
    val color = when { diff > 0 -> c.expense; diff < 0 -> c.income; else -> c.semi }
    val pct = if (base > 0) (kotlin.math.abs(diff) * 100 / base).toString() + "%" else if (diff != 0L) "new" else "0%"
    val text = (if (diff > 0) "▲ " else if (diff < 0) "▼ " else "") + pct
    Row(Modifier.then(if (amount != null) Modifier.fillMaxWidth() else Modifier), horizontalArrangement = Arrangement.End) {
        if (amount != null) Text(amount + "  ", style = MaterialTheme.typography.labelLarge, color = color)
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, color = color)
    }
}

/** খরচের ক্যালেন্ডার (রেফারেন্স UI): গোল দিন, আজ/নির্বাচিত দিনে গ্লো, মাসের বাইরের দিন ঝাপসা, উপরে accent গ্লো। */
@Composable
private fun SpendingCalendar(ym: Int, daily: List<Pair<Int, Long>>, list: List<Expense>) {
    var sel by rememberSaveable(ym) { mutableIntStateOf(0) }
    val max = (daily.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1)
    val now = today()
    val primary = MaterialTheme.colorScheme.primary
    val dim = LocalFlowColors.current.semi.copy(alpha = 0.35f)
    val lead = firstColumn(ym)
    val prevDays = daysIn(shiftMonth(ym, -1))
    val cells = List(lead) { -(prevDays - lead + 1 + it) } + (1..daysIn(ym)).toList()
    val padded = cells + List((7 - cells.size % 7) % 7) { -(it + 1) }
    StatCard(stringResource(R.string.spending_calendar)) {
        Column(Modifier.fillMaxWidth().drawBehind {
            drawRect(androidx.compose.ui.graphics.Brush.radialGradient(
                listOf(primary.copy(alpha = 0.22f), androidx.compose.ui.graphics.Color.Transparent),
                center = androidx.compose.ui.geometry.Offset(size.width / 2, 0f), radius = size.width * 0.7f))
        }) {
            Row { androidx.compose.ui.res.stringArrayResource(R.array.weekdays).forEach {
                Text(it.uppercase(), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center) } }
            Spacer(Modifier.height(6.dp))
            padded.chunked(7).forEach { week ->
                Row {
                    week.forEach { d ->
                        if (d < 0) Box(Modifier.weight(1f).aspectRatio(1f), contentAlignment = Alignment.Center) {
                            Text(kotlin.math.abs(d).toString(), style = MaterialTheme.typography.bodyMedium, color = dim)
                        } else {
                            val v = daily[d - 1].second
                            val isSel = d == sel
                            val isToday = Day(ym, d) == now
                            Box(
                                Modifier.weight(1f).aspectRatio(1f).padding(3.dp).clip(androidx.compose.foundation.shape.CircleShape)
                                    .background(when {
                                        isSel -> primary
                                        v > 0 -> primary.copy(alpha = 0.12f + 0.45f * v / max)
                                        else -> androidx.compose.ui.graphics.Color.Transparent
                                    })
                                    .border(if (isToday && !isSel) 1.5.dp else 0.dp, primary, androidx.compose.foundation.shape.CircleShape)
                                    .clickable { sel = if (sel == d) 0 else d },
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(d.toString(), style = MaterialTheme.typography.bodyMedium,
                                        color = if (isSel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface)
                                    if (v > 0) Text(compact(v), style = MaterialTheme.typography.bodySmall, maxLines = 1, softWrap = false,
                                        color = if (isSel) MaterialTheme.colorScheme.onPrimary else LocalFlowColors.current.semi)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (sel > 0) {
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            val day = list.filter { it.day == sel }
            if (day.isEmpty()) Text(stringResource(R.string.nothing), color = LocalFlowColors.current.semi)
            day.forEach { e ->
                val c = DEFAULT_CATEGORIES.firstOrNull { it.id == e.category } ?: Category(e.category, e.category)
                KV(categoryName(c), taka(e.total))
            }
        }
    }
}

private fun compact(v: Long): String { val t = v / 100; return if (t >= 1000) "${t / 1000}k" else t.toString() }

@Composable
private fun BudgetCard(store: MarketStore, total: Long, spent: Map<String, Long>) {
    var edit by remember { mutableStateOf(false) }
    val c = LocalFlowColors.current
    val budget = Prefs.monthlyBudget
    StatCard(stringResource(R.string.budget)) {
        if (budget <= 0 && Prefs.catBudgets.isEmpty()) Text(stringResource(R.string.no_budget), color = c.semi)
        if (budget > 0) BudgetBar(stringResource(R.string.total_spent), total, budget)
        Prefs.catBudgets.forEach { (id, b) ->
            BudgetBar(categoryName(store.config.categories.firstOrNull { it.id == id } ?: Category(id, id)), spent[id] ?: 0L, b)
        }
        FlowOutlinedButton({ edit = true }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.set_budget)) }
    }
    if (edit) {
        var m by remember { mutableStateOf(if (budget > 0) plain(budget) else "") }
        val cats = remember { mutableStateMapOf<String, String>().apply { Prefs.catBudgets.forEach { (k, v) -> put(k, plain(v)) } } }
        fun ok(t: String) = t.isBlank() || parseMoney(t) != null
        AlertDialog(
            onDismissRequest = { edit = false },
            title = { Text(stringResource(R.string.set_budget)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FlowTextField(m, { m = it }, Modifier.fillMaxWidth(), { Text(stringResource(R.string.monthly_budget)) }, true, !ok(m),
                        androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                    store.config.categories.forEach { cat ->
                        val t = cats[cat.id].orEmpty()
                        FlowTextField(t, { cats[cat.id] = it }, Modifier.fillMaxWidth(), { Text(categoryName(cat)) }, true, !ok(t),
                            androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal))
                    }
                }
            },
            confirmButton = {
                TextButton({
                    Prefs.setBudgets(parseMoney(m) ?: 0L, cats.mapNotNull { (k, v) -> parseMoney(v)?.let { k to it } }.toMap())
                    edit = false
                }, enabled = ok(m) && cats.values.all(::ok)) { Text(stringResource(R.string.save)) }
            },
            dismissButton = { TextButton({ edit = false }) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

/** প্রগ্রেস বার: ৮০%+ হলে কমলা, সীমা পার হলে লাল। */
@Composable
private fun BudgetBar(label: String, spent: Long, budget: Long) {
    val c = LocalFlowColors.current
    val over = spent > budget
    val color = when { over -> c.expense; spent * 100 >= budget * 80 -> androidx.compose.ui.graphics.Color(0xFFE08A00); else -> MaterialTheme.colorScheme.primary }
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
            Text(taka(spent) + " / " + taka(budget), style = MaterialTheme.typography.labelLarge, color = c.semi)
        }
        LinearProgressIndicator(progress = { (spent.toFloat() / budget).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp),
            color = color, trackColor = color.copy(alpha = 0.15f), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
        Text(if (over) stringResource(R.string.over_by, taka(spent - budget)) else stringResource(R.string.left_amount, taka(budget - spent)),
            style = MaterialTheme.typography.labelMedium, color = if (over) c.expense else c.semi)
    }
}
