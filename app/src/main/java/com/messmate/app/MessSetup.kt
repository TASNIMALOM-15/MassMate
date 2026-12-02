@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.messmate.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
private fun SetupField(value: String, onChange: (String) -> Unit, label: Int?, hint: Int? = null, caps: Boolean = false) = OutlinedTextField(
    value, onChange, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.small, colors = flowFieldColors(),
    label = label?.let { { Text(stringResource(it)) } }, placeholder = hint?.let { { Text(stringResource(it)) } },
    keyboardOptions = KeyboardOptions(capitalization = if (caps) androidx.compose.ui.text.input.KeyboardCapitalization.Characters
        else androidx.compose.ui.text.input.KeyboardCapitalization.Sentences, keyboardType = KeyboardType.Text),
)

/** নতুন ব্যবহারকারীর মেস সেটআপ: Join / Start → মেস তৈরির ফর্ম → "মেস তৈরি" (কোডসহ)। */
@Composable
fun MessSetupFlow(vm: AppViewModel, me: Member) {
    var stage by rememberSaveable { mutableIntStateOf(0) }   // 0 choose, 1 join, 2 create
    val code = vm.readyCode
    if (code != null) { ReadyScreen(vm, code); return }
    if (stage != 0) BackHandler { stage = 0 }
    when (stage) {
        1 -> JoinScreen(vm)
        2 -> CreateMessScreen(vm)
        else -> Page {
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.ms_hi, me.name), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
            Text(stringResource(R.string.ms_question), style = MaterialTheme.typography.titleSmall)
            ChoiceCard(R.string.ms_join, R.string.ms_join_sub) { stage = 1 }
            ChoiceCard(R.string.ms_start, R.string.ms_start_sub) { stage = 2 }
            Text(stringResource(R.string.ms_nophone), style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
            TextButton({ vm.signOut() }) { Text(stringResource(R.string.sign_out)) }
        }
    }
}

@Composable
private fun ChoiceCard(title: Int, sub: Int, click: () -> Unit) = FlowCard(Modifier.fillMaxWidth(), click) {
    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(stringResource(sub), style = MaterialTheme.typography.bodyMedium, color = LocalFlowColors.current.semi)
    }
}

@Composable
private fun JoinScreen(vm: AppViewModel) = Page {
    var code by rememberSaveable { mutableStateOf("") }
    val notFound = stringResource(R.string.ms_not_found)
    val sent = stringResource(R.string.ms_sent)
    Text(stringResource(R.string.ms_join), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.ms_join_sub), color = LocalFlowColors.current.semi)
    SetupField(code, { code = it.take(20) }, R.string.ms_code_label, caps = true)
    FlowButton({ if (code.isNotBlank()) vm.joinMess(code, notFound, sent) }, Modifier.fillMaxWidth(), enabled = !vm.busy) {
        Text(stringResource(R.string.ms_join))
    }
    if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun CreateMessScreen(vm: AppViewModel) = Page {
    var name by rememberSaveable { mutableStateOf("") }
    var area by rememberSaveable { mutableStateOf("") }
    var breakfast by rememberSaveable { mutableStateOf(true) }
    var lunch by rememberSaveable { mutableStateOf(true) }
    var dinner by rememberSaveable { mutableStateOf(true) }
    var startToday by rememberSaveable { mutableStateOf(false) }
    var defaultOn by rememberSaveable { mutableStateOf(true) }
    var people by rememberSaveable { mutableStateOf(listOf("")) }
    val nameReq = stringResource(R.string.ms_name_req)
    val first = remember {
        val ym = today().ym
        java.text.SimpleDateFormat("d MMMM", java.util.Locale.getDefault()).format(java.util.GregorianCalendar(ym / 100, ym % 100 - 1, 1).time)
    }

    Text(stringResource(R.string.ms_create_title), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.ms_change_later), color = LocalFlowColors.current.semi)
    SetupField(name, { name = it.take(80) }, R.string.ms_name, R.string.ms_name_hint)
    SetupField(area, { area = it.take(100) }, R.string.ms_area, R.string.ms_area_hint)

    SectionHeader(stringResource(R.string.ms_meals))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(breakfast, { breakfast = !breakfast }, { Text(stringResource(R.string.ms_breakfast)) }, shape = MaterialTheme.shapes.small)
        FilterChip(lunch, { lunch = !lunch }, { Text(stringResource(R.string.ms_lunch)) }, shape = MaterialTheme.shapes.small)
        FilterChip(dinner, { dinner = !dinner }, { Text(stringResource(R.string.ms_dinner)) }, shape = MaterialTheme.shapes.small)
    }

    SectionHeader(stringResource(R.string.ms_start_from))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(!startToday, { startToday = false }, { Text(first) }, shape = MaterialTheme.shapes.small)
        FilterChip(startToday, { startToday = true }, { Text(stringResource(R.string.ms_today)) }, shape = MaterialTheme.shapes.small)
    }

    FlowCard(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ms_default_on), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.ms_default_help), style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
            }
            Switch(defaultOn, { defaultOn = it })
        }
    }

    SectionHeader(stringResource(R.string.ms_others))
    Text(stringResource(R.string.ms_others_help), style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
    people.forEachIndexed { i, p ->
        SetupField(p, { v -> people = people.toMutableList().also { it[i] = v.take(60) } }, R.string.ms_person)
    }
    FlowOutlinedButton({ if (people.size < 50) people = people + "" }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.ms_add_another)) }

    FlowButton({
        if (name.isBlank()) vm.message = nameReq
        else vm.createMess(name, area, listOf(
            Triple("breakfast", 50, breakfast), Triple("lunch", 100, lunch), Triple("dinner", 100, dinner)),
            startToday, defaultOn, people)
    }, Modifier.fillMaxWidth(), enabled = !vm.busy) { Text(stringResource(R.string.ms_create_btn)) }
    if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
