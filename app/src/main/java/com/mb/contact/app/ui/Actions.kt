package com.mb.contact.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.mb.contact.app.data.Contact
import com.mb.contact.app.data.WA_BUSINESS_PACKAGE
import com.mb.contact.app.data.WA_PACKAGE
import com.mb.contact.app.data.WaKind
import com.mb.contact.app.data.WhatsAppEntry

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

// ---------------------------------------------------------------------------------------------
// Arama: önce stok/sistem telefon uygulaması hedeflenir; ACR Phone (com.nll.*) asla hedeflenmez.
// ---------------------------------------------------------------------------------------------

private val BLOCKED_DIALER_PREFIXES = listOf("com.nll.")

private fun isBlockedPackage(pkg: String?): Boolean =
    pkg != null && BLOCKED_DIALER_PREFIXES.any { pkg.startsWith(it) }

private fun telUri(number: String): Uri = Uri.fromParts("tel", number, null)

private fun dialerCandidates(context: Context): List<String> {
    val telecom = context.getSystemService(TelecomManager::class.java)
    val candidates = LinkedHashSet<String>()
    try {
        telecom?.systemDialerPackage?.let { candidates += it }
    } catch (_: Exception) {
    }
    try {
        telecom?.defaultDialerPackage?.let { candidates += it }
    } catch (_: Exception) {
    }
    candidates += listOf(
        "com.android.dialer",
        "com.google.android.dialer",
        "com.android.contacts",
        "com.oplus.dialer",
        "com.coloros.dialer",
        "com.android.server.telecom",
        "com.android.phone"
    )
    return candidates.filterNot(::isBlockedPackage)
}

private fun startWithStockDialer(context: Context, base: Intent): Boolean {
    val pm = context.packageManager
    for (pkg in dialerCandidates(context)) {
        val targeted = Intent(base).setPackage(pkg)
        if (targeted.resolveActivity(pm) == null) continue
        if (startSafely(context, targeted)) return true
    }
    return false
}

private fun startGenericExceptBlocked(context: Context, intent: Intent): Boolean {
    val resolved = intent.resolveActivity(context.packageManager)?.packageName
    if (isBlockedPackage(resolved)) return false
    return startSafely(context, intent)
}

fun dial(context: Context, number: String) {
    val intent = Intent(Intent.ACTION_DIAL, telUri(number))
    if (startWithStockDialer(context, intent)) return
    if (startGenericExceptBlocked(context, intent)) return
    toast(context, "Telefon uygulaması bulunamadı")
}

@SuppressLint("MissingPermission")
fun placeCall(context: Context, number: String) {
    val uri = telUri(number)
    val callIntent = Intent(Intent.ACTION_CALL, uri)

    if (com.mb.contact.app.call.DialerRole.isDefault(context) &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
        PackageManager.PERMISSION_GRANTED
    ) {
        try {
            val telecom = context.getSystemService(TelecomManager::class.java)
            if (telecom != null) {
                telecom.placeCall(uri, Bundle())
                return
            }
        } catch (_: Exception) {
        }
    }

    if (startWithStockDialer(context, callIntent)) return

    val hasPermission = ContextCompat.checkSelfPermission(
        context, Manifest.permission.CALL_PHONE
    ) == PackageManager.PERMISSION_GRANTED
    if (hasPermission) {
        try {
            context.getSystemService(TelecomManager::class.java)?.let { telecom ->
                telecom.placeCall(uri, Bundle())
                return
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
    }

    if (startGenericExceptBlocked(context, callIntent)) return
    dial(context, number)
}

fun sendSms(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
    } catch (_: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("sms:$number")))
        } catch (_: ActivityNotFoundException) {
            toast(context, "Mesajlaşma uygulaması bulunamadı")
        }
    }
}

fun sendEmail(context: Context, address: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null)))
    } catch (_: ActivityNotFoundException) {
        toast(context, "E-posta uygulaması bulunamadı")
    }
}

fun openMap(context: Context, address: String) {
    val query = address.replace('\n', ' ').trim()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(query))))
    } catch (_: ActivityNotFoundException) {
        toast(context, "Harita uygulaması bulunamadı")
    }
}

fun copyText(context: Context, label: String, text: String, message: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    toast(context, message)
}

