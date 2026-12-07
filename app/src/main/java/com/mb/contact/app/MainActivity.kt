package com.mb.contact.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.ui.ActiveCallScreen
import com.mb.contact.app.ui.AppTheme
import com.mb.contact.app.ui.CallParty
import com.mb.contact.app.ui.IncomingCallScreen
import com.mb.contact.app.ui.lastCallLabel
import com.mb.contact.app.ui.sendSms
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

    val context = LocalContext.current
    // Önizleme/test kişisi: rehberdeki ilk numaralı kişi; rehber boşsa örnek kişi.
    val callParty = remember(screen, vm.contacts) {
        val c = vm.contacts.firstOrNull { it.phones.isNotEmpty() }
        if (c != null) CallParty(c.name, c.phones.first().number, c.photoUri)
        else CallParty("Ayşe Yılmaz", "0532 123 45 67")
    }

    when (screen) {
        "settings" -> {
            BackHandler { screen = "home" }
            SettingsScreen(
                settings = settings,
                onChange = vm::setSettings,
                onBack = { screen = "home" },
                onPreviewIncoming = { screen = "callIncoming" },
                onPreviewActive = { screen = "callActive" }
            )
        }
        "callIncoming" -> {
            BackHandler { screen = "settings" }
            IncomingCallScreen(
                party = callParty,
                lastCallText = remember(callParty, vm.calls) { lastCallLabel(vm.calls, callParty.number) },
                settings = settings,
                onAnswer = { screen = "callActive" },
                onDecline = { screen = "settings" },
                onMessage = { sendSms(context, callParty.number) }
            )
        }
        "callActive" -> {
            BackHandler { screen = "settings" }
            ActiveCallScreen(
                party = callParty,
                settings = settings,
                onHangUp = { screen = "settings" }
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
