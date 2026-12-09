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
import android.util.Log
import android.telecom.TelecomManager
import android.telecom.VideoProfile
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

/** Hiçbir koşulda hedeflenmeyecek/tetiklenmeyecek paketler (ACR Phone ve aynı geliştiricinin uygulamaları). */
private val BLOCKED_DIALER_PREFIXES = listOf("com.nll.")

private fun isBlockedPackage(pkg: String?): Boolean =
    pkg != null && BLOCKED_DIALER_PREFIXES.any { pkg.startsWith(it) }

private fun telUri(number: String): Uri = Uri.fromParts("tel", number, null)

/**
 * Sırasıyla denenecek telefon paketleri: önce cihazın sistem (stok) çeviricisi, sonra varsayılan
 * çevirici, sonra bilinen stok paketler ve sistemin arama (Telecom) servisi. Engelli paketler elenir.
 */
private fun dialerCandidates(context: Context): List<String> {
    val telecom = context.getSystemService(TelecomManager::class.java)
    val candidates = LinkedHashSet<String>()
    try {
        telecom?.systemDialerPackage?.let { candidates += it }
    } catch (e: Exception) {
        // bazı ROM'larda erişilemeyebilir
    }
    try {
        telecom?.defaultDialerPackage?.let { candidates += it }
    } catch (e: Exception) {
        // bazı ROM'larda erişilemeyebilir
    }
    candidates += listOf(
        "com.android.dialer",           // AOSP / birçok üretici
        "com.google.android.dialer",    // Google Telefon
        "com.android.contacts",         // ColorOS / OPPO / realme telefon uygulaması
        "com.oplus.dialer",
        "com.coloros.dialer",
        "com.android.server.telecom",   // Sistem arama servisi (ACTION_CALL'ı karşılar)
        "com.android.phone"
    )
    return candidates.filterNot(::isBlockedPackage)
}

/** [base] intent'ini aday paketlere setPackage(...) ile sırayla yönlendirir; ilk başarılıda true döner. */
private fun startWithStockDialer(context: Context, base: Intent): Boolean {
    val pm = context.packageManager
    for (pkg in dialerCandidates(context)) {
        val targeted = Intent(base).setPackage(pkg)
        if (targeted.resolveActivity(pm) == null) continue
        if (startSafely(context, targeted)) return true
    }
    return false
}

/** Genel (paketsiz) intent: yalnızca ACR Phone'a çözülmüyorsa başlatılır. */
private fun startGenericExceptBlocked(context: Context, intent: Intent): Boolean {
    val resolved = intent.resolveActivity(context.packageManager)?.packageName
    if (isBlockedPackage(resolved)) return false
    return startSafely(context, intent)
}

/** Çeviriciyi numara yazılı olarak açar (arama başlatmaz). */
fun dial(context: Context, number: String) {
    val intent = Intent(Intent.ACTION_DIAL, telUri(number))
    if (startWithStockDialer(context, intent)) return
    if (startGenericExceptBlocked(context, intent)) return
    toast(context, "Telefon uygulaması bulunamadı")
}

/**
 * Doğrudan arar:
 * 1) ACTION_CALL → stok çevirici / sistem Telecom paketi (setPackage)
 * 2) TelecomManager.placeCall → hiçbir uygulama seçimi olmadan sistem üzerinden arama
 * 3) Genel ACTION_CALL (ACR Phone'a çözülmüyorsa)
 * 4) Hiçbiri olmazsa ACTION_DIAL yedeği (yine stok çevirici öncelikli)
 */
@SuppressLint("MissingPermission")
fun placeCall(context: Context, number: String) {
    val uri = telUri(number)
    val callIntent = Intent(Intent.ACTION_CALL, uri)

    // Varsayılan telefon uygulaması biz isek: doğrudan Telecom'a ver; çağrı kendi InCallService'imize düşer.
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
        } catch (e: Exception) {
            // yedeklere düş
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
        } catch (e: SecurityException) {
            // izin geri alınmış olabilir → yedeklere düş
        } catch (e: Exception) {
            // ROM kısıtlaması → yedeklere düş
        }
    }

    if (startGenericExceptBlocked(context, callIntent)) return
    dial(context, number)
}

fun sendSms(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")))
    } catch (e: ActivityNotFoundException) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("sms:$number")))
        } catch (e2: ActivityNotFoundException) {
            toast(context, "Mesajlaşma uygulaması bulunamadı")
        }
    }
}

