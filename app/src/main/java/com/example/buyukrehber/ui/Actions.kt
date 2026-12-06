package com.example.buyukrehber.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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

/** Çeviriciyi numara yazılı olarak açar (arama başlatmaz). */
fun dial(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    } catch (e: ActivityNotFoundException) {
        toast(context, "Çevirici uygulaması bulunamadı")
    }
}

/** CALL_PHONE izni varsa doğrudan arar; sistem engellerse çeviriciye düşer. */
fun placeCall(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$number")))
    } catch (e: SecurityException) {
        dial(context, number)
    } catch (e: ActivityNotFoundException) {
        dial(context, number)
    }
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
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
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

fun openProfile(context: Context) {
    if (!startSafely(context, Intent(Intent.ACTION_VIEW, ContactsContract.Profile.CONTENT_URI))) {
        toast(context, "Profil ekranı açılamadı")
    }
}

fun openGroups(context: Context) {
    val groups = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(ContactsContract.Groups.CONTENT_URI, ContactsContract.Groups.CONTENT_TYPE)
    }
    if (!startSafely(context, groups)) openContactsApp(context)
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

fun showEditHint(context: Context) {
    toast(context, "Bir kişiye dokunup \"Düzenle\" düğmesini kullanın")
}
