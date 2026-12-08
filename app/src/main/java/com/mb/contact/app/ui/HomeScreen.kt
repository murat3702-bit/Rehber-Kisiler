package com.mb.contact.app.ui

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.mb.contact.app.MainViewModel
import com.mb.contact.app.data.AppSettings

/**
 * Ana ekran: alt sekme çubuğu (Aramalar / Kişiler).
 * Aramalar sekmesinde sağ altta yeşil tuş takımı düğmesi, Kişiler sekmesinde mavi + butonu.
 */
@Composable
fun HomeScreen(
    vm: MainViewModel,
    settings: AppSettings,
    tab: Int,
    onTabChange: (Int) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenManage: () -> Unit,
    initialDial: String? = null,
    onDialConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    // Aramalar, tuş takımı ve kişi satırlarındaki doğrudan arama davranışı tek yerde, ortak.
    val directCall = rememberDirectCall()
    var dialpadOpen by rememberSaveable { mutableStateOf(false) }
    // Sekme değişince kaydırma konumu / arama metni gibi durumlar korunur.
    val stateHolder = rememberSaveableStateHolder()

    // Harici DIAL / tel: / CALL_BUTTON isteği: Aramalar sekmesinde tuş takımını (numara yazılı) aç.
    LaunchedEffect(initialDial) {
        if (initialDial != null) {
            onTabChange(0)
            dialpadOpen = true
        }
    }

    Box(Modifier.fillMaxSize()) {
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
                        onClick = {
                            dialpadOpen = false
                            onTabChange(1)
                        },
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
                } else {
                    // Yeşil dairesel tuş takımı düğmesi: tuş takımını açar / kapatır.
                    FloatingActionButton(
                        onClick = { dialpadOpen = !dialpadOpen },
                        shape = CircleShape,
                        containerColor = DialGreen,
                        contentColor = Color.White
                    ) {
                        Icon(
                            AppIcons.Dialpad,
                            contentDescription = if (dialpadOpen) "Tuş takımını kapat" else "Tuş takımını aç"
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                Modifier
                    .padding(innerPadding)
                    .fillMaxSize()
            ) {
                stateHolder.SaveableStateProvider(tab) {
                    if (tab == 1) {
                        ContactsTab(
                            vm = vm,
                            settings = settings,
                            directCall = directCall,
                            onOpenSettings = onOpenSettings,
                            onOpenManage = onOpenManage
                        )
                    } else {
                        CallsScreen(
                            vm = vm,
                            settings = settings,
                            directCall = directCall,
                            dialpadOpen = dialpadOpen,
                            onDialpadClose = {
                                dialpadOpen = false
                                onDialConsumed()
                            },
                            initialDial = initialDial.orEmpty()
                        )
                    }
                }
            }
        }

        // Tam ekran tuş takımı: alt sekmeler dahil tüm ekranı kaplar.
        if (dialpadOpen) {
            DialpadScreen(
                contacts = vm.phoneContacts,
                settings = settings,
                lastDialed = vm.lastDialed,
                onCall = directCall,
                onDismiss = {
                    dialpadOpen = false
                    onDialConsumed()
                },
                onOpenRecents = {
                    dialpadOpen = false
                    onDialConsumed()
                    onTabChange(0)
                },
                onOpenContacts = {
                    dialpadOpen = false
                    onDialConsumed()
                    onTabChange(1)
                },
                initialNumber = initialDial.orEmpty()
            )
        }
    }
}
