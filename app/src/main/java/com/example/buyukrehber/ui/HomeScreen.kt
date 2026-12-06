package com.example.buyukrehber.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.example.buyukrehber.MainViewModel
import com.example.buyukrehber.data.AppSettings

/** Ana ekran: alt sekme çubuğu (Aramalar / Kişiler) ve Kişiler sekmesindeki mavi + butonu. */
@Composable
fun HomeScreen(
    vm: MainViewModel,
    settings: AppSettings,
    tab: Int,
    onTabChange: (Int) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    // Aramalar ve kişi satırlarındaki doğrudan arama davranışı tek yerde, ortak.
    val directCall = rememberDirectCall()

    Scaffold(
        containerColor = colors.background,
        bottomBar = {
            NavigationBar(containerColor = colors.surfaceContainerLow) {
                NavigationBarItem(
                    selected = tab == 0,
                    onClick = { onTabChange(0) },
                    icon = { Icon(Icons.Rounded.Call, contentDescription = null) },
                    label = { Text("Aramalar") }
                )
                NavigationBarItem(
                    selected = tab == 1,
                    onClick = { onTabChange(1) },
                    icon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    label = { Text("Kişiler") }
                )
            }
        },
        floatingActionButton = {
            if (tab == 1) {
                FloatingActionButton(
                    onClick = { addContact(context) },
                    shape = CircleShape,
                    containerColor = Color(0xFF0A6CFF),
                    contentColor = Color.White
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Yeni kişi ekle")
                }
            }
        }
    ) { innerPadding ->
        Box(
            Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            if (tab == 1) {
                ContactsTab(
                    vm = vm,
                    settings = settings,
                    directCall = directCall,
                    onOpenSettings = onOpenSettings
                )
            } else {
                CallsScreen(vm = vm, settings = settings, directCall = directCall)
            }
        }
    }
}
