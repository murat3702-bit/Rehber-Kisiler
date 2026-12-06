package com.example.buyukrehber.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.buyukrehber.MainViewModel
import com.example.buyukrehber.data.AppSettings
import com.example.buyukrehber.data.Contact
import kotlinx.coroutines.launch
import java.util.Locale

private const val CONTACTS_PERMISSION = Manifest.permission.READ_CONTACTS
private val TrLocale = Locale("tr", "TR")

private fun isGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

// ---------------------------------------------------------------------------------------------
// Liste modeli: başlık, Profilim, Gruplarım, favoriler, harf başlıkları ve kişiler tek listede.
// ---------------------------------------------------------------------------------------------

private sealed interface ListEntry {
    val key: String
}

private object TitleEntry : ListEntry { override val key = "title" }
private object ProfileEntry : ListEntry { override val key = "profile" }
private object GroupsEntry : ListEntry { override val key = "groups" }
private object StarHeader : ListEntry { override val key = "star" }
private class LetterEntry(val letter: String) : ListEntry { override val key = "L_$letter" }
private class ContactEntry(val contact: Contact, prefix: String) : ListEntry {
    override val key = prefix + contact.key
}

private class ListModel(
    val entries: List<ListEntry>,
    val letters: List<String>,
    val letterIndex: Map<String, Int>
)

private fun letterOf(name: String): String {
    val c = name.firstOrNull { it.isLetterOrDigit() } ?: return "#"
    return if (c.isDigit()) "#" else c.toString().uppercase(TrLocale)
}

