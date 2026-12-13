package com.mb.contact.app.ui

import com.mb.contact.app.str
import com.mb.contact.app.R
import com.mb.contact.app.data.displayPhone
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mb.contact.app.MainViewModel
import com.mb.contact.app.data.normalizePhone

/** 5321234567 → 0532 123 45 67; diğer uzunluklar olduğu gibi. */
private class BlockedItem(val number: String, val name: String?, val inApp: Boolean, val inSystem: Boolean)

/**
 * Dahili engellenen numaralar: uygulama içi liste (+ okunabiliyorsa sistem listesi).
 * Numara eklenebilir, engel kaldırılabilir; sistem engel ekranına da buradan geçilir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockedNumbersScreen(vm: MainViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    LaunchedEffect(Unit) { vm.loadBlocked() }

    val app = vm.appBlockedNumbers
    val system = vm.systemBlockedNumbers
    val all = vm.allContacts
    val blockedList = remember(app, system, all) {
        val nameOf = HashMap<String, String>()
        all.forEach { c -> c.phones.forEach { p -> nameOf.putIfAbsent(normalizePhone(p.number), c.displayName) } }
        (app + system).sorted().map { BlockedItem(it, nameOf[it], it in app, it in system) }
    }

    var input by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf<BlockedItem?>(null) }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text(str(R.string.blocked_numbers), fontSize = 22.sp, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = str(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.onBackground,
                    navigationIconContentColor = colors.onBackground
                )
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item(key = "add") {
                ManageCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(str(R.string.block_a_number), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = input,
                                onValueChange = { v -> input = v.filter { it.isDigit() || it == '+' || it == ' ' } },
                                singleLine = true,
                                placeholder = { Text("0532 123 45 67") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(10.dp))
                            Button(
                                onClick = {
                                    val n = input.trim()
                                    if (normalizePhone(n).length < 3) {
                                        Toast.makeText(context, str(R.string.enter_a_valid_number), Toast.LENGTH_SHORT).show()
                                    } else {
                                        vm.addAppBlocked(n)
                                        input = ""
                                        Toast.makeText(context, str(R.string.number_blocked), Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier.heightIn(min = 52.dp)
                            ) { Text(str(R.string.block), fontSize = 16.sp) }
                        }
                    }
                }
            }
            item(key = "system") {
                ManageCard {
                    TextButton(
                        onClick = { openBlockedNumbers(context) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                    ) { Text(str(R.string.open_system_block_list), fontSize = 16.sp) }
                }
            }
            item(key = "label") { ManageSection(str(R.string.blocked_numbers_x, blockedList.size)) }
            if (blockedList.isEmpty()) {
                item(key = "empty") {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        Text(
                            str(R.string.no_blocked_numbers),
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }
            items(blockedList, key = { it.number }) { b ->
                ManageCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 64.dp)
                            .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(AppIcons.Block, contentDescription = null, tint = BlockedIconRed, modifier = Modifier.size(24.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(b.name ?: displayPhone(b.number), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                            Text(
                                buildString {
                                    if (b.name != null) append(displayPhone(b.number)).append(" · ")
                                    append(
                                        when {
                                            b.inApp && b.inSystem -> str(R.string.in_app_system)
                                            b.inApp -> str(R.string.in_app)
                                            else -> str(R.string.system)
                                        }
                                    )
                                },
                                fontSize = 14.sp,
                                color = colors.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { confirm = b }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(str(R.string.remove), fontSize = 16.sp)
                        }
                    }
                }
            }
        }
    }

    confirm?.let { b ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            containerColor = colors.surfaceContainerHigh,
            title = { Text(str(R.string.unblock_this_number)) },
            text = { Text(str(R.string.x_will_be_unblocked, b.name ?: displayPhone(b.number))) },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    vm.unblockNumbers(listOf(b.number)) { still ->
                        Toast.makeText(
                            context,
                            if (still) str(R.string.couldn_t_remove_the_system) else str(R.string.number_unblocked),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }) { Text(str(R.string.remove)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(str(R.string.cancel)) } }
        )
    }
}
