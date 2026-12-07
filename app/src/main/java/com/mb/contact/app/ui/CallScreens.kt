package com.mb.contact.app.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.CallEntry
import com.mb.contact.app.data.normalizePhone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Çağrı arayüzü (gelen arama + aktif konuşma). Uygulamanın içinde tam ekran görünümlerdir;
 * ayrı bir APK değildir. İsim / numara boyutları Ayarlar'daki kurallara (14–24 / 12–22 sp) bağlıdır.
 * Çağrı ekranları her zaman koyu (OLED siyahına dayalı) çizilir.
 */
@Immutable
data class CallParty(
    val name: String,
    val number: String,
    val photoUri: String? = null
)

private val DeclineRed = Color(0xFFE5342B)
private val AccentGreen = Color(0xFF4ADE80)

/** Arama ekranlarındaki kişi resmi boyutu (gelen arama ve konuşma ekranı aynı). */
private val CallAvatarSize = 112.dp

// Gelen arama düğmeleri: dolu renkli daire + beyaz ahize + ince yarı saydam gri halka.
private val IncomingAnswerGreen = Color(0xFF4FA96A)
private val IncomingDeclineRed = Color(0xFFCB4B3E)
private val IncomingButtonRing = Color(0x99A0A0A8)

/** Hata durumunda uygulamayı düşürmeyen güvenli çalıştırıcı. */
internal inline fun safely(block: () -> Unit) {
    try {
        block()
    } catch (e: Exception) {
        // Çağrı arayüzü eylemleri hiçbir koşulda çökmeye yol açmamalı.
    }
}

internal fun safeToast(context: Context, message: String) {
    safely { Toast.makeText(context, message, Toast.LENGTH_SHORT).show() }
}

/** "Bugün" / "Dün" / "3 gün önce" / tarih metni. */
fun relativeDayLabel(date: Long): String {
    return try {
        fun dayStart(t: Long): Long = Calendar.getInstance().run {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            timeInMillis
        }
        val days = ((dayStart(System.currentTimeMillis()) - dayStart(date)) / 86_400_000L).toInt()
        when {
            days <= 0 -> "Bugün"
            days == 1 -> "Dün"
            days in 2..6 -> "$days gün önce"
            else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(date))
        }
    } catch (e: Exception) {
        "Kayıt yok"
    }
}

/** Numaraya ait en son kayıt için göreli gün metni (önizleme için çağrı listesinden). */
fun lastCallLabel(calls: List<CallEntry>, number: String): String {
    return try {
        val key = normalizePhone(number)
        val last = calls.firstOrNull { it.normalized == key } ?: return "Kayıt yok"
        relativeDayLabel(last.date)
    } catch (e: Exception) {
        "Kayıt yok"
    }
}

fun formatElapsed(totalSeconds: Int): String {
    val s = totalSeconds.coerceAtLeast(0)
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    val mm = m.toString().padStart(2, '0')
    val ss = sec.toString().padStart(2, '0')
    return if (h > 0) "$h:$mm:$ss" else "$mm:$ss"
}

// ---------------------------------------------------------------------------------------------
// Gelen arama
// ---------------------------------------------------------------------------------------------