fun sendEmail(context: Context, address: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", address, null)))
    } catch (e: ActivityNotFoundException) {
        toast(context, "E-posta uygulaması bulunamadı")
    }
}

fun openMap(context: Context, address: String) {
    val query = address.replace('\n', ' ').trim()
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(query))))
    } catch (e: ActivityNotFoundException) {
        toast(context, "Harita uygulaması bulunamadı")
    }
}

/** Metni panoya kopyalar ve [message] ile bildirir. */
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
    // Düzenleme ekranı açılamazsa en azından kişi kartını sistem rehberinde aç.
    if (!startSafely(context, intent) && !startSafely(context, Intent(Intent.ACTION_VIEW, uri))) {
        toast(context, "Rehber uygulaması bulunamadı")
    }
}

fun copyNumber(context: Context, number: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("Telefon numarası", number))
    toast(context, "Numara kopyalandı")
}

/**
 * Hem kişi satırındaki telefon ikonu hem de detaydaki "Ara" butonu için ORTAK doğrudan arama davranışı:
 * CALL_PHONE varsa ACTION_CALL ile doğrudan arar; yoksa izin ister;
 * izin reddedilirse veya sistem engellerse ACTION_DIAL yedeğine düşer.
 */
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
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    } catch (e: RuntimeException) {
        false
    }

/** Yeni kişi ekleme ekranı. */
fun addContact(context: Context) {
    com.mb.contact.app.data.PhoneFormatHook.arm()
    if (!startSafely(context, Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI))) {
        toast(context, "Kişi ekleme ekranı açılamadı")
    }
}

/** Sistem rehber uygulamasını açar. */
fun openContactsApp(context: Context) {
    if (!startSafely(context, Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))) {
        toast(context, "Rehber uygulaması bulunamadı")
    }
}

/**
 * Menüdeki "Kişileri yönetin": ara sekmeye uğramadan sistem rehberinin yönetim / ayarlar sayfasını
 * açmayı dener. Adaylar sırayla denenir; hiçbiri açılamazsa (cihaz / ColorOS bu alt sayfayı dışarıya
 * açmıyorsa) sistem Kişiler listesi AÇILMAZ, kısa bir bilgi mesajı gösterilir. Hiçbir adım uygulamayı çökertmez; ayrı bir görev
 * başlatılmadığı için geri tuşu doğrudan bu uygulamaya döndürür.
 */
fun openManageContacts(context: Context) {
    val candidates = listOf(
        // Ortak rehber (AOSP / ColorOS / Xiaomi vb.): kişi ayarları ve yönetim sayfaları.
        Intent().setClassName("com.android.contacts", "com.android.contacts.activities.ContactsPreferenceActivity"),
        Intent().setClassName("com.android.contacts", "com.android.contacts.preference.ContactsPreferenceActivity"),
        Intent().setClassName("com.android.contacts", "com.android.contacts.activities.PeopleSettingsActivity"),
        // Google Kişiler ve Samsung Kişiler ayarları.
        Intent().setClassName("com.google.android.contacts", "com.google.android.apps.contacts.settings.SettingsActivity"),
        Intent().setClassName("com.samsung.android.app.contacts", "com.samsung.android.contacts.settings.ContactsSettingsActivity"),
        // Genel ayarlar eylemi: rehber uygulaması destekliyorsa ayarlar sayfası açılır.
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
    // Genel Kişiler listesine DÜŞÜLMEZ: alt ekran açılamadıysa kullanıcıya net bilgi verilir.
    toast(context, "Cihaz kısıtlaması nedeniyle Kişileri yönetin ekranı doğrudan açılamadı")
}

fun openBlockedNumbers(context: Context) {
    val intent = try {
        (context.getSystemService(Context.TELECOM_SERVICE) as TelecomManager)
            .createManageBlockedNumbersIntent()
    } catch (e: Exception) {
        null
    }
    if (intent == null || !startSafely(context, intent)) {
        toast(context, "Engellenen numaralar ekranı açılamadı")
    }
}

// ---------------------------------------------------------------------------------------------
// Şebeke görüntülü arama (VoLTE / operatör video araması) — WhatsApp veya 3. parti uygulama DEĞİL
// ---------------------------------------------------------------------------------------------

private fun videoExtras(): Bundle = Bundle().apply {
    putInt(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, VideoProfile.STATE_BIDIRECTIONAL)
}

/**
 * Doğrudan şebeke görüntülü araması:
 * 1) ACTION_CALL + EXTRA_START_CALL_WITH_VIDEO_STATE (STATE_BIDIRECTIONAL = 3) → stok çevirici / Telecom
 * 2) TelecomManager.placeCall(uri, videoExtras) → uygulama seçimi olmadan sistem üzerinden
 * 3) Genel ACTION_CALL (ACR Phone'a çözülmüyorsa)
 * 4) ACTION_DIAL + aynı video extra'sı (çevirici numara yazılı açılır)
 * Hiçbiri olmazsa kısa bilgi mesajı gösterilir. Operatör/cihaz VoLTE görüntülü aramayı
 * desteklemiyorsa sistem aramayı sesli olarak başlatabilir; bu, telefonun kendi kararıdır.
 */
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
        } catch (e: SecurityException) {
            // izin geri alınmış olabilir → yedeğe düş
        } catch (e: Exception) {
            // cihaz/operatör kısıtlaması → yedeğe düş
        }
        if (startGenericExceptBlocked(context, callIntent)) return
    }
    dialVideo(context, number)
}

