package com.mb.contact.app.ui

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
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
- Çağrı arayüzü (gelen arama + aktif konuşma). Uygulamanın içinde tam ekran görünümlerdir;
- ayrı bir APK değildir. İsim / numara boyutları Ayarlar'daki kurallara (14–24 / 12–22 sp) bağlıdır.
- Çağrı ekranları her zaman koyu (OLED siyahına dayalı) çizilir.
 */
@Immutable
data class CallParty(
    val name: String,
    val number: String,
    val photoUri: String? = null
)

private val DeclineRed = Color(0xFFE5342B)
private val RecordingRed = Color(0xFFEF4444)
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
- Gelen arama düğmesi: dolu renkli daire, ince yarı saydam gri halka ve beyaz ahize.
- [swipe] kapalıyken dokunma; açıkken yukarı sürükleme: eşik geçilince [onTrigger] çalışır,
- eşik altında bırakılırsa düğme başlangıç konumuna döner.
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

    // Çağrı sırasında düğmenin etrafında genişleyip sönen yumuşak halka (dalga) animasyonu.
    val pulse = rememberInfiniteTransition(label = "callPulse")
    val wave by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "callPulseWave"
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // 100 dp dokunma/sürükleme alanı korunur; görünen düğme ortadaki 76 dp daire.
        Box(
            modifier = gestureModifier
                .offset { IntOffset(0, offsetY.value.roundToInt()) }
                .size(100.dp)
                .drawBehind {
                    val base = 38.dp.toPx()
                    val maxR = 54.dp.toPx()
                    val r = base + (maxR - base) * wave
                    drawCircle(color = Color.White.copy(alpha = 0.38f * (1f - wave)), radius = r)
                },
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
    }
}

// ---------------------------------------------------------------------------------------------
// Aktif konuşma
// ---------------------------------------------------------------------------------------------

/**
- Önizleme: ekran içi durumla çalışan (gerçek çağrıya bağlı olmayan) konuşma ekranı.
- Gerçek çağrılarda [ActiveCallScreen] doğrudan CallActivity'den Telecom durumuyla beslenir.
 */