fun editContact(context: Context, contact: Contact) {
    com.mb.contact.app.data.PhoneFormatHook.arm()
    val key = contact.lookupKey
    val uri: Uri = (if (!key.isNullOrEmpty()) {
        ContactsContract.Contacts.getLookupUri(contact.id, key)
    } else {
        null
    }) ?: ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id)

    val intent = Intent(Intent.ACTION_EDIT).apply {
        setDataAndType(uri, ContactsContract.Contacts.CONTENT_ITEM_TYPE)
        putExtra("finishActivityOnSaveCompleted", true)
    }
    if (!startSafely(context, intent) && !startSafely(context, Intent(Intent.ACTION_VIEW, uri))) {
        toast(context, "Rehber uygulaması bulunamadı")
    }
}

fun copyNumber(context: Context, number: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Telefon numarası", number))
    toast(context, "Numara kopyalandı")
}

@Composable
fun rememberDirectCall(): (String) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val number = pending
        pending = null
        if (number != null) {
            if (granted) placeCall(context, number) else dial(context, number)
        }
    }

    return remember(context, launcher) {
        { number: String ->
            val hasPermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CALL_PHONE
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                placeCall(context, number)
            } else {
                pending = number
                launcher.launch(Manifest.permission.CALL_PHONE)
            }
        }
    }
}

// ---------------- Üç nokta menüsü / + butonu için sistem intent'leri ----------------

private fun startSafely(context: Context, intent: Intent): Boolean =
    try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: RuntimeException) {
        false
    }

fun addContact(context: Context) {
    com.mb.contact.app.data.PhoneFormatHook.arm()
    if (!startSafely(context, Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI))) {
        toast(context, "Kişi ekleme ekranı açılamadı")
    }
}

fun openContactsApp(context: Context) {
    if (!startSafely(context, Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))) {
        toast(context, "Rehber uygulaması bulunamadı")
    }
}

fun openManageContacts(context: Context) {
    val candidates = listOf(
        Intent().setClassName("com.android.contacts", "com.android.contacts.activities.ContactsPreferenceActivity"),
        Intent().setClassName("com.android.contacts", "com.android.contacts.preference.ContactsPreferenceActivity"),
        Intent().setClassName("com.android.contacts", "com.android.contacts.activities.PeopleSettingsActivity"),
        Intent().setClassName("com.google.android.contacts", "com.google.android.apps.contacts.settings.SettingsActivity"),
        Intent().setClassName("com.samsung.android.app.contacts", "com.samsung.android.contacts.settings.ContactsSettingsActivity"),
        Intent("android.intent.action.APPLICATION_PREFERENCES")
            .addCategory(Intent.CATEGORY_DEFAULT)
            .setPackage("com.android.contacts"),
        Intent("android.intent.action.APPLICATION_PREFERENCES")
            .addCategory(Intent.CATEGORY_DEFAULT)
            .setPackage("com.google.android.contacts")
    )
    for (intent in candidates) {
        if (startSafely(context, intent)) return
    }
    toast(context, "Cihaz kısıtlaması nedeniyle Kişileri yönetin ekranı doğrudan açılamadı")
}

fun openBlockedNumbers(context: Context) {
    val intent = try {
        (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager)
            .createManageBlockedNumbersIntent()
    } catch (_: Exception) {
        null
    }
    if (intent == null || !startSafely(context, intent)) {
        toast(context, "Engellenen numaralar ekranı açılamadı")
    }
}

// ---------------------------------------------------------------------------------------------
// Şebeke görüntülü arama (VoLTE / operatör video araması)
// ---------------------------------------------------------------------------------------------

private fun videoExtras(): Bundle = Bundle().apply {
    putInt(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, VideoProfile.STATE_BIDIRECTIONAL)
}

@SuppressLint("MissingPermission")
fun placeVideoCall(context: Context, number: String) {
    val uri = telUri(number)
    val callIntent = Intent(Intent.ACTION_CALL, uri).apply {
        putExtra(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, VideoProfile.STATE_BIDIRECTIONAL)
    }

    val hasPermission = ContextCompat.checkSelfPermission(
        context, Manifest.permission.CALL_PHONE
    ) == PackageManager.PERMISSION_GRANTED

    if (hasPermission) {
        if (startWithStockDialer(context, callIntent)) return
        try {
            context.getSystemService(TelecomManager::class.java)?.let { telecom ->
                telecom.placeCall(uri, videoExtras())
                return
            }
        } catch (_: SecurityException) {
        } catch (_: Exception) {
        }
        if (startGenericExceptBlocked(context, callIntent)) return
    }
    dialVideo(context, number)
}