@Composable
fun IncomingCallScreen(
    party: CallParty,
    lastCallText: String,
    settings: AppSettings,
    onAnswer: () -> Unit,
    onDecline: () -> Unit,
    onMessage: () -> Unit
) {
    val background = remember {
        Brush.verticalGradient(
            listOf(Color(0xFF000000), Color(0xFF0E1A2B), Color(0xFF1B2D4A), Color(0xFF2A1D3F))
        )
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.size(16.dp))

        // Üst: HD rozeti + "Gelen arama"
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.White)
                    .padding(horizontal = 5.dp, vertical = 1.dp)
            ) {
                Text("HD", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.Black)
            }
            Spacer(Modifier.width(8.dp))
            Text("Gelen arama", fontSize = 18.sp, color = Color.White)
        }

        Spacer(Modifier.size(28.dp))

        // Kayıtlı resim varsa ve ayar açıksa resim; değilse aynı boyutta kişi ikonu.
        Avatar(
            name = party.name,
            photoUri = if (settings.showPhotoInCalls) party.photoUri else null,
            size = CallAvatarSize,
            highRes = true
        )
        Spacer(Modifier.size(16.dp))
        Text(
            party.name,
            fontSize = settings.nameSp.sp,
            lineHeight = (settings.nameSp * 1.3f).sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (party.number.isNotBlank()) {
            Text(
                party.number,
                fontSize = settings.phoneSp.sp,
                lineHeight = (settings.phoneSp * 1.35f).sp,
                color = Color(0xFFD0D0D0),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.weight(1f))

        // Son arama bilgisi
        Icon(AppIcons.Phone, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(4.dp))
        Text("Son arama", fontSize = 14.sp, color = Color.White)
        Text(lastCallText, fontSize = 14.sp, color = Color(0xFFD0D0D0))

        Spacer(Modifier.size(28.dp))

        if (settings.answerBySwipe) {
            Text(
                "Cevaplamak veya reddetmek için düğmeyi yukarı kaydırın",
                fontSize = 14.sp,
                color = Color(0xFFD0D0D0),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.size(12.dp))
        }

        // Cevapla (yeşil) solda, Reddet (kırmızı) sağda
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RoundCallButton(AppIcons.IncomingAnswer, IncomingAnswerGreen, "Cevapla", settings.answerBySwipe, onAnswer)
            RoundCallButton(AppIcons.IncomingDecline, IncomingDeclineRed, "Reddet", settings.answerBySwipe, onDecline)
        }

        Spacer(Modifier.size(20.dp))

        // Alt: Mesaj gönder
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClickLabel = "Mesaj gönder", onClick = { safely(onMessage) }),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                Modifier
                    .size(width = 56.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
            Spacer(Modifier.size(10.dp))
            Text("Mesaj gönder", fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
        Spacer(Modifier.size(8.dp))
    }
}

/**
 * Gelen arama düğmesi: dolu renkli daire, ince yarı saydam gri halka ve beyaz ahize.
 * [swipe] kapalıyken dokunma; açıkken yukarı sürükleme: eşik geçilince [onTrigger] çalışır,
 * eşik altında bırakılırsa düğme başlangıç konumuna döner.
 */
@Composable
private fun RoundCallButton(
    icon: ImageVector,
    color: Color,
    label: String,
    swipe: Boolean,
    onTrigger: () -> Unit
) {
    val density = LocalDensity.current
    val thresholdPx = remember(density) { with(density) { 96.dp.toPx() } }
    val maxPx = remember(density) { with(density) { 140.dp.toPx() } }
    val offsetY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var triggered by remember(swipe) { mutableStateOf(false) }
    // pointerInput(Unit) bir kez kurulur; en güncel lambda çağrılsın.
    val currentTrigger by rememberUpdatedState(onTrigger)

    val gestureModifier = if (swipe) {
        // pointerInput, offset'ten ÖNCE: dokunma alanı sabit kalır, sürükleme farkları kayma yapmaz.
        Modifier
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (!triggered) scope.launch { offsetY.animateTo(0f) }
                    },
                    onDragCancel = {
                        if (!triggered) scope.launch { offsetY.animateTo(0f) }
                    },
                    onVerticalDrag = { change, dy ->
                        change.consume()
                        if (!triggered) {
                            val next = (offsetY.value + dy).coerceIn(-maxPx, 0f)
                            scope.launch { offsetY.snapTo(next) }
                            if (-next >= thresholdPx) {
                                triggered = true
                                safely(currentTrigger)
                            }
                        }
                    }
                )
            }
            // Erişilebilirlik hizmetleri için kaydırmasız eşdeğer eylem
            .semantics { onClick(label = label) { safely(currentTrigger); true } }
    } else {
        Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = { safely(currentTrigger) })
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // 100 dp dokunma/sürükleme alanı korunur; görünen düğme ortadaki 76 dp daire.
        Box(
            modifier = gestureModifier
                .offset { IntOffset(0, offsetY.value.roundToInt()) }
                .size(100.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(3.dp, IncomingButtonRing, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(38.dp))
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(if (swipe) "$label ↑" else label, fontSize = 14.sp, color = Color.White)
    }
}

// ---------------------------------------------------------------------------------------------
// Aktif konuşma
// ---------------------------------------------------------------------------------------------

/**
 * Önizleme: ekran içi durumla çalışan (gerçek çağrıya bağlı olmayan) konuşma ekranı.
 * Gerçek çağrılarda [ActiveCallScreen] doğrudan CallActivity'den Telecom durumuyla beslenir.
 */
