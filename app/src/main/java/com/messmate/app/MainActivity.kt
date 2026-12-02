package com.messmate.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(applicationContext)
        setContent {
            FlowTheme { App() }
        }
    }
}

@Composable
fun App(vm: AppViewModel = viewModel()) {
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) {
        vm.message?.let { snackbar.showSnackbar(it); vm.message = null }
    }
    Surface(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize()) {
            val me = vm.me
            LaunchedEffect(me?.messId) { vm.watchMess(me?.messId.orEmpty()) }
            when {
                !Prefs.onboarded -> OnboardingScreen { Prefs.setOnboarded() }
                vm.uid == null -> AuthFlow(vm)
                me == null -> LoadingScreen(vm)
                (me.status != "active" && me.messId.isEmpty()) || vm.readyCode != null -> MessSetupFlow(vm, me)
                me.status != "active" -> BlockedScreen(vm, me)
                else -> { Tenant.messId = me.messId; MainScreen(vm, me) }
            }
            SnackbarHost(snackbar, Modifier.align(androidx.compose.ui.Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp))
        }
    }
}
