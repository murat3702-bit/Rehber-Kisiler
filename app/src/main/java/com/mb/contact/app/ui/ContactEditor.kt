package com.mb.contact.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.mb.contact.app.str
import com.mb.contact.app.R
import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.mb.contact.app.MainViewModel
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.Contact
import com.mb.contact.app.data.ContactEditData
import com.mb.contact.app.data.ContactEditing
import com.mb.contact.app.data.ContactPhoto
import com.mb.contact.app.data.ContactRingtone
import com.mb.contact.app.data.EditField
import com.mb.contact.app.data.EditNote
import com.mb.contact.app.data.EditOrg
import com.mb.contact.app.data.EditSaveResult
import com.mb.contact.app.data.PhoneFormatHook
import kotlinx.coroutines.launch
import java.io.File

/**
 * Uygulama içi kişi düzenleme penceresinin durumu. Harici (sistem) Kişiler uygulaması olmadan
 * düzenleme için: [open] çağrılınca kökteki [ContactEditorHost] tam ekran düzenleyiciyi gösterir.
 */
object ContactEditorState {
    var target by mutableStateOf<Contact?>(null)
        private set

    /** Yeni kişi ekleme penceresi açık mı. */
    var creating by mutableStateOf(false)
        private set

    /** Yeni kişide telefon alanına önceden doldurulacak numara. */
    var initialNumber = ""
        private set

    fun openNew(number: String = "") {
        PhoneFormatHook.arm()
        initialNumber = number
        target = null
        creating = true
    }

    fun open(contact: Contact) {
        // Kayıttan sonra numara biçimi otomatik uygulanır (harici düzenlemedeki davranışla aynı).
        PhoneFormatHook.arm()
        creating = false
        target = contact
    }

    fun close() {
        target = null
        creating = false
    }
}

/** Uygulamanın kökünde bir kez çağrılır; [ContactEditorState.open] ile açılan düzenleyiciyi gösterir. */
@Composable
fun ContactEditorHost(vm: MainViewModel, settings: AppSettings) {
    val contact = ContactEditorState.target
    if (contact == null && !ContactEditorState.creating) return
    key(contact?.id) {
        ContactEditorDialog(contact, vm, settings, onClose = { ContactEditorState.close() })
    }
}