private fun ReadyScreen(vm: AppViewModel, code: String) = Page {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val text = stringResource(R.string.ms_share_text, code)
    Spacer(Modifier.height(24.dp))
    Text(stringResource(R.string.ms_ready), style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
    Text(stringResource(R.string.ms_send_code))
    FlowCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.ms_mess_code), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
            Text(code, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        }
    }
    Text(stringResource(R.string.ms_friends_open), style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
    FlowButton({ clip.setText(AnnotatedString(code)) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.ms_copy)) }
    FlowOutlinedButton({
        ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
            .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null))
    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.ms_share)) }
    FlowOutlinedButton({
        val uri = android.net.Uri.parse("https://wa.me/?text=" + android.net.Uri.encode(text))
        try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri)) } catch (_: Exception) { }
    }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.ms_whatsapp)) }
    TextButton({ vm.changeCode() }, Modifier.fillMaxWidth(), enabled = !vm.busy) { Text(stringResource(R.string.ms_change_code)) }
    FlowButton({ vm.finishSetup() }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.ms_done)) }
}

/** কন্ট্রোলারের হোমে: কারা যোগ দিতে চায়, এক ট্যাপে অনুমোদন/বাতিল। */
@Composable
fun JoinRequestsCard(vm: AppViewModel) {
    val pending = vm.members.orEmpty().filter { it.status == "pending" }
    if (pending.isEmpty()) return
    StatCard(stringResource(R.string.ms_requests, pending.size)) {
        pending.forEach { m ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.name, fontWeight = FontWeight.SemiBold)
                    Text(m.phone, style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
                }
                TextButton({ vm.saveAccess(m, "inactive", m.roles) }) { Text(stringResource(R.string.ms_reject), color = MaterialTheme.colorScheme.error) }
                Button({ vm.saveAccess(m, "active", m.roles) }, shape = MaterialTheme.shapes.small) { Text(stringResource(R.string.ms_approve)) }
            }
        }
    }
}

/** কন্ট্রোলারের হোমে: মেসের কোড, কপি ও শেয়ার। */
@Composable
fun MessCodeCard(vm: AppViewModel) {
    val (name, code) = vm.messInfo ?: return
    if (code.isBlank()) return
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val text = stringResource(R.string.ms_share_text, code)
    StatCard(name) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.ms_mess_code), style = MaterialTheme.typography.labelMedium, color = LocalFlowColors.current.semi)
                Text(code, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            TextButton({ clip.setText(AnnotatedString(code)) }) { Text(stringResource(R.string.ms_copy)) }
            TextButton({
                ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                    .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text), null))
            }) { Text(stringResource(R.string.ms_share)) }
        }
    }
}
