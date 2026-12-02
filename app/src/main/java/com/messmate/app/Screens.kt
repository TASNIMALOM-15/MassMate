@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.messmate.app

import androidx.activity.compose.BackHandler
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp), content = content
)

@Composable
private fun Field(
    value: String, onChange: (String) -> Unit, label: Int,
    type: KeyboardType = KeyboardType.Text, max: Int = 100
) = OutlinedTextField(
    value, { if (it.length <= max) onChange(it) }, Modifier.fillMaxWidth(),
    label = { Text(stringResource(label)) }, singleLine = true, shape = MaterialTheme.shapes.small, colors = flowFieldColors(),
    keyboardOptions = KeyboardOptions(keyboardType = type),
    visualTransformation = if (type == KeyboardType.Password) PasswordVisualTransformation() else VisualTransformation.None
)

fun roleLabel(r: String) = when (r) {
    "meal_manager" -> R.string.role_meal_manager
    "market_manager" -> R.string.role_market_manager
    "controller" -> R.string.role_controller
    else -> R.string.role_student
}

private fun statusLabel(s: String) = when (s) {
    "active" -> R.string.st_active
    "inactive" -> R.string.st_inactive
    else -> R.string.st_pending
}

@Composable
private fun LanguageRow() = Row(verticalAlignment = Alignment.CenterVertically) {
    Text(stringResource(R.string.language))
    listOf("bn" to "বাংলা", "en" to "English").forEach { (tag, label) ->
        TextButton({ AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(tag)) }) { Text(label) }
    }
}

