package com.example.buyukrehber.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.buyukrehber.BlockResult
import com.example.buyukrehber.DeleteResult
import com.example.buyukrehber.MainViewModel
import com.example.buyukrehber.data.AppSettings
import com.example.buyukrehber.data.CallEntry
import com.example.buyukrehber.data.Contact
import com.example.buyukrehber.data.normalizePhone
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val CALL_LOG_PERMISSION = Manifest.permission.READ_CALL_LOG
private const val CALL_LOG_WRITE_PERMISSION = Manifest.permission.WRITE_CALL_LOG
private val TR = Locale("tr", "TR")

private fun callLogGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, CALL_LOG_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED

private fun callLogWriteGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, CALL_LOG_WRITE_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED

private fun contactsGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED

private fun typeLabel(type: Int): String = when (type) {
    CallLog.Calls.INCOMING_TYPE -> "Gelen"
    CallLog.Calls.OUTGOING_TYPE -> "Giden"
    CallLog.Calls.MISSED_TYPE -> "Cevapsız"
    CallLog.Calls.REJECTED_TYPE -> "Reddedilen"
    CallLog.Calls.VOICEMAIL_TYPE -> "Sesli mesaj"
    CallLog.Calls.BLOCKED_TYPE -> "Engellendi"
    else -> "Arama"
}

private fun isMissed(type: Int): Boolean =
    type == CallLog.Calls.MISSED_TYPE ||
        type == CallLog.Calls.REJECTED_TYPE ||
        type == CallLog.Calls.BLOCKED_TYPE

/** Arama yönü oku: giden ↗, gelen ↙, cevapsız/reddedilen ↘↗. */
private fun directionIcon(type: Int): ImageVector = when {
    type == CallLog.Calls.OUTGOING_TYPE -> AppIcons.CallMade
    isMissed(type) -> AppIcons.CallMissed
    else -> AppIcons.CallReceived
}

/** Liste için kısa tarih: bugün "14:20", dün "Dün 14:20", diğer "3.12.2026". */
private fun shortDate(millis: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val sameYear = now.get(Calendar.YEAR) == then.get(Calendar.YEAR)
    val dayDiff = now.get(Calendar.DAY_OF_YEAR) - then.get(Calendar.DAY_OF_YEAR)
    val time = SimpleDateFormat("HH:mm", TR).format(Date(millis))
    return when {
        sameYear && dayDiff == 0 -> time
        sameYear && dayDiff == 1 -> "Dün $time"
        else -> SimpleDateFormat("d.MM.yyyy", TR).format(Date(millis))
    }
}

/** Ayrıntı için uzun tarih: "3 Aralık 2026 Perşembe, 14:20". */
private fun longDate(millis: Long): String =
    SimpleDateFormat("d MMMM yyyy EEEE, HH:mm", TR).format(Date(millis))

private fun durationText(seconds: Long): String? = when {
    seconds <= 0 -> null
    seconds < 60 -> "$seconds sn"
    seconds < 3600 -> "${seconds / 60} dk ${seconds % 60} sn"
    else -> "${seconds / 3600} sa ${(seconds % 3600) / 60} dk"
}

// ---------------------------------------------------------------------------------------------
// Gruplama: aynı kişi (rehber eşleşmesi / kayıtlı ad) veya aynı normalize numara → tek satır
// ---------------------------------------------------------------------------------------------

private class CallGroup(
    val key: String,
    val title: String,
    val contact: Contact?,
    /** En yeniden en eskiye. */
    val entries: List<CallEntry>
) {
    val latest: CallEntry get() = entries.first()
    /** Başlık bir isimse true (numara değilse). */
    val hasName: Boolean = contact != null || !entries.first().name.isNullOrBlank()
}

/** 0532..., +90532..., 90532... aynı numara sayılsın diye son 10 rakam. */
private fun normalizeNumber(raw: String): String = normalizePhone(raw)

/** Gruptaki farklı (normalize) numaralar, ham yazımlarıyla. */
private fun groupNumbers(group: CallGroup): List<String> =
    group.entries.map { it.number }.filter { normalizeNumber(it).isNotEmpty() }
        .distinctBy { normalizeNumber(it) }

