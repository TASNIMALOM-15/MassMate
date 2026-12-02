package com.messmate.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBox
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val Green = Color(0xFF00B050)
private val Red = Color(0xFFF01E1E)

/** একজন সদস্যের হিসাবের সারাংশ (সব ব্যবহারকারীর জন্য): টাকা, চাল, বিল, ইতিহাস, এক্সপোর্ট। */
class MyFigures(
    val deposit: Long, val spent: Long, val mealCharge: Long, val givenBack: Long,
    val riceDeposit: Int, val riceEaten: Int, val riceGiven: Int,
    val charges: List<Triple<String, Long, Long>>, // name, bill, paid
) {
    val inHand get() = deposit - spent
    val riceInHand get() = riceDeposit - riceEaten
}

@Composable
fun AccountOverview(store: AccountStore, meal: MealStore) {
    val c = store.config
    if (c == null) { if (store.started) Text(stringResource(R.string.month_not_ready), color = LocalFlowColors.current.semi); return }
    val me = store.me.id
    val m = c.members[me] ?: return
    val a = store.account(c)
    val bill = a.bills[me]
    val closed = store.closed[me]
    val opening = closed?.opening ?: (store.openings[me] ?: 0L)
    val paid = closed?.paid ?: store.paid(me)
    val adjust = closed?.adjust ?: store.adjustment(me)
    val total = closed?.let { it.meal + it.fixed + it.other } ?: (bill?.total ?: 0L)
    val mealCharge = closed?.meal ?: (bill?.meal ?: 0L)
    val deposit = paid + maxOf(0L, -opening)
    val spent = total + maxOf(0L, opening) + adjust
    val givenBack = -store.adjustments.filter { it.uid == me && it.amount < 0 }.sumOf { it.amount }

    val ledger = meal.myRice.filter { it.ym == store.ym }
    val riceGiven = -ledger.filter { it.amount < 0 && it.reversalOf.isEmpty() }.sumOf { it.amount }
    val riceNet = ledger.sumOf { it.amount }
    val eaten = closed?.riceUsed?.toInt() ?: store.meals[me].orEmpty().rice(store.ym, meal.slots, today())
    val riceDeposit = riceNet + riceGiven

    var left = maxOf(0L, deposit - mealCharge - maxOf(0L, opening))
    val rows = ((bill?.charges?.map { chargeName(store, it.first) to it.second }.orEmpty()) +
        (bill?.others?.map { categoryOf(store, it.first) to it.second }.orEmpty())).filter { it.second > 0 }.map { (n, v) ->
        val p = minOf(v, left); left -= p; Triple(n, v, p)
    }
    val fig = MyFigures(deposit, spent, mealCharge, givenBack, riceDeposit, eaten, riceGiven, rows)
    val month = monthTitle(store.ym)
    val unit = riceUnitLabel(c.riceUnit)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!m.hideMoney) {
            OverviewCard(Icons.Filled.AccountBox, stringResource(R.string.ov_money), month,
                stringResource(if (fig.inHand >= 0) R.string.ov_in_hand else R.string.due_word),
                taka(fig.inHand), fig.inHand, fig.deposit,
                if (fig.inHand >= 0) stringResource(R.string.ov_left_of, taka(fig.inHand), taka(fig.deposit)) else stringResource(R.string.over_by, taka(-fig.inHand)),
                taka(fig.deposit), taka(fig.spent),
                listOf(stringResource(R.string.ov_meal_charge) to taka(fig.mealCharge), stringResource(R.string.ov_given_back) to taka(fig.givenBack)))
        }
        if (!m.hideRice) {
            fun r(v: Int) = hundredths(v) + " " + unit
            OverviewCard(Icons.Filled.ShoppingCart, stringResource(R.string.rice), month,
                stringResource(if (fig.riceInHand >= 0) R.string.ov_in_hand else R.string.due_word),
                r(fig.riceInHand), fig.riceInHand.toLong(), fig.riceDeposit.toLong(),
                if (fig.riceInHand >= 0) stringResource(R.string.ov_left_of, r(fig.riceInHand), r(fig.riceDeposit)) else stringResource(R.string.over_by, r(-fig.riceInHand)),
                r(fig.riceDeposit), r(fig.riceEaten),
                listOf(stringResource(R.string.ov_eaten) to r(fig.riceEaten), stringResource(R.string.ov_given_back) to r(fig.riceGiven)))
        }
        if (!m.hideMoney && rows.isNotEmpty()) {
            SectionHeader(stringResource(R.string.ov_other_bills))
            rows.forEach { (name, v, p) -> ChargeRow(name, v, p) }
        }
        History(store, meal, fig, m.hideMoney, a.rate, unit, ledger)
    }
}