@Composable
fun LoginScreen(vm: AppViewModel) = Page {
    var creating by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val context = LocalContext.current
    val fillAll = stringResource(R.string.fill_all)
    val resetSent = stringResource(R.string.reset_sent)
    val googleSetup = stringResource(R.string.google_setup)

    Text("MessMate", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
    if (creating) Field(name, { name = it }, R.string.name, max = 60)
    Field(email, { email = it }, R.string.email, KeyboardType.Email)
    Field(password, { password = it }, R.string.password, KeyboardType.Password)
    FlowButton(
        onClick = {
            if (email.isBlank() || password.isBlank() || (creating && name.isBlank())) vm.message = fillAll
            else if (creating) vm.register(name, email, password) else vm.signIn(email, password)
        },
        enabled = !vm.busy, modifier = Modifier.fillMaxWidth()
    ) { Text(stringResource(if (creating) R.string.register else R.string.sign_in)) }
    FlowOutlinedButton({ vm.google(context, googleSetup) }, Modifier.fillMaxWidth(), enabled = !vm.busy) {
        Text(stringResource(R.string.google))
    }
    TextButton({ creating = !creating }) { Text(stringResource(if (creating) R.string.sign_in else R.string.register)) }
    if (!creating) TextButton({
        if (email.isBlank()) vm.message = fillAll else vm.resetPassword(email, resetSent)
    }) { Text(stringResource(R.string.forgot)) }
    if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    LanguageRow()
}

@Composable
fun LoadingScreen(vm: AppViewModel) = Page {
    CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
    TextButton({ vm.signOut() }) { Text(stringResource(R.string.sign_out)) }
}

@Composable
fun BlockedScreen(vm: AppViewModel, me: Member) = Page {
    Text(stringResource(if (me.status == "inactive") R.string.inactive else R.string.pending),
        style = MaterialTheme.typography.titleLarge)
    Text(me.showEmail.ifBlank { me.phone })
    vm.messInfo?.takeIf { me.messId.isNotBlank() }?.let { Text(stringResource(R.string.ms_waiting_for, it.first)) }
    if (me.messId.isNotBlank() && me.status == "pending") TextButton({ vm.leaveMess() }) { Text(stringResource(R.string.ms_wrong_code)) }
    LanguageRow()
    FlowButton({ vm.signOut() }) { Text(stringResource(R.string.sign_out)) }
}

@Composable
fun MainScreen(vm: AppViewModel, me: Member) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showMembers by rememberSaveable { mutableStateOf(false) }
    val modes = buildList {
        add(0)
        if ("meal_manager" in me.roles || "market_manager" in me.roles) add(1)
        if (me.isController) add(2)
    }
    val mode = Prefs.mode.takeIf { it in modes } ?: 0
    val tabs = when (mode) {
        1 -> listOf("home", "borders", "market", "calc", "profile")
        2 -> listOf("home", "borders", "duties", "calc", "profile")
        else -> listOf("home", "meals", "accounts", "market", "profile")
    }.map { key ->
        when (key) {
            "home" -> Triple(key, R.string.home, Icons.Filled.Home)
            "meals" -> Triple(key, R.string.meals, Icons.Filled.DateRange)
            "accounts" -> Triple(key, R.string.accounts, Icons.Filled.Info)
            "calc" -> Triple(key, R.string.tab_calc, Icons.Filled.Info)
            "market" -> Triple(key, R.string.market, Icons.Filled.ShoppingCart)
            "borders" -> Triple(key, R.string.tab_borders, Icons.Filled.Face)
            "duties" -> Triple(key, R.string.duties_title, Icons.Filled.Notifications)
            else -> Triple(key, R.string.profile, Icons.Filled.Person)
        }
    }
    fun goto(key: String) { tab = tabs.indexOfFirst { it.first == key }.coerceAtLeast(0) }
    var showManager by rememberSaveable { mutableStateOf(false) }
    var showInsights by rememberSaveable { mutableStateOf(false) }
    var showMealInsights by rememberSaveable { mutableStateOf(false) }
    val store = remember(me) { MealStore(me) }
    DisposableEffect(store) { onDispose { store.close() } }
    val market = remember(me) { MarketStore(me) }
    DisposableEffect(market) { onDispose { market.close() } }
    LaunchedEffect(market.error) { market.error?.let { vm.message = it; market.error = null } }
    val accounts = remember(me) { AccountStore(me) }
    DisposableEffect(accounts) { onDispose { accounts.close() } }
    LaunchedEffect(accounts.error) { accounts.error?.let { vm.message = it; accounts.error = null } }
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    LaunchedEffect(me.id) { Push.register(me.id) }
    LaunchedEffect(market.myDuties, accounts.config?.dueDay, Prefs.remDuty, Prefs.remDue, Prefs.remMeal, Prefs.remMealMin) {
        accounts.start(); Reminders.sync(appCtx, market.myDuties, accounts.config?.dueDay)
    }
    LaunchedEffect(market.expenses, market.ym, market.myDuties, store.mine, store.slots) {
        market.start()
        val now = today()
        if (market.ym == now.ym) {
            val month = store.mine[now.ym].orEmpty()
            val slots = store.slots.filter { it.enabled }
            MessWidget.save(appCtx, market.expenses.sum(), slots.count { month.count(it.id, now.key) > 0 }, slots.size,
                market.myDuties.firstOrNull { it >= now.day } ?: 0)
        }
    }
    LaunchedEffect(store.error) { store.error?.let { vm.message = it; store.error = null } }
    if (showManager && store.isManager) {
        ManagerPanel(store) { showManager = false }
        return
    }
    if (showMealInsights) {
        MealInsightsScreen(accounts) { showMealInsights = false }
        return
    }
    if (showInsights) {
        InsightsScreen(market) { showInsights = false }
        return
    }
    if (showMembers && me.isController) {
        BackHandler { showMembers = false }
        MembersScreen(vm, me) { showMembers = false }
        return
    }
    val tick = rememberTick()
    Scaffold(bottomBar = {
        NavigationBar(containerColor = MaterialTheme.colorScheme.secondaryContainer, tonalElevation = 0.dp) {
            tabs.forEachIndexed { i, (_, label, icon) ->
                NavigationBarItem(tab == i, { if (tab != i) tick(); tab = i }, { Icon(icon, null) }, alwaysShowLabel = false,
                    colors = NavigationBarItemDefaults.colors(indicatorColor = androidx.compose.ui.graphics.Color.Transparent,
                        selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), unselectedTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)),
                    label = { Text(stringResource(label), maxLines = 1) })
            }
        }
    }) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
            Crossfade(tab, label = "tab") { t -> when (tabs.getOrNull(t)?.first) {
                "home" -> Page {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(stringResource(R.string.welcome, "").trimEnd(',', ' ', '،', '\u0964'), style = MaterialTheme.typography.bodyLarge, color = LocalFlowColors.current.semi)
                        Text(me.name, style = MaterialTheme.typography.headlineLarge)
                    }
                    ModeSwitch(modes, mode) { Prefs.setMode(it); tab = 0 }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        me.roles.forEach { Pill(stringResource(roleLabel(it))) }
                    }
                    if (me.isController && Tenant.messId.isNotBlank()) { JoinRequestsCard(vm); MessCodeCard(vm) }
                    when (mode) {
                        2 -> {
                            ControllerHome(vm, accounts) { showMembers = true }
                            ActionRow(stringResource(R.string.meal_insights)) { showMealInsights = true }
                            ActionRow(stringResource(R.string.insights)) { showInsights = true }
                        }
                        1 -> {
                            if (store.pending.isNotEmpty()) ActionRow(stringResource(R.string.requests), store.pending.size) { showManager = true }
                            ActionRow(stringResource(R.string.manager_panel)) { showManager = true }
                            ActionRow(stringResource(R.string.meal_insights)) { showMealInsights = true }
                            ActionRow(stringResource(R.string.insights)) { showInsights = true }
                        }
                        else -> {
                            BazarBanner(market) { goto("market") }
                            HomeAccounts(accounts, store)
                            WeekCard(store, if (market.ym == today().ym) market.expenses.sum() else 0L)
                            HomeMeals(store)
                            HomeMarket(market)
                            ActionRow(stringResource(R.string.meal_insights)) { showMealInsights = true }
                            ActionRow(stringResource(R.string.insights)) { showInsights = true }
                        }
                    }
                }
                "meals" -> MealsTab(store) { showManager = true }
                "accounts", "calc" -> AccountsTab(accounts, store)
                "market" -> MarketTab(market)
                "borders" -> BordersScreen(accounts, market.config.receiptUrl)
                "duties" -> DutiesScreen(market, vm)
                "profile" -> {
                    var settings by rememberSaveable { mutableStateOf(false) }
                    if (settings) SettingsScreen { settings = false } else ProfileScreen(vm, me, market.config.receiptUrl) { settings = true }
                }
                else -> Page { Text(stringResource(R.string.soon)) }
            } }
        }
    }
}

