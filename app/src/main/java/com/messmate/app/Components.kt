package com.messmate.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** গ্রেডিয়েন্ট ফিল ও হালকা গ্লো-বর্ডারসহ কার্ড (রেফারেন্স UI অনুযায়ী)। */
@Composable
fun FlowCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = MaterialTheme.shapes.large
    val base = MaterialTheme.colorScheme.secondaryContainer
    val accent = MaterialTheme.colorScheme.primary
    val dark = MaterialTheme.colorScheme.background.red < 0.5f
    val second = lerp(accent, Color(0xFF7C4DFF), 0.55f)   // দ্বিতীয় রঙ: গ্রেডিয়েন্টে রঙের গভীরতা
    val fill = if (dark && Prefs.amoledCards) Brush.linearGradient(listOf(Color.Black, Color.Black))
        else Brush.linearGradient(listOf(lerp(base, accent, if (dark) 0.30f else 0.22f), lerp(base, second, if (dark) 0.14f else 0.10f)))
    val edge = Brush.linearGradient(listOf(accent.copy(alpha = if (dark) 0.9f else 0.6f), second.copy(alpha = if (dark) 0.35f else 0.2f)))
    val glow = accent.copy(alpha = if (dark) 0.9f else 0.55f)
    val m = modifier.shadow(if (dark) 14.dp else 10.dp, shape, false, glow, glow).background(fill, shape).border(1.dp, edge, shape)
    val colors = CardDefaults.cardColors(containerColor = Color.Transparent, contentColor = MaterialTheme.colorScheme.onSecondaryContainer)
    val elev = CardDefaults.cardElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp, 0.dp)
    if (onClick != null) Card(onClick, m, shape = shape, colors = colors, elevation = elev, content = content)
    else Card(m, shape = shape, colors = colors, elevation = elev, content = content)
}

/** সেকশনের শিরোনাম (primary রঙে, ছোট)। */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.padding(top = 8.dp, bottom = 2.dp),
    style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
    color = MaterialTheme.colorScheme.primary,
)

/** Flow-এর মতো ইনপুটের রঙ (primary ফোকাস, ৮dp কোণ)। */
@Composable
fun flowFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    focusedLabelColor = MaterialTheme.colorScheme.primary,
    cursorColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
)

/** বাম পাশে লেবেল, ডান পাশে মান। */
@Composable
fun KV(label: String, value: String, valueColor: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) =
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = valueColor)
    }

/** স্ট্যাটাসের ধরন: রঙ ও আইকন নির্ধারণ করে। */
enum class Tone { OK, WARN, BAD, INFO, NEUTRAL }

fun toneOf(status: String) = when (status) {
    "approved", "verified", "active" -> Tone.OK
    "pending" -> Tone.WARN
    "rejected", "declined" -> Tone.BAD
    "void", "reversed", "replaced", "inactive" -> Tone.NEUTRAL
    else -> Tone.INFO
}

/** আধা-স্বচ্ছ রঙিন ব্যাকগ্রাউন্ড, রঙিন আইকন ও লেখা (রেফারেন্সের স্ট্যাটাস পিলের মতো)। */
@Composable
fun StatusPill(text: String, tone: Tone) {
    val (color, icon) = when (tone) {
        Tone.OK -> Color(0xFF2ECC71) to Icons.Filled.CheckCircle
        Tone.WARN -> Color(0xFFF5A623) to Icons.Filled.Warning
        Tone.BAD -> Color(0xFFFF5A5F) to Icons.Filled.Close
        Tone.INFO -> Color(0xFF4DA3FF) to Icons.Filled.Info
        Tone.NEUTRAL -> LocalFlowColors.current.semi to Icons.Filled.Info
    }
    Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(50), color = color.copy(alpha = 0.16f), contentColor = color) {
        Row(Modifier.padding(start = 8.dp, end = 12.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
    }
}

/** ছোট গোল ট্যাগ (ON/OFF, রোল ইত্যাদি): আধা-স্বচ্ছ accent স্টাইল। */
@Composable
fun Pill(text: String, active: Boolean = true) = Surface(
    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
    color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
    contentColor = if (active) MaterialTheme.colorScheme.primary else LocalFlowColors.current.semi,
) { Text(text, Modifier.padding(horizontal = 12.dp, vertical = 3.dp), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium) }

/** Flow-স্টাইল অ্যাকশন সারি: শিরোনাম, ঐচ্ছিক সংখ্যা-ব্যাজ ও তীর। */
@Composable
fun ActionRow(title: String, count: Int = 0, onClick: () -> Unit) = FlowCard(Modifier.fillMaxWidth(), onClick) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (count > 0) { Pill(count.toString()); Spacer(Modifier.width(8.dp)) }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = LocalFlowColors.current.semi)
    }
}

/** Flow-স্টাইল বাটন: ৪৮dp উচ্চতা, ১৬dp গোল কোণ। */
@Composable
fun FlowButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    Button(onClick, modifier.heightIn(min = 48.dp), enabled, shape = MaterialTheme.shapes.medium, content = content)

@Composable
fun FlowOutlinedButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) =
    OutlinedButton(onClick, modifier.heightIn(min = 48.dp), enabled, shape = MaterialTheme.shapes.medium,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)), content = content)

/** Flow-স্টাইল টেক্সট ফিল্ড। */
@Composable
fun FlowTextField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null, singleLine: Boolean = false, isError: Boolean = false,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
) = OutlinedTextField(value, onValueChange, modifier, label = label, singleLine = singleLine, isError = isError,
    keyboardOptions = keyboardOptions, shape = MaterialTheme.shapes.small, colors = flowFieldColors())

/** সার্চ ফিল্ড (আইকন ও মুছে ফেলার বাটনসহ)। */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) = OutlinedTextField(
    value, { if (it.length <= 60) onChange(it) }, modifier.fillMaxWidth(), singleLine = true,
    placeholder = { Text(androidx.compose.ui.res.stringResource(R.string.search)) },
    leadingIcon = { Icon(Icons.Filled.Search, null) },
    trailingIcon = { if (value.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Filled.Close, null) } },
    shape = MaterialTheme.shapes.medium, colors = flowFieldColors(),
)

/** অনুভূমিক স্ক্রলযোগ্য ফিল্টার চিপ; selected = null মানে "সব"। */
@Composable
fun <T> FilterChips(options: List<Pair<T, String>>, selected: T?, onSelect: (T?) -> Unit) =
    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(selected == null, { onSelect(null) }, { Text(androidx.compose.ui.res.stringResource(R.string.filter_all)) }, shape = androidx.compose.foundation.shape.RoundedCornerShape(50))
        options.forEach { (k, label) ->
            FilterChip(selected == k, { onSelect(if (selected == k) null else k) }, { Text(label) }, shape = androidx.compose.foundation.shape.RoundedCornerShape(50))
        }
    }

fun matches(query: String, vararg fields: String) =
    query.isBlank() || query.trim().lowercase().split(" ").all { w -> fields.any { it.lowercase().contains(w) } }

/** খালি লিস্টের জন্য আইকনসহ বার্তা। */
@Composable
fun EmptyState(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Filled.Search) =
    Column(Modifier.fillMaxWidth().padding(vertical = 24.dp), horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, null, Modifier.size(40.dp), tint = LocalFlowColors.current.semi.copy(alpha = 0.6f))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
    }

/** হ্যাপটিক ফিডব্যাক (Settings-এ বন্ধ করা যায়)। */
@Composable
fun rememberTick(): () -> Unit {
    val h = androidx.compose.ui.platform.LocalHapticFeedback.current
    return { if (Prefs.haptics) h.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove) }
}