private fun dialVideo(context: Context, number: String) {
    val intent = Intent(Intent.ACTION_DIAL, telUri(number)).apply {
        putExtra(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, VideoProfile.STATE_BIDIRECTIONAL)
    }
    if (startWithStockDialer(context, intent)) return
    if (startGenericExceptBlocked(context, intent)) return
    toast(context, "Görüntülü arama başlatılamadı")
}

@Composable
fun rememberDirectVideoCall(): (String) -> Unit {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<String?>(null) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val number = pending
        pending = null
        if (number != null) {
            if (granted) placeVideoCall(context, number) else dialVideo(context, number)
        }
    }

    return remember(context, launcher) {
        { number: String ->
            val hasPermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.CALL_PHONE
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPermission) {
                placeVideoCall(context, number)
            } else {
                pending = number
                launcher.launch(Manifest.permission.CALL_PHONE)
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// WhatsApp: mesaj (WhatsApp'a gider); sesli ve görüntülü arama (kayıt bulunamazsa popup verir)
// ---------------------------------------------------------------------------------------------

private const val WA_TAG = "WhatsAppCall"

private fun isInstalled(context: Context, pkg: String): Boolean =
    try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

private fun installedWhatsApps(context: Context): List<String> =
    listOf(WA_PACKAGE, WA_BUSINESS_PACKAGE).filter { isInstalled(context, it) }

fun whatsAppNumber(raw: String): String {
    var d = raw.filter { it.isDigit() }
    if (d.startsWith("00")) d = d.drop(2)
    return when {
        d.length == 11 && d.startsWith("0") -> "90" + d.drop(1)
        d.length == 10 && d.startsWith("5") -> "90$d"
        else -> d
    }
}

fun findWhatsAppEntry(
    entries: List<WhatsAppEntry>,
    kind: WaKind,
    activeNumber: String,
    singlePhone: Boolean
): WhatsAppEntry? {
    val ofKind = entries.filter { it.kind == kind }
    if (ofKind.isEmpty()) return null
    val tail = whatsAppNumber(activeNumber).takeLast(10)
    return ofKind.firstOrNull { tail.length >= 7 && it.waNumber.takeLast(10) == tail }
        ?: if (singlePhone) ofKind.first() else null
}

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}

private fun watchBounce(activity: Activity, onBounce: () -> Unit): () -> Unit {
    val owner = activity as? LifecycleOwner ?: return {}
    val startedAt = SystemClock.elapsedRealtime()
    var paused = false
    var finished = false
    lateinit var observer: LifecycleEventObserver
    val main = Handler(Looper.getMainLooper())
    val stop = {
        finished = true
        main.removeCallbacksAndMessages(null)
        owner.lifecycle.removeObserver(observer)
    }
    observer = LifecycleEventObserver { _, event ->
        if (finished) return@LifecycleEventObserver
        when (event) {
            Lifecycle.Event.ON_PAUSE -> paused = true
            Lifecycle.Event.ON_RESUME -> if (paused) {
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                stop()
                if (elapsed < 1200L) onBounce()
            }
            else -> Unit
        }
    }
    owner.lifecycle.addObserver(observer)
    main.postDelayed({ if (!finished) stop() }, 2000L)
    return stop
}

private fun runWhatsAppSteps(
    context: Context,
    steps: List<() -> Boolean>,
    idx: Int,
    onAllFailed: () -> Unit
) {
    if (idx >= steps.size) {
        onAllFailed()
        return
    }
    val activity = context.findActivity()
    var stop: () -> Unit = {}
    var handledNext = false

    fun advance() {
        if (handledNext) return
        handledNext = true
        stop()
        runWhatsAppSteps(context, steps, idx + 1, onAllFailed)
    }

    if (activity != null) {
        stop = watchBounce(activity) {
            Log.w(WA_TAG, "Adım $idx sessizce geri döndü; sonrakine geçiliyor")
            advance()
        }
    }

    val started = try {
        steps[idx]()
    } catch (_: Exception) {
        false
    }

    if (!started) {
        advance()
    }
}

private fun Intent.withTaskFlags(context: Context): Intent =
    apply { if (context.findActivity() == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

private fun startWaMe(context: Context, pkg: String, clean: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$clean"))
        .setPackage(pkg).withTaskFlags(context)
    val ok = startSafely(context, intent)
    if (!ok) Log.w(WA_TAG, "wa.me açılamadı: pkg=$pkg")
    return ok
}

fun openWhatsAppChat(context: Context, number: String, chatEntry: WhatsAppEntry? = null): Boolean {
    val apps = installedWhatsApps(context)
    if (apps.isEmpty()) {
        toast(context, "WhatsApp yüklü değil")
        return false
    }
    val clean = whatsAppNumber(number)
    if (clean.isEmpty() && chatEntry == null) {
        toast(context, "Geçerli bir numara yok")
        return false
    }
    val steps = ArrayList<() -> Boolean>()
    if (clean.isNotEmpty()) {
        val entryPkg = chatEntry?.packageName
        val ordered = if (entryPkg != null && entryPkg in apps) {
            listOf(entryPkg) + apps.filter { it != entryPkg }
        } else {
            apps
        }
        for (pkg in ordered) steps += { startWaMe(context, pkg, clean) }
    }
    if (chatEntry != null && chatEntry.packageName in apps) {
        steps += { startWhatsAppData(context, chatEntry) }
    }
    if (clean.isNotEmpty()) {
        for (pkg in apps) steps += {
            startSafely(
                context,
                Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$clean")).setPackage(pkg)
                    .withTaskFlags(context)
            )
        }
    }
    runWhatsAppSteps(context, steps, 0) {
        toast(context, "WhatsApp bu numara için sohbeti açamadı (numara WhatsApp'ta kayıtlı olmayabilir)")
    }
    return true
}

private fun startWhatsAppData(context: Context, entry: WhatsAppEntry): Boolean =
    startWhatsAppRow(context, entry.dataId, entry.mimeType, entry.packageName)

private fun startWhatsAppRow(
    context: Context,
    dataId: Long,
    mime: String,
    pkg: String,
    newTask: Boolean = false,
    grantRead: Boolean = false,
    extraConfigurer: (Intent.() -> Unit)? = null
): Boolean {
    val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        setPackage(pkg)
        if (newTask || context.findActivity() == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (grantRead) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        extraConfigurer?.invoke(this)
    }
    val handler = try {
        intent.resolveActivity(context.packageManager)
    } catch (_: Exception) {
        null
    }
    Log.i(WA_TAG, "satır=$dataId mime=$mime işleyici=${handler?.flattenToShortString()} newTask=$newTask grant=$grantRead")
    if (handler != null && handler.packageName != pkg) {
        Log.w(WA_TAG, "Beklenmeyen işleyici: ${handler.packageName} (beklenen $pkg)")
        return false
    }
    val ok = startSafely(context, intent)
    if (!ok) Log.w(WA_TAG, "ACTION_VIEW başarısız: uri=$uri mime=$mime pkg=$pkg")
    return ok
}

private fun buildExtraCallIntents(
    context: Context,
    kind: WaKind,
    cleanNumber: String,
    entry: WhatsAppEntry?,
    pkg: String
): List<Intent> {
    val isVideo = kind == WaKind.VIDEO
    val jid = entry?.waNumber?.takeIf { it.isNotBlank() }?.let {
        if (it.contains("@")) it else "$it@s.whatsapp.net"
    } ?: if (cleanNumber.isNotBlank()) "$cleanNumber@s.whatsapp.net" else null

    val list = ArrayList<Intent>()

    if (entry != null) {
        val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, entry.dataId)
        list += Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entry.mimeType)
            setPackage(pkg)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("is_video_call", isVideo)
            putExtra("video_call", isVideo)
            putExtra("call_type", if (isVideo) 2 else 1)
            if (jid != null) putExtra("jid", jid)
            if (cleanNumber.isNotBlank()) putExtra("phone", cleanNumber)
        }.withTaskFlags(context)
    }

    if (cleanNumber.isNotBlank()) {
        list += Intent(Intent.ACTION_VIEW, Uri.parse("tel:$cleanNumber")).apply {
            setPackage(pkg)
            putExtra("is_video_call", isVideo)
            putExtra("video_call", isVideo)
            putExtra("call_type", if (isVideo) 2 else 1)
            if (jid != null) putExtra("jid", jid)
        }.withTaskFlags(context)

        list += Intent(Intent.ACTION_VIEW, Uri.parse("whatsapp://call")).apply {
            setPackage(pkg)
            putExtra("jid", jid ?: "$cleanNumber@s.whatsapp.net")
            putExtra("phone", cleanNumber)
            putExtra("is_video_call", isVideo)
            putExtra("video_call", isVideo)
        }.withTaskFlags(context)
    }

    return list.filter { it.resolveActivity(context.packageManager) != null }
}

