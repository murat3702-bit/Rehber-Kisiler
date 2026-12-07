package com.mb.contact.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.ui.AppTheme
import com.mb.contact.app.ui.BlockedNumbersScreen
import com.mb.contact.app.ui.ManageContactsScreen
import com.mb.contact.app.ui.HomeScreen
import com.mb.contact.app.ui.SettingsScreen

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // İzinliyse rehber ve çağrı kaydı, ekranlar çizilirken değil arka planda önceden hazırlanır.
        vm.warmUp()
        setContent {
            val settings by vm.settings.collectAsState()
            settings?.let { s ->
                AppTheme(darkTheme = s.darkTheme) {
                    AppRoot(vm, s)
                }
            }
        }
    }
}

@Composable
private fun AppRoot(vm: MainViewModel, settings: AppSettings) {
    // Ekran yığını: "home" → "settings" | "manage" → "blocked"
    var screen by rememberSaveable { mutableStateOf("home") }
    // 0 = Aramalar, 1 = Kişiler (varsayılan)
    var tab by rememberSaveable { mutableStateOf(1) }

    when (screen) {
        "settings" -> {
            BackHandler { screen = "home" }
            SettingsScreen(
                settings = settings,
                onChange = vm::setSettings,
                onBack = { screen = "home" }
            )
        }
        "manage" -> {
            // Alt görünümler (tekrarlananlar, numarasızlar) kendi geri tuşlarını önce işler.
            BackHandler { screen = "home" }
            ManageContactsScreen(
                vm = vm,
                settings = settings,
                onChange = vm::setSettings,
                onBack = { screen = "home" },
                onOpenBlocked = { screen = "blocked" }
            )
        }
        "blocked" -> {
            BackHandler { screen = "manage" }
            BlockedNumbersScreen(
                vm = vm,
                onBack = { screen = "manage" }
            )
        }
        else -> HomeScreen(
            vm = vm,
            settings = settings,
            tab = tab,
            onTabChange = { tab = it },
            onOpenSettings = { screen = "settings" },
            onOpenManage = {
                tab = 1
                screen = "manage"
            }
        )
    }
}
