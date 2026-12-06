package com.example.buyukrehber.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import com.example.buyukrehber.data.Contact

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

/** Çeviriciyi numara yazılı olarak açar (arama başlatmaz). */
fun dial(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null)))
    } catch (e: ActivityNotFoundException) {
        toast(context, "Çevirici uygulaması bulunamadı")
    }
}

/** CALL_PHONE izni varsa doğrudan arar; sistem engellerse çeviriciye düşer. */
fun placeCall(context: Context, number: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null)))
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
