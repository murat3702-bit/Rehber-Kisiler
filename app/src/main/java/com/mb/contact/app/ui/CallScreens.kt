package com.mb.contact.app.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mb.contact.app.data.AppSettings
import com.mb.contact.app.data.CallEntry
import com.mb.contact.app.data.normalizePhone
import kotlinx.coroutines.delay
import java.util.Calendar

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

private val AnswerGreen = Color(0xFF34C759)
private val DeclineRed = Color(0xFFE5342B)
private val AccentGreen = Color(0xFF4ADE80)
private val ButtonFace = Color(0xFFE9EAEC)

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

/** Numaraya ait en son kayıt için "Bugün" / "Dün" / "3 gün önce" / tarih metni. */
fun lastCallLabel(calls: List<CallEntry>, number: String): String {
    return try {
        val key = normalizePhone(number)
        val last = calls.firstOrNull { it.normalized == key } ?: return "Kayıt yok"
        fun dayStart(t: Long): Long = Calendar.getInstance().run {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            timeInMillis
        }
        val days = ((dayStart(System.currentTimeMillis()) - dayStart(last.date)) / 86_400_000L).toInt()
        when {
            days <= 0 -> "Bugün"
            days == 1 -> "Dün"
            days in 2..6 -> "$days gün önce"
            else -> last.longDateText
        }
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

        if (settings.showPhoto) {
            Avatar(name = party.name, photoUri = party.photoUri, size = 112.dp)
            Spacer(Modifier.size(16.dp))
        }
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
        Text(
            party.number,
            fontSize = settings.phoneSp.sp,
            lineHeight = (settings.phoneSp * 1.35f).sp,
            color = Color(0xFFD0D0D0),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )

        Spacer(Modifier.weight(1f))

        // Son arama bilgisi
        Icon(AppIcons.Phone, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        Spacer(Modifier.size(4.dp))
        Text("Son arama", fontSize = 14.sp, color = Color.White)
        Text(lastCallText, fontSize = 14.sp, color = Color(0xFFD0D0D0))

        Spacer(Modifier.size(28.dp))

        // Cevapla (yeşil) solda, Reddet (kırmızı) sağda
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            RoundCallButton(AppIcons.Phone, AnswerGreen, "Cevapla", onAnswer)
            RoundCallButton(AppIcons.CallEnd, DeclineRed, "Reddet", onDecline)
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

/** Referanstaki gibi: yarı saydam hale + açık gri daire + renkli ahize. */
@Composable
private fun RoundCallButton(icon: ImageVector, tint: Color, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(100.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.16f))
                .clickable(role = Role.Button, onClickLabel = label, onClick = { safely(onClick) }),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.size(72.dp).clip(CircleShape).background(ButtonFace),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.size(6.dp))
        Text(label, fontSize = 14.sp, color = Color.White)
    }
}

// ---------------------------------------------------------------------------------------------
// Aktif konuşma
// ---------------------------------------------------------------------------------------------

@Composable
fun ActiveCallScreen(
    party: CallParty,
    settings: AppSettings,
    onHangUp: () -> Unit
) {
    val context = LocalContext.current

    var seconds by rememberSaveable { mutableStateOf(0) }
    var onHold by rememberSaveable { mutableStateOf(false) }
    var bluetooth by rememberSaveable { mutableStateOf(false) }
    var speaker by rememberSaveable { mutableStateOf(false) }
    var muted by rememberSaveable { mutableStateOf(false) }
    var keypad by rememberSaveable { mutableStateOf(false) }
    var dtmf by rememberSaveable { mutableStateOf("") }

    // Canlı süre sayacı: 00:00 -> 00:01 -> 00:02 ... (ekrandan çıkınca coroutine iptal olur)
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            seconds += 1
        }
    }

    val statusText = remember(onHold, bluetooth, speaker, muted, party.number) {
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
        // Üst: ahize + canlı süre
        Row(
            modifier = Modifier.padding(top = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(AppIcons.Phone, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                formatElapsed(seconds),
                fontSize = 20.sp,
                color = Color.White,
                modifier = Modifier.semantics { contentDescription = "Konuşma süresi ${formatElapsed(seconds)}" }
            )
        }

        Spacer(Modifier.size(48.dp))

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
                        onKey = { dtmf = (dtmf + it).takeLast(24) },
                        onClose = {
                            keypad = false
                            safeToast(context, "Klavye kapatıldı")
                        }
                    )
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        ControlItem(Icons.Rounded.Add, "Çağrı ekle", false) {
                            safeToast(context, "Çağrı ekle")
                        }
                        ControlItem(AppIcons.Pause, "Beklet", onHold) {
                            onHold = !onHold
                            safeToast(context, if (onHold) "Çağrı bekletildi" else "Bekletme kapatıldı")
                        }
                        ControlItem(AppIcons.Bluetooth, "Bluetooth", bluetooth) {
                            bluetooth = !bluetooth
                            safeToast(context, if (bluetooth) "Bluetooth açık" else "Bluetooth kapalı")
                        }
                    }
                    Spacer(Modifier.size(20.dp))
                    Row(Modifier.fillMaxWidth()) {
                        ControlItem(AppIcons.VolumeUp, "Hoparlör", speaker) {
                            speaker = !speaker
                            safeToast(context, if (speaker) "Hoparlör açık" else "Hoparlör kapalı")
                        }
                        ControlItem(if (muted) AppIcons.MicOff else AppIcons.Mic, "Sessiz", muted) {
                            muted = !muted
                            safeToast(context, if (muted) "Mikrofon sessize alındı" else "Mikrofon açık")
                        }
                        ControlItem(AppIcons.Dialpad, "Klavye", keypad) {
                            keypad = true
                            safeToast(context, "Klavye açıldı")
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

/** Konuşma sırasında 3×4 tuş takımı; basılan rakamlar üstte görünür. */
@Composable
private fun InCallKeypad(
    typed: String,
    phoneSp: Int,
    onKey: (String) -> Unit,
    onClose: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            if (typed.isEmpty()) " " else typed,
            fontSize = phoneSp.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.heightIn(min = 28.dp)
        )
        Spacer(Modifier.size(8.dp))
        KeypadRows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { key ->
                    Box(
                        modifier = Modifier
                            .size(width = 76.dp, height = 52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable(role = Role.Button, onClickLabel = key, onClick = { safely { onKey(key) } }),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(key, fontSize = 24.sp, fontWeight = FontWeight.Medium, color = Color.White)
                    }
                }
            }
        }
        TextButton(onClick = { safely(onClose) }) {
            Text("Klavyeyi gizle", fontSize = 16.sp, color = AccentGreen)
        }
    }
}
