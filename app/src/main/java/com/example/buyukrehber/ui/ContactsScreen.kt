package com.example.buyukrehber.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.buyukrehber.MainViewModel
import com.example.buyukrehber.data.AppSettings
import com.example.buyukrehber.data.Contact

private const val CONTACTS_PERMISSION = Manifest.permission.READ_CONTACTS

private fun isGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, CONTACTS_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED

fun dial(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Çevirici uygulaması bulunamadı", Toast.LENGTH_LONG).show()
    }
}

@Composable
fun ContactsScreen(
    vm: MainViewModel,
    settings: AppSettings,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity

    var hasPermission by remember { mutableStateOf(isGranted(context)) }
    var selected by remember { mutableStateOf<Contact?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        hasPermission = ok
        vm.permissionAsked = true
        if (ok) {
            vm.permanentlyDenied = false
            vm.loadContacts()
        } else {
            vm.permanentlyDenied =
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, CONTACTS_PERMISSION)
        }
    }

    // Uygulamaya her dönüşte (ör. ayarlardan izin verildiğinde) izni kontrol et ve rehberi yenile.
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = isGranted(context)
                hasPermission = granted
                if (granted) vm.loadContacts()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    val colors = MaterialTheme.colorScheme

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text("Rehber", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                },
                actions = {
                    IconButton(onClick = onOpenSettings, modifier = Modifier.size(56.dp)) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "Ayarlar",
                            modifier = Modifier.size(32.dp)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.onBackground,
                    actionIconContentColor = colors.onBackground
                )
            )
        }
    ) { innerPadding ->
        Box(
            Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            if (!hasPermission) {
                PermissionScreen(
                    asked = vm.permissionAsked,
                    permanentlyDenied = vm.permanentlyDenied,
                    onRequest = { launcher.launch(CONTACTS_PERMISSION) },
                    onOpenAppSettings = {
                        context.startActivity(
                            Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                        )
                    }
                )
            } else {
                ContactList(
                    contacts = vm.contacts,
                    loaded = vm.contactsLoaded,
                    settings = settings,
                    onCall = { dial(context, it.digits) },
                    onSelect = { selected = it }
                )
            }
        }
    }

    selected?.let { c ->
        ContactDetailSheet(contact = c, settings = settings, onDismiss = { selected = null })
    }
}

@Composable
private fun PermissionScreen(
    asked: Boolean,
    permanentlyDenied: Boolean,
    onRequest: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            "Rehber izni gerekli",
            fontSize = 30.sp,
            lineHeight = 38.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = when {
                permanentlyDenied ->
                    "İzin kapalı. Kişilerinizi görmek için uygulama ayarlarından " +
                        "\"Kişiler\" iznini açın."
                asked ->
                    "Kişilerinizi listeleyebilmem için rehber iznine ihtiyacım var."
                else ->
                    "Kişilerinizi büyük yazıyla listeleyebilmem için rehberinize erişim izni verin. " +
                        "Verileriniz cihazdan dışarı çıkmaz."
            },
            fontSize = 21.sp,
            lineHeight = 29.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(32.dp))
        Button(
            onClick = if (permanentlyDenied) onOpenAppSettings else onRequest,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text(
                text = when {
                    permanentlyDenied -> "Ayarları aç"
                    asked -> "Yeniden izin iste"
                    else -> "İzin ver"
                },
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private fun filterContacts(list: List<Contact>, raw: String): List<Contact> {
    val q = raw.trim()
    if (q.isEmpty()) return list
    val qDigits = q.filter { it.isDigit() }
    return list.filter {
        it.name.contains(q, ignoreCase = true) ||
            it.number.contains(q) ||
            (qDigits.isNotEmpty() && it.digits.contains(qDigits))
    }
}

@Composable
private fun ContactList(
    contacts: List<Contact>,
    loaded: Boolean,
    settings: AppSettings,
    onCall: (Contact) -> Unit,
    onSelect: (Contact) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    val filtered = remember(contacts, query) { filterContacts(contacts, query) }
    val searchSp = settings.searchSp

    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            textStyle = TextStyle(fontSize = searchSp.sp, lineHeight = (searchSp * 1.3f).sp),
            placeholder = { Text("İsim veya numara ara", fontSize = searchSp.sp) },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(30.dp))
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }, modifier = Modifier.size(52.dp)) {
                        Icon(
                            Icons.Rounded.Clear,
                            contentDescription = "Aramayı temizle",
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            shape = RoundedCornerShape(16.dp)
        )

        when {
            !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            contacts.isEmpty() -> EmptyMessage("Rehberde kayıtlı kişi bulunamadı.")
            filtered.isEmpty() -> EmptyMessage("Sonuç bulunamadı.")
            else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                items(filtered, key = { it.key }) { contact ->
                    ContactRow(
                        contact = contact,
                        settings = settings,
                        onClick = { onSelect(contact) },
                        onCall = { onCall(contact) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}

@Composable
private fun EmptyMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            fontSize = 22.sp,
            lineHeight = 30.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ContactRow(
    contact: Contact,
    settings: AppSettings,
    onClick: () -> Unit,
    onCall: () -> Unit
) {
    val nameSp = settings.nameSp
    val phoneSp = settings.phoneSp
    // Yazı büyüdükçe satır dikey boşluğu ve arama butonu da büyür.
    val vPad = (nameSp * 0.45f).dp
    val callSize = maxOf(56f, nameSp * 1.8f).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 8.dp, top = vPad, bottom = vPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(
                text = contact.name,
                fontSize = nameSp.sp,
                lineHeight = (nameSp * 1.3f).sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height((nameSp * 0.15f).dp))
            Text(
                text = contact.number,
                fontSize = phoneSp.sp,
                lineHeight = (phoneSp * 1.35f).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        FilledIconButton(
            onClick = onCall,
            modifier = Modifier.size(callSize),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Icon(
                Icons.Rounded.Call,
                contentDescription = "${contact.name} kişisini ara",
                modifier = Modifier.size(callSize * 0.5f)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContactDetailSheet(
    contact: Contact,
    settings: AppSettings,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val colors = MaterialTheme.colorScheme

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceVariant
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = contact.name,
                fontSize = settings.nameSp.sp,
                lineHeight = (settings.nameSp * 1.3f).sp,
                fontWeight = FontWeight.Bold,
                color = colors.onSurface
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = contact.number,
                fontSize = (settings.phoneSp * 1.4f).sp,
                lineHeight = (settings.phoneSp * 1.4f * 1.35f).sp,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = { dial(context, contact.digits) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Text("Ara", fontSize = 24.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(contact.number))
                    Toast.makeText(context, "Numara kopyalandı", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("Numarayı kopyala", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