@Composable
fun PreviewActiveCallScreen(
    party: CallParty,
    settings: AppSettings,
    onHangUp: () -> Unit
) {
    val context = LocalContext.current
    val startedAt = rememberSaveable { System.currentTimeMillis() }
    var onHold by rememberSaveable { mutableStateOf(false) }
    var bluetooth by rememberSaveable { mutableStateOf(false) }
    var speaker by rememberSaveable { mutableStateOf(false) }
    var muted by rememberSaveable { mutableStateOf(false) }

    ActiveCallScreen(
        party = party,
        settings = settings,
        startedAt = startedAt,
        statusLine = null,
        onHold = onHold,
        bluetooth = bluetooth,
        speaker = speaker,
        muted = muted,
        onAddCall = { safeToast(context, "Çağrı ekle") },
        onToggleHold = {
            onHold = !onHold
            safeToast(context, if (onHold) "Çağrı bekletildi" else "Bekletme kapatıldı")
        },
        onToggleBluetooth = {
            bluetooth = !bluetooth
            safeToast(context, if (bluetooth) "Bluetooth açık" else "Bluetooth kapalı")
        },
        onToggleSpeaker = {
            speaker = !speaker
            safeToast(context, if (speaker) "Hoparlör açık" else "Hoparlör kapalı")
        },
        onToggleMute = {
            muted = !muted
            safeToast(context, if (muted) "Mikrofon sessize alındı" else "Mikrofon açık")
        },
        onDtmfStart = {},
        onDtmfStop = {},
        onHangUp = onHangUp,
        onKeypadChanged = { open -> safeToast(context, if (open) "Klavye açıldı" else "Klavye kapatıldı") }
    )
}

/** Süre metni kendi küçük bileşeninde tiktaklar: yalnızca bu satır yeniden çizilir. */
@Composable
private fun ElapsedText(startedAt: Long) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500L)
        }
    }
    val seconds = if (startedAt > 0L) ((now - startedAt) / 1000L).toInt() else 0
    val text = formatElapsed(seconds)
    Text(
        text,
        fontSize = 20.sp,
        color = Color.White,
        modifier = Modifier.semantics { contentDescription = "Konuşma süresi $text" }
    )
}

/**
 * Aktif konuşma ekranı (durumsuz): tüm değerler ve eylemler dışarıdan gelir.
 * [statusLine] doluysa sayaç yerine gösterilir (ör. "Aranıyor…").
 */
