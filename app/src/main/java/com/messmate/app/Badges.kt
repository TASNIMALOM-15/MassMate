@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.messmate.app

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.google.firebase.firestore.FirebaseFirestore

/** বোর্ডারের থাকার দিন ও সম্পন্ন ডিউটির সংখ্যা থেকে পয়েন্ট, লেভেল ও ব্যাচ। */
data class DutyStats(val stayDays: Int, val bazar: Int, val cleaning: Int, val other: Int) {
    val duties get() = bazar + cleaning + other
    val points get() = stayDays / 10 + bazar * 10 + (cleaning + other) * 5
    val level get() = when { points >= 300 -> 3; points >= 150 -> 2; points >= 50 -> 1; else -> 0 }
    val nextAt get() = when (level) { 0 -> 50; 1 -> 150; 2 -> 300; else -> 0 }
    val floorAt get() = when (level) { 0 -> 0; 1 -> 50; 2 -> 150; else -> 300 }
}

/** এই সদস্যের ডিউটির তালিকা (সব মাস) লাইভ শুনে হিসাব করে; আজ পর্যন্ত হয়ে যাওয়া ডিউটি গণনা হয়। */
@Composable
fun rememberDutyStats(m: Member): DutyStats {
    var stats by remember(m.id) { mutableStateOf(DutyStats(0, 0, 0, 0)) }
    val stay = if (m.createdAt > 0) ((System.currentTimeMillis() - m.createdAt) / 86_400_000L).toInt().coerceAtLeast(0) else 0
    DisposableEffect(m.id, stay) {
        val now = today()
        val limit = now.ym * 100 + now.day
        val reg = Tenant.col("market_duties").whereEqualTo("uid", m.id)
            .addSnapshotListener { s, _ ->
                var b = 0; var c = 0; var o = 0
                s?.documents?.forEach { d ->
                    val at = (d.getLong("ym") ?: 0L).toInt() * 100 + (d.getLong("day") ?: 0L).toInt()
                    if (at in 1..limit) when (d.getString("type").orEmpty().ifBlank { "bazar" }) { "bazar" -> b++; "cleaning" -> c++; else -> o++ }
                }
                stats = DutyStats(stay, b, c, o)
            }
        onDispose { reg.remove() }
    }
    return stats
}

@Composable
fun BadgeCard(st: DutyStats) {
    val primary = MaterialTheme.colorScheme.primary
    val levels = listOf(R.string.bd_bronze, R.string.bd_silver, R.string.bd_gold, R.string.bd_platinum)
    val badges = listOf(
        Triple(R.string.bd_settled, st.stayDays >= 30, ""),
        Triple(R.string.bd_old_timer, st.stayDays >= 180, ""),
        Triple(R.string.bd_bazar_hero, st.bazar >= 5, ""),
        Triple(R.string.bd_clean_star, st.cleaning >= 5, ""),
        Triple(R.string.bd_team_player, st.duties >= 20, ""),
    )
    StatCard(stringResource(R.string.bd_title)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(st.points.toString(), style = MaterialTheme.typography.displaySmall)
                Text(stringResource(R.string.bd_points), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
            }
            StatusPill(stringResource(levels[st.level]), Tone.OK)
        }
        if (st.nextAt > 0) {
            LinearProgressIndicator(progress = { ((st.points - st.floorAt).toFloat() / (st.nextAt - st.floorAt)).coerceIn(0f, 1f) },
                Modifier.fillMaxWidth().height(8.dp), color = primary, trackColor = primary.copy(alpha = 0.15f), strokeCap = StrokeCap.Round)
            Text(stringResource(R.string.bd_next, st.nextAt - st.points), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
        }
        KV(stringResource(R.string.bd_days), st.stayDays.toString())
        KV(stringResource(R.string.duty_bazar), st.bazar.toString())
        KV(stringResource(R.string.duty_cleaning), st.cleaning.toString())
        KV(stringResource(R.string.duty_custom), st.other.toString())
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            badges.forEach { (label, earned, _) ->
                val color = if (earned) Color(0xFFF5A623) else LocalFlowColors.current.semi
                Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(50), color = color.copy(alpha = if (earned) 0.18f else 0.08f), contentColor = color) {
                    Row(Modifier.padding(start = 8.dp, end = 12.dp, top = 5.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (earned) Icons.Filled.Star else Icons.Filled.Lock, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
        Text(stringResource(R.string.bd_rule), style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
    }
}
