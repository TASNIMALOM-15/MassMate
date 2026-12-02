package com.messmate.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** রেফারেন্সের "streak" উইজেটের মতো হোম কার্ড: শেষ ৭ দিনের মিল ও মাসের খরচের প্রগ্রেস। */
@Composable
fun WeekCard(store: MealStore, spent: Long) {
    val now = today()
    val slots = store.slots.filter { it.enabled }
    val names = stringArrayResource(R.array.weekdays)
    val primary = MaterialTheme.colorScheme.primary
    val days = (6 downTo 0).map { back ->
        var ym = now.ym; var d = now.day - back
        if (d < 1) { ym = shiftMonth(ym, -1); d += daysIn(ym) }
        val meals = store.mine[ym].orEmpty()
        val on = slots.any { meals.count(it.id, Day(ym, d).key) > 0 }
        Triple(names[(firstColumn(ym) + d - 1) % 7], on, back == 0)
    }
    val count = days.count { it.second }
    val budget = Prefs.monthlyBudget

    FlowCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(primary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.CheckCircle, null, tint = primary)
                }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(stringResource(R.string.week_meals).uppercase(), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
                    Text(stringResource(R.string.days_of_7, count), style = MaterialTheme.typography.headlineSmall)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                days.forEach { (label, on, isToday) ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            Modifier.size(34.dp).clip(CircleShape)
                                .background(if (on) LocalFlowColors.current.income else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                .border(if (isToday && !on) 2.dp else 0.dp, LocalFlowColors.current.income, CircleShape),
                            contentAlignment = Alignment.Center
                        ) { if (on) Icon(Icons.Filled.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.background) }
                        Text(label, style = MaterialTheme.typography.labelSmall, color = LocalFlowColors.current.semi)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            Text(stringResource(R.string.widget_month).uppercase(), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(taka(spent), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Medium)
                if (budget > 0) Text(" / " + taka(budget), Modifier.weight(1f).padding(bottom = 3.dp), style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
                else Spacer(Modifier.weight(1f))
                if (budget > 0) Text((spent * 100 / budget).toString() + "%", style = MaterialTheme.typography.titleSmall, color = LocalFlowColors.current.semi)
            }
            if (budget > 0) {
                val over = spent > budget
                val color = if (over) LocalFlowColors.current.expense else LocalFlowColors.current.income
                LinearProgressIndicator(progress = { (spent.toFloat() / budget).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(8.dp),
                    color = color, trackColor = color.copy(alpha = 0.15f), strokeCap = androidx.compose.ui.graphics.StrokeCap.Round)
            }
        }
    }
}

/** উপরের ব্যানার: বাজারের ডিউটি আছে কিনা ও "আমার বাজার লিস্ট" বাটন। */
@Composable
fun BazarBanner(market: MarketStore, open: () -> Unit) {
    val now = today()
    val next = market.myDuties.firstOrNull { it >= now.day }
    val count = market.expenses.count { it.shopperId == market.me.id }
    val primary = onWhiteTone()
    val end = androidx.compose.ui.graphics.lerp(primary, androidx.compose.ui.graphics.Color(0xFFE0409A), 0.6f)
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(primary, end)))
        .padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).background(androidx.compose.ui.graphics.Color.White.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center) { Icon(Icons.Filled.ShoppingCart, null, tint = androidx.compose.ui.graphics.Color.White) }
        Spacer(Modifier.width(10.dp))
        Text(if (next == null) stringResource(R.string.ov_bazar_none) else stringResource(R.string.ov_bazar_next, "$next ${monthTitle(now.ym)}"), Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.White)
        Surface(Modifier.padding(start = 8.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp)).clickable(onClick = open), shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp), color = androidx.compose.ui.graphics.Color.White) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.ov_my_bazar_list), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = androidx.compose.ui.graphics.Color.Black)
                Spacer(Modifier.width(6.dp)); Pill(count.toString())
            }
        }
    }
}