@Composable
private fun ContactEditorDialog(
    /** null: yeni kişi. */
    contact: Contact?,
    vm: MainViewModel,
    settings: AppSettings,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    // Form alanları Ayarlar > Yazı boyutları'ndan bağımsızdır: sabit 18 sp.
    val fieldSp = EDITOR_FIELD_SP.sp

    var orig by remember { mutableStateOf<ContactEditData?>(null) }
    var loadFailed by remember { mutableStateOf(false) }
    var given by remember { mutableStateOf("") }
    var family by remember { mutableStateOf("") }
    var prefix by remember { mutableStateOf("") }
    var middle by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    val phones = remember { mutableStateListOf<EditField>() }
    val emails = remember { mutableStateListOf<EditField>() }
    val addresses = remember { mutableStateListOf<EditField>() }
    val websites = remember { mutableStateListOf<EditField>() }
    var birthday by remember { mutableStateOf("") }
    // Şirket / unvan ve not: rehberdeki her satır ayrı bir alan çifti olarak (kendi Data._ID'siyle) tutulur.
    // Hiç satır yoksa tek bir boş yer tutucu gösterilir; doldurulursa yeni satır olarak eklenir.
    val orgs = remember { mutableStateListOf<EditOrg>() }
    val notes = remember { mutableStateListOf<EditNote>() }
    var nextId by remember { mutableLongStateOf(1_000_000L) }
    var saving by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    var origRingtone by remember { mutableStateOf<String?>(null) }
    var ringtone by remember { mutableStateOf<String?>(null) }
    var ringtoneName by remember { mutableStateOf("") }

    LaunchedEffect(ringtone) {
        ringtoneName = ringtone?.let { ContactRingtone.title(context, it) } ?: str(R.string.default_2)
    }

    val ringtonePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ringtone = uri.toString()
            } catch (e: SecurityException) {
                Toast.makeText(context, str(R.string.couldn_t_get_lasting_access), Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(contact?.id) {
        if (contact == null) {
            val blank = ContactEditing.blank().let {
                it.copy(
                    orgs = listOf(EditOrg(PLACEHOLDER_ORG_ID, emptyList(), emptyList(), "", "")),
                    notes = listOf(EditNote(PLACEHOLDER_NOTE_ID, emptyList(), emptyList(), ""))
                )
            }
            orgs.clear(); orgs.addAll(blank.orgs)
            notes.clear(); notes.addAll(blank.notes)
            orig = blank
            val number = ContactEditorState.initialNumber
            if (number.isNotBlank()) {
                phones.clear()
                phones.add(EditField(0L, emptyList(), number, Phone.TYPE_MOBILE, null, isDefault = true))
            }
            return@LaunchedEffect
        }
        origRingtone = ContactRingtone.load(context, contact.id)
        ringtone = origRingtone
        val d = ContactEditing.load(context, contact.id, contact.lookupKey)
        if (d == null) {
            loadFailed = true
            return@LaunchedEffect
        }
        given = d.given
        family = d.family
        prefix = d.prefix
        middle = d.middle
        suffix = d.suffix
        phones.clear(); phones.addAll(d.phones)
        emails.clear(); emails.addAll(d.emails)
        addresses.clear(); addresses.addAll(d.addresses)
        websites.clear(); websites.addAll(d.websites)
        birthday = d.birthday
        val loaded = d.copy(
            orgs = d.orgs.ifEmpty { listOf(EditOrg(PLACEHOLDER_ORG_ID, emptyList(), emptyList(), "", "")) },
            notes = d.notes.ifEmpty { listOf(EditNote(PLACEHOLDER_NOTE_ID, emptyList(), emptyList(), "")) }
        )
        orgs.clear(); orgs.addAll(loaded.orgs)
        notes.clear(); notes.addAll(loaded.notes)
        orig = loaded
    }

    fun edited(): ContactEditData? = orig?.copy(
        given = given, family = family, prefix = prefix, middle = middle, suffix = suffix,
        phones = phones.toList(), emails = emails.toList(),
        addresses = addresses.toList(), websites = websites.toList(), birthday = birthday,
        orgs = orgs.toList(), notes = notes.toList()
    )

    // Yeni kişide fotoğraf, "Kaydet"e kadar bellekte tutulur (önizleme önbellek dosyasından).
    var newPhoto by remember { mutableStateOf<ByteArray?>(null) }
    var newPhotoUri by remember { mutableStateOf<String?>(null) }

    val dirty = orig != null && (edited() != orig || ringtone != origRingtone || newPhoto != null)
    val notEditable = orig != null && orig?.targetRawId == null

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    val focusManager = LocalFocusManager.current

    fun runSave() {
        // Çift basma: ilk kaydetme bitmeden ikincisi başlamaz.
        if (saving) return
        saving = true
        // Klavyede yarım kalan yazım alana işlensin.
        focusManager.clearFocus()
        scope.launch {
            withFrameNanos { }
            val o = orig
            val e = edited()
            if (o == null || e == null) {
                saving = false
                return@launch
            }
            val hasContent = e.given.isNotBlank() || e.family.isNotBlank() ||
                e.prefix.isNotBlank() || e.middle.isNotBlank() || e.suffix.isNotBlank() ||
                e.orgs.any { it.company.isNotBlank() } ||
                e.phones.any { it.value.isNotBlank() } || e.emails.any { it.value.isNotBlank() } ||
                e.addresses.any { it.value.isNotBlank() } || e.websites.any { it.value.isNotBlank() }
            if (!hasContent) {
                toast(str(R.string.enter_a_name_or_number))
                saving = false
                return@launch
            }
            if (e.birthday.isNotBlank() && ContactEditing.birthdayToIso(e.birthday) == null) {
                toast(str(R.string.date_of_birth_must_be))
                saving = false
                return@launch
            }
            val (result, savedId) = if (contact == null) {
                ContactEditing.create(context.applicationContext, e, newPhoto)
            } else {
                ContactEditing.save(context.applicationContext, o, e) to o.contactId
            }
            // Varsayılan numara düzenleyiciden rehbere yazıldı: eski uygulama içi seçim geçersiz.
            // Kayıt sırasında CONTACT_ID değiştiyse (yeniden birleşme) favori yeni kimliğe taşınır.
            if (contact != null) vm.migrateContactId(contact.id, o.contactId)
            if (contact != null && result == EditSaveResult.Saved && ContactEditing.defaultPhoneChanged(o, e)) {
                vm.clearDefaultPhoneOverride(contact.id)
            }
            // Zil sesi kişi satırında tutulur; alanlardan ayrı kaydedilir.
            val ringtoneChanged = ringtone != origRingtone &&
                (result == EditSaveResult.Saved || result == EditSaveResult.NoChange)
            if (ringtoneChanged &&
                (savedId == null || !ContactRingtone.save(context.applicationContext, savedId, ringtone))
            ) {
                vm.reloadContactsAndWait()
                // Diğer alanlar yazıldı; düzenleyici güncel veriyle yeniden açılsın diye kapatılır.
                toast(if (contact == null) str(R.string.contact_saved_but_the_ringtone) else str(R.string.couldn_t_save_the_ringtone))
                onClose()
                return@launch
            }
            if (result == EditSaveResult.Saved || ringtoneChanged) {
                vm.reloadContactsAndWait()
            } else {
                saving = false
            }
            when (result) {
                EditSaveResult.Saved -> {
                    toast(str(R.string.contact_saved))
                    onClose()
                }
                EditSaveResult.NoChange -> {
                    if (ringtoneChanged) toast(str(R.string.contact_saved))
                    onClose()
                }
                EditSaveResult.NoPermission ->
                    toast(str(R.string.no_permission_to_write_contacts))
                EditSaveResult.NotEditable ->
                    toast(str(R.string.this_contact_only_has_a))
                is EditSaveResult.Failed ->
                    toast(str(R.string.couldn_t_save_the_contact) + (result.reason?.let { ": $it" } ?: ""))
            }
        }
    }

    val writePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) runSave() else toast(str(R.string.contacts_write_permission_denied_contact))
    }

    // Fotoğraf, onaylandığı anda kaydedilir (alttaki alanlardan bağımsız).
    val storedPhotoUri by produceState(contact?.photoUri, contact?.id, AvatarCache.version) {
        value = contact?.let { ContactPhoto.fullUri(context, it.id) }
    }
    val photoUri = if (contact == null) newPhotoUri else storedPhotoUri
    var cropSource by remember { mutableStateOf<Uri?>(null) }
    var photoAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var photoMenu by remember { mutableStateOf(false) }

    val photoPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) photoAction?.invoke() else toast(str(R.string.contacts_write_permission_denied_photo))
        photoAction = null
    }

    fun writePhoto(done: String, block: suspend () -> Boolean) {
        val action = {
            saving = true
            scope.launch {
                val ok = block()
                saving = false
                if (ok) {
                    AvatarCache.invalidate()
                    vm.loadContacts()
                }
                toast(if (ok) done else str(R.string.couldn_t_change_the_photo))
            }
            Unit
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            action()
        } else {
            photoAction = action
            photoPermission.launch(Manifest.permission.WRITE_CONTACTS)
        }
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        cropSource = uri
    }

    val onSaveClick: () -> Unit = {
        val canWrite = ContextCompat.checkSelfPermission(
            context, Manifest.permission.WRITE_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (canWrite) {
            runSave()
        } else {
            writePermission.launch(Manifest.permission.WRITE_CONTACTS)
        }
    }

    // Kaydetme sürerken kapatılamaz; kaydedilmemiş değişiklik varsa önce sorulur.
    val requestClose: () -> Unit = {
        if (!saving) {
            if (dirty) {
                confirmDiscard = true
            } else {
                onClose()
            }
        }
    }

    Dialog(
        onDismissRequest = requestClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = colors.background) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = requestClose) {
                        Icon(Icons.Rounded.Close, contentDescription = str(R.string.close), tint = colors.onSurface)
                    }
                    Text(
                        text = if (contact == null) str(R.string.new_contact) else str(R.string.edit_contact),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = onSaveClick,
                        enabled = orig != null && !notEditable && !saving
                    ) {
                        Text(if (saving) str(R.string.saving) else str(R.string.save), fontSize = 16.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                HorizontalDivider(color = colors.outlineVariant)

                when {
                    loadFailed -> EditorMessage(str(R.string.couldn_t_read_the_contact))
                    orig == null -> EditorMessage(str(R.string.loading))
                    else -> Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp)
                            .padding(top = 12.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (notEditable) {
                            Text(
                                str(R.string.this_contact_only_has_a_2),
                                fontSize = 15.sp,
                                color = colors.error
                            )
                        }
                        Column(
                            Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box {
                                Box(
                                    Modifier.clickable(
                                        enabled = !notEditable && !saving,
                                        onClickLabel = str(R.string.change_photo)
                                    ) { photoMenu = true }
                                ) {
                                    Avatar(name = contact?.name ?: given, photoUri = photoUri, size = 96.dp, highRes = true)
                                }
                                DropdownMenu(expanded = photoMenu, onDismissRequest = { photoMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(str(R.string.choose_image), fontSize = 18.sp) },
                                        onClick = {
                                            photoMenu = false
                                            runCatching { photoPicker.launch("image/*") }
                                                .onFailure { toast(str(R.string.couldn_t_open_the_file_2)) }
                                        }
                                    )
                                    if (photoUri != null) {
                                        DropdownMenuItem(
                                            text = { Text(str(R.string.remove_photo), fontSize = 18.sp) },
                                            onClick = {
                                                photoMenu = false
                                                if (contact == null) {
                                                    newPhoto = null
                                                    newPhotoUri = null
                                                } else {
                                                    writePhoto(str(R.string.photo_removed)) {
                                                        ContactPhoto.remove(context.applicationContext, contact.id)
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                        SectionTitle(str(R.string.first_name))
                        // Ek ad alanları yalnızca kayıtta doluysa görünür.
                        if (orig?.prefix?.isNotEmpty() == true) {
                            EditorTextField(prefix, { prefix = it }, str(R.string.prefix), fieldSp, capitalization = KeyboardCapitalization.Words)
                        }
                        EditorTextField(given, { given = it }, str(R.string.first_name), fieldSp, capitalization = KeyboardCapitalization.Words)
                        if (orig?.middle?.isNotEmpty() == true) {
                            EditorTextField(middle, { middle = it }, str(R.string.middle_name), fieldSp, capitalization = KeyboardCapitalization.Words)
                        }
                        EditorTextField(family, { family = it }, str(R.string.last_name), fieldSp, capitalization = KeyboardCapitalization.Words)
                        if (orig?.suffix?.isNotEmpty() == true) {
                            EditorTextField(suffix, { suffix = it }, str(R.string.suffix), fieldSp, capitalization = KeyboardCapitalization.Words)
                        }

                        FieldListEditor(
                            title = str(R.string.phone),
                            addLabel = str(R.string.add_number),
                            fieldLabel = str(R.string.phone_number),
                            fields = phones,
                            types = ContactEditing.phoneTypes,
                            defaultType = Phone.TYPE_MOBILE,
                            keyboardType = KeyboardType.Phone,
                            fieldSp = fieldSp,
                            typeLabelOf = { f ->
                                ContactEditing.phoneTypes.firstOrNull { it.first == f.type }?.second
                                    ?: runCatching {
                                        Phone.getTypeLabel(context.resources, f.type, f.label).toString()
                                    }.getOrDefault(str(R.string.other))
                            },
                            newId = { nextId++ },
                            customTypeCode = Phone.TYPE_CUSTOM,
                            customPickType = Phone.TYPE_OTHER,
                            defaultSelectable = true
                        )
                        FieldListEditor(
                            title = str(R.string.email),
                            addLabel = str(R.string.add_email),
                            fieldLabel = str(R.string.email_address),
                            fields = emails,
                            types = ContactEditing.emailTypes,
                            defaultType = Email.TYPE_HOME,
                            keyboardType = KeyboardType.Email,
                            fieldSp = fieldSp,
                            typeLabelOf = { f ->
                                ContactEditing.emailTypes.firstOrNull { it.first == f.type }?.second
                                    ?: runCatching {
                                        Email.getTypeLabel(context.resources, f.type, f.label).toString()
                                    }.getOrDefault(str(R.string.other))
                            },
                            newId = { nextId++ }
                        )

                        FieldListEditor(
                            title = str(R.string.address),
                            addLabel = str(R.string.add_address),
                            fieldLabel = str(R.string.address),
                            fields = addresses,
                            types = ContactEditing.addressTypes,
                            defaultType = StructuredPostal.TYPE_HOME,
                            keyboardType = KeyboardType.Text,
                            fieldSp = fieldSp,
                            multiline = true,
                            typeLabelOf = { f ->
                                ContactEditing.addressTypes.firstOrNull { it.first == f.type }?.second
                                    ?: runCatching {
                                        StructuredPostal.getTypeLabel(context.resources, f.type, f.label).toString()
                                    }.getOrDefault(str(R.string.other))
                            },
                            newId = { nextId++ }
                        )
                        FieldListEditor(
                            title = str(R.string.website),
                            addLabel = str(R.string.add_website),
                            fieldLabel = str(R.string.website),
                            fields = websites,
                            types = ContactEditing.websiteTypes,
                            defaultType = android.provider.ContactsContract.CommonDataKinds.Website.TYPE_HOMEPAGE,
                            keyboardType = KeyboardType.Uri,
                            fieldSp = fieldSp,
                            typeLabelOf = { f ->
                                ContactEditing.websiteTypes.firstOrNull { it.first == f.type }?.second
                                    ?: f.label?.takeIf { it.isNotBlank() } ?: str(R.string.other)
                            },
                            newId = { nextId++ }
                        )

                        SectionTitle(str(R.string.date_of_birth))
                        EditorTextField(
                            birthday, { birthday = it }, str(R.string.date_of_birth_dd_mm), fieldSp,
                            keyboardType = KeyboardType.Number
                        )

                        SectionTitle(str(R.string.company))
                        // Rehberde birden çok şirket / unvan satırı varsa her biri ayrı çift olarak gösterilir.
                        orgs.forEachIndexed { i, o ->
                            EditorTextField(
                                o.company, { orgs[i] = orgs[i].copy(company = it) }, str(R.string.company), fieldSp,
                                capitalization = KeyboardCapitalization.Words
                            )
                            EditorTextField(
                                o.title, { orgs[i] = orgs[i].copy(title = it) }, str(R.string.job_title), fieldSp,
                                capitalization = KeyboardCapitalization.Words
                            )
                        }

                        SectionTitle(str(R.string.note))
                        notes.forEachIndexed { i, n ->
                            EditorTextField(
                                n.text, { notes[i] = notes[i].copy(text = it) }, str(R.string.note), fieldSp,
                                capitalization = KeyboardCapitalization.Sentences,
                                singleLine = false, minLines = 2
                            )
                        }

                        SectionTitle(str(R.string.custom_ringtone))
                        Text(
                            ringtoneName,
                            fontSize = fieldSp,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        TextButton(
                            enabled = !notEditable && !saving,
                            onClick = {
                                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
                                    .addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("audio/*")
                                    .addFlags(
                                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                                    )
                                runCatching { ringtonePicker.launch(intent) }
                                    .onFailure { toast(str(R.string.couldn_t_open_the_file_2)) }
                            }
                        ) { Text(str(R.string.choose_audio_file), fontSize = 16.sp) }
                        if (ringtone != null) {
                            TextButton(enabled = !saving, onClick = { ringtone = null }) {
                                Text(str(R.string.reset_to_default), fontSize = 16.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    cropSource?.let { source ->
        PhotoCropDialog(
            uri = source,
            onCancel = { cropSource = null },
            onConfirm = { jpeg ->
                cropSource = null
                val raw = orig?.targetRawId
                if (contact == null) {
                    runCatching {
                        val file = File(context.cacheDir, "yeni_kisi_${System.nanoTime()}.jpg")
                        file.writeBytes(jpeg)
                        newPhoto = jpeg
                        newPhotoUri = Uri.fromFile(file).toString()
                    }.onFailure { toast(str(R.string.couldn_t_prepare_the_photo)) }
                } else if (raw != null) {
                    writePhoto(str(R.string.photo_saved)) {
                        ContactPhoto.save(context.applicationContext, raw, jpeg)
                    }
                }
            }
        )
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            containerColor = colors.surfaceContainerLow,
            title = { Text(str(R.string.discard_changes), fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
            text = { Text(str(R.string.unsaved_changes_will_be_lost), fontSize = 16.sp) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDiscard = false
                    onClose()
                }) { Text(str(R.string.discard_and_exit), fontSize = 16.sp) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDiscard = false }) { Text(str(R.string.keep_editing), fontSize = 16.sp) }
            }
        )
    }
}

@Composable
private fun EditorMessage(text: String) {
    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
    )
}

@Composable
private fun EditorTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    keyboardType: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.None,
    singleLine: Boolean = true,
    minLines: Int = 1,
    trailing: (@Composable () -> Unit)? = null
) {
    // Etiket/placeholder de aynı boyutta: kutudaki boş metin bodyLarge ile çizilir, yüzen etiket küçük kalır.
    val typography = MaterialTheme.typography
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        shapes = MaterialTheme.shapes,
        typography = typography.copy(bodyLarge = typography.bodyLarge.copy(fontSize = fontSize))
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = { Text(label) },
            textStyle = LocalTextStyle.current.copy(fontSize = fontSize),
            singleLine = singleLine,
            minLines = minLines,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, capitalization = capitalization),
            trailingIcon = trailing,
            // Tüm form kutuları için ortak hafif kavis (hap değil); odakta çerçeve tema vurgu rengini alır.
            shape = EditorFieldShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                focusedLabelColor = MaterialTheme.colorScheme.primary,
                cursorColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

/** Form alanı metin boyutu (sp); ayarlardaki yazı boyutlarından bağımsız. */
private const val EDITOR_FIELD_SP = 18

/** Yeni kişi / kişi düzenleme giriş kutularının köşe yuvarlaklığı. */
private val EditorFieldShape = RoundedCornerShape(10.dp)

/** Telefon / e-posta listesi: her satırda metin kutusu, tür seçici ve silme; altta "ekle" düğmesi. */
@Composable
private fun FieldListEditor(
    title: String,
    addLabel: String,
    fieldLabel: String,
    fields: SnapshotStateList<EditField>,
    types: List<Pair<Int, String>>,
    defaultType: Int,
    keyboardType: KeyboardType,
    fieldSp: androidx.compose.ui.unit.TextUnit,
    typeLabelOf: (EditField) -> String,
    newId: () -> Long,
    multiline: Boolean = false,
    /** Doluysa: [customPickType] menüden seçilince satır bu türe (TYPE_CUSTOM) geçer ve etiket yazılabilir olur. */
    customTypeCode: Int? = null,
    customPickType: Int? = null,
    /** Doluysa: birden fazla satır varken her satırda "Varsayılan numara" seçimi gösterilir (telefon). */
    defaultSelectable: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    SectionTitle(title)
    fields.forEachIndexed { index, f ->
        key(f.localId) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                EditorTextField(
                    value = f.value,
                    onValueChange = { fields[index] = f.copy(value = it) },
                    label = fieldLabel,
                    fontSize = fieldSp,
                    keyboardType = keyboardType,
                    singleLine = !multiline,
                    minLines = if (multiline) 2 else 1,
                    trailing = {
                        IconButton(onClick = {
                            val removed = fields.removeAt(index)
                            // Varsayılan numara silinirse seçim ilk kalan numaraya geçer.
                            if (defaultSelectable && removed.isDefault && fields.isNotEmpty()) {
                                fields[0] = fields[0].copy(isDefault = true)
                            }
                        }) {
                            Icon(Icons.Rounded.Close, contentDescription = str(R.string.delete), tint = colors.onSurfaceVariant)
                        }
                    }
                )
                var open by remember { mutableStateOf(false) }
                val isCustom = customTypeCode != null && f.type == customTypeCode
                @Composable
                fun TypeMenu(content: @Composable () -> Unit) {
                    Box {
                        content()
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            types.forEach { (t, name) ->
                                DropdownMenuItem(
                                    text = { Text(name, fontSize = 18.sp) },
                                    onClick = {
                                        fields[index] = if (customTypeCode != null && t == customPickType) {
                                            // "Diğer": etiket düzenlenebilir metin kutusuna dönüşür.
                                            f.copy(type = customTypeCode, label = f.label.orEmpty())
                                        } else f.copy(type = t, label = null)
                                        open = false
                                    }
                                )
                            }
                        }
                    }
                }
                if (isCustom) {
                    // Özel etiket (ör. "Büro", "Beşiktaş Şube"): kaydederken TYPE_CUSTOM + LABEL yazılır.
                    EditorTextField(
                        value = f.label.orEmpty(),
                        onValueChange = { fields[index] = f.copy(label = it) },
                        label = str(R.string.label_e_g_office),
                        fontSize = fieldSp,
                        capitalization = KeyboardCapitalization.Words,
                        trailing = {
                            TypeMenu {
                                IconButton(onClick = { open = true }) {
                                    Icon(
                                        Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = str(R.string.change_type_mobile_home_work),
                                        tint = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    )
                } else {
                    TypeMenu {
                        TextButton(onClick = { open = true }) {
                            Text(typeLabelOf(f), fontSize = 16.sp)
                            Spacer(Modifier.width(2.dp))
                            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                    }
                }
                if (defaultSelectable && fields.size > 1) {
                    // Varsayılan numara: Kaydet'te rehbere IS_PRIMARY / IS_SUPER_PRIMARY olarak yazılır.
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectable(
                                selected = f.isDefault,
                                role = Role.RadioButton,
                                onClick = {
                                    fields.indices.forEach { i ->
                                        val cur = fields[i]
                                        if (cur.isDefault != (i == index)) fields[i] = cur.copy(isDefault = i == index)
                                    }
                                }
                            )
                            .padding(start = 4.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = f.isDefault, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(str(R.string.default_number), fontSize = 16.sp, color = colors.onSurface)
                    }
                }
            }
        }
    }
    TextButton(onClick = { fields.add(EditField(newId(), emptyList(), "", defaultType, null)) }) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(addLabel, fontSize = 16.sp)
    }
    Spacer(Modifier.height(2.dp))
}

/** Rehberde şirket / not satırı yokken gösterilen boş alanların geçici kimlikleri (gerçek kimliklerle çakışmaz). */
private const val PLACEHOLDER_ORG_ID = 900_000L
private const val PLACEHOLDER_NOTE_ID = 900_001L
