package com.messmate.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** মিল Insights: মিল রেট, মোট মিল, স্লট/দিন/সদস্য অনুযায়ী ভিউ। */
@Composable
fun MealInsightsScreen(store: AccountStore, back: () -> Unit) {
    BackHandler(onBack = back)
    LaunchedEffect(store) { store.start() }
    val c = store.config
    val now = today()
    val upTo = when { store.ym < now.ym -> 31; store.ym == now.ym -> now.day; else -> 0 }
    val all = store.meals.values.toList()
    val perSlot = SLOT_IDS.map { id -> id to all.sumOf { it.total(id, upTo) } }.filter { it.second > 0 }
    val totalMeals = perSlot.sumOf { it.second }
    val daily = (1..daysIn(store.ym)).map { d ->
        val k = d.toString().padStart(2, '0')
        d.toString() to all.sumOf { m -> SLOT_IDS.sumOf { m.count(it, k) } }.toLong()
    }
    val account = c?.let { store.account(it) }
    val activeDays = upTo.coerceAtLeast(1)

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cancel)) }
            Text(stringResource(R.string.meal_insights), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            MonthBar(store.ym) { store.show(it) }
            if (c == null || account == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }

            FlowCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.meal_rate), style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
                    Text(taka(account.rate), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            StatCard(stringResource(R.string.summary)) {
                KV(stringResource(R.string.total_meals), totalMeals.toString())
                KV(stringResource(R.string.weighted_total), hundredths(account.totalWeighted.toInt()))
                KV(stringResource(R.string.ins_meal_cost), taka(account.mealCost))
                KV(stringResource(R.string.avg_per_day), hundredths((totalMeals * 100 / activeDays)))
            }
            StatCard(stringResource(R.string.by_slot)) {
                if (perSlot.isEmpty()) Text(stringResource(R.string.nothing))
                else DonutChart(perSlot.map { slotName(Slot(it.first)) to it.second.toLong() }, totalMeals.toString())
            }
            StatCard(stringResource(R.string.daily_meals)) { BarChart(daily) }

            val members = c.members.map { (uid, m) ->
                val own = store.meals[uid].orEmpty()
                Triple(m.name, SLOT_IDS.sumOf { own.total(it, upTo) }, account.bills[uid]?.meal ?: 0L)
            }.filter { it.second > 0 }.sortedByDescending { it.second }
            if (members.isNotEmpty()) StatCard(stringResource(R.string.by_member)) {
                val max = members.first().second.coerceAtLeast(1)
                members.forEach { (name, n, cost) ->
                    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                            Text("$n · " + taka(cost), style = MaterialTheme.typography.labelLarge, color = LocalFlowColors.current.semi)
                        }
                        LinearProgressIndicator(progress = { n.toFloat() / max }, Modifier.fillMaxWidth().height(6.dp), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
            }
        }
    }
}