private fun groupCalls(calls: List<CallEntry>, contacts: List<Contact>): List<CallGroup> {
    val contactByNumber = HashMap<String, Contact>()
    contacts.forEach { c ->
        c.phones.forEach { p ->
            val n = normalizeNumber(p.digits)
            if (n.isNotEmpty()) contactByNumber.putIfAbsent(n, c)
        }
    }

    val buckets = LinkedHashMap<String, MutableList<CallEntry>>()
    val titles = HashMap<String, String>()
    val contactOf = HashMap<String, Contact?>()

    // calls zaten en yeniden en eskiye sıralı → her grubun ilk elemanı en son arama.
    for (e in calls) {
        val norm = normalizeNumber(e.digits)
        val contact = if (norm.isNotEmpty()) contactByNumber[norm] else null
        val cachedName = e.name?.trim()?.takeIf { it.isNotEmpty() }
        val key = when {
            contact != null -> "c:${contact.id}"
            cachedName != null -> "n:${cachedName.lowercase(TR)}"
            norm.isNotEmpty() -> "d:$norm"
            else -> "u:unknown"
        }
        buckets.getOrPut(key) { mutableListOf() }.add(e)
        if (key !in titles) {
            titles[key] = contact?.name ?: cachedName ?: e.number.ifBlank { "Bilinmeyen numara" }
            contactOf[key] = contact
        }
    }
    return buckets.map { (k, list) -> CallGroup(k, titles.getValue(k), contactOf[k], list) }
}

// ---------------------------------------------------------------------------------------------
// Aramalar sekmesi
// ---------------------------------------------------------------------------------------------

