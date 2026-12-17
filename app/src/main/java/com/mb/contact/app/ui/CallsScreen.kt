package com.mb.contact.app.ui

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import android.provider.CallLog
import androidx.activity.ComponentActivity
import com.mb.contact.app.data.foldSearch
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Close
import androidx.compose.foundation.layout.Arrangement
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.mb.contact.app.data.RecentsTarget
import com.mb.contact.app.data.pickMissedEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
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
import com.mb.contact.app.BlockResult
import com.mb.contact.app.DeleteResult
import com.mb.contact.app.MainViewModel
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.CallEntry
import com.mb.contact.app.data.CallGroup
import com.mb.contact.app.data.callDay
import com.mb.contact.app.data.dayTitle
import com.mb.contact.app.data.displayPhone
import com.mb.contact.app.data.normalizePhone
import com.mb.contact.app.data.timeText
import com.mb.contact.app.data.isMissed
import com.mb.contact.app.data.typeLabel

private const val CALL_LOG_PERMISSION = Manifest.permission.READ_CALL_LOG
private const val CALL_LOG_WRITE_PERMISSION = Manifest.permission.WRITE_CALL_LOG

private fun callLogGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, CALL_LOG_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED

private fun callLogWriteGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, CALL_LOG_WRITE_PERMISSION) ==
        PackageManager.PERMISSION_GRANTED

internal fun contactsGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED

/**
 * Arama türü simgesi: giden gri ahize + yeşil ↗, gelen gri ahize + gri ↙, cevapsız kırmızı yatık
 * ahize + kırık ok. Reddedilen ve diğer türler eski simgeleriyle kalır.
 */
@Composable
private fun CallTypeIcon(type: Int, neutral: Color, darkTheme: Boolean, modifier: Modifier) {
    val label = typeLabel(type)
    Box(modifier) {
        val fill = Modifier.fillMaxSize()
        when {
            type == CallLog.Calls.REJECTED_TYPE -> Icon(
                AppIcons.CallRejected, contentDescription = label, tint = MissedRed,
                // Eski ölçüsünde kalır.
                modifier = fill.padding(2.dp)
            )
            type == CallLog.Calls.OUTGOING_TYPE -> {
                Icon(AppIcons.Phone, contentDescription = label, tint = neutral, modifier = fill)
                Icon(AppIcons.LogArrowOut, contentDescription = null, tint = outgoingCallColor(darkTheme), modifier = fill)
            }
            isMissed(type) -> {
                Icon(AppIcons.LogMissedHandset, contentDescription = label, tint = MissedRed, modifier = fill)
                Icon(AppIcons.LogArrowMissed, contentDescription = null, tint = MissedRed, modifier = fill)
            }
            type == CallLog.Calls.INCOMING_TYPE -> {
                Icon(AppIcons.Phone, contentDescription = label, tint = neutral, modifier = fill)
                Icon(AppIcons.LogArrowIn, contentDescription = null, tint = neutral, modifier = fill)
            }
            else -> Icon(
                AppIcons.CallReceived, contentDescription = label, tint = neutral,
                modifier = fill.padding(2.dp)
            )
        }
    }
}

/** Cevapsız arama rengi: koyu temada da açık pembe değil, belirgin kırmızı. */
private val MissedRed = Color(0xFFE5342B)

/** Engellenmiş kayıt: sistem "engellendi" türü veya numarası engelli listesinde. */
private fun isBlockedType(type: Int): Boolean = type == CallLog.Calls.BLOCKED_TYPE

// ---------------------------------------------------------------------------------------------
// Aramalar sekmesi
// ---------------------------------------------------------------------------------------------

