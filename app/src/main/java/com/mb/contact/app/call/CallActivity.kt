package com.mb.contact.app.call

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.telecom.CallAudioState
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.mb.contact.app.MainActivity
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.SettingsRepository
import com.mb.contact.app.ui.ActiveCallScreen
import com.mb.contact.app.ui.AppTheme
import com.mb.contact.app.ui.IncomingCallScreen
import com.mb.contact.app.ui.QuickReplySheet
import com.mb.contact.app.ui.safeToast
import kotlinx.coroutines.delay

/**
 * Callin.ui çağrı ekranı: kilit ekranının üstünde açılır, ekranı uyandırır.
 * Tüm durum [CallManager.ui]'den gelir; eylemler gerçek Telecom çağrılarına gider.
 */
class CallActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.mb.contact.app.data.PhoneDisplay.init(this)
        try {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } catch (_: Exception) {
        }
        val repo = SettingsRepository(applicationContext)
        setContent {
            val settings by repo.settingsFlow.collectAsState(initial = AppSettings())
            AppTheme(darkTheme = settings.darkTheme) {
                CallRoot(settings = settings, onClose = { finishAndRemoveTask() })
            }
        }
    }

    override fun onDestroy() {
        ProximityController.stop()
        super.onDestroy()
    }
}

/** Hızlı mesaj seçenekleri (referans: "Please text me." / "Can you call back later?" / "I'll call you back."). */
private val QuickReplies = listOf(
    "Lütfen bana mesaj at.",
    "Daha sonra geri arayabilir misin?",
    "Seni geri arayacağım."
)

