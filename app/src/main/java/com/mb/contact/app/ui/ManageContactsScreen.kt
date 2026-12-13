package com.mb.contact.app.ui

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mb.contact.app.MainViewModel
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.Contact
import com.mb.contact.app.data.ContactsViewOptions
import com.mb.contact.app.data.DuplicateGroup
import com.mb.contact.app.data.PhoneFormatPreview
import com.mb.contact.app.data.VcfPreview
import com.mb.contact.app.data.applyContactsView
import com.mb.contact.app.data.applyPhoneTemplate
import com.mb.contact.app.data.loadPhoneTemplate
import com.mb.contact.app.data.parsePhoneTemplate
import com.mb.contact.app.data.savePhoneTemplate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// =============================================================================================
// Kişileri Yönetin: görünüm/sıralama, temizlik, .vcf yedekleme, istatistik ve hızlı erişim.
// Gerçek siyah (#000000) zemin üzerinde #121212 kartlar; satırlar en az 64 dp (rahat dokunma).
// =============================================================================================

private const val SUB_MAIN = "main"
private const val SUB_DUPLICATES = "duplicates"
private const val SUB_NO_NUMBER = "no_number"

private fun hasPerm(context: Context, perm: String): Boolean =
    ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED

private fun shortToast(context: Context, text: String) =
    Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageContactsScreen(
    vm: MainViewModel,
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onBack: () -> Unit,
    onOpenBlocked: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var sub by rememberSaveable { mutableStateOf(SUB_MAIN) }

    // Alt görünümden geri: önce ana yönetim ekranına dönülür (AppRoot'taki geri işleyicisinden önceliklidir).
    BackHandler(enabled = sub != SUB_MAIN) { sub = SUB_MAIN }

    LaunchedEffect(Unit) {
        if (hasPerm(context, Manifest.permission.READ_CONTACTS)) vm.ensureContacts()
        vm.loadBlocked()
    }

    // ---- Yazma izni: yalnızca içe aktarma / birleştirme istendiğinde sorulur. ----
    var pendingWrite by remember { mutableStateOf<(() -> Unit)?>(null) }
    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val action = pendingWrite
        pendingWrite = null
        if (ok) action?.invoke()
        else shortToast(context, str(R.string.contacts_write_permission_denied_nothing))
    }
    val withWritePermission: (() -> Unit) -> Unit = { action ->
        if (hasPerm(context, Manifest.permission.WRITE_CONTACTS)) action()
        else {
            pendingWrite = action
            writeLauncher.launch(Manifest.permission.WRITE_CONTACTS)
        }
    }

    // ---- Numaraları biçimlendir ----
    var formatPreview by remember { mutableStateOf<PhoneFormatPreview?>(null) }
    var formatInput by rememberSaveable { mutableStateOf<String?>(null) }

    // ---- .vcf dışa / içe aktarma ----
    var importPreview by remember { mutableStateOf<VcfPreview?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/x-vcard")
    ) { uri: Uri? ->
        if (uri != null) {
            vm.exportContacts(uri) { r ->
                r.onSuccess { shortToast(context, str(R.string.contacts_exported_x, it)) }
                    .onFailure { shortToast(context, str(R.string.export_failed)) }
            }
        }
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            vm.previewImport(uri) { r ->
                r.onSuccess { p ->
                    if (p.entries.isEmpty()) shortToast(context, str(R.string.no_contacts_found_in_the))
                    else importPreview = p
                }.onFailure { shortToast(context, str(R.string.couldn_t_read_the_file)) }
            }
        }
    }

    val title = when (sub) {
        SUB_DUPLICATES -> str(R.string.duplicate_contacts)
        SUB_NO_NUMBER -> str(R.string.contacts_without_numbers)
        else -> str(R.string.manage_contacts)
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = { if (sub != SUB_MAIN) sub = SUB_MAIN else onBack() }) {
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
        Box(
            Modifier
                .padding(innerPadding)
                .fillMaxSize()
        ) {
            when (sub) {
                SUB_DUPLICATES -> DuplicatesView(vm, settings, withWritePermission)
                SUB_NO_NUMBER -> NoNumberView(vm, settings)
                else -> ManageMain(
                    vm = vm,
                    settings = settings,
                    onChange = onChange,
                    onOpenDuplicates = { sub = SUB_DUPLICATES },
                    onOpenNoNumber = { sub = SUB_NO_NUMBER },
                    onExport = {
                        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                        exportLauncher.launch("rehber_$stamp.vcf")
                    },
                    onImport = {
                        importLauncher.launch(
                            arrayOf("text/x-vcard", "text/vcard", "text/directory", "application/octet-stream", "*/*")
                        )
                    },
                    onOpenBlocked = onOpenBlocked,
                    onFormatNumbers = { formatInput = loadPhoneTemplate(context) }
                )
            }
        }
    }

    formatInput?.let { input ->
        val template = parsePhoneTemplate(input)
        AlertDialog(
            onDismissRequest = { formatInput = null },
            title = { Text(str(R.string.number_format)) },
            text = {
                Column {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { formatInput = it },
                        label = { Text(str(R.string.format_you_want)) },
                        singleLine = true,
                        isError = template == null,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (template != null) str(R.string.example_x, applyPhoneTemplate(template, "5341234567"))
                        else str(R.string.invalid_format_e_g_90),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        str(R.string.type_a_sample_number_or) +
                            str(R.string.without_spaces_the_number_is),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = template != null,
                    onClick = {
                        val chosen = template ?: return@TextButton
                        formatInput = null
                        vm.previewPhoneFormat(chosen) { r ->
                            r.onSuccess { p ->
                                if (p.changes.isEmpty()) {
                                    savePhoneTemplate(context, chosen)
                                    shortToast(context, str(R.string.no_numbers_to_change))
                                } else formatPreview = p
                            }.onFailure { e -> shortToast(context, str(R.string.couldn_t_read_numbers_x, e.javaClass.simpleName)) }
                        }
                    }
                ) { Text(str(R.string.preview), fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { formatInput = null }) { Text(str(R.string.cancel)) } }
        )
    }

    formatPreview?.let { p ->
        AlertDialog(
            onDismissRequest = { formatPreview = null },
            title = { Text(str(R.string.format_numbers)) },
            text = {
                Column {
                    Text(
                        str(R.string.phone_numbers_whose_format_will, p.changes.size) +
                            str(R.string.domestic_x_international_x_contacts, p.domesticCount, p.internationalCount, p.contactCount) +
                            str(R.string.domestic_x_international_cc_xxx, p.template) +
                            str(R.string.short_numbers_such_as_112),
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    p.changes.take(3).forEach { ch ->
                        Text(
                            "${ch.old} → ${ch.new}",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (p.changes.size > 3) {
                        Text("…", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    formatPreview = null
                    withWritePermission {
                        vm.runPhoneFormat(p) { r ->
                            r.onSuccess { n ->
                                shortToast(
                                    context,
                                    if (n > 0) str(R.string.numbers_formatted_x, n) else str(R.string.no_number_could_be_formatted)
                                )
                            }.onFailure { shortToast(context, str(R.string.couldn_t_format_the_numbers)) }
                        }
                    }
                }) { Text(str(R.string.apply), fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = { TextButton(onClick = { formatPreview = null }) { Text(str(R.string.cancel)) } }
        )
    }

    importPreview?.let { p ->
        ImportDialog(
            preview = p,
            onDismiss = { importPreview = null },
            onConfirm = { skipExisting ->
                importPreview = null
                withWritePermission {
                    vm.runImport(p, skipExisting) { r ->
                        r.onSuccess { shortToast(context, str(R.string.contacts_added_x, it)) }
                            .onFailure { shortToast(context, str(R.string.import_failed)) }
                    }
                }
            }
        )
    }
}

// ---------------------------------------------------------------------------------------------
// Ana yönetim listesi
// ---------------------------------------------------------------------------------------------

@Composable
private fun ManageMain(
    vm: MainViewModel,
    settings: AppSettings,
    onChange: (AppSettings) -> Unit,
    onOpenDuplicates: () -> Unit,
    onOpenNoNumber: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onOpenBlocked: () -> Unit,
    onFormatNumbers: () -> Unit
) {
    val context = LocalContext.current
    val canRead = hasPerm(context, Manifest.permission.READ_CONTACTS)
    // İstatistikler ham listeden hesaplanır (filtreden bağımsız, gerçek toplamlar).
    val all = vm.allContacts
    val favs = vm.favoriteIds
    val appBlocked = vm.appBlockedNumbers
    val stats = remember(all, favs, appBlocked) { vm.stats() }
    val progress = vm.transferProgress
    val busy = progress != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 32.dp)
    ) {
        if (!canRead) {
            ManageCard {
                Text(
                    str(R.string.contacts_permission_is_off_allow),
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            }
        }

        // ---- Görünüm ve Sıralama ----
        ManageSection(str(R.string.view_and_sorting))
        ManageCard {
            ManageSwitchRow(
                icon = Icons.Rounded.AccountCircle,
                title = str(R.string.show_contact_pictures),
                subtitle = str(R.string.photo_avatar_in_contact_rows),
                checked = settings.showPhoto,
                onCheckedChange = { onChange(settings.copy(showPhoto = it)) }
            )
            ManageDivider()
            ManageSwitchRow(
                icon = Icons.Rounded.Phone,
                title = str(R.string.show_only_contacts_with_phone),
                subtitle = str(R.string.hides_entries_without_a_number),
                checked = settings.onlyWithPhone,
                onCheckedChange = { onChange(settings.copy(onlyWithPhone = it)) }
            )
            ManageDivider()
            ChoiceRow(
                icon = Icons.AutoMirrored.Rounded.List,
                title = str(R.string.sort_order),
                options = listOf(str(R.string.by_first_name), str(R.string.by_last_name)),
                selected = if (settings.sortByLastName) 1 else 0,
                onSelect = { onChange(settings.copy(sortByLastName = it == 1)) }
            )
            ManageDivider()
            ChoiceRow(
                icon = Icons.Rounded.Create,
                title = str(R.string.name_format),
                options = listOf(str(R.string.first_last), str(R.string.last_first)),
                selected = if (settings.lastNameFirst) 1 else 0,
                onSelect = { onChange(settings.copy(lastNameFirst = it == 1)) }
            )
        }

        // ---- Temizlik ve Bakım ----
        ManageSection(str(R.string.cleanup_and_maintenance))
        ManageCard {
            NavRow(
                icon = Icons.Rounded.Build,
                title = str(R.string.check_for_duplicate_contacts),
                subtitle = str(R.string.find_entries_with_the_same),
                enabled = canRead,
                onClick = onOpenDuplicates
            )
            ManageDivider()
            NavRow(
                icon = Icons.Rounded.Phone,
                title = str(R.string.edit_format_numbers),
                subtitle = str(R.string.type_the_format_you_want),
                enabled = canRead && !busy,
                onClick = onFormatNumbers
            )
            ManageDivider()
            NavRow(
                icon = Icons.Rounded.Info,
                title = str(R.string.show_contacts_without_numbers),
                subtitle = if (canRead) str(R.string.contacts_without_a_phone_number, stats.withoutPhone) else str(R.string.contacts_permission_needed),
                enabled = canRead,
                onClick = onOpenNoNumber
            )
        }

        // ---- Yedekleme ve Aktarım ----
        ManageSection(str(R.string.backup_and_transfer))
        ManageCard {
            NavRow(
                icon = Icons.Rounded.Share,
                title = str(R.string.export_contacts_vcf),
                subtitle = str(R.string.save_all_contacts_to_a),
                enabled = canRead && !busy,
                onClick = onExport
            )
            ManageDivider()
            NavRow(
                icon = Icons.Rounded.AddCircle,
                title = str(R.string.import_contacts_vcf),
                subtitle = str(R.string.preview_the_file_s_contacts),
                enabled = !busy,
                onClick = onImport
            )
            if (progress != null) {
                ManageDivider()
                Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                    val (done, total) = progress
                    Text(
                        if (total > 0) "${vm.transferLabel}… $done / $total" else "${vm.transferLabel}…",
                        fontSize = 15.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    if (total > 0) {
                        LinearProgressIndicator(
                            progress = { done.toFloat() / total },
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }

        // ---- Özet ve Hızlı Erişim ----
        ManageSection(str(R.string.summary_and_quick_access))
        ManageCard {
            Column(Modifier.padding(16.dp)) {
                Text(str(R.string.contact_statistics), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(str(R.string.total_contacts), stats.total, Modifier.weight(1f))
                    StatTile(str(R.string.favorites_2), stats.favorites, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(str(R.string.with_a_number), stats.withPhone, Modifier.weight(1f))
                    StatTile(str(R.string.without_a_number), stats.withoutPhone, Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                StatTile(str(R.string.numbers_blocked_in_app), stats.blockedInApp, Modifier.fillMaxWidth())
            }
        }
        Spacer(Modifier.height(12.dp))
        ManageCard {
            NavRow(
                icon = AppIcons.Block,
                iconTint = BlockedIconRed,
                title = str(R.string.blocked_numbers),
                subtitle = str(R.string.blocked_numbers_x_2, vm.blockedNumbers.size),
                onClick = onOpenBlocked
            )
            ManageDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(enabled = canRead && !vm.refreshing) {
                        vm.refreshContacts { shortToast(context, str(R.string.contacts_refreshed)) }
                    }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                    if (vm.refreshing) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(22.dp))
                    } else {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(str(R.string.refresh_contacts), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (vm.refreshing) str(R.string.loading) else str(R.string.reloads_contacts_in_the_background),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tekrarlanan kişiler: önizleme + güvenli birleştirme (veri silinmez)
// ---------------------------------------------------------------------------------------------

@Composable
private fun DuplicatesView(
    vm: MainViewModel,
    settings: AppSettings,
    withWritePermission: (() -> Unit) -> Unit
) {
    val context = LocalContext.current
    val all = vm.allContacts
    val groups by produceState<List<DuplicateGroup>?>(initialValue = null, all) {
        value = vm.findDuplicateGroups()
    }
    var ignored by rememberSaveable { mutableStateOf(listOf<String>()) }
    var confirmGroup by remember { mutableStateOf<DuplicateGroup?>(null) }
    var merging by remember { mutableStateOf(false) }

    val list = groups
    when {
        list == null || merging -> CenterProgress(if (merging) str(R.string.merging) else str(R.string.scanning_entries))
        else -> {
            val visible = list.filter { it.key !in ignored }
            if (visible.isEmpty()) {
                CenterMessage(str(R.string.no_duplicate_contacts_found_nyour))
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "summary") {
                        Text(
                            str(R.string.groups_found_x_merging_deletes, visible.size) +
                                str(R.string.and_can_be_separated_again),
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                    items(visible, key = { it.key }) { g ->
                        DuplicateCard(
                            group = g,
                            settings = settings,
                            onOpen = { editContact(context, it) },
                            onMerge = { confirmGroup = g },
                            onIgnore = { ignored = ignored + g.key }
                        )
                    }
                }
            }
        }
    }

    confirmGroup?.let { g ->
        val numbers = remember(g) {
            val seen = HashSet<String>()
            g.contacts.flatMap { it.phones }.filter { seen.add(it.pureDigits.takeLast(10)) }.map { it.number }
        }
        AlertDialog(
            onDismissRequest = { confirmGroup = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(str(R.string.merge_contacts)) },
            text = {
                Column {
                    Text(str(R.string.result_preview), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(g.contacts.first().displayName, fontSize = 17.sp)
                    if (numbers.isNotEmpty()) {
                        Text(
                            numbers.joinToString("\n"),
                            fontSize = 15.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        str(R.string.entries_to_link_as_one, g.contacts.size) +
                            str(R.string.are_kept_no_entry_is),
                        fontSize = 14.sp,
                        lineHeight = 20.sp
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmGroup = null
                    withWritePermission {
                        merging = true
                        vm.mergeGroup(g.contacts.map { it.id }) { ok ->
                            merging = false
                            if (ok) {
                                ignored = ignored + g.key
                                shortToast(context, str(R.string.contacts_merged))
                            } else {
                                shortToast(context, str(R.string.couldn_t_merge_contacts_weren))
                            }
                        }
                    }
                }) { Text(str(R.string.merge)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmGroup = null }) { Text(str(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun DuplicateCard(
    group: DuplicateGroup,
    settings: AppSettings,
    onOpen: (Contact) -> Unit,
    onMerge: () -> Unit,
    onIgnore: () -> Unit
) {
    ManageCard {
        Column(Modifier.padding(top = 14.dp)) {
            Text(
                group.reason + str(R.string.entries_x, group.contacts.size),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(6.dp))
            group.contacts.forEachIndexed { i, c ->
                if (i > 0) ManageDivider()
                PersonRow(contact = c, settings = settings, onClick = { onOpen(c) })
            }
            ManageDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onIgnore, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(str(R.string.ignore), fontSize = 16.sp)
                }
                TextButton(onClick = onMerge, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(str(R.string.preview_and_merge), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Numarasız kişiler
// ---------------------------------------------------------------------------------------------

@Composable
private fun NoNumberView(vm: MainViewModel, settings: AppSettings) {
    val context = LocalContext.current
    val all = vm.allContacts
    val lastFirst = settings.lastNameFirst
    val byLast = settings.sortByLastName
    val list by produceState<List<Contact>?>(initialValue = null, all, lastFirst, byLast) {
        value = withContext(Dispatchers.Default) {
            applyContactsView(
                all.filter { !it.hasPhone },
                ContactsViewOptions(onlyWithPhone = false, sortByLastName = byLast, lastNameFirst = lastFirst)
            )
        }
    }
    val l = list
    when {
        l == null -> CenterProgress(str(R.string.loading))
        l.isEmpty() -> CenterMessage(str(R.string.every_contact_has_a_phone))
        else -> LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)
        ) {
            item(key = "info") {
                Text(
                    str(R.string.contacts_without_a_phone_number_2, l.size) +
                        str(R.string.or_delete_them_in_the),
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            }
            items(l, key = { it.key }) { c ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                ) {
                    PersonRow(contact = c, settings = settings, onClick = { editContact(context, c) })
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// İçe aktarma önizleme diyaloğu
// ---------------------------------------------------------------------------------------------

@Composable
private fun ImportDialog(
    preview: VcfPreview,
    onDismiss: () -> Unit,
    onConfirm: (skipExisting: Boolean) -> Unit
) {
    var skip by rememberSaveable { mutableStateOf(true) }
    val existing = preview.existingIndexes.size
    val toAdd = if (skip) preview.newCount else preview.entries.size
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = { Text(str(R.string.import_contacts)) },
        text = {
            Column {
                Text(str(R.string.contacts_found_in_the_file, preview.entries.size), fontSize = 16.sp)
                if (existing > 0) {
                    Text(
                        str(R.string.already_in_your_contacts_same, existing),
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .toggleable(value = skip, onValueChange = { skip = it }, role = Role.Checkbox),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = skip, onCheckedChange = null)
                        Spacer(Modifier.width(8.dp))
                        Text(str(R.string.skip_existing_contacts), fontSize = 15.sp)
                    }
                }
                Spacer(Modifier.height(8.dp))
                val names = preview.entries.take(5).joinToString(", ") { it.displayName }
                Text(
                    str(R.string.example_x, names) + if (preview.entries.size > 5) "…" else "",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    str(R.string.your_existing_contacts_won_t),
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(skip) }, enabled = toAdd > 0) { Text(str(R.string.add_contacts_x, toAdd)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(str(R.string.cancel)) } }
    )
}

// ---------------------------------------------------------------------------------------------
// Ortak parçalar
// ---------------------------------------------------------------------------------------------

@Composable
internal fun ManageCard(content: @Composable () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
internal fun ManageSection(text: String) {
    Text(
        text,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 8.dp)
    )
}

@Composable
internal fun ManageDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

@Composable
private fun RowIcon(icon: ImageVector, tint: Color = MaterialTheme.colorScheme.primary) {
    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(26.dp))
}

@Composable
private fun ManageSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, onValueChange = onCheckedChange, role = Role.Switch)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon)
        Spacer(Modifier.width(16.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp)
            Text(subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    val alpha = if (enabled) 1f else 0.4f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(enabled = enabled, onClick = onClick, role = Role.Button)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RowIcon(icon, iconTint.copy(alpha = alpha))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 22.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
            )
            Text(
                subtitle,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
            )
        }
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha)
        )
    }
}

/** Başlık + yan yana iki büyük seçim düğmesi (segment). */
@Composable
private fun ChoiceRow(
    icon: ImageVector,
    title: String,
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RowIcon(icon)
            Spacer(Modifier.width(16.dp))
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.Medium)
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, label ->
                val isSel = i == selected
                Surface(
                    color = if (isSel) colors.primary else colors.surfaceContainerHighest,
                    contentColor = if (isSel) colors.onPrimary else colors.onSurface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .selectable(selected = isSel, onClick = { onSelect(i) }, role = Role.RadioButton)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 12.dp)) {
                        Text(
                            label,
                            fontSize = 16.sp,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: Int, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Text(value.toString(), fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Yönetim alt ekranlarındaki sade kişi satırı (ad + numaralar). */
@Composable
private fun PersonRow(contact: Contact, settings: AppSettings, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (settings.showPhoto) {
            Avatar(name = contact.displayName, photoUri = contact.photoUri, size = 44.dp)
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                contact.name,
                fontSize = settings.nameSp.sp,
                lineHeight = (settings.nameSp * 1.3f).sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                if (contact.hasPhone) contact.phoneNumbers.joinToString(" · ") else str(R.string.no_phone_number),
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            Icons.Rounded.Create,
            contentDescription = str(R.string.edit),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun CenterProgress(text: String) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(12.dp))
        Text(text, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun CenterMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