private fun buildModel(contacts: List<Contact>): ListModel {
    val entries = mutableListOf<ListEntry>(TitleEntry, ProfileEntry, GroupsEntry)

    val favorites = contacts.filter { it.starred }
    if (favorites.isNotEmpty()) {
        entries += StarHeader
        favorites.forEach { entries += ContactEntry(it, "f_") }
    }

    val index = LinkedHashMap<String, Int>()
    contacts.filter { !it.starred }.forEach { c ->
        val letter = letterOf(c.name)
        if (!index.containsKey(letter)) {
            index[letter] = entries.size
            entries += LetterEntry(letter)
        }
        entries += ContactEntry(c, "a_")
    }
    return ListModel(entries, index.keys.toList(), index)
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

// ---------------------------------------------------------------------------------------------
// Kişiler sekmesi
// ---------------------------------------------------------------------------------------------

@Composable
fun ContactsTab(
    vm: MainViewModel,
    settings: AppSettings,
    directCall: (String) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity

    var hasPermission by remember { mutableStateOf(isGranted(context, CONTACTS_PERMISSION)) }
    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }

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

    BackHandler(enabled = searchActive) {
        searchActive = false
        query = ""
    }

    // Detay sayfasındaki kişi, rehber yenilendikçe güncel kayıttan çözülür.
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

    Column(Modifier.fillMaxSize()) {
        TopActionRow(
            searchActive = searchActive,
            query = query,
            searchSp = settings.searchSp,
            canSearch = hasPermission,
            onQueryChange = { query = it },
            onSearchOpen = { searchActive = true },
            onSearchClose = {
                searchActive = false
                query = ""
            },
            onOpenSettings = onOpenSettings
        )

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (!hasPermission) {
                PermissionPrompt(
                    title = "Rehber izni gerekli",
                    message = when {
                        vm.permanentlyDenied ->
                            "İzin kapalı. Kişilerinizi görmek için uygulama ayarlarından " +
                                "\"Kişiler\" iznini açın."
                        vm.permissionAsked ->
                            "Kişilerinizi listeleyebilmem için rehber iznine ihtiyacım var."
                        else ->
                            "Kişilerinizi büyük yazıyla listeleyebilmem için rehberinize erişim izni verin. " +
                                "Verileriniz cihazdan dışarı çıkmaz."
                    },
                    buttonText = when {
                        vm.permanentlyDenied -> "Ayarları aç"
                        vm.permissionAsked -> "Yeniden izin iste"
                        else -> "İzin ver"
                    },
                    onClick = {
                        if (vm.permanentlyDenied) {
                            context.startActivity(
                                Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        } else {
                            launcher.launch(CONTACTS_PERMISSION)
                        }
                    }
                )
            } else {
                ContactsList(
                    contacts = contacts,
                    loaded = vm.contactsLoaded,
                    query = query,
                    settings = settings,
                    onCall = { directCall(it.digits) },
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
            onCall = { directCall(c.digits) },
            onDismiss = {
                selectedId = null
                selectedKey = null
            }
        )
    }
}

/** Sağ üstte arama ve üç nokta menüsü; arama açıkken arama kutusu. */
@Composable
private fun TopActionRow(
    searchActive: Boolean,
    query: String,
    searchSp: Int,
    canSearch: Boolean,
    onQueryChange: (String) -> Unit,
    onSearchOpen: () -> Unit,
    onSearchClose: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    var menuOpen by remember { mutableStateOf(false) }

    if (searchActive) {
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focus),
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
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                shape = RoundedCornerShape(16.dp)
            )
            IconButton(onClick = onSearchClose) {
                Icon(Icons.Rounded.Close, contentDescription = "Aramayı temizle ve kapat")
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .padding(end = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onSearchOpen, enabled = canSearch) {
                Icon(Icons.Rounded.Search, contentDescription = "Ara")
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "Diğer seçenekler")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Düzenle", fontSize = 16.sp) },
                        onClick = {
                            menuOpen = false
                            showEditHint(context)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Engelle ve filtrele", fontSize = 16.sp) },
                        onClick = {
                            menuOpen = false
                            openBlockedNumbers(context)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Kişileri yönetin", fontSize = 16.sp) },
                        onClick = {
                            menuOpen = false
                            openContactsApp(context)
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Ayarlar", fontSize = 16.sp) },
                        onClick = {
                            menuOpen = false
                            onOpenSettings()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ContactsList(
    contacts: List<Contact>,
    loaded: Boolean,
    query: String,
    settings: AppSettings,
    onCall: (Contact) -> Unit,
    onSelect: (Contact) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val searching = query.isNotBlank()

    val model = remember(contacts) { buildModel(contacts) }
    val filtered = remember(contacts, query) {
        if (searching) filterContacts(contacts, query) else emptyList()
    }
    val personCount = remember(contacts) { contacts.map { it.id }.distinct().size }

    when {
        !loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        contacts.isEmpty() -> EmptyMessage("Rehberde kayıtlı kişi bulunamadı.")
        searching && filtered.isEmpty() -> EmptyMessage("Sonuç bulunamadı.")
        else -> {
            val entries: List<ListEntry> =
                if (searching) filtered.map { ContactEntry(it, "s_") } else model.entries
            val showStrip = !searching && model.letters.size > 1
            val endPad = if (showStrip) 32.dp else 12.dp

            Box(Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    items(entries, key = { it.key }) { entry ->
                        when (entry) {
                            TitleEntry -> TitleBlock(personCount)
                            ProfileEntry -> ShortcutRow(
                                label = "Profilim",
                                nameSp = settings.nameSp,
                                onClick = { openProfile(context) }
                            ) {
                                Icon(
                                    Icons.Rounded.Person,
                                    contentDescription = null,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            GroupsEntry -> ShortcutRow(
                                label = "Gruplarım",
                                nameSp = settings.nameSp,
                                onClick = { openGroups(context) }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Rounded.Person,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .offset(x = (-7).dp)
                                    )
                                    Icon(
                                        Icons.Rounded.Person,
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .offset(x = 7.dp)
                                    )
                                }
                            }
                            StarHeader -> Icon(
                                Icons.Rounded.Star,
                                contentDescription = "Sık kullanılanlar",
                                tint = Color(0xFFFFC107),
                                modifier = Modifier
                                    .padding(start = 24.dp, top = 16.dp, bottom = 4.dp)
                                    .size(24.dp)
                            )
                            is LetterEntry -> Text(
                                text = entry.letter,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 24.dp, top = 16.dp, bottom = 4.dp)
                            )
                            is ContactEntry -> ContactRow(
                                contact = entry.contact,
                                settings = settings,
                                endPad = endPad,
                                onClick = { onSelect(entry.contact) },
                                onCall = { onCall(entry.contact) }
                            )
                        }
                    }
                }

                if (showStrip) {
                    AlphabetStrip(
                        letters = model.letters,
                        onPick = { letter ->
                            model.letterIndex[letter]?.let { index ->
                                scope.launch { listState.scrollToItem(index) }
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(top = 8.dp, bottom = 88.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TitleBlock(personCount: Int) {
    Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 4.dp, bottom = 16.dp)) {
        Text(
            "Kişiler",
            fontSize = 38.sp,
            lineHeight = 46.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground
        )
        Text(
            "$personCount kişi",
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ShortcutRow(
    label: String,
    nameSp: Int,
    onClick: () -> Unit,
    icon: @Composable () -> Unit
) {
    val vPad = maxOf(10f, nameSp * 0.4f).dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 32.dp, top = vPad, bottom = vPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CircleIcon(size = 48.dp, content = icon)
        Spacer(Modifier.width(16.dp))
        Text(
            text = label,
            fontSize = nameSp.sp,
            lineHeight = (nameSp * 1.4f).sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onBackground
        )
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
    endPad: Dp,
    onClick: () -> Unit,
    onCall: () -> Unit
) {
    val nameSp = settings.nameSp
    val phoneSp = settings.phoneSp
    // Yalnızca satır boşlukları ve avatar yazı boyutuyla ölçeklenir; arama ikonu sabit/standart boyuttadır.
    // Büyük puntolarda ilk satırın üstü kırpılmasın diye dikey boşluk cömert tutulur.
    val vPad = maxOf(12f, nameSp * 0.5f).dp
    val avatarSize = (nameSp * 1.5f).coerceIn(44f, 56f).dp
    val gap = (maxOf(nameSp, phoneSp) * 0.1f).dp

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = endPad, top = vPad, bottom = vPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(name = contact.name, photoUri = contact.photoUri, size = avatarSize)
        Spacer(Modifier.width(16.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            Text(
                text = contact.name,
                fontSize = nameSp.sp,
                lineHeight = (nameSp * 1.4f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(gap))
            Text(
                text = contact.number,
                fontSize = phoneSp.sp,
                lineHeight = (phoneSp * 1.4f).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(
            onClick = onCall,
            modifier = Modifier.size(48.dp)
        ) {
            Icon(
                Icons.Rounded.Call,
                contentDescription = "${contact.name} kişisini ara",
                tint = callGreen(settings.darkTheme),
                modifier = Modifier.size(28.dp)
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Kişi detay alt sayfası
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContactDetailSheet(
    contact: Contact,
    settings: AppSettings,
    onCall: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(
                    name = contact.name,
                    photoUri = contact.photoUri,
                    size = (settings.nameSp * 2f).coerceIn(56f, 72f).dp
                )
                Spacer(Modifier.width(16.dp))
                Text(
                    text = contact.name,
                    fontSize = settings.nameSp.sp,
                    lineHeight = (settings.nameSp * 1.3f).sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height((settings.nameSp * 0.35f).dp))
            Text(
                text = contact.number,
                fontSize = settings.phoneSp.sp,
                lineHeight = (settings.phoneSp * 1.35f).sp,
                color = colors.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            Button(
                onClick = onCall,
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