/** চাল মাপার একক (কন্ট্রোলার মাস সেটআপে বদলান): পট / গ্লাস / কেজি / গ্রাম বা নিজের লেখা। */
@Composable
fun riceUnitLabel(u: String): String = when (u) {
    "pot" -> stringResource(R.string.unit_pot)
    "glass" -> stringResource(R.string.unit_glass)
    "kg" -> stringResource(R.string.unit_kg)
    "g" -> stringResource(R.string.unit_g)
    else -> u
}

@Composable
private fun OverviewCard(
    icon: ImageVector, title: String, month: String, heroLabel: String, hero: String, left: Long, of: Long, caption: String,
    deposit: String, spent: String, chips: List<Pair<String, String>>,
) = FlowCard(Modifier.fillMaxWidth()) {
    val primary = onWhiteTone()
    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(primary, primary.copy(alpha = 0.6f)))),
                contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            Spacer(Modifier.width(10.dp))
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Pill(month)
        }
        Box(Modifier.fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(12.dp), false, primary.copy(alpha = 0.8f), primary.copy(alpha = 0.8f))
            .clip(RoundedCornerShape(12.dp))
            .background(Brush.linearGradient(listOf(primary, androidx.compose.ui.graphics.lerp(primary, Color(0xFF7C4DFF), 0.5f))))) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(heroLabel, style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
                Text(hero, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Color.White)
                // বার = যা বাকি আছে: খরচ হলে খালি হয়; পার্সেন্টেজও বাকির হিসাবে
                val target = if (of > 0) (left.toFloat() / of).coerceIn(0f, 1f) else 0f
                val p by androidx.compose.animation.core.animateFloatAsState(target, label = "bar")
                LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().height(6.dp), color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.3f), strokeCap = StrokeCap.Round)
                Text(caption + if (of > 0 && left >= 0) " · " + (left * 100 / of) + "%" else "",
                    style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FlowBox(Modifier.weight(1f), stringResource(R.string.deposit), deposit, Green, Icons.Filled.KeyboardArrowDown)
            FlowBox(Modifier.weight(1f), stringResource(R.string.ov_spent), spent, Red, Icons.Filled.KeyboardArrowUp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.forEach { (k, v) ->
                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))) {
                    Row(Modifier.padding(horizontal = 10.dp, vertical = 3.dp)) {
                        Text(k + " ", style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
                        Text(v, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun FlowBox(modifier: Modifier, label: String, value: String, color: Color, icon: ImageVector) {
    val shape = RoundedCornerShape(10.dp)
    Row(modifier.shadow(8.dp, shape, false, color.copy(alpha = 0.7f), color.copy(alpha = 0.7f)).clip(shape).background(color.copy(alpha = 0.14f)).border(1.dp, color.copy(alpha = 0.55f), shape)
        .drawAccentBottom(color).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(color.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
            Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        }
    }
}

private fun Modifier.drawAccentBottom(color: Color) = this.then(Modifier.drawBehind {
    drawRect(color, topLeft = androidx.compose.ui.geometry.Offset(0f, size.height - 3.dp.toPx()),
        size = androidx.compose.ui.geometry.Size(size.width, 3.dp.toPx()))
})

@Composable
private fun ChargeRow(name: String, bill: Long, paid: Long) {
    val tone = when { paid >= bill -> Tone.OK; paid > 0 -> Tone.WARN; else -> Tone.BAD }
    val color = when (tone) { Tone.OK -> Green; Tone.WARN -> Color(0xFFF5A623); else -> Red }
    val shape = RoundedCornerShape(10.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.secondaryContainer)
        .drawBehind { drawRect(color, size = androidx.compose.ui.geometry.Size(4.dp.toPx(), size.height)) }
        .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.ov_bill) + " " + taka(bill), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.ov_paid_short) + " " + taka(paid), style = MaterialTheme.typography.bodySmall, color = color)
            }
        }
        StatusPill(stringResource(when (tone) { Tone.OK -> R.string.ov_paid_short; Tone.WARN -> R.string.ov_partial; else -> R.string.ov_unpaid }), tone)
    }
}