/** Son aramalar sekmesi: kişi/numara başına tek satır geçmiş (READ_CALL_LOG izni gerekir). */
@Composable
fun CallsScreen(
    vm: MainViewModel,
    settings: AppSettings,
    directCall: (String) -> Unit,
    /** Cevapsız arama bildirimi: ilgili son cevapsız aramaya kaydır (işlenince [onFocusConsumed] çağrılır). */
    focusTarget: RecentsTarget? = null,
    onFocusConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val listState = rememberLazyListState()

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

    // Gruplar ViewModel'de arka planda hazırlanıp önbelleklenir; burada yalnızca okunur.
    val groups = vm.callGroups
    val blockedSet = vm.blockedNumbers

    fun toast(message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

    fun performDelete(key: String, hideOnly: Boolean) {
        val g = groups.firstOrNull { it.key == key } ?: return
        menuGroupKey = null
        selectedGroupKey = null
        vm.deleteCalls(g.entries, hideOnly) { result ->
            toast(
                when {
                    result == DeleteResult.SYSTEM -> str(R.string.call_history_deleted)
                    hideOnly -> str(R.string.permission_denied_entries_were_removed)
                    else -> str(R.string.couldn_t_delete_the_call)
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
                // Önbellek varsa yeniden okunmaz; değişiklikleri ViewModel'in gözlemcileri yakalar.
                if (granted) vm.ensureCalls()
                vm.loadBlocked()
                // Kişi adları ve tuş takımı filtrelemesi için rehber (izin varsa) yüklenir.
                if (contactsGranted(context)) vm.ensureContacts()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }

    // ---- Arama (isim / numara) ----
    var searchActive by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val keyboard = LocalSoftwareKeyboardController.current
    BackHandler(enabled = searchActive) {
        searchActive = false
        query = ""
    }
    // Arama anahtarları grup listesi değişince bir kez hazırlanır; her tuşta yalnızca süzülür.
    val searchKeys = remember(groups) {
        groups.map { g ->
            val names = buildString {
                append(g.title)
                g.contact?.let { append(' ').append(it.displayName) }
                g.entries.forEach { e -> e.name?.let { append(' ').append(it) } }
            }
            val numbers = buildString {
                g.entries.forEach { e ->
                    append(e.number.filter { it.isDigit() }).append(' ').append(e.normalized).append(' ')
                }
            }
            Triple(g, foldSearch(names), numbers)
        }
    }
    val shownGroups = remember(searchKeys, query, searchActive) {
        val q = query.trim()
        if (!searchActive || q.isEmpty()) {
            groups
        } else {
            val qFolded = foldSearch(q)
            val qDigits = q.filter { it.isDigit() }
            val qTrim = qDigits.trimStart('0')
            searchKeys.filter { (_, nameKey, numKey) ->
                nameKey.contains(qFolded) ||
                    (qDigits.isNotEmpty() && (numKey.contains(qDigits) || (qTrim.isNotEmpty() && numKey.contains(qTrim))))
            }.map { it.first }
        }
    }

    // Gün bazında bölümler: her günün içinde kişi/numara başına tek satır, en yeni üstte.
    // Satırın anahtarı kişinin anahtarıyla aynıdır; dokununca tüm geçmişi açılır.
    val days = remember(shownGroups) {
        shownGroups
            .flatMap { g ->
                g.entries.groupBy { callDay(it.date) }
                    .map { (day, list) -> day to CallGroup(g.key, g.title, g.contact, list) }
            }
            .sortedByDescending { it.second.latest.date }
            .groupBy({ it.first }, { it.second })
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

    // ---- Bildirimden gelen yönlendirme: aramayı süz/aç durumlarını temizle, hedef satıra kaydır ----
    val currentDays by rememberUpdatedState(days)
    val currentCalls by rememberUpdatedState(vm.calls)
    LaunchedEffect(focusTarget) {
        if (focusTarget != null) {
            searchActive = false
            query = ""
            selectedGroupKey = null
            menuGroupKey = null
            confirmDeleteKey = null
        }
    }
    LaunchedEffect(focusTarget, hasPermission, vm.callsLoaded, searchActive, query) {
        val target = focusTarget ?: return@LaunchedEffect
        if (searchActive || query.isNotEmpty()) return@LaunchedEffect // önce süzme temizlensin
        if (!hasPermission) {
            onFocusConsumed()
            return@LaunchedEffect
        }
        if (!vm.callsLoaded) return@LaunchedEffect
        try {
            var entry = pickMissedEntry(currentCalls, target)
            val stale = entry == null ||
                (target.number.isNotBlank() && entry.normalized != normalizePhone(target.number)) ||
                (target.time > 0L && kotlin.math.abs(entry.date - target.time) > 120_000L)
            if (stale) {
                // Sistem çağrı kaydını yazmayı henüz bitirmemiş olabilir: bir kez yeniden oku.
                vm.loadCalls()
                delay(1200)
                entry = pickMissedEntry(currentCalls, target)
            }
            // Satır dizini: her gün için 1 başlık + o günün satırları.
            var index = 0
            var found = -1
            val picked = entry
            if (picked != null) {
                val day = callDay(picked.date)
                loop@ for ((d, rows) in currentDays) {
                    index++ // gün başlığı
                    for (row in rows) {
                        if (d == day && row.entries.any { it.id == picked.id }) {
                            found = index
                            break@loop
                        }
                        index++
                    }
                }
            }
            withTimeoutOrNull(2_000) { snapshotFlow { listState.layoutInfo.totalItemsCount }.first { it > 0 } }
            listState.scrollToItem(if (found >= 0) found else 0)
        } catch (e: CancellationException) {
            throw e // yeni hedef / ekran değişimi: bu işlem iptal, hedef sıfırlanmaz
        } catch (e: Exception) {
            // kaydırma hatası uygulamayı düşürmesin
        }
        onFocusConsumed() // aynı yönlendirme bir daha işlenmesin
    }

    Box(Modifier.fillMaxSize()) {
        // Liste tam ekran; üst ikon şeridi onun üstünde yüzer (liste şeridin altından kayar).
        Box(Modifier.fillMaxSize()) {
            when {
                !hasPermission -> PermissionPrompt(
                    title = str(R.string.call_history_permission_needed),
                    message = when {
                        permanent ->
                            str(R.string.permission_is_off_to_see) +
                                str(R.string.allow_call_logs)
                        asked ->
                            str(R.string.i_need_call_log_permission)
                        else ->
                            str(R.string.allow_call_log_access_to) +
                                str(R.string.your_data_never_leaves_the)
                    },
                    buttonText = when {
                        permanent -> str(R.string.open_settings)
                        asked -> str(R.string.request_permission_again)
                        else -> str(R.string.allow)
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
                        str(R.string.call_history_is_empty),
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                shownGroups.isEmpty() -> Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        str(R.string.no_matching_calls),
                        fontSize = 18.sp,
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                // Alt boşluk: yüzen kapsül alt çubuk son satırı kapatmasın.
                else -> LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        top = topBarInset(),
                        bottom = LocalBottomBarInset.current + 8.dp
                    )
                ) {
                    days.forEach { (day, rows) ->
                        item(key = "day:$day") {
                            Text(
                                dayTitle(day),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)
                            )
                        }
                        items(rows, key = { "$day|${it.key}" }) { group ->
                            CallGroupRow(
                                group = group,
                                settings = settings,
                                blocked = group.normalizedNumbers.any { it in blockedSet },
                                onClick = { selectedGroupKey = group.key },
                                onLongClick = { menuGroupKey = group.key },
                                onCall = { directCall(group.latest.digits) }
                            )
                        }
                    }
                }
            }
        }

        TopScrim(Modifier.align(Alignment.TopCenter).fillMaxWidth()) {
            Column {
            if (searchActive) {
                // Arama açık: simge satırının yerine arama kutusu gelir.
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { focus.requestFocus() }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .heightIn(min = TopBarHeight)
                        .padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactSearchField(
                        value = query,
                        onValueChange = { query = it },
                        textSp = settings.searchSp,
                        placeholder = str(R.string.search_name_or_number),
                        modifier = Modifier.weight(1f),
                        focusRequester = focus,
                        onSearch = { keyboard?.hide() }
                    )
                    IconButton(onClick = {
                        searchActive = false
                        query = ""
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = str(R.string.clear_and_close_search))
                    }
                }
            } else {
                // Başlık ve özet satırı yok: yalnızca sağ üstte arama simgesi (durum çubuğunun altında).
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .heightIn(min = TopBarHeight)
                        .padding(end = 4.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { searchActive = true },
                        enabled = hasPermission && vm.callsLoaded
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = str(R.string.search))
                    }
                }
            }
            }
        }
    }

    selectedGroup?.let { g ->
        CallHistorySheet(
            group = g,
            settings = settings,
            blockedSet = blockedSet,
            onCall = directCall,
            onDismiss = { selectedGroupKey = null }
        )
    }

    menuGroup?.let { g ->
        val numbers = g.actionNumbers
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
                            toast(str(R.string.this_number_is_on_the))
                            openBlockedNumbers(context)
                        } else {
                            toast(str(R.string.number_unblocked))
                        }
                    }
                } else {
                    vm.blockNumbers(numbers) { r ->
                        toast(
                            when (r) {
                                BlockResult.SYSTEM -> str(R.string.number_blocked)
                                BlockResult.APP -> str(R.string.number_blocked_in_this_app)
                                BlockResult.MIXED -> str(R.string.number_blocked)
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
                    ContactEditorState.openNew(g.latest.number)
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
            title = { Text(str(R.string.delete_call_records), fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    str(R.string.call_records_to_delete_for, if (g.hasName) g.title else displayPhone(g.title), g.entries.size),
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
                    Text(str(R.string.delete), color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteKey = null }) { Text(str(R.string.cancel)) }
            }
        )
    }

    // Tuş takımı artık ayrı bir sekme: HomeScreen kapsül çubuktan açar (DialpadScreen).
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
    val vPad = remember(nameSp) { maxOf(12f, nameSp * 0.45f).dp }
    val latest = group.latest
    val missed = group.missed
    // Tarih bölüm başlığında olduğu için satırda yalnızca saat yazar.
    val meta = typeLabel(latest.type) + " · " + timeText(latest.date)
    val subtle = colors.onSurfaceVariant
    // Başlık + "(sayı)" eki yalnızca grup/renk değişince kurulur; kaydırmada yeniden üretilmez.
    val shownTitle = if (group.hasName) group.title else displayPhone(group.title)
    val titleText = remember(group, subtle, shownTitle) {
        buildAnnotatedString {
            append(shownTitle)
            if (group.countText.isNotEmpty()) {
                withStyle(SpanStyle(color = subtle, fontWeight = FontWeight.Normal)) {
                    append(group.countText)
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onLongClickLabel = str(R.string.open_the_block_add_to)
            )
            .heightIn(min = 64.dp)
            .padding(start = 16.dp, end = 12.dp, top = vPad, bottom = vPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (blocked || isBlockedType(latest.type)) {
            Icon(
                AppIcons.CallRejected,
                contentDescription = str(R.string.blocked_2),
                tint = BlockedIconRed,
                modifier = Modifier.size(20.dp)
            )
        } else {
            CallTypeIcon(latest.type, colors.onSurfaceVariant, settings.darkTheme, Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            Text(
                text = titleText,
                fontSize = nameSp.sp,
                lineHeight = (nameSp * 1.4f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (missed) MissedRed else colors.onBackground
            )
            // İsimli kayıtlarda altında son aranan numara görünür.
            if (group.hasName && latest.number.isNotBlank() && settings.showNumberInList) {
                Text(
                    text = displayPhone(latest.number),
                    fontSize = phoneSp.sp,
                    lineHeight = (phoneSp * 1.4f).sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = colors.onSurfaceVariant
                )
            }
            Text(
                text = if (blocked) str(R.string.x_blocked, meta) else meta,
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
                    contentDescription = str(R.string.call_x, group.title),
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
                    text = if (group.hasName) group.title else displayPhone(group.title),
                    fontSize = settings.nameSp.sp,
                    lineHeight = (settings.nameSp * 1.3f).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    color = colors.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
                if (numbers.isNotEmpty() && (group.hasName || numbers.size > 1)) {
                    Text(
                        text = numbers.map { displayPhone(it) }.distinct().joinToString("\n"),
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
                label = if (isBlocked) str(R.string.unblock) else str(R.string.block),
                tint = colors.error,
                enabled = numbers.isNotEmpty(),
                onClick = onBlockToggle
            )
            ActionMenuRow(
                icon = if (knownContact) Icons.Rounded.Edit else AppIcons.PersonAdd,
                label = if (knownContact) str(R.string.edit_contact) else str(R.string.add_to_contacts),
                tint = actionIconGreen(settings.darkTheme),
                enabled = canAddContact,
                onClick = onAddContact
            )
            ActionMenuRow(
                icon = AppIcons.Delete,
                label = str(R.string.delete_call_records_x, group.entries.size),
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
    blockedSet: Set<String>,
    onCall: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val distinctNumbers = group.historyNumbers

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
                    text = if (group.hasName) group.title else displayPhone(group.title),
                    fontSize = settings.nameSp.sp,
                    lineHeight = (settings.nameSp * 1.3f).sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    color = colors.onSurface,
                    modifier = Modifier.fillMaxWidth()
                )
                if (group.hasName && distinctNumbers.isNotEmpty()) {
                    Text(
                        text = distinctNumbers.map { displayPhone(it) }.distinct().joinToString("\n"),
                        fontSize = settings.phoneSp.sp,
                        lineHeight = (settings.phoneSp * 1.35f).sp,
                        textAlign = TextAlign.Center,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    str(R.string.calls_x_tap_an_entry, group.entries.size),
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
                        blocked = isBlockedType(entry.type) ||
                            (entry.normalized.isNotEmpty() && entry.normalized in blockedSet),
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
    blocked: Boolean,
    onCall: () -> Unit,
    onCopy: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val missed = isMissed(entry.type)
    val canCall = entry.digits.isNotEmpty()
    val dateText = entry.longDateText
    val meta = entry.metaText

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = canCall, onClick = onCall)
            .heightIn(min = 64.dp)
            .padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (blocked) {
            Icon(
                AppIcons.CallRejected,
                contentDescription = str(R.string.blocked_2),
                tint = BlockedIconRed,
                modifier = Modifier.size(22.dp)
            )
        } else {
            CallTypeIcon(entry.type, colors.onSurfaceVariant, settings.darkTheme, Modifier.size(26.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = dateText,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Medium,
                color = if (missed) MissedRed else colors.onSurface
            )
            Text(
                text = meta,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = colors.onSurfaceVariant
            )
            Text(
                text = if (entry.number.isBlank()) str(R.string.hidden_number_2) else displayPhone(entry.number),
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
                    contentDescription = str(R.string.copy_number),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
            IconButton(onClick = onCall) {
                Icon(
                    Icons.Rounded.Call,
                    contentDescription = str(R.string.call_this_number),
                    tint = callGreen(settings.darkTheme),
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}