/** Görüntülü arama yedeği: çevirici numara yazılı ve video isteğiyle açılır. */
private fun dialVideo(context: Context, number: String) {
    val intent = Intent(Intent.ACTION_DIAL, telUri(number)).apply {
        putExtra(TelecomManager.EXTRA_START_CALL_WITH_VIDEO_STATE, VideoProfile.STATE_BIDIRECTIONAL)
    }
    if (startWithStockDialer(context, intent)) return
    if (startGenericExceptBlocked(context, intent)) return
    toast(context, "Görüntülü arama başlatılamadı")
}

/** "Görüntülü" kutucuğu için: CALL_PHONE varsa doğrudan şebeke görüntülü araması, yoksa izin ister. */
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
// WhatsApp: mesaj, sesli arama, görüntülü arama
// ---------------------------------------------------------------------------------------------

private fun isInstalled(context: Context, pkg: String): Boolean =
    try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

/** Yüklü WhatsApp paketleri (önce normal WhatsApp, sonra Business). */
private fun installedWhatsApps(context: Context): List<String> =
    listOf(WA_PACKAGE, WA_BUSINESS_PACKAGE).filter { isInstalled(context, it) }

/**
 * wa.me için uluslararası, yalnızca rakam numara. Türkiye yerel biçimleri düzeltilir:
 * "+90 532..." → "90532...", "0532..." → "90532...", "532..." (10 hane) → "90532...", "0090..." → "90...".
 */
fun whatsAppNumber(raw: String): String {
    var d = raw.filter { it.isDigit() }
    if (d.startsWith("00")) d = d.drop(2)
    return when {
        d.length == 11 && d.startsWith("0") -> "90" + d.drop(1)
        d.length == 10 && d.startsWith("5") -> "90$d"
        else -> d
    }
}

/** Seçili numaraya ait WhatsApp satırı: önce son 10 hane eşleşmesi, kişinin tek numarası varsa ilk satır. */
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

/**
 * Sessiz "sekme" tespiti: WhatsApp geçersiz bir satır/bağlantı aldığında kısa süre siyah ekran
 * açıp kapanır ve startActivity yine de "başarılı" döner. Uygulamamız başlatmadan sonra 3 sn içinde
 * (ON_PAUSE sonrası) tekrar öne gelirse bunu başarısızlık sayıp [onBounce]'u çağırırız.
 * Gerçek bir sohbet/arama açıldığında uygulamamız öne dönmediği için hiçbir şey olmaz.
 */
private fun watchBounce(activity: Activity, onBounce: () -> Unit): () -> Unit {
    val owner = activity as? LifecycleOwner ?: return {}
    val startedAt = SystemClock.elapsedRealtime()
    var paused = false
    var finished = false
    lateinit var observer: LifecycleEventObserver
    val main = Handler(Looper.getMainLooper())
    val stop = { finished = true; owner.lifecycle.removeObserver(observer) }
    observer = LifecycleEventObserver { _, event ->
        if (finished) return@LifecycleEventObserver
        when (event) {
            Lifecycle.Event.ON_PAUSE -> paused = true
            Lifecycle.Event.ON_RESUME -> if (paused) {
                stop()
                if (SystemClock.elapsedRealtime() - startedAt < 3000L) onBounce()
            }
            else -> Unit
        }
    }
    owner.lifecycle.addObserver(observer)
    main.postDelayed({ if (!finished) stop() }, 3500L)
    return stop
}