@Composable
fun PreviewActiveCallScreen(
    party: CallParty,
    settings: AppSettings,
    onHangUp: () -> Unit
) {
    val context = LocalContext.current
    val startedAt = rememberSaveable { System.currentTimeMillis() }
    var recording by rememberSaveable { mutableStateOf(false) }
    var onHold by rememberSaveable { mutableStateOf(false) }
    var bluetooth by rememberSaveable { mutableStateOf(false) }
    var speaker by rememberSaveable { mutableStateOf(false) }
    var muted by rememberSaveable { mutableStateOf(false) }

    ActiveCallScreen(
        party = party,
        settings = settings,
        startedAt = startedAt,
        statusLine = null,
        recording = recording,
        onHold = onHold,
        bluetooth = bluetooth,
        speaker = speaker,
        muted = muted,
        onToggleRecording = {
            recording = !recording
            safeToast(context, if (recording) "Kayıt başladı" else "Kayıt durduruldu")
        },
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
        text = text,
        fontSize = 20.sp,
        fontWeight = FontWeight.Medium,
        color = Color.White
    )
}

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
    recording: Boolean = false,
    onAddCall: () -> Unit = {},
    onToggleHold: () -> Unit,
    onToggleBluetooth: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleRecording: () -> Unit = {},
    onDtmfStart: (Char) -> Unit = {},
    onDtmfStop: () -> Unit = {},
    onHangUp: () -> Unit,
    onKeypadChanged: (Boolean) -> Unit = {}
) {
    var keypadOpen by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = keypadOpen) {
        keypadOpen = false
        safely { onKeypadChanged(false) }
    }

    val background = remember {
        Brush.verticalGradient(
            listOf(Color(0xFF000000), Color(0xFF0A121E), Color(0xFF000000))
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.size(12.dp))

        Avatar(
            name = party.name,
            photoUri = if (settings.showPhotoInCalls) party.photoUri else null,
            size = CallAvatarSize,
            highRes = true
        )

        Spacer(Modifier.size(16.dp))

        Text(
            text = party.name,
            fontSize = settings.nameSp.sp,
            lineHeight = (settings.nameSp * 1.3f).sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )

        if (party.number.isNotBlank()) {
            Spacer(Modifier.size(4.dp))
            Text(
                text = party.number,
                fontSize = settings.phoneSp.sp,
                lineHeight = (settings.phoneSp * 1.35f).sp,
                color = Color(0xFFD0D0D0),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(Modifier.size(10.dp))

        if (statusLine != null) {
            Text(
                text = statusLine,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFFE0E0E0)
            )
        } else if (startedAt > 0L) {
            ElapsedText(startedAt = startedAt)
        }

        if (recording) {
            Spacer(Modifier.size(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(RecordingRed.copy(alpha = 0.18f))
                    .border(1.dp, RecordingRed.copy(alpha = 0.65f), CircleShape)
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Box(
                    Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(RecordingRed)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "Kaydediliyor",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = RecordingRed
                )
            }
        }

        Spacer(Modifier.weight(1f))

        if (keypadOpen) {
            DtmfPad(
                onDigitDown = { digit ->
                    safely { onDtmfStart(digit) }
                },
                onDigitUp = {
                    safely { onDtmfStop() }
                },
                onClose = {
                    keypadOpen = false
                    safely { onKeypadChanged(false) }
                }
            )
            Spacer(Modifier.size(20.dp))
        } else {
            // Üst kontrol satırı: Sessiz, Tuş takımı, Hoparlör
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CallControlTile(
                    icon = AppIcons.MicOff,
                    label = if (muted) "Sessiz açık" else "Sessiz",
                    active = muted,
                    activeColor = AccentGreen,
                    onClick = { safely(onToggleMute) }
                )
                CallControlTile(
                    icon = AppIcons.Dialpad,
                    label = "Tuş takımı",
                    active = false,
                    activeColor = AccentGreen,
                    onClick = {
                        keypadOpen = true
                        safely { onKeypadChanged(true) }
                    }
                )
                CallControlTile(
                    icon = AppIcons.VolumeUp,
                    label = "Hoparlör",
                    active = speaker,
                    activeColor = AccentGreen,
                    onClick = { safely(onToggleSpeaker) }
                )
            }

            Spacer(Modifier.size(20.dp))

            // Alt kontrol satırı: Beklet, Bluetooth, Kayıt
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CallControlTile(
                    icon = if (onHold) AppIcons.PlayArrow else AppIcons.Pause,
                    label = if (onHold) "Bekletiliyor" else "Beklet",
                    active = onHold,
                    activeColor = AccentGreen,
                    onClick = { safely(onToggleHold) }
                )
                CallControlTile(
                    icon = AppIcons.Bluetooth,
                    label = "Bluetooth",
                    active = bluetooth,
                    activeColor = AccentGreen,
                    onClick = { safely(onToggleBluetooth) }
                )
                CallControlTile(
                    icon = AppIcons.Record,
                    label = if (recording) "Kaydı durdur" else "Kayıt",
                    active = recording,
                    activeColor = RecordingRed,
                    onClick = { safely(onToggleRecording) }
                )
            }

            Spacer(Modifier.size(28.dp))
        }

        // Kapat düğmesi
        Surface(
            onClick = { safely(onHangUp) },
            modifier = Modifier
                .size(72.dp)
                .semantics { contentDescription = "Aramayı kapat" },
            shape = CircleShape,
            color = DeclineRed,
            border = BorderStroke(2.dp, Color.White.copy(alpha = 0.25f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = AppIcons.CallEnd,
                    contentDescription = "Aramayı kapat",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        Spacer(Modifier.size(12.dp))
    }
}

@Composable
private fun CallControlTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    val containerColor = if (active) activeColor.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.08f)
    val contentColor = if (active) activeColor else Color.White

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(96.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .padding(vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(containerColor)
                .border(
                    width = 1.dp,
                    color = if (active) activeColor.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.16f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(Modifier.size(6.dp))
        Text(
            text = label,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun DtmfPad(
    onDigitDown: (Char) -> Unit,
    onDigitUp: () -> Unit,
    onClose: () -> Unit
) {
    val rows = listOf(
        listOf('1', '2', '3'),
        listOf('4', '5', '6'),
        listOf('7', '8', '9'),
        listOf('*', '0', '#')
    )
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                row.forEach { digit ->
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.10f))
                            .pointerInput(digit) {
                                detectTapGestures(
                                    onPress = {
                                        onDigitDown(digit)
                                        tryAwaitRelease()
                                        onDigitUp()
                                    }
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = digit.toString(),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White
                        )
                    }
                }
            }
        }
        TextButton(onClick = onClose) {
            Text("Klavyeyi kapat", fontSize = 16.sp, color = Color(0xFFD0D0D0))
        }
    }
}