@Composable
private fun ProfileScreen(vm: AppViewModel, me: Member, receiptUrl: String, openSettings: () -> Unit) = Page {
    ProfilePhoto(vm, me, receiptUrl)
    BadgeCard(rememberDutyStats(me))
    var name by rememberSaveable(me.id) { mutableStateOf(me.name) }
    var phone by rememberSaveable(me.id) { mutableStateOf(me.phone) }
    var room by rememberSaveable(me.id) { mutableStateOf(me.room) }
    var confirmOut by rememberSaveable { mutableStateOf(false) }
    val saved = stringResource(R.string.saved)
    Text(me.showEmail.ifBlank { me.phone }, style = MaterialTheme.typography.titleMedium)
    if (me.isController) {
        Field(name, { name = it }, R.string.name, max = 60)
        Field(phone, { phone = it }, R.string.phone, KeyboardType.Phone, 20)
        Field(room, { room = it }, R.string.room, max = 20)
        FlowButton({ vm.saveProfile(name, phone, room, saved) }, enabled = name.isNotBlank()) {
            Text(stringResource(R.string.save))
        }
    } else {
        StatCard(stringResource(R.string.profile)) {
            KV(stringResource(R.string.name), me.name.ifBlank { "—" })
            KV(stringResource(R.string.phone), me.phone.ifBlank { "—" })
            KV(stringResource(R.string.room), me.room.ifBlank { "—" })
        }
        Text(stringResource(R.string.profile_locked), style = MaterialTheme.typography.bodySmall, color = LocalFlowColors.current.semi)
    }
    ActionRow(stringResource(R.string.settings), onClick = openSettings)
    FlowOutlinedButton({ confirmOut = true }) { Text(stringResource(R.string.sign_out)) }
    if (confirmOut) AlertDialog(
        onDismissRequest = { confirmOut = false },
        title = { Text(stringResource(R.string.sign_out)) },
        text = { Text(stringResource(R.string.sign_out_confirm)) },
        confirmButton = { TextButton({ confirmOut = false; vm.signOut() }) { Text(stringResource(R.string.sign_out)) } },
        dismissButton = { TextButton({ confirmOut = false }) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun MembersScreen(vm: AppViewModel, me: Member, back: (() -> Unit)? = null) {
    var editing by remember { mutableStateOf<Member?>(null) }
    Column(Modifier.fillMaxSize().then(if (back != null) Modifier.safeDrawingPadding() else Modifier)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (back != null) IconButton(back) { Icon(Icons.Filled.Close, stringResource(R.string.cancel)) }
            Text(stringResource(R.string.tab_borders) + " (${vm.members?.size ?: 0})", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleLarge)
        }
        val list = vm.members
        when {
            list == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            list.isEmpty() -> Text(stringResource(R.string.no_members), Modifier.padding(16.dp))
            else -> LazyColumn {
                items(list, key = { it.id }) { m ->
                    FlowCard(onClick = { editing = m }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(m.name, style = MaterialTheme.typography.titleMedium)
                            Text(listOf(m.room, m.phone, m.showEmail).filter { it.isNotBlank() }.joinToString(" · "))
                            Text(stringResource(statusLabel(m.status)), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
    editing?.let { m -> AccessDialog(m, m.id == me.id, { editing = null }) { s, r, n, p, rm, sem, dp ->
        vm.saveAccess(m, s, r)
        if (n.isNotBlank() && (n != m.name || p != m.phone || rm != m.room || sem != m.semester || dp != m.dept)) vm.saveMemberInfo(m.id, n, p, rm, sem, dp)
        editing = null
    } }
}

@Composable
private fun AccessDialog(m: Member, self: Boolean, close: () -> Unit, save: (String, List<String>, String, String, String, String, String) -> Unit) {
    var semester by remember(m.id) { mutableStateOf(m.semester) }
    var dept by remember(m.id) { mutableStateOf(m.dept) }
    var name by remember(m.id) { mutableStateOf(m.name) }
    var phone by remember(m.id) { mutableStateOf(m.phone) }
    var room by remember(m.id) { mutableStateOf(m.room) }
    var status by remember(m.id) { mutableStateOf(m.status) }
    var roles by remember(m.id) { mutableStateOf(m.roles.toSet()) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(m.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field(name, { name = it }, R.string.name, max = 60)
                Field(phone, { phone = it }, R.string.phone, KeyboardType.Phone, 20)
                Field(room, { room = it }, R.string.room, max = 20)
                Field(semester, { semester = it }, R.string.semester, max = 20)
                Field(dept, { dept = it }, R.string.department, max = 20)
                Text(stringResource(R.string.status))
                STATUSES.forEach { s ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(status == s, { status = s }, enabled = !self)
                        Text(stringResource(statusLabel(s)))
                    }
                }
                HorizontalDivider()
                ROLES.forEach { r ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(r in roles, { on -> roles = if (on) roles + r else roles - r },
                            enabled = !(self && r == "controller"))
                        Text(stringResource(roleLabel(r)))
                    }
                }
            }
        },
        confirmButton = { TextButton({ save(status, ROLES.filter { it in roles }, name.trim(), phone.trim(), room.trim(), semester.trim(), dept.trim()) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.cancel)) } }
    )
}