@Composable
fun ActiveCallScreen(
    party: CallParty,
    settings: AppSettings,
    startedAt: Long,
    statusLine: String?,
    onHold: Boolean,
    bluetooth: Boolean,
    speaker: Boolean,
    muted: Boolean,
    onAddCall: () -> Unit,
    onToggleHold: () -> Unit,
    onToggleBluetooth: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleMute: () -> Unit,
    onDtmfStart: (Char) -> Unit,
    onDtmfStop: () -> Unit,
    onHangUp: () -> Unit,
    onKeypadChanged: (Boolean) -> Unit = {}
) {
    var keypad by rememberSaveable { mutableStateOf(false) }
    var dtmf by rememberSaveable { mutableStateOf("") }

    // Klavye açıkken sistem geri tuşu/hareketi önce klavyeyi kapatır.
    BackHandler(enabled = keypad) {
        keypad = false
        onKeypadChanged(false)
    }

    val statusText = remember(onHold, bluetooth, speaker, muted) {
        val parts = buildList {
            if (onHold) add("Beklemede")
            if (muted) add("Sessiz")
            if (speaker) add("Hoparlör")
            if (bluetooth) add("Bluetooth")
        }
        if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

    val background = remember {
        Brush.verticalGradient(listOf(Color(0xFF1E4A2E), Color(0xFF0C1A12), Color(0xFF000000)))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .statusBarsPadding()
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Üst: ahize + canlı süre (veya "Aranıyor…")
        Row(
            modifier = Modifier.padding(top = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(AppIcons.Phone, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            if (statusLine != null) {
                Text(statusLine, fontSize = 20.sp, color = Color.White)
            } else {
                ElapsedText(startedAt)
            }
        }

        // Kayıtlı kişi resmi (ayar açıksa); klavye açıkken yer açmak için gizlenir.
        val showCallPhoto = settings.showPhotoInCalls && !party.photoUri.isNullOrBlank() && !keypad
        if (showCallPhoto) {
            Spacer(Modifier.size(28.dp))
            Avatar(name = party.name, photoUri = party.photoUri, size = CallAvatarSize, highRes = true)
            Spacer(Modifier.size(16.dp))
        } else {
            Spacer(Modifier.size(48.dp))
        }

        Text(
            party.name,
            fontSize = settings.nameSp.sp,
            lineHeight = (settings.nameSp * 1.3f).sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        if (party.number.isNotBlank()) {
            Text(
                party.number,
                fontSize = settings.phoneSp.sp,
                lineHeight = (settings.phoneSp * 1.35f).sp,
                color = Color(0xFFD0D0D0),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }
        if (statusText != null) {
            Spacer(Modifier.size(6.dp))
            Text(statusText, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = AccentGreen)
        }

        Spacer(Modifier.weight(1f))

        // Alt panel: kontroller + kırmızı kapatma düğmesi
        Surface(
            color = Color(0xFF1C1C1E),
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(0.5.dp, Color(0xFF2C2C2E)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (keypad) {
                    InCallKeypad(
                        typed = dtmf,
                        phoneSp = settings.phoneSp,
                        onKeyDown = { key ->
                            dtmf = (dtmf + key).takeLast(24)
                            safely { onDtmfStart(key[0]) }
                        },
                        onKeyUp = { safely(onDtmfStop) },
                        onBackspace = { dtmf = dtmf.dropLast(1) },
                        onClear = { dtmf = "" },
                        onClose = {
                            keypad = false
                            onKeypadChanged(false)
                        }
                    )
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        ControlItem(Icons.Rounded.Add, "Çağrı ekle", false, onAddCall)
                        ControlItem(AppIcons.Pause, "Beklet", onHold, onToggleHold)
                        ControlItem(AppIcons.Bluetooth, "Bluetooth", bluetooth, onToggleBluetooth)
                    }
                    Spacer(Modifier.size(20.dp))
                    Row(Modifier.fillMaxWidth()) {
                        ControlItem(AppIcons.VolumeUp, "Hoparlör", speaker, onToggleSpeaker)
                        ControlItem(if (muted) AppIcons.MicOff else AppIcons.Mic, "Sessiz", muted, onToggleMute)
                        ControlItem(AppIcons.Dialpad, "Klavye", keypad) {
                            keypad = true
                            onKeypadChanged(true)
                        }
                    }
                }

                Spacer(Modifier.size(24.dp))

                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(DeclineRed)
                        .clickable(role = Role.Button, onClickLabel = "Kapat", onClick = { safely(onHangUp) }),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.CallEnd, contentDescription = "Kapat", tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        }
    }
}

/** Panelin bir hücresi: yuvarlak ikon alanı + etiket. Aktifken yeşil dolgu ve siyah ikon. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.ControlItem(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = { safely(onClick) })
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(if (active) AccentGreen else Color(0xFF2C2C2E)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (active) Color.Black else Color.White,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.size(6.dp))
        Text(
            label,
            fontSize = 14.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) AccentGreen else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val KeypadRows = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9"),
    listOf("*", "0", "#")
)

/** Konuşma sırasında 3×4 tuş takımı: basılı tutulan tuş boyunca DTMF tonu çalar. */
@Composable
private fun InCallKeypad(
    typed: String,
    phoneSp: Int,
    onKeyDown: (String) -> Unit,
    onKeyUp: () -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Girilen tuşlar ortada, geri (sil) tuşu sağda. Uzun basış tümünü siler.
        // Not: Karşı tarafa gönderilmiş DTMF tonları geri alınamaz; silme yalnızca ekrandaki diziyi düzeltir.
        Box(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (typed.isEmpty()) " " else typed,
                fontSize = phoneSp.sp,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 56.dp)
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 4.dp)
                    .size(48.dp)
                    .clip(CircleShape)
                    .semantics {
                        contentDescription = "Sil"
                        onClick(label = "Sil") { safely(onBackspace); true }
                    }
                    .pointerInput(typed.isEmpty()) {
                        if (typed.isNotEmpty()) {
                            detectTapGestures(
                                onTap = { safely(onBackspace) },
                                onLongPress = { safely(onClear) }
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.Backspace,
                    contentDescription = null,
                    tint = if (typed.isEmpty()) Color(0xFF5A5A5E) else Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
        Spacer(Modifier.size(8.dp))
        KeypadRows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { key ->
                    Box(
                        modifier = Modifier
                            .size(width = 80.dp, height = 56.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .semantics { contentDescription = "Tuş $key" }
                            .pointerInput(key) {
                                detectTapGestures(onPress = {
                                    onKeyDown(key)
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        onKeyUp()
                                    }
                                })
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(key, fontSize = 28.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    }
                }
            }
        }
        TextButton(onClick = { safely(onClose) }) {
            Text("Klavyeyi gizle", fontSize = 16.sp, color = AccentGreen)
        }
    }
}