@Composable
private fun CallRoot(settings: AppSettings, onClose: () -> Unit) {
    val ui = CallManager.ui
    val context = LocalContext.current
    var repliesOpen by rememberSaveable { mutableStateOf(false) }
    val fallbackStart = remember { System.currentTimeMillis() }

    // Mikrofon izni yoksa kayıt düğmesinde istenir; verilirse kayıt hemen başlar.
    val recordPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) CallManager.toggleRecording(context)
        else safeToast(context, "Mikrofon izni verilmedi; görüşme kaydı yapılamaz")
    }

    // Yazmaya başlanınca çağrı reddedilir; panel açık kalsın diye arayan bilgisi burada saklanır.
    var rejected by rememberSaveable { mutableStateOf(false) }
    var replyName by rememberSaveable { mutableStateOf("") }
    var replyNumber by rememberSaveable { mutableStateOf("") }
    var replySubId by rememberSaveable { mutableStateOf<Int?>(null) }
    var pendingMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var rejectedCall by remember { mutableStateOf<android.telecom.Call?>(null) }

    val returnToApp = {
        try {
            context.startActivity(
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            )
        } catch (_: Exception) {
        }
    }
    val closeSheet = {
        repliesOpen = false
        rejected = false
        rejectedCall = null
        pendingMessage = null
    }
    // Reddedilmiş çağrıya SMS: başarılıysa rehbere dönülür, değilse panel ve metin korunur.
    val sendAndReturn = { msg: String ->
        if (DirectSms.send(context, replyNumber, msg, replySubId)) {
            safeToast(context, "Mesaj gönderiliyor")
            closeSheet()
            returnToApp()
        } else {
            safeToast(context, "Mesaj gönderilemedi")
        }
    }
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val msg = pendingMessage
        pendingMessage = null
        if (!granted) safeToast(context, "SMS izni verilmedi; mesaj gönderilemedi")
        else if (msg != null) sendAndReturn(msg)
    }
    // İlk karakterde (veya yazmadan SMS gerektiğinde) çağrıyı bir kez reddet, zili hemen sustur.
    val rejectForReply = {
        if (!rejected) {
            replyName = ui.party.name
            replyNumber = CallManager.ringingNumber()
            replySubId = CallManager.ringingSubscriptionId(context)
            rejectedCall = CallManager.ringingCall()
            rejected = true
            CallRinger.silence()
            CallManager.decline()
        }
    }

    // Arayan kendisi kapattıysa boş panel de kapanır; yeni bir çağrı gelirse panel yolu açar.
    LaunchedEffect(ui.phase) {
        val ringing = CallManager.ringingCall()
        if (!rejected && ui.phase != CallPhase.RINGING) repliesOpen = false
        if (rejected && ringing != null && ringing !== rejectedCall) closeSheet()
    }

    // Çağrı fazı veya ses rotası değiştikçe yakınlık sensörü / WakeLock durumunu güncelle.
    LaunchedEffect(ui.phase, ui.route) {
        ProximityController.update(context, ui.phase, ui.route)
    }

    DisposableEffect(Unit) {
        onDispose {
            ProximityController.stop()
        }
    }

    // Tüm çağrılar bitince ekran kapanır (kısa bir bekleme ile "Görüşme bitti" görünür).
    LaunchedEffect(ui.phase, rejected) {
        if (ui.phase == CallPhase.NONE && !rejected) {
            delay(500L)
            if (CallManager.ui.phase == CallPhase.NONE) onClose()
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        // Yazarak reddedildikten sonra panelin arkası sade siyah kalır.
        if (!rejected) when (ui.phase) {
            CallPhase.NONE -> Unit
            CallPhase.RINGING -> IncomingCallScreen(
                party = ui.party,
                lastCallText = ui.lastCallText.ifBlank { "Kayıt yok" },
                settings = settings,
                onAnswer = { CallManager.answer() },
                onDecline = { CallManager.decline() },
                onMessage = { repliesOpen = true }
            )
            else -> ActiveCallScreen(
                party = ui.party,
                settings = settings,
                startedAt = if (ui.phase == CallPhase.ACTIVE || ui.phase == CallPhase.HOLDING) {
                    if (ui.connectTimeMillis > 0L) ui.connectTimeMillis else fallbackStart
                } else 0L,
                statusLine = when (ui.phase) {
                    CallPhase.DIALING -> "Aranıyor…"
                    CallPhase.SELECT_ACCOUNT -> "Hat seçin"
                    CallPhase.ENDING -> "Görüşme bitti"
                    else -> null
                },
                onHold = ui.phase == CallPhase.HOLDING,
                bluetooth = ui.route == CallAudioState.ROUTE_BLUETOOTH,
                speaker = ui.route == CallAudioState.ROUTE_SPEAKER,
                muted = ui.muted,
                onAddCall = {
                    try {
                        context.startActivity(
                            Intent(context, MainActivity::class.java)
                                .setAction(Intent.ACTION_DIAL)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        )
                    } catch (_: Exception) {
                        safeToast(context, "Tuş takımı açılamadı")
                    }
                },
                onToggleHold = {
                    if (ui.canHold || ui.phase == CallPhase.HOLDING) CallManager.toggleHold()
                    else safeToast(context, "Bu çağrı bekletilemiyor")
                },
                onToggleBluetooth = {
                    if (!CallManager.toggleBluetooth()) safeToast(context, "Bağlı Bluetooth cihazı yok")
                },
                onToggleSpeaker = { CallManager.toggleSpeaker() },
                onToggleMute = { CallManager.toggleMute() },
                onDtmfStart = { CallManager.dtmfStart(it) },
                onDtmfStop = { CallManager.dtmfStop() },
                onHangUp = { CallManager.hangUp() },
                recordVisible = settings.callRecording,
                recordEnabled = ui.phase == CallPhase.ACTIVE || ui.phase == CallPhase.HOLDING || CallRecorder.isRecording,
                recording = CallRecorder.isRecording,
                recordBusy = CallRecorder.busy,
                recordStartedAt = CallRecorder.startedAt,
                onToggleRecord = {
                    if (CallRecorder.isRecording || CallRecorder.hasPermission(context)) {
                        CallManager.toggleRecording(context)
                    } else {
                        try {
                            recordPermission.launch(Manifest.permission.RECORD_AUDIO)
                        } catch (_: Exception) {
                            safeToast(context, "Mikrofon izni istenemedi")
                        }
                    }
                }
            )
        }

        // Telefon kulaktayken (arama çalarken / bağlanırken de; ekran bazı cihazlarda hemen sönmeyebilir)
        // yanlışlıkla dokunmaları yut.
        if (ProximityController.near && ProximityController.isProximityPhase(ui.phase)) {
            Box(
                Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                        }
                    }
                }
            )
        }

        if (ui.phase == CallPhase.SELECT_ACCOUNT) {
            val colors = MaterialTheme.colorScheme
            AlertDialog(
                onDismissRequest = { CallManager.hangUp() },
                containerColor = colors.surfaceContainerLow,
                title = { Text("Hat seçin", fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
                text = {
                    Column {
                        ui.accounts.forEach { a ->
                            TextButton(onClick = { CallManager.selectAccount(a.handle) }) {
                                Text(a.label, fontSize = 16.sp)
                            }
                        }
                        if (ui.accounts.isEmpty()) Text("Kullanılabilir hat bulunamadı.", fontSize = 16.sp)
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { CallManager.hangUp() }) { Text("Vazgeç", fontSize = 16.sp) }
                }
            )
        }

        if (repliesOpen && (rejected || ui.phase == CallPhase.RINGING)) {
            val name = if (rejected) replyName else ui.party.name
            val number = if (rejected) replyNumber else CallManager.ringingNumber()
            val leave = {
                closeSheet()
                returnToApp()
            }
            QuickReplySheet(
                remindLabel = "1 saat sonra hatırlat",
                replies = QuickReplies,
                canWrite = number.isNotBlank(),
                statusText = if (rejected) "Çağrı reddedildi · $name" else null,
                onStartTyping = { rejectForReply() },
                onRemind = {
                    CallReminder.schedule(context, name, number)
                    if (!rejected) CallManager.decline()
                    leave()
                },
                onSend = { msg ->
                    if (!rejected && msg in QuickReplies) {
                        // Hazır mesaj, çağrı hâlâ çalıyorken: sistem reddedip SMS'i kendisi gönderir.
                        CallManager.declineWithMessage(msg)
                        leave()
                    } else if (number.isNotBlank()) {
                        rejectForReply()
                        if (context.checkSelfPermission(Manifest.permission.SEND_SMS) ==
                            PackageManager.PERMISSION_GRANTED
                        ) {
                            sendAndReturn(msg)
                        } else {
                            pendingMessage = msg
                            smsPermission.launch(Manifest.permission.SEND_SMS)
                        }
                    }
                },
                // Yazmadan kapatılırsa çağrı sürer; reddedildiyse rehbere dönülür.
                onDismiss = { if (rejected) leave() else repliesOpen = false }
            )
        }
    }
}
