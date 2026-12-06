package com.example.buyukrehber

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
import com.example.buyukrehber.data.AppSettings
import com.example.buyukrehber.ui.AppTheme
import com.example.buyukrehber.ui.ContactsScreen
import com.example.buyukrehber.ui.SettingsScreen

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
    var showSettings by rememberSaveable { mutableStateOf(false) }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(
            settings = settings,
            onChange = vm::setSettings,
            onBack = { showSettings = false }
        )
    } else {
        ContactsScreen(
            vm = vm,
            settings = settings,
            onOpenSettings = { showSettings = true }
        )
    }
}