fun startWhatsAppCall(
    context: Context,
    kind: WaKind,
    number: String,
    entries: List<WhatsAppEntry>,
    singlePhone: Boolean
) {
    val apps = installedWhatsApps(context)
    if (apps.isEmpty()) {
        toast(context, "WhatsApp yüklü değil")
        return
    }

    val entry = findWhatsAppEntry(
        entries = entries,
        kind = kind,
        activeNumber = number,
        singlePhone = singlePhone
    )

    val clean = whatsAppNumber(number)
    val extraIntents = ArrayList<Intent>()
    if (entry != null && entry.packageName in apps) {
        extraIntents += buildExtraCallIntents(context, kind, clean, entry, entry.packageName)
    }
    for (pkg in apps) {
        if (pkg == entry?.packageName) continue
        extraIntents += buildExtraCallIntents(context, kind, clean, entry, pkg)
    }

    val failMsg = if (kind == WaKind.VIDEO) {
        "Görüntülü arama başlatılamadı"
    } else {
        "Sesli arama başlatılamadı"
    }

    val extraSteps: List<() -> Boolean> = extraIntents.map { extraIntent ->
        {
            Log.i(WA_TAG, "Ekstra intent deneniyor: pkg=${extraIntent.`package`} data=${extraIntent.data} extras=${extraIntent.extras?.keySet()}")
            startSafely(context, extraIntent)
        }
    }

    if (entry != null && entry.packageName in apps) {
        val activity = context.findActivity()
        var triggeredExtras = false
        var stopBounce: () -> Unit = {}

        val launchExtras: () -> Unit = {
            if (!triggeredExtras) {
                triggeredExtras = true
                stopBounce()
                if (extraSteps.isNotEmpty()) {
                    runWhatsAppSteps(context, extraSteps, 0) {
                        Log.i(WA_TAG, "Ekstra intentler sonuç vermedi: kind=$kind number=$number")
                        toast(context, failMsg)
                    }
                } else {
                    toast(context, failMsg)
                }
            }
        }

        if (activity != null) {
            stopBounce = watchBounce(activity) {
                Log.w(WA_TAG, "CallContactLandingActivity erken döndü; ekstra intentlere geçiliyor")
                launchExtras()
            }
        }

        val launched = startWhatsAppRow(
            context = context,
            dataId = entry.dataId,
            mime = entry.mimeType,
            pkg = entry.packageName,
            newTask = false,
            grantRead = true
        )
        if (launched) return

        stopBounce()
        if (extraSteps.isNotEmpty()) {
            runWhatsAppSteps(context, extraSteps, 0) {
                Log.i(WA_TAG, "Ekstra intentler sonuç vermedi: kind=$kind number=$number")
                toast(context, failMsg)
            }
            return
        }
    } else if (extraSteps.isNotEmpty()) {
        runWhatsAppSteps(context, extraSteps, 0) {
            Log.i(WA_TAG, "Ekstra intentler sonuç vermedi: kind=$kind number=$number")
            toast(context, failMsg)
        }
        return
    }

    val message = if (kind == WaKind.VIDEO) {
        "Görüntülü arama için WhatsApp uyg. kullanın"
    } else {
        "Sesli arama için WhatsApp uyg. kullanın"
    }
    Log.i(WA_TAG, "Engellendi: kind=$kind number=$number -> $message")
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}