package com.example.buyukrehber.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CallLog
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.buyukrehber.MainViewModel
import com.example.buyukrehber.data.AppSettings
import com.example.buyukrehber.data.CallEntry
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val CALL_LOG_PERMISSION = Manifest.permission.READ_CALL_LOG

private fun callLogGranted(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, CALL_LOG_PERMISSION) ==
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

/** Aramalar sekmesi: son aramaların geçmişi (READ_CALL_LOG izni gerekir). */
@Composable
fun CallsScreen(
    vm: MainViewModel,
    settings: AppSettings,
    directCall: (String) -> Unit
) {
    val context = LocalContext.current
    val activity = context as ComponentActivity

    var hasPermission by remember { mutableStateOf(callLogGranted(context)) }
    var asked by remember { mutableStateOf(false) }
    var permanent by remember { mutableStateOf(false) }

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

    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = callLogGranted(context)
                hasPermission = granted
                if (granted) vm.loadCalls()
            }
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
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
                    "${vm.calls.size} kayıt",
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
                vm.calls.isEmpty() -> Box(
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
                else -> LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                    items(vm.calls, key = { it.id }) { entry ->
                        CallRow(entry, settings, onCall = { directCall(entry.digits) })
                    }
                }
            }
        }
    }
}

@Composable
private fun CallRow(entry: CallEntry, settings: AppSettings, onCall: () -> Unit) {
    val nameSp = settings.nameSp
    val phoneSp = settings.phoneSp
    val vPad = maxOf(12f, nameSp * 0.5f).dp
    val title = entry.name ?: entry.number.ifBlank { "Bilinmeyen numara" }
    val dateText = remember(entry.date) {
        SimpleDateFormat("d MMM, HH:mm", Locale("tr", "TR")).format(Date(entry.date))
    }
    val missed = isMissed(entry.type)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(start = 24.dp, end = 12.dp, top = vPad, bottom = vPad),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        ) {
            Text(
                text = title,
                fontSize = nameSp.sp,
                lineHeight = (nameSp * 1.4f).sp,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = if (missed) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height((maxOf(nameSp, phoneSp) * 0.1f).dp))
            Text(
                text = "${typeLabel(entry.type)} · $dateText",
                fontSize = phoneSp.sp,
                lineHeight = (phoneSp * 1.4f).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (entry.digits.isNotEmpty()) {
            IconButton(onClick = onCall, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Rounded.Call,
                    contentDescription = "$title kişisini ara",
                    tint = callGreen(settings.darkTheme),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }
}