/**
 * Adımları sırayla dener: adım başlatılamazsa ya da WhatsApp hemen geri bounce ederse sonrakine,
 * hepsi biterse [onAllFailed]'e geçer.
 */
private fun runWhatsAppSteps(context: Context, steps: List<() -> Boolean>, idx: Int, onAllFailed: () -> Unit) {
    if (idx >= steps.size) {
        onAllFailed()
        return
    }
    val activity = context.findActivity()
    var stop: () -> Unit = {}
    var bounced = false
    if (activity != null) {
        stop = watchBounce(activity) {
            bounced = true
            Log.w(WA_TAG, "Adım $idx sessizce geri döndü; sonrakine geçiliyor")
            runWhatsAppSteps(context, steps, idx + 1, onAllFailed)
        }
    }
    val started = try { steps[idx]() } catch (e: Exception) { false }
    if (!started && !bounced) {
        stop()
        runWhatsAppSteps(context, steps, idx + 1, onAllFailed)
    }
}

/** Activity'den başlatırken NEW_TASK EKLENMEZ (WhatsApp veri satırı etkinlikleri yeni görevde sessizce kapanabiliyor). */
private fun Intent.withTaskFlags(context: Context): Intent =
    apply { if (context.findActivity() == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

/** wa.me bağlantısı, belirli WhatsApp paketiyle. */
private fun startWaMe(context: Context, pkg: String, clean: String): Boolean {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$clean"))
        .setPackage(pkg).withTaskFlags(context)
    val ok = startSafely(context, intent)
    if (!ok) Log.w(WA_TAG, "wa.me açılamadı: pkg=$pkg")
    return ok
}

/**
 * WhatsApp sohbetini açar. Sıra: numaraya dayalı wa.me (WhatsApp paketiyle) → rehberdeki profil
 * satırı → smsto. Bir adım açılamaz veya WhatsApp hemen geri bounce ederse sonraki denenir;
 * hepsi başarısız olursa [onFailed] / net bir mesaj gösterilir. Dönüş: sohbet denemesi başlatıldı mı.
 */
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
        val ordered = if (chatEntry != null && chatEntry.packageName in apps)
            listOf(chatEntry.packageName) + apps.filter { it != chatEntry.packageName } else apps
        for (pkg in ordered) steps += { startWaMe(context, pkg, clean) }
    }
    if (chatEntry != null && chatEntry.packageName in apps) steps += { startWhatsAppData(context, chatEntry) }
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

private const val WA_TAG = "WhatsAppCall"

/** Son denenen satırın işleyici etkinliği (hata toast'unda tanılama için). */
private var waLastHandler: String = "-"

/** Rehberdeki WhatsApp veri satırını (Data._ID + MIME) WhatsApp'ta açar → doğrudan sohbet/arama. */
private fun startWhatsAppData(context: Context, entry: WhatsAppEntry): Boolean =
    startWhatsAppRow(context, entry.dataId, entry.mimeType, entry.packageName)

/**
 * Bir WhatsApp veri satırını YALNIZCA ilgili WhatsApp paketine yönelik açar. Paketsiz ACTION_VIEW
 * ASLA kullanılmaz: bu MIME tipini başka bir uygulama (ör. sistem rehberi/çeviricisi) karşılayıp
 * şebeke araması başlatabiliyordu.
 */
private fun startWhatsAppRow(
    context: Context,
    dataId: Long,
    mime: String,
    pkg: String,
    newTask: Boolean = false,
    grantRead: Boolean = false
): Boolean {
    val uri = ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, dataId)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mime)
        setPackage(pkg)
        if (newTask || context.findActivity() == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        // Rehber sağlayıcısı satırı okuma izni verilebilir; WhatsApp'ın satırı okuyamama ihtimaline karşı.
        if (grantRead) addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val handler = try {
        intent.resolveActivity(context.packageManager)
    } catch (e: Exception) {
        null
    }
    waLastHandler = handler?.className?.substringAfterLast('.') ?: "yok"
    Log.i(WA_TAG, "satır=$dataId mime=$mime işleyici=${handler?.flattenToShortString()} newTask=$newTask grant=$grantRead")
    if (handler != null && handler.packageName != pkg) {
        Log.w(WA_TAG, "Beklenmeyen işleyici: ${handler.packageName} (beklenen $pkg)")
        return false
    }
    val ok = startSafely(context, intent)
    if (!ok) Log.w(WA_TAG, "ACTION_VIEW başarısız: uri=$uri mime=$mime pkg=$pkg")
    return ok
}