/** Aramalar sekmesi: kişi/numara başına tek satır geçmiş + tuş takımı (READ_CALL_LOG izni gerekir). */
@Composable
fun CallsScreen(
    vm: MainViewModel,
    settings: AppSettings,
    directCall: (String) -> Unit,
    dialpadOpen: Boolean,
    onDialpadClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity

    var hasPermission by remember { mutableStateOf(callLogGranted(context)) }
    var asked by remember { mutableStateOf(false) }
    var permanent by remember { mutableStateOf(false) }
    var selectedGroupKey by rememberSaveable { mutableStateOf<String?>(null) }
    // Uzun basma menüsü / silme onayı / WRITE_CALL_LOG izni bekleyen silme
    var menuGroupKey by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDeleteKey by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingDeleteKey by rememberSaveable { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { ok ->
        hasPermission = ok
        asked = true
        if (ok) {
            permanent = false
            vm.loadCalls()
        } else {
            permanent = !ActivityCompat.shouldShowRequestPermissionRationale(
                activity, CALL_LOG_PERMISSION
            )
        }
    }

    val groups = remember(vm.calls, vm.contacts) { groupCalls(vm.calls, vm.contacts) }

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    fun performDelete(key: String, hideOnly: Boolean) {
        val g = groups.firstOrNull { it.key == key } ?: return
        menuGroupKey = null
        selectedGroupKey = null
        vm.deleteCalls(g.entries, hideOnly) { result ->
            toast(
                when {
                    result == DeleteResult.SYSTEM -> "Arama kayıtları silindi"
                    hideOnly -> "İzin verilmedi: kayıtlar yalnızca bu uygulamanın listesinden kaldırıldı"
                    else -> "Çağrı kaydı silinemedi: kayıtlar yalnızca bu uygulamanın listesinden kaldırıldı"
                }
            )
        }
    }

    val writeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val key = pendingDeleteKey
        pendingDeleteKey = null
        if (key != null) performDelete(key, hideOnly = !granted)
    }

    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = callLogGranted(context)
                hasPermission = granted
                if (granted) vm.loadCalls()
                vm.loadBlocked()
                // Kişi adları ve tuş takımı filtrelemesi için rehber (izin varsa) yüklenir.
                if (contactsGranted(context) && !vm.contactsLoaded) vm.loadContacts()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(dialpadOpen) {
        if (dialpadOpen && contactsGranted(context) && !vm.contactsLoaded) vm.loadContacts()
    }

    val selectedGroup = remember(groups, selectedGroupKey) {
        selectedGroupKey?.let { k -> groups.firstOrNull { it.key == k } }
    }

    val menuGroup = remember(groups, menuGroupKey) {
        menuGroupKey?.let { k -> groups.firstOrNull { it.key == k } }
    }
    val confirmGroup = remember(groups, confirmDeleteKey) {
        confirmDeleteKey?.let { k -> groups.firstOrNull { it.key == k } }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 16.dp)) {
            Text(
                "Aramalar",
                fontSize = 38.sp,
                lineHeight = 46.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (hasPermission && vm.callsLoaded) {
                Text(
                    "${groups.size} kişi/numara · ${vm.calls.size} arama",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                !hasPermission -> PermissionPrompt(
                    title = "Arama geçmişi izni gerekli",
                    message = when {
                        permanent ->
                            "İzin kapalı. Arama geçmişini görmek için uygulama ayarlarından " +
                                "\"Çağrı kayıtları\" iznini açın."
                        asked ->
                            "Arama geçmişini gösterebilmem için çağrı kaydı iznine ihtiyacım var."
                        else ->
                            "Son aramalarınızı büyük yazıyla göstermek için çağrı kaydı izni verin. " +
                                "Veriler cihazdan dışarı çıkmaz."
                    },
                    buttonText = when {
                        permanent -> "Ayarları aç"
                        asked -> "Yeniden izin iste"
                        else -> "İzin ver"
                    },
                    onClick = {
                        if (permanent) {
                            context.startActivity(
                                Intent(
                                    android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        } else {
                            launcher.launch(CALL_LOG_PERMISSION)
                        }
                    }
                )
                !vm.callsLoaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                groups.isEmpty() -> Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Arama geçmişi boş.",
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Alt boşluk: sağ alttaki tuş takımı düğmesi son satırı kapatmasın.
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    items(groups, key = { it.key }) { group ->
                        CallGroupRow(
                            group = group,
                            settings = settings,
                            blocked = groupNumbers(group).any { vm.isBlocked(it) },
                            onClick = { selectedGroupKey = group.key },
                            onLongClick = { menuGroupKey = group.key },
                            onCall = { directCall(group.latest.digits) }
                        )
                    }
                }
            }
        }
    }

    selectedGroup?.let { g ->
        CallHistorySheet(
            group = g,
            settings = settings,
            onCall = directCall,
            onDismiss = { selectedGroupKey = null }
        )
    }

    menuGroup?.let { g ->
        val numbers = groupNumbers(g)
        val isBlocked = numbers.isNotEmpty() && numbers.any { vm.isBlocked(it) }
        CallActionsSheet(
            group = g,
            numbers = numbers,
            settings = settings,
            isBlocked = isBlocked,
            canAddContact = numbers.isNotEmpty() || g.contact != null,
            onBlockToggle = {
                menuGroupKey = null
                if (isBlocked) {
                    vm.unblockNumbers(numbers) { still ->
                        if (still) {
                            toast("Bu numara sistem engel listesinde; kaldırmak için açılan ekrandan engeli kaldırın")
                            openBlockedNumbers(context)
                        } else {
                            toast("Engel kaldırıldı")
                        }
                    }
                } else {
                    vm.blockNumbers(numbers) { r ->
                        toast(
                            when (r) {
                                BlockResult.SYSTEM -> "Numara engellendi"
                                BlockResult.APP ->
                                    "Sistem engeli kullanılamadı: numara bu uygulamadaki engellenenler listesine eklendi"
                                BlockResult.MIXED ->
                                    "Bazı numaralar sisteme, kalanlar uygulama içi engellenenler listesine eklendi"
                            }
                        )
                    }
                }
            },
            onAddContact = {
                menuGroupKey = null
                val contact = g.contact
                if (contact != null) {
                    editContact(context, contact)
                } else {
                    addContactWithNumber(context, g.latest.number)
                }
            },
            onDelete = {
                menuGroupKey = null
                confirmDeleteKey = g.key
            },
            onDismiss = { menuGroupKey = null }
        )
    }

    confirmGroup?.let { g ->
        AlertDialog(
            onDismissRequest = { confirmDeleteKey = null },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            title = { Text("Arama kayıtları silinsin mi?", fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "${g.title} için ${g.entries.size} arama kaydı silinecek. Bu işlem geri alınamaz.",
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDeleteKey = null
                    if (callLogWriteGranted(context)) {
                        performDelete(g.key, hideOnly = false)
                    } else {
                        pendingDeleteKey = g.key
                        writeLauncher.launch(CALL_LOG_WRITE_PERMISSION)
                    }
                }) {
                    Text("Sil", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteKey = null }) { Text("Vazgeç") }
            }
        )
    }

    if (dialpadOpen) {
        DialpadSheet(
            contacts = vm.contacts,
            settings = settings,
            lastDialed = vm.calls.firstOrNull { it.type == CallLog.Calls.OUTGOING_TYPE }?.number,
            onCall = directCall,
            onDismiss = onDialpadClose
        )
    }
}

