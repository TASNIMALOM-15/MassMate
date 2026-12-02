package com.messmate.app

import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat

@Composable
private fun AuthField(
    value: String, onChange: (String) -> Unit, label: Int, hint: Int? = null, help: Int? = null,
    type: KeyboardType = KeyboardType.Text, max: Int = 100,
) = OutlinedTextField(
    value, { if (it.length <= max) onChange(it) }, Modifier.fillMaxWidth(),
    label = { Text(stringResource(label)) },
    placeholder = hint?.let { { Text(stringResource(it)) } },
    supportingText = help?.let { { Text(stringResource(it)) } },
    singleLine = true, shape = MaterialTheme.shapes.small, colors = flowFieldColors(),
    keyboardOptions = KeyboardOptions(keyboardType = type),
    visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None,
)

/** EN | বাং ভাষা বদলের সারি। */
@Composable
private fun LangSwitch() = Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
    listOf("en" to "EN", "bn" to "বাং").forEach { (tag, label) ->
        TextButton({ AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }) { Text(label) }
    }
}

/** নতুন ইনস্টল: স্বাগত → অ্যাকাউন্ট খুলুন / আগের অ্যাকাউন্টে সাইন ইন। */
@Composable
fun AuthFlow(vm: AppViewModel) {
    var step by rememberSaveable { mutableIntStateOf(0) }   // 0 welcome, 1 create, 2 sign in
    if (step != 0) BackHandler { step = 0 }
    when (step) {
        1 -> CreateAccount(vm, { step = 2 })
        2 -> SignInForm(vm, { step = 1 })
        else -> Page {
            Spacer(Modifier.height(72.dp))
            Text("MessMate", Modifier.fillMaxWidth(), style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
            Text(stringResource(R.string.au_tagline), Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
                color = LocalFlowColors.current.semi)
            Spacer(Modifier.height(48.dp))
            FlowButton({ step = 1 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.au_create)) }
            FlowOutlinedButton({ step = 2 }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.au_have)) }
            LangSwitch()
        }
    }
}

@Composable
private fun CreateAccount(vm: AppViewModel, toSignIn: () -> Unit) = Page {
    var name by rememberSaveable { mutableStateOf("") }
    var phone by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val noName = stringResource(R.string.au_no_name)
    val badPhone = stringResource(R.string.au_bad_phone)
    val shortPw = stringResource(R.string.au_short_pw)

    Text(stringResource(R.string.au_create), style = MaterialTheme.typography.headlineMedium)
    AuthField(name, { name = it }, R.string.au_name, hint = R.string.au_name_hint, max = 60)
    AuthField(phone, { phone = it.filter { c -> c.isDigit() || c == '+' } }, R.string.au_mobile, help = R.string.au_mobile_help, type = KeyboardType.Phone, max = 16)
    AuthField(email, { email = it }, R.string.au_email_opt, type = KeyboardType.Email)
    AuthField(password, { password = it }, R.string.au_pw, help = R.string.au_pw_help, type = KeyboardType.Password)
    FlowButton({
        when {
            name.isBlank() -> vm.message = noName
            phone.count { it.isDigit() } !in 10..15 -> vm.message = badPhone
            password.length < 6 -> vm.message = shortPw
            else -> vm.registerPhone(name, phone, email, password)
        }
    }, Modifier.fillMaxWidth(), enabled = !vm.busy) { Text(stringResource(R.string.au_continue)) }
    if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    LangSwitch()
    Text(stringResource(R.string.au_terms), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.Center, color = LocalFlowColors.current.semi)
    TextButton(toSignIn, Modifier.fillMaxWidth()) { Text(stringResource(R.string.au_already)) }
}

@Composable
private fun SignInForm(vm: AppViewModel, toCreate: () -> Unit) = Page {
    var id by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val fillAll = stringResource(R.string.fill_all)
    Text(stringResource(R.string.sign_in), style = MaterialTheme.typography.headlineMedium)
    AuthField(id, { id = it }, R.string.au_signin_id, type = KeyboardType.Email)
    AuthField(password, { password = it }, R.string.au_pw, type = KeyboardType.Password)
    FlowButton({ if (id.isBlank() || password.isBlank()) vm.message = fillAll else vm.signIn(id, password) },
        Modifier.fillMaxWidth(), enabled = !vm.busy) { Text(stringResource(R.string.sign_in)) }
    if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    LangSwitch()
    TextButton(toCreate, Modifier.fillMaxWidth()) { Text(stringResource(R.string.au_no_account)) }
}