private class Flow(val day: Int, val label: String, val amount: String, val positive: Boolean, val note: String)

private fun key(d: Int) = d.toString().padStart(2, '0')
private fun fmt(pattern: String, ym: Int, d: Int): String =
    java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.GregorianCalendar(ym / 100, ym % 100 - 1, d).time)

@Composable
private fun TableRow(cells: List<String>, weights: List<Float>, bold: Boolean = false, lastColor: Color = Color.Unspecified) =
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        cells.forEachIndexed { i, t ->
            Text(t, Modifier.weight(weights[i]), maxLines = 1, softWrap = false,
                textAlign = if (i == 0) androidx.compose.ui.text.style.TextAlign.Start else androidx.compose.ui.text.style.TextAlign.End,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (bold || i == cells.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                color = if (i == cells.lastIndex) lastColor else Color.Unspecified)
        }
    }

/** দিনভিত্তিক মিলের ইতিহাস (তারিখ, মিল, চাল, চার্জ) — হোম ও হিসাব ট্যাব দুই জায়গাতেই ব্যবহৃত। */
@Composable
fun MealHistoryCard(store: AccountStore, meal: MealStore, rate: Long) {
    val unit = riceUnitLabel(store.config?.riceUnit ?: "")
    val exportMonth = monthTitle(store.ym)
    val me = store.me.id
    val mine = store.meals[me].orEmpty()
    val slots = meal.slots.filter { it.enabled }
    val now = today()
    val upTo = when { store.ym < now.ym -> daysIn(store.ym); store.ym == now.ym -> now.day; else -> 0 }
    val days = (1..upTo).filter { d -> slots.any { mine.count(it.id, key(d)) > 0 } }
    val mealCount = days.sumOf { d -> slots.sumOf { mine.count(it.id, key(d)) } }
    StatCard(stringResource(R.string.ov_daily_meals) + " · " + exportMonth) {
        if (days.isEmpty()) EmptyState(stringResource(R.string.nothing)) else {
            val weights = listOf(2.3f) + slots.map { 1f } + listOf(1.3f, 1.9f)
            val head = listOf(stringResource(R.string.ov_date)) + slots.map { slotName(it) } +
                listOf(stringResource(R.string.ov_rice_col, unit), stringResource(R.string.ov_meal_charge))
            TableRow(head, weights, bold = true)
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            val colTotals = IntArray(slots.size)
            var riceTotal = 0
            var chargeTotal = 0L
            days.forEach { d ->
                val counts = slots.map { mine.count(it.id, key(d)) }
                val weighted = slots.indices.sumOf { counts[it] * slots[it].weight }
                val riceDay = slots.indices.sumOf { counts[it] * slots[it].rice }
                val charge = weighted.toLong() * rate / 100
                slots.indices.forEach { colTotals[it] += counts[it] * slots[it].weight }
                riceTotal += riceDay; chargeTotal += charge
                TableRow(listOf(fmt("dd MMM, EEE", store.ym, d)) + slots.indices.map { hundredths(counts[it] * slots[it].weight) } +
                    listOf(hundredths(riceDay), plusTaka(charge)), weights, lastColor = Green)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
            TableRow(listOf(stringResource(R.string.ov_total_meals, mealCount)) + colTotals.map { hundredths(it) } +
                listOf(hundredths(riceTotal), plusTaka(chargeTotal)), weights, bold = true, lastColor = Green)
        }
    }
}

/** চার্জ দেখানোর ধরন: "+৳ 150" (চিহ্নের পর স্পেস)। */
private fun plusTaka(v: Long) = "+" + Prefs.symbol.trim() + " " + formatMoney(v, symbol = false)

@Composable
private fun History(store: AccountStore, meal: MealStore, fig: MyFigures, hideMoney: Boolean, rate: Long, unit: String, ledger: List<RiceEntry>) {
    val ctx = LocalContext.current
    val exportMonth = monthTitle(store.ym)
    val me = store.me.id
    var open by rememberSaveable { mutableIntStateOf(0) }
    val mine = store.meals[me].orEmpty()
    val slots = meal.slots.filter { it.enabled }
    val now = today()
    val upTo = when { store.ym < now.ym -> daysIn(store.ym); store.ym == now.ym -> now.day; else -> 0 }
    val days = (1..upTo).filter { d -> slots.any { mine.count(it.id, key(d)) > 0 } }
    val mealCount = days.sumOf { d -> slots.sumOf { mine.count(it.id, key(d)) } }
    val pays = store.myPayments.filter { it.ym == store.ym }
    val adj = store.adjustments.filter { it.uid == me && it.amount < 0 }

    val sDepMoney = stringResource(R.string.ov_dep_money)
    val sDepRice = stringResource(R.string.ov_dep_rice)
    val sBackRice = stringResource(R.string.ov_back_rice)
    val sBackMoney = stringResource(R.string.ov_back_money)
    val reversed = ledger.filter { it.reversalOf.isNotEmpty() }.map { it.reversalOf }.toSet()
    val flows = buildList<Flow> {
        pays.filter { it.status == "verified" }.forEach { add(Flow(it.day, sDepMoney, "+" + taka(it.amount), true, it.note)) }
        ledger.forEach { e ->
            if (e.amount > 0 && e.id !in reversed) add(Flow(e.day, sDepRice, "+" + hundredths(e.amount) + " " + unit, true, ""))
            else if (e.amount < 0 && e.reversalOf.isEmpty()) add(Flow(e.day, sBackRice, "-" + hundredths(-e.amount) + " " + unit, false, ""))
        }
        adj.forEach { add(Flow(0, sBackMoney, "-" + taka(-it.amount), false, it.reason)) }
    }.sortedBy { it.day }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        HistoryChip(stringResource(R.string.ov_meal_history), mealCount, open == 1) { open = if (open == 1) 0 else 1 }
        if (!hideMoney) HistoryChip(stringResource(R.string.ov_deposits_out), flows.size, open == 2) { open = if (open == 2) 0 else 2 }
    }
    if (open == 1) MealHistoryCard(store, meal, rate)
    if (open == 2 && !hideMoney) StatCard(exportMonth) {
        if (flows.isEmpty()) EmptyState(stringResource(R.string.nothing))
        flows.forEach { f ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((if (f.day > 0) fmt("dd MMM", store.ym, f.day) + " · " else "") + f.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(f.amount, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = if (f.positive) Green else Red)
                }
                if (f.note.isNotBlank()) Text(f.note, style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        ExportButton("PDF", Color(0xFFF01E1E)) { Export.pdf(ctx, store, meal, fig, store.myPayments.filter { it.ym == store.ym }, exportMonth) }
        ExportButton("Excel", Color(0xFF00B050)) { Export.csv(ctx, store, fig, store.myPayments.filter { it.ym == store.ym }, exportMonth) }
    }
}

@Composable
private fun HistoryChip(label: String, count: Int, on: Boolean, click: () -> Unit) = Surface(
    Modifier.clickable(onClick = click), shape = RoundedCornerShape(50),
    color = if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.secondaryContainer,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (on) 0.6f else 0.2f))) {
    Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(6.dp))
        Pill(count.toString())
    }
}

@Composable
private fun ExportButton(text: String, color: Color, click: () -> Unit) = Surface(Modifier.clickable(onClick = click), shape = RoundedCornerShape(8.dp), color = color) {
    Text(text, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), color = Color.White, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
}
