@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.messmate.app

import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat

@Composable
private fun <T> Choice(title: Int, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit) {
    SectionHeader(stringResource(title))
    FlowCard(Modifier.fillMaxWidth()) {
        FlowRow(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (k, label) ->
                FilterChip(k == selected, { onPick(k) }, { Text(label) }, shape = MaterialTheme.shapes.small)
            }
        }
    }
}

@Composable
fun SettingsScreen(back: () -> Unit) {
    BackHandler(onBack = back)
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.cancel)) }
            Text(stringResource(R.string.settings), style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Choice(R.string.theme_mode, listOf(0 to stringResource(R.string.mode_system), 1 to stringResource(R.string.mode_light),
                2 to stringResource(R.string.mode_dark), 3 to stringResource(R.string.mode_amoled)), Prefs.themeMode, Prefs::setTheme)

            FlowCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) { SwitchRow(stringResource(R.string.amoled_cards), Prefs.amoledCards, Prefs::setAmoledCards) }
            }

            SectionHeader(stringResource(R.string.accent))
            FlowCard(Modifier.fillMaxWidth()) {
                FlowRow(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ACCENTS.forEachIndexed { i, a ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { Prefs.setAccent(i) }.padding(4.dp)) {
                            Box(Modifier.size(44.dp).clip(CircleShape).background(a.lp), contentAlignment = Alignment.Center) {
                                if (i == Prefs.accent) Icon(Icons.Filled.Check, null, tint = a.tint)
                            }
                            Text(stringResource(a.name), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
                        }
                    }
                }
            }

            Choice(R.string.font_size, listOf(0.9f to stringResource(R.string.size_small), 1f to stringResource(R.string.size_normal),
                1.1f to stringResource(R.string.size_large), 1.2f to stringResource(R.string.size_xl)), Prefs.fontScale, Prefs::setFont)

            Choice(R.string.language, listOf("bn" to "বাংলা", "en" to "English"),
                AppCompatDelegate.getApplicationLocales().toLanguageTags().take(2).ifBlank { java.util.Locale.getDefault().language }.let { if (it == "bn") "bn" else "en" }) {
                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it))
            }

            Choice(R.string.currency_symbol, listOf(0 to "৳", 1 to "Tk", 2 to "BDT"), Prefs.currency, Prefs::setCurrency)
            Choice(R.string.digit_style, listOf(0 to stringResource(R.string.mode_system), 1 to "123", 2 to "১২৩"), Prefs.digits, Prefs::setDigits)
            Choice(R.string.grouping, listOf(0 to "1000", 1 to "1,000", 2 to "1,00,000"), Prefs.grouping, Prefs::setGrouping)

            Choice(R.string.list_density, listOf(0 to stringResource(R.string.dens_comfortable), 1 to stringResource(R.string.dens_compact)),
                Prefs.density, Prefs::setDensity)
            FlowCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) { SwitchRow(stringResource(R.string.group_by_date), Prefs.groupByDate, Prefs::setGroupByDate)
                    SwitchRow(stringResource(R.string.haptics), Prefs.haptics, Prefs::setHaptics) }
            }

            ReminderSettings()

            FlowOutlinedButton({ Prefs.setOnboarded(false) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.show_intro)) }

            SectionHeader(stringResource(R.string.preview))
            FlowCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(taka(123456789), style = MaterialTheme.typography.headlineMedium)
                    Text(taka(-2550), style = MaterialTheme.typography.titleSmall, color = LocalFlowColors.current.expense)
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, on: Boolean, change: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(on, change)
    }

@Composable
private fun ReminderSettings() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
    fun apply(meal: Boolean = Prefs.remMeal, min: Int = Prefs.remMealMin, duty: Boolean = Prefs.remDuty, due: Boolean = Prefs.remDue) {
        if ((meal || duty || due) && android.os.Build.VERSION.SDK_INT >= 33) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        Prefs.setRem(meal, min, duty, due)
        Reminders.channel(ctx); Reminders.scheduleMeal(ctx)
    }
    SectionHeader(stringResource(R.string.reminders))
    FlowCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SwitchRow(stringResource(R.string.rem_meal), Prefs.remMeal) { apply(meal = it) }
            if (Prefs.remMeal) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(18, 20, 21, 22).forEach { h ->
                    FilterChip(Prefs.remMealMin == h * 60, { apply(min = h * 60) }, { Text(String.format("%d:00 %s", if (h > 12) h - 12 else h, "PM")) }, shape = MaterialTheme.shapes.small)
                }
            }
            SwitchRow(stringResource(R.string.rem_duty), Prefs.remDuty) { apply(duty = it) }
            SwitchRow(stringResource(R.string.rem_due), Prefs.remDue) { apply(due = it) }
        }
    }
}
