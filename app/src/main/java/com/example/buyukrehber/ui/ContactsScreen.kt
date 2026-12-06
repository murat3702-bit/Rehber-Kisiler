package com.example.buyukrehber.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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

private fun isGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/** Buton metinleri sabit/standart boyuttadır; kişi adı/numara/arama boyutundan etkilenmez. */
@Composable
private fun ButtonLabel(text: String) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
}

@Composable
fun ContactsScreen(
    vm: MainViewModel,
    settings: AppSettings,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity

    var hasPermission by remember { mutableStateOf(isGranted(context, CONTACTS_PERMISSION)) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }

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

    // Uygulamaya her dönüşte (izin ayarlarından, rehber düzenlemeden vb.) izni kontrol et ve rehberi yenile.
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = isGranted(context, CONTACTS_PERMISSION)
                hasPermission = granted
                if (granted) vm.loadContacts()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    // Detay sayfasındaki kişi, rehber yenilendikçe güncel kayıttan çözülür.
    // (Numara düzenlenmişse aynı kişinin güncel kaydı bulunur; kişi silinmişse sayfa kapanır.)
    val contacts = vm.contacts
    val selected: Contact? = remember(contacts, selectedId, selectedKey) {
        val id = selectedId
        if (id == null) null
        else contacts.firstOrNull { it.key == selectedKey } ?: contacts.firstOrNull { it.id == id }
    }
    LaunchedEffect(selected, vm.contactsLoaded) {
        if (selected != null) {
            selectedKey = selected.key
        } else if (selectedId != null && vm.contactsLoaded) {
            selectedId = null
            selectedKey = null
        }
    }

    val colors = MaterialTheme.colorScheme

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Rehber", fontSize = 22.sp, fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Rounded.Settings, contentDescription = "Ayarlar")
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
                    contacts = contacts,
                    loaded = vm.contactsLoaded,
                    settings = settings,
                    onCall = { dial(context, it.digits) },
                    onSelect = {
                        selectedId = it.id
                        selectedKey = it.key
                    }
                )
            }
        }
    }

    selected?.let { c ->
        ContactDetailSheet(
            contact = c,
            settings = settings,
            onDismiss = {
                selectedId = null
                selectedKey = null
            }
        )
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
            fontSize = 22.sp,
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
            fontSize = 16.sp,
            lineHeight = 24.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = if (permanentlyDenied) onOpenAppSettings else onRequest,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
        ) {
            ButtonLabel(
                when {
                    permanentlyDenied -> "Ayarları aç"
                    asked -> "Yeniden izin iste"
                    else -> "İzin ver"
                }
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
            placeholder = {
                Text(
                    "İsim veya numara ara",
                    fontSize = searchSp.sp,
                    lineHeight = (searchSp * 1.3f).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            leadingIcon = {
                Icon(Icons.Rounded.Search, contentDescription = null)
            },
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Aramayı temizle")
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })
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
    Box(
        Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            fontSize = 18.sp,
            lineHeight = 26.sp,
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
    // Yalnızca satır boşlukları yazı boyutuyla ölçeklenir; arama butonu sabit/standart boyuttadır.
    val vPad = maxOf(10f, nameSp * 0.5f).dp
    val gap = (maxOf(nameSp, phoneSp) * 0.15f).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 72.dp)
            .padding(start = 16.dp, end = 12.dp, top = vPad, bottom = vPad),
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
            Spacer(Modifier.height(gap))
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
            modifier = Modifier.size(48.dp),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            Icon(
                Icons.Rounded.Call,
                contentDescription = "${contact.name} kişisini ara",
                modifier = Modifier.size(24.dp)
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
    val colors = MaterialTheme.colorScheme

    // "Ara": CALL_PHONE varsa doğrudan ara; yoksa izin iste; reddedilirse çeviriciyi aç.
    var pendingCall by remember { mutableStateOf<String?>(null) }
    val callPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        val number = pendingCall
        pendingCall = null
        if (number != null) {
            if (ok) placeCall(context, number) else dial(context, number)
        }
    }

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
            Spacer(Modifier.height((settings.nameSp * 0.35f).dp))
            Text(
                text = contact.number,
                fontSize = settings.phoneSp.sp,
                lineHeight = (settings.phoneSp * 1.35f).sp,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            Button(
                onClick = {
                    if (isGranted(context, Manifest.permission.CALL_PHONE)) {
                        placeCall(context, contact.digits)
                    } else {
                        pendingCall = contact.digits
                        callPermissionLauncher.launch(Manifest.permission.CALL_PHONE)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) { ButtonLabel("Ara") }

            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = { sendSms(context, contact.digits) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) { ButtonLabel("Mesaj gönder") }

            Spacer(Modifier.height(10.dp))
            FilledTonalButton(
                onClick = { editContact(context, contact) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) { ButtonLabel("Düzenle") }

            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { copyNumber(context, contact.number) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
            ) { ButtonLabel("Numarayı kopyala") }
        }
    }
}