/**
 * Ana listede kişi/numara başına tek satır: son arama bilgisi ve toplam arama sayısı.
 * Tek dokunma: geçmiş aramalar; uzun basma: Engelle / Rehbere ekle / Sil menüsü.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CallGroupRow(
    group: CallGroup,
    settings: AppSettings,
    blocked: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onCall: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val haptic = LocalHapticFeedback.current
    val nameSp = settings.nameSp
    val phoneSp = settings.phoneSp
    val vPad = maxOf(12f, nameSp * 0.45f).dp
    val latest = group.latest
    val missed = isMissed(latest.type)
    val count = group.entries.size
    val dateText = remember(latest.date) { shortDate(latest.date) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onLongClickLabel = "Engelle, rehbere ekle veya sil menüsünü aç"
            )
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 12.dp, top = vPad, bottom = vPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            directionIcon(latest.type),
            contentDescription = typeLabel(latest.type),
            tint = if (missed) colors.error else colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            Text(
                text = buildAnnotatedString {
                    append(group.title)
                    if (count > 1) {
                        withStyle(SpanStyle(color = colors.onSurfaceVariant, fontWeight = FontWeight.Normal)) {
                            append(" ($count)")
                        }
                    }
                },
                fontSize = nameSp.sp,
                lineHeight = (nameSp * 1.4f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (missed) colors.error else colors.onBackground
            )
            // İsimli kayıtlarda altında son aranan numara görünür.
            if (group.hasName && latest.number.isNotBlank() && settings.showNumberInList) {
                Text(
                    text = latest.number,
                    fontSize = phoneSp.sp,
                    lineHeight = (phoneSp * 1.4f).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colors.onSurfaceVariant
                )
            }
            Text(
                text = "${typeLabel(latest.type)} · $dateText" + if (blocked) " · Engelli" else "",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = colors.onSurfaceVariant
            )
        }
        if (latest.digits.isNotEmpty() && settings.showCallIcon) {
            IconButton(onClick = onCall, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.Call,
                    contentDescription = "${group.title} kişisini ara",
                    tint = callGreen(settings.darkTheme),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Uzun basma menüsü: Engelle · Rehbere ekle · Sil
// ---------------------------------------------------------------------------------------------

/** Yeni kişi ekleme ekranını numara dolu olarak açar. */
private fun addContactWithNumber(context: Context, number: String) {
    val intent = Intent(android.provider.ContactsContract.Intents.Insert.ACTION).apply {
        type = android.provider.ContactsContract.RawContacts.CONTENT_TYPE
        putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, number)
    }
    try {
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "Rehber uygulaması bulunamadı", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CallActionsSheet(
    group: CallGroup,
    numbers: List<String>,
    settings: AppSettings,
    isBlocked: Boolean,
    canAddContact: Boolean,
    onBlockToggle: () -> Unit,
    onAddContact: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val knownContact = group.contact != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceVariant
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 20.dp)
        ) {
            // Başlık: kişi adı ve numara(lar) kullanıcının seçtiği 16–32 sp boyutundadır.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Avatar(name = group.title, photoUri = group.contact?.photoUri, size = 56.dp)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = group.title,
                    fontSize = settings.nameSp.sp,
                    lineHeight = (settings.nameSp * 1.3f).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    color = colors.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
                if (numbers.isNotEmpty() && (group.hasName || numbers.size > 1)) {
                    Text(
                        text = numbers.joinToString("\n"),
                        fontSize = settings.phoneSp.sp,
                        lineHeight = (settings.phoneSp * 1.35f).sp,
                        textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            HorizontalDivider(color = colors.outlineVariant)

            // Seçenek etiketleri buton gibi standart boyuttadır (ölçeklenmez).
            ActionMenuRow(
                icon = AppIcons.Block,
                label = if (isBlocked) "Engeli kaldır" else "Engelle",
                tint = colors.error,
                enabled = numbers.isNotEmpty(),
                onClick = onBlockToggle
            )
            ActionMenuRow(
                icon = if (knownContact) Icons.Rounded.Edit else AppIcons.PersonAdd,
                label = if (knownContact) "Kişiyi düzenle" else "Rehbere ekle",
                tint = actionIconGreen(settings.darkTheme),
                enabled = canAddContact,
                onClick = onAddContact
            )
            ActionMenuRow(
                icon = AppIcons.Delete,
                label = "Sil (${group.entries.size} arama kaydı)",
                tint = colors.error,
                enabled = true,
                onClick = onDelete
            )
        }
    }
}

