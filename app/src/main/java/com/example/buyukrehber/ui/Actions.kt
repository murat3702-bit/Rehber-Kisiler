package com.example.buyukrehber.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.telecom.TelecomManager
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
import com.example.buyukrehber.data.Contact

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
    }

/** Yeni kişi ekleme ekranı. */
fun addContact(context: Context) {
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
