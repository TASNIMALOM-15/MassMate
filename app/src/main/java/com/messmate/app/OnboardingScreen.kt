package com.messmate.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

private data class Slide(val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: Int, val text: Int)

/** প্রথমবার অ্যাপ খুললে দেখানো ইন্ট্রো (Flow-এর welcome স্ক্রিনের মতো)। */
@Composable
fun OnboardingScreen(done: () -> Unit) {
    val slides = listOf(
        Slide(Icons.Filled.Home, R.string.onb1_title, R.string.onb1_text),
        Slide(Icons.Filled.DateRange, R.string.onb2_title, R.string.onb2_text),
        Slide(Icons.Filled.ShoppingCart, R.string.onb3_title, R.string.onb3_text),
        Slide(Icons.Filled.Info, R.string.onb4_title, R.string.onb4_text),
    )
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == slides.lastIndex
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(done) { Text(if (last) "" else stringResource(R.string.skip)) }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            val s = slides[i]
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(140.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) {
                    Icon(s.icon, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.height(32.dp))
                Text(stringResource(s.title), style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                Text(stringResource(s.text), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = LocalFlowColors.current.semi)
            }
        }
        Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            slides.indices.forEach { i ->
                val on = i == pager.currentPage
                Box(Modifier.height(8.dp).width(if (on) 24.dp else 8.dp).clip(CircleShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)))
            }
        }
        FlowButton({ if (last) done() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, Modifier.fillMaxWidth()) {
            Text(stringResource(if (last) R.string.get_started else R.string.next))
        }
    }
}