@Composable
private fun ActionMenuRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(colors.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (enabled) tint else colors.outline,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(Modifier.width(16.dp))
        Text(
            label,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            color = if (enabled) colors.onSurface else colors.outline,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Kişiye/numaraya ait tüm aramalar (ayrı ayrı satırlar)
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CallHistorySheet(
    group: CallGroup,
    settings: AppSettings,
    onCall: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val distinctNumbers = remember(group) {
        group.entries.map { it.number }.filter { it.isNotBlank() }.distinctBy { normalizeNumber(it) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceVariant
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Avatar(name = group.title, photoUri = group.contact?.photoUri, size = 64.dp)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = group.title,
                    fontSize = settings.nameSp.sp,
                    lineHeight = (settings.nameSp * 1.3f).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    color = colors.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
                if (group.hasName && distinctNumbers.isNotEmpty()) {
                    Text(
                        text = distinctNumbers.joinToString("\n"),
                        fontSize = settings.phoneSp.sp,
                        lineHeight = (settings.phoneSp * 1.35f).sp,
                        textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "${group.entries.size} arama · aramak için bir kayda dokunun",
                    fontSize = 14.sp,
                    color = colors.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
            }
            HorizontalDivider(color = colors.outlineVariant)

            LazyColumn(
                modifier = Modifier.weight(1f, fill = false),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(group.entries, key = { it.id }) { entry ->
                    CallHistoryRow(
                        entry = entry,
                        settings = settings,
                        onCall = { onCall(entry.digits) },
                        onCopy = { copyNumber(context, entry.number) }
                    )
                }
            }
        }
    }
}

@Composable
private fun CallHistoryRow(
    entry: CallEntry,
    settings: AppSettings,
    onCall: () -> Unit,
    onCopy: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val missed = isMissed(entry.type)
    val canCall = entry.digits.isNotEmpty()
    val dateText = remember(entry.date) { longDate(entry.date) }
    val meta = listOfNotNull(typeLabel(entry.type), durationText(entry.duration)).joinToString(" · ")

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = canCall, onClick = onCall)
            .heightIn(min = 64.dp)
            .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            directionIcon(entry.type),
            contentDescription = typeLabel(entry.type),
            tint = if (missed) colors.error else colors.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = dateText,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                color = if (missed) colors.error else colors.onSurface
            )
            Text(
                text = meta,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = colors.onSurfaceVariant
            )
            Text(
                text = entry.number.ifBlank { "Gizli numara" },
                fontSize = settings.phoneSp.sp,
                lineHeight = (settings.phoneSp * 1.35f).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = colors.onSurfaceVariant
            )
        }
        if (canCall) {
            IconButton(onClick = onCopy) {
                Icon(
                    AppIcons.ContentCopy,
                    contentDescription = "Numarayı kopyala",
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = onCall) {
                Icon(
                    Icons.Rounded.Call,
                    contentDescription = "Bu numarayı ara",
                    tint = callGreen(settings.darkTheme),
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}