/** WhatsApp'ın bu tür için kullandığı MIME tipleri (normal, Business). */
private fun waMimes(kind: WaKind): List<Pair<String, String>> {
    val name = if (kind == WaKind.VIDEO) "video.call" else "voip.call"
    return listOf(
        "vnd.android.cursor.item/vnd.com.whatsapp.$name" to WA_PACKAGE,
        "vnd.android.cursor.item/vnd.com.whatsapp.w4b.$name" to WA_BUSINESS_PACKAGE
    )
}

/**
 * Önbellek eski/eksik olabilir (WhatsApp satırları sonradan eklenir, numara biçimi farklı olabilir).
 * Bu yüzden numaranın son 9 hanesine göre rehberdeki güncel voip/video satırı canlı sorgulanır.
 * Dönen: (Data._ID, MIME, paket) listesi; normal WhatsApp önce.
 */
private fun queryWhatsAppRows(
    context: Context,
    kind: WaKind,
    number: String,
    installed: List<String>
): List<Triple<Long, String, String>> {
    val tail = whatsAppNumber(number).takeLast(9)
    if (tail.length < 7) return emptyList()
    val result = ArrayList<Triple<Long, String, String>>(2)
    for ((mime, pkg) in waMimes(kind)) {
        if (pkg !in installed) continue
        try {
            context.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(ContactsContract.Data._ID),
                "${ContactsContract.Data.MIMETYPE} = ? AND ${ContactsContract.Data.DATA1} LIKE ?",
                arrayOf(mime, "%$tail@%"),
                null
            )?.use { c ->
                var n = 0
                while (c.moveToNext() && n < 4) {
                    result += Triple(c.getLong(0), mime, pkg)
                    n++
                }
            }
        } catch (e: Exception) {
            Log.w(WA_TAG, "Canlı Data sorgusu başarısız: $mime", e)
        }
    }
    return result
}

/**
 * WhatsApp sesli ([WaKind.VOICE]) veya görüntülü ([WaKind.VIDEO]) arama.
 * Sıra: 1) rehberden canlı sorgulanan güncel arama satırları, 2) yalnızca canlı satır yoksa önbellek,
 * 3) hiçbiri açılmazsa (veya WhatsApp sessizce geri dönerse) sohbet açılır ve kullanıcıya nedeni
 * söylenir. Şebeke (tel:) aramasına asla düşülmez.
 */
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
    val what = if (kind == WaKind.VIDEO) "görüntülü" else "sesli"
    val steps = ArrayList<() -> Boolean>()
    val tried = HashSet<Long>()
    // 1) Önbellekteki eşleşen satır (daha önce çalışan yol), 2) rehberden canlı sorgulanan satırlar.
    val cached = findWhatsAppEntry(entries, kind, number, singlePhone)
    val rows = ArrayList<Triple<Long, String, String>>()
    if (cached != null && cached.packageName in apps) {
        rows += Triple(cached.dataId, cached.mimeType, cached.packageName)
    }
    for (r in queryWhatsAppRows(context, kind, number, apps)) {
        if (rows.none { it.first == r.first }) rows += r
    }
    for ((id, mime, pkg) in rows) {
        if (!tried.add(id)) continue
        // Sıra: v6'da Ahmet'te çalışan yol (NEW_TASK) önce; sonra düz ve izin verilen varyantlar.
        steps += { startWhatsAppRow(context, id, mime, pkg, newTask = true) }
        steps += { startWhatsAppRow(context, id, mime, pkg, newTask = false) }
        steps += { startWhatsAppRow(context, id, mime, pkg, newTask = true, grantRead = true) }
    }
    val rowCount = rows.size
    runWhatsAppSteps(context, steps, 0) {
        Log.w(WA_TAG, "$what arama açılamadı; sohbete düşülüyor (number=$number, satır=$rowCount)")
        Toast.makeText(context, "WhatsApp bu kişi için $what aramayı açmadı (rehber kaydı WhatsApp tarafında geçersiz olabilir); sohbet açılıyor", Toast.LENGTH_LONG).show()
        val chat = findWhatsAppEntry(entries, WaKind.CHAT, number, singlePhone)
        openWhatsAppChat(context, number, chat)
    }
}
