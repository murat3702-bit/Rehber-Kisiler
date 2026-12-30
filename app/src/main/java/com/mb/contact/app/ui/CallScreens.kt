package com.mb.contact.app.ui

import com.mb.contact.app.data.IncomingCallTheme
import androidx.compose.foundation.Canvas
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.mutableIntStateOf
import com.mb.contact.app.str
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import com.mb.contact.app.R
import com.mb.contact.app.data.displayPhone
import android.content.Context
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import kotlin.math.abs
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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.CornerRadius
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
import com.mb.contact.app.data.CallAvatarMode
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

/** Gelen arama ekranında "Büyük" seçeneği: mevcut boyutun tam 1.5 katı. */
private val CallAvatarLargeSize = CallAvatarSize * 1.5f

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
            days <= 0 -> str(R.string.today)
            days == 1 -> str(R.string.yesterday)
            days in 2..6 -> str(R.string.x_days_ago, days)
            else -> java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(date))
        }
    } catch (e: Exception) {
        str(R.string.no_record)
    }
}

/** Numaraya ait en son kayıt için göreli gün metni (önizleme için çağrı listesinden). */
fun lastCallLabel(calls: List<CallEntry>, number: String): String {
    return try {
        val key = normalizePhone(number)
        val last = calls.firstOrNull { it.normalized == key } ?: return str(R.string.no_record)
        relativeDayLabel(last.date)
    } catch (e: Exception) {
        str(R.string.no_record)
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

/** Dikey tema: ortada beyaz tutamaç; yukarı kaydır = yanıtla, aşağı kaydır = reddet. */
@Composable
private fun VerticalSlideControls(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val density = LocalDensity.current
    val threshold = remember(density) { with(density) { 64.dp.toPx() } }
    val maxTravel = remember(density) { with(density) { 88.dp.toPx() } }
    val offsetY = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentAnswer by rememberUpdatedState(onAnswer)
    val currentDecline by rememberUpdatedState(onDecline)
    val wave by rememberInfiniteTransition(label = "vSlideHint").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart),
        label = "vSlideWave"
    )
    val answerLabel = str(R.string.answer)
    val declineLabel = str(R.string.decline)
    // Yaklaşık dikey düzen: üst ok, tutamaç, alt ok.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(200.dp)
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(answerLabel) { safely(currentAnswer); true },
                    CustomAccessibilityAction(declineLabel) { safely(currentDecline); true }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val fade = (1f - abs(offsetY.value) / threshold).coerceIn(0f, 1f)
        Canvas(Modifier.align(Alignment.TopCenter).padding(top = 14.dp).size(width = 28.dp, height = 14.dp)) {
            val alpha = (0.35f + 0.65f * (1f - wave)) * fade
            drawChevron(up = true, color = IncomingAnswerGreen.copy(alpha = alpha))
        }
        Canvas(Modifier.align(Alignment.BottomCenter).padding(bottom = 14.dp).size(width = 28.dp, height = 14.dp)) {
            val alpha = (0.35f + 0.65f * (1f - wave)) * fade
            drawChevron(up = false, color = IncomingDeclineRed.copy(alpha = alpha))
        }
        var fired by remember { mutableStateOf(false) }
        Box(
            modifier = Modifier
                .size(96.dp)
                // pointerInput, offset'ten ÖNCE: dokunma alanı sabit kalır; sürükleme parmağı izler.
                .pointerInput(Unit) {
                    var crossed = false
                    detectVerticalDragGestures(
                        onDragStart = { fired = false; crossed = false },
                        onDragEnd = {
                            scope.launch { offsetY.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 350f)) }
                        },
                        onDragCancel = {
                            scope.launch { offsetY.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 350f)) }
                        },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            val next = (offsetY.value + dy).coerceIn(-maxTravel, maxTravel)
                            scope.launch { offsetY.snapTo(next) }
                            val now = abs(next) >= threshold
                            if (now && !crossed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            crossed = now
                            if (!fired && now) {
                                fired = true
                                if (next < 0f) safely(currentAnswer) else safely(currentDecline)
                            }
                        }
                    )
                }
                .offset { IntOffset(0, offsetY.value.roundToInt()) },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier.size(72.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.IncomingDecline,
                    contentDescription = null,
                    // Aşağı çekilirken kırmızıya döner.
                    tint = if (offsetY.value > 8f) IncomingDeclineRed else IncomingAnswerGreen,
                    modifier = Modifier.size(34.dp)
                )
            }
        }
    }
}

/**
 * Yatay tema: kısa kapsül ray ve solunda duran beyaz tutamaç.
 * Sağa kaydır (yeşil ">") = yanıtla, sola kaydır (kırmızı "<") = reddet.
 */
@Composable
private fun HorizontalSlideControls(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val density = LocalDensity.current
    val offsetX = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentAnswer by rememberUpdatedState(onAnswer)
    val currentDecline by rememberUpdatedState(onDecline)
    var fired by remember { mutableStateOf(false) }
    val railHeight = 82.dp
    val handle = 72.dp
    val inset = (railHeight - handle) / 2
    val answerLabel = str(R.string.answer)
    val declineLabel = str(R.string.decline)
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        // Dar ekranlarda soldaki "<" oku için yer kalır.
        val railWidth = minOf(256.dp, maxWidth - 40.dp)
        val rightTravel = with(density) { (railWidth - handle - inset * 2).toPx() }.coerceAtLeast(1f)
        val rightThreshold = rightTravel * 0.7f
        // Sola yol kısadır: tutamaç rayın dışına, "<" okunun üzerine doğru çıkar.
        val leftTravel = with(density) { 48.dp.toPx() }
        val leftThreshold = with(density) { 40.dp.toPx() }
        Box(
            modifier = Modifier
                .size(width = railWidth, height = railHeight)
                .semantics {
                    onClick(label = answerLabel) { safely(currentAnswer); true }
                    customActions = listOf(
                        CustomAccessibilityAction(declineLabel) { safely(currentDecline); true }
                    )
                }
                // Oklar rayın sabit parçalarıdır; "<" rayın dışında, solda çizilir.
                .drawBehind {
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.18f),
                        cornerRadius = CornerRadius(size.height / 2)
                    )
                    val w = 14.dp.toPx()
                    val half = 12.dp.toPx()
                    fun chevron(tipX: Float, endX: Float, color: Color) {
                        val path = Path().apply {
                            moveTo(endX, center.y - half)
                            lineTo(tipX, center.y)
                            lineTo(endX, center.y + half)
                        }
                        drawPath(path, color, style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
                    }
                    val leftTip = -30.dp.toPx()
                    chevron(leftTip, leftTip + w, IncomingDeclineRed)
                    val rightTip = 106.dp.toPx()
                    chevron(rightTip, rightTip - w, IncomingAnswerGreen)
                },
            contentAlignment = Alignment.CenterStart
        ) {
            // Tutamaçtan önce çizilir: sağa sürüklenirken tutamaç yazının üstünden geçer.
            ShimmerText(
                text = str(R.string.slide_answer_hint),
                modifier = Modifier
                    .padding(start = handle + inset)
                    .fillMaxWidth()
                    // Değer yalnızca katmanda okunur: sürüklerken yeniden bileşim olmaz.
                    .graphicsLayer { alpha = 1f - (offsetX.value / (rightTravel * 0.4f)).coerceIn(0f, 1f) }
                    // Düğmenin erişilebilirlik etiketi zaten "Cevapla"; ikinci kez okunmasın.
                    .clearAndSetSemantics {}
            )
            Box(
                modifier = Modifier
                    .padding(start = inset)
                    .size(handle)
                    // pointerInput, offset'ten ÖNCE: dokunma alanı sabit kalır.
                    .pointerInput(rightTravel) {
                        var crossed = false
                        detectHorizontalDragGestures(
                            onDragStart = { fired = false; crossed = false },
                            onDragEnd = {
                                scope.launch { offsetX.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 350f)) }
                            },
                            onDragCancel = {
                                scope.launch { offsetX.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 350f)) }
                            },
                            onHorizontalDrag = { change, dx ->
                                change.consume()
                                val next = (offsetX.value + dx).coerceIn(-leftTravel, rightTravel)
                                scope.launch { offsetX.snapTo(next) }
                                val now = next >= rightThreshold || next <= -leftThreshold
                                if (now && !crossed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                crossed = now
                                if (!fired && now) {
                                    fired = true
                                    if (next > 0f) safely(currentAnswer) else safely(currentDecline)
                                }
                            }
                        )
                    }
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .clip(CircleShape)
                    .background(Color.White),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    AppIcons.IncomingDecline,
                    contentDescription = null,
                    // Sola çekilirken kırmızıya döner.
                    tint = if (offsetX.value < -8f) IncomingDeclineRed else IncomingAnswerGreen,
                    modifier = Modifier.size(40.dp)
                )
            }
        }
    }
}

/**
 * iPhone'daki "slide to answer" parlaması: yarı saydam yazının üzerinden soldan sağa parlak bir
 * ışık bandı geçer, kısa bir beklemeden sonra yinelenir. Animasyon yalnızca çizim aşamasında
 * okunur (her karede yeniden bileşim/yerleşim yok).
 */
@Composable
private fun ShimmerText(text: String, modifier: Modifier = Modifier) {
    val progress = rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = SHIMMER_SWEEP_MS + SHIMMER_PAUSE_MS
                0f at 0 using LinearEasing
                1f at SHIMMER_SWEEP_MS
            },
            RepeatMode.Restart
        ),
        label = "shimmerProgress"
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            text = text,
            color = Color.White,
            fontSize = 21.sp,
            maxLines = 1,
            modifier = Modifier
                // Ayrı katman: gradyan yalnızca harflerin üstüne boyanır (SrcIn).
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val band = size.width * 0.6f
                    val center = -band / 2f + (size.width + band) * progress.value
                    drawRect(
                        brush = Brush.horizontalGradient(
                            0f to Color.White.copy(alpha = 0.45f),
                            0.5f to Color.White,
                            1f to Color.White.copy(alpha = 0.45f),
                            startX = center - band / 2f,
                            endX = center + band / 2f
                        ),
                        blendMode = BlendMode.SrcIn
                    )
                }
        )
    }
}

private const val SHIMMER_SWEEP_MS = 1800
private const val SHIMMER_PAUSE_MS = 700

/** "^" (up) veya "v" ok çizer; çizim alanını yatayda ve dikeyde doldurur. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawChevron(up: Boolean, color: Color) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
        if (up) {
            moveTo(0f, h); lineTo(w / 2f, 0f); lineTo(w, h)
        } else {
            moveTo(0f, 0f); lineTo(w / 2f, h); lineTo(w, 0f)
        }
    }
    drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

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
    val mode = settings.callAvatarMode
    val large = mode == CallAvatarMode.LARGE
    val showAvatar = mode != CallAvatarMode.OFF
    val callTheme = IncomingCallTheme.fromKey(settings.incomingCallTheme)
    // Cevap/ret kontrol alanının yüksekliği: büyük avatarın sığacağı yeri hesaplamak için.
    val controlsHeight = when (callTheme) {
        IncomingCallTheme.VERTICAL -> 200.dp
        IncomingCallTheme.HORIZONTAL -> 82.dp
        else -> 100.dp
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Büyük avatar: alttaki/üstteki sabit öğelere yer kalacak şekilde, dar ekranlarda üst sınırı daralır.
        val gapAfterBadge = if (large) 20.dp else 28.dp
        val gapAfterAvatar = if (large) 20.dp else 16.dp
        val gapBeforeButtons = if (large) 16.dp else 28.dp
        val avatarSize = if (large) {
            val nameBlock = (settings.nameSp * 1.3f * 2).dp +
                (if (party.number.isNotBlank()) (settings.phoneSp * 1.35f).dp else 0.dp)
            // üst boşluk + HD satırı + boşluklar + isim/numara + son arama + düğmeler + Mesaj gönder
            val fixed = 16.dp + 24.dp + gapAfterBadge + gapAfterAvatar + nameBlock +
                8.dp + 60.dp + gapBeforeButtons + controlsHeight + 20.dp + 56.dp + 8.dp
            (maxHeight - fixed).coerceIn(CallAvatarSize, CallAvatarLargeSize)
        } else {
            CallAvatarSize
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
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
                Text(str(R.string.incoming_call), fontSize = 18.sp, color = Color.White)
            }

            if (showAvatar) {
                Spacer(Modifier.size(gapAfterBadge))

                // Kayıtlı resim varsa resim; yoksa aynı boyutta kişi ikonu/baş harf.
                Avatar(
                    name = party.name,
                    photoUri = party.photoUri,
                    size = avatarSize,
                    highRes = true
                )
                Spacer(Modifier.size(gapAfterAvatar))
            } else {
                // Avatar Yok: alan hiç ayrılmaz; isim bloğu üst/alt esnek boşluklarla dengeli yerleşir.
                Spacer(Modifier.weight(0.6f))
            }
            Text(
                displayPhone(party.name),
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
                    displayPhone(party.number),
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
            Text(str(R.string.last_call), fontSize = 14.sp, color = Color.White)
            Text(lastCallText, fontSize = 14.sp, color = Color(0xFFD0D0D0))

            Spacer(Modifier.size(gapBeforeButtons))

            // Cevap/ret kontrolleri: seçili gelen arama temasına göre. Hepsi aynı onAnswer / onDecline'ı çağırır.
            when (callTheme) {
                // Varsayılan: Cevapla (yeşil) solda, Reddet (kırmızı) sağda
                IncomingCallTheme.DEFAULT -> Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    RoundCallButton(AppIcons.IncomingAnswer, IncomingAnswerGreen, str(R.string.answer), settings.answerBySwipe, onAnswer, ringingIcon = true)
                    RoundCallButton(AppIcons.IncomingDecline, IncomingDeclineRed, str(R.string.decline), settings.answerBySwipe, onDecline)
                }
                // Ters klasik: Reddet solda, Cevapla sağda
                IncomingCallTheme.REVERSED -> Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    RoundCallButton(AppIcons.IncomingDecline, IncomingDeclineRed, str(R.string.decline), settings.answerBySwipe, onDecline)
                    RoundCallButton(AppIcons.IncomingAnswer, IncomingAnswerGreen, str(R.string.answer), settings.answerBySwipe, onAnswer, ringingIcon = true)
                }
                IncomingCallTheme.VERTICAL -> VerticalSlideControls(onAnswer, onDecline)
                IncomingCallTheme.HORIZONTAL -> HorizontalSlideControls(onAnswer, onDecline)
            }

            Spacer(Modifier.size(20.dp))

            // Alt: Mesaj gönder — yukarı sürükleyince hızlı mesaj paneli açılır (tek dokunuşla açılmaz).
            val msgDensity = LocalDensity.current
            val msgThreshold = remember(msgDensity) { with(msgDensity) { 56.dp.toPx() } }
            val msgMax = remember(msgDensity) { with(msgDensity) { 96.dp.toPx() } }
            val msgOffset = remember { Animatable(0f) }
            val msgScope = rememberCoroutineScope()
            val currentOnMessage by rememberUpdatedState(onMessage)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    // pointerInput, offset'ten ÖNCE: dokunma alanı sabit kalır.
                    .pointerInput(Unit) {
                        var total = 0f
                        var opened = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                total = 0f
                                opened = false
                            },
                            onDragEnd = { msgScope.launch { msgOffset.animateTo(0f) } },
                            onDragCancel = { msgScope.launch { msgOffset.animateTo(0f) } },
                            onVerticalDrag = { change, dy ->
                                change.consume()
                                total += dy
                                msgScope.launch { msgOffset.snapTo(total.coerceIn(-msgMax, 0f)) }
                                if (!opened && -total >= msgThreshold) {
                                    opened = true
                                    safely(currentOnMessage)
                                }
                            }
                        )
                    }
                    // Erişilebilirlik hizmetleri için sürüklemesiz eşdeğer eylem
                    .semantics { onClick(label = str(R.string.send_message)) { safely(currentOnMessage); true } }
                    .offset { IntOffset(0, msgOffset.value.roundToInt()) },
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
                Text(str(R.string.send_message), fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Color.White)
            }
            Spacer(Modifier.size(8.dp))
        }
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
    onTrigger: () -> Unit,
    ringingIcon: Boolean = false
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

    val pulse = rememberInfiniteTransition(label = "callArrows")

    // Yukarı ok dalgası: alttan üste sırayla parlayıp sönen 3 çizgi (kesintisiz döngü).
    val arrowWave by pulse.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "callArrowWave"
    )
    val arrowColor = lerp(color, Color.White, 0.25f)

    // Zil sallantısı: yaklaşık 2,4 saniyede bir belirgin, sönümlenen salınım; arada ikon durur.
    val iconSwing = pulse.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 2400
                0f at 0
                0f at 1300
                -26f at 1400
                24f at 1520
                -21f at 1640
                18f at 1760
                -13f at 1880
                9f at 2000
                -4f at 2100
                0f at 2200
            },
            repeatMode = RepeatMode.Restart
        ),
        label = "callIconSwing"
    )

    // Su dalgası: 0 = düğme kenarı, 1 = en geniş ve tamamen saydam (görünmez).
    val pressRing = remember { Animatable(1f) }
    // Olayları tüketmeden yalnızca ilk basışı izler; tıklama ve kaydırma davranışı değişmez.
    val pressModifier = Modifier.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            // Her basışta bir kez; basılı tutmak veya bırakmak yeni dalga başlatmaz.
            // Yeni basış süren dalgayı keser (Animatable) ve baştan başlatır.
            scope.launch {
                pressRing.snapTo(0f)
                pressRing.animateTo(1f, tween(durationMillis = 850, easing = LinearOutSlowInEasing))
            }
        }
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // 100 dp dokunma/sürükleme alanı korunur; görünen düğme ortadaki 72 dp daire (kaydırmalı temaların tutamacıyla aynı).
        Box(
            modifier = pressModifier
                .then(gestureModifier)
                // Oklar yalnızca çizilir (yer kaplamaz) ve offset'ten önce olduğu için sürüklemede yerinde kalır.
                .drawBehind {
                    // Düğme yukarı sürüklendikçe oklar söner.
                    val dragFade = (1f + offsetY.value / thresholdPx).coerceIn(0f, 1f)
                    val half = 9.dp.toPx()
                    val rise = 6.dp.toPx()
                    val step = 8.dp.toPx()
                    // En alttaki okun alt ucu: 72 dp dairenin üst kenarı 14 dp'de, arada 14 dp boşluk kalır.
                    val bottom = 0.dp.toPx()
                    repeat(3) { i ->
                        val distance = abs(arrowWave - (0.2f + i * 0.25f))
                        val near = (1f - minOf(distance, 1f - distance) / 0.45f).coerceAtLeast(0f)
                        val glow = near * near * (3f - 2f * near) // yumuşak giriş ve çıkış
                        val baseY = bottom - i * step
                        val arrow = Path().apply {
                            moveTo(center.x - half, baseY)
                            lineTo(center.x, baseY - rise)
                            lineTo(center.x + half, baseY)
                        }
                        drawPath(
                            path = arrow,
                            color = arrowColor.copy(alpha = (0.18f + 0.72f * glow) * dragFade),
                            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
                .offset { IntOffset(0, offsetY.value.roundToInt()) }
                // Su dalgası: 72 dp'den 1,6 katına genişler; kırpılmaz, sürüklemede düğmeyle gider.
                .drawBehind {
                    val p = pressRing.value
                    if (p < 1f) {
                        val radius = 36.dp.toPx() * (1f + 0.6f * p)
                        val fade = 1f - p
                        drawCircle(color = arrowColor.copy(alpha = 0.30f * fade), radius = radius)
                        drawCircle(
                            color = arrowColor.copy(alpha = 0.95f * fade),
                            radius = radius,
                            style = Stroke(width = (2f + 3f * fade).dp.toPx())
                        )
                    }
                }
                .size(100.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(3.dp, IncomingButtonRing, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = label,
                    tint = Color.White,
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer { rotationZ = if (ringingIcon) iconSwing.value else 0f }
                )
            }
        }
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
    var recording by rememberSaveable { mutableStateOf(false) }
    var recordStart by rememberSaveable { mutableStateOf(0L) }

    ActiveCallScreen(
        party = party,
        settings = settings,
        startedAt = startedAt,
        statusLine = null,
        onHold = onHold,
        bluetooth = bluetooth,
        speaker = speaker,
        muted = muted,
        onAddCall = { safeToast(context, str(R.string.add_call)) },
        onToggleHold = {
            onHold = !onHold
            safeToast(context, if (onHold) str(R.string.call_on_hold) else str(R.string.call_resumed))
        },
        onToggleBluetooth = {
            bluetooth = !bluetooth
            safeToast(context, if (bluetooth) str(R.string.bluetooth_on) else str(R.string.bluetooth_off))
        },
        onToggleSpeaker = {
            speaker = !speaker
            safeToast(context, if (speaker) str(R.string.speaker_on) else str(R.string.speaker_off))
        },
        onToggleMute = {
            muted = !muted
            safeToast(context, if (muted) str(R.string.microphone_muted) else str(R.string.microphone_on))
        },
        onDtmfStart = {},
        onDtmfStop = {},
        onHangUp = onHangUp,
        onKeypadChanged = { open -> safeToast(context, if (open) str(R.string.keypad_opened) else str(R.string.keypad_closed)) },
        // Önizlemede gerçek kayıt yapılmaz; yalnızca düğmenin görünümü denenir.
        recordVisible = settings.callRecording,
        recording = recording,
        recordStartedAt = recordStart,
        onToggleRecord = {
            recording = !recording
            recordStart = if (recording) System.currentTimeMillis() else 0L
            safeToast(context, if (recording) str(R.string.preview_recording_started_no_file) else str(R.string.preview_recording_stopped))
        }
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
        modifier = Modifier.semantics { contentDescription = str(R.string.call_duration_x, text) }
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
    onKeypadChanged: (Boolean) -> Unit = {},
    recordVisible: Boolean = false,
    recordEnabled: Boolean = true,
    recording: Boolean = false,
    recordBusy: Boolean = false,
    recordStartedAt: Long = 0L,
    onToggleRecord: () -> Unit = {}
) {
    var keypad by rememberSaveable { mutableStateOf(false) }
    var dtmf by rememberSaveable { mutableStateOf("") }

    // Klavye açıkken sistem geri tuşu/hareketi önce klavyeyi kapatır.
    BackHandler(enabled = keypad) {
        keypad = false
        dtmf = ""
        onKeypadChanged(false)
    }

    val statusText = remember(onHold, bluetooth, speaker, muted) {
        val parts = buildList {
            if (onHold) add(str(R.string.on_hold))
            if (muted) add(str(R.string.mute))
            if (speaker) add(str(R.string.speaker))
            if (bluetooth) add(str(R.string.bluetooth))
        }
        if (parts.isEmpty()) null else parts.joinToString(" · ")
    }

    val background = remember {
        Brush.verticalGradient(listOf(Color(0xFF1E4A2E), Color(0xFF0C1A12), Color(0xFF000000)))
    }

    // Alt panelin ölçülen yüksekliği (kenar boşlukları dahil); büyük avatarın sığacağı alanı hesaplar.
    var panelPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
    // Column içinden örtük receiver ile maxHeight çağrılamaz; değer burada alınır.
    val availableHeight = maxHeight
    Column(
        modifier = Modifier.fillMaxSize(),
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

        if (keypad) {
            // Klavye açıkken isim/numara gizlenir; girilen tuşlar büyük yazılır, uzadıkça küçülür.
            Spacer(Modifier.size(48.dp))
            Box(
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                val digitSp = when {
                    dtmf.length <= 9 -> 40
                    dtmf.length <= 12 -> 34
                    dtmf.length <= 16 -> 28
                    dtmf.length <= 20 -> 24
                    else -> 20
                }
                Text(
                    dtmf,
                    fontSize = digitSp.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.semantics { contentDescription = str(R.string.digits_entered_x, dtmf) }
                )
            }
        } else {
            // Kayıtlı kişi resmi (ayar açıksa); klavye açıkken yer açmak için gizlenir.
            // "Büyük" seçiliyken fotoğrafsız kişide de varsayılan avatar (renkli daire + kişi ikonu) gösterilir.
            val largeAvatar = settings.callAvatarMode == CallAvatarMode.LARGE
            val showCallPhoto = settings.showPhotoInCalls && !keypad &&
                (largeAvatar || !party.photoUri.isNullOrBlank())
            if (showCallPhoto) {
                val callAvatarSize = if (largeAvatar) {
                    val panel = if (panelPx > 0) with(density) { panelPx.toDp() } else 380.dp
                    val nameBlock = (settings.nameSp * 1.3f * 2).dp +
                        (if (party.number.isNotBlank()) (settings.phoneSp * 1.35f).dp else 0.dp)
                    // üst satır + boşluklar + isim/numara + durum satırı + alt panel
                    val fixed = 20.dp + 28.dp + 28.dp + 16.dp + nameBlock + 26.dp + panel
                    (availableHeight - fixed).coerceIn(CallAvatarSize, CallAvatarLargeSize)
                } else {
                    CallAvatarSize
                }
                Spacer(Modifier.size(28.dp))
                Avatar(name = party.name, photoUri = party.photoUri, size = callAvatarSize, highRes = true)
                Spacer(Modifier.size(16.dp))
            } else {
                Spacer(Modifier.size(48.dp))
            }

            Text(
                displayPhone(party.name),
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
                    displayPhone(party.number),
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

        }

        Spacer(Modifier.weight(1f))

        // Alt panel: kontroller + kırmızı kapatma düğmesi
        Surface(
            color = Color(0xFF1C1C1E),
            shape = RoundedCornerShape(28.dp),
            border = BorderStroke(0.5.dp, Color(0xFF2C2C2E)),
            modifier = Modifier
                .onSizeChanged { panelPx = it.height }
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (keypad) {
                    InCallKeypad(
                        speaker = speaker,
                        muted = muted,
                        onKeyDown = { key ->
                            dtmf = (dtmf + key).takeLast(32)
                            safely { onDtmfStart(key[0]) }
                        },
                        onKeyUp = { safely(onDtmfStop) },
                        onToggleSpeaker = onToggleSpeaker,
                        onToggleMute = onToggleMute,
                        onClose = {
                            keypad = false
                            dtmf = ""
                            onKeypadChanged(false)
                        }
                    )
                } else {
                    Row(Modifier.fillMaxWidth()) {
                        // Görüşme kaydı Aktif ise "Çağrı ekle" yerine Kayıt düğmesi; Pasif ise Çağrı ekle kalır.
                        if (recordVisible) {
                            RecordControlItem(recording, recordEnabled && !recordBusy, recordStartedAt, onToggleRecord)
                        } else {
                            ControlItem(Icons.Rounded.Add, str(R.string.add_call), false, onAddCall)
                        }
                        ControlItem(AppIcons.Pause, str(R.string.hold), onHold, onToggleHold)
                        ControlItem(AppIcons.Bluetooth, str(R.string.bluetooth), bluetooth, onToggleBluetooth)
                    }
                    Spacer(Modifier.size(20.dp))
                    Row(Modifier.fillMaxWidth()) {
                        ControlItem(AppIcons.VolumeUp, str(R.string.speaker), speaker, onToggleSpeaker)
                        ControlItem(if (muted) AppIcons.MicOff else AppIcons.Mic, str(R.string.mute), muted, onToggleMute)
                        ControlItem(AppIcons.Dialpad, str(R.string.keypad), keypad) {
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
                        .clickable(role = Role.Button, onClickLabel = str(R.string.hang_up), onClick = { safely(onHangUp) }),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(AppIcons.CallEnd, contentDescription = str(R.string.hang_up), tint = Color.White, modifier = Modifier.size(34.dp))
                }
            }
        }
    }
    }
}

private val RecordRed = Color(0xFFFF3B30) // canlı kırmızı

/**
 * Kontrol panelindeki Kayıt hücresi ("Çağrı ekle"nin yerinde, diğer düğmelerle aynı ölçüde).
 * Daire her durumda diğer düğmelerle aynı renktedir. Pasif: beyaz çift makaralı kayıt simgesi, "Kaydet". Kayıtta: yalnızca simge kırmızı, canlı süre.
 * Basınca kayıt durur; tekrar basınca aynı görüşmede yeni parça başlar. Bağlanmamış çağrıda soluk ve kapalıdır.
 */
@Composable
private fun androidx.compose.foundation.layout.RowScope.RecordControlItem(
    recording: Boolean,
    enabled: Boolean,
    startedAt: Long,
    onClick: () -> Unit
) {
    val label = if (recording) str(R.string.stop_recording) else str(R.string.start_recording)
    Column(
        modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = { safely(onClick) })
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Color(0xFF2C2C2E))
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                AppIcons.RecordTape,
                contentDescription = null,
                tint = when {
                    recording -> RecordRed
                    enabled -> Color.White
                    else -> Color.White.copy(alpha = 0.5f)
                },
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(Modifier.size(6.dp))
        if (recording && startedAt > 0L) {
            RecordElapsed(startedAt)
        } else {
            Text(
                str(R.string.save),
                fontSize = 14.sp,
                color = if (enabled) Color.White else Color(0xFF8E8E93),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** Kayıt süresi: yalnızca bu metin saniyede bir yeniden çizilir. */
@Composable
private fun RecordElapsed(startedAt: Long) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(startedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(500L)
        }
    }
    Text(
        formatElapsed(((now - startedAt) / 1000L).toInt()),
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
        maxLines = 1
    )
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
    listOf("1" to "", "2" to "ABC", "3" to "DEF"),
    listOf("4" to "GHI", "5" to "JKL", "6" to "MNO"),
    listOf("7" to "PQRS", "8" to "TUV", "9" to "WXYZ"),
    listOf("*" to "", "0" to "", "#" to "")
)

/** Konuşma sırasında 3×4 tuş takımı: basılı tutulan tuş boyunca DTMF tonu çalar. */
@Composable
private fun InCallKeypad(
    speaker: Boolean,
    muted: Boolean,
    onKeyDown: (String) -> Unit,
    onKeyUp: () -> Unit,
    onToggleSpeaker: () -> Unit,
    onToggleMute: () -> Unit,
    onClose: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // Not: Karşı tarafa gönderilmiş DTMF tonları geri alınamaz.
        KeypadRows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                row.forEach { (key, letters) ->
                    var pressed by remember { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(width = 96.dp, height = 68.dp)
                            .semantics { contentDescription = str(R.string.key_x, key) }
                            .pointerInput(key) {
                                detectTapGestures(onPress = {
                                    pressed = true
                                    onKeyDown(key)
                                    try {
                                        tryAwaitRelease()
                                    } finally {
                                        pressed = false
                                        onKeyUp()
                                    }
                                })
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        // Basılan tuşun etrafında yuvarlak vurgu
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(if (pressed) Color(0x33FFFFFF) else Color.Transparent)
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(key, fontSize = 28.sp, fontWeight = FontWeight.Medium, color = Color.White)
                            Text(
                                if (letters.isEmpty()) " " else letters,
                                fontSize = 10.sp,
                                color = Color(0xFFB0B0B5),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.size(12.dp))
        Row(Modifier.fillMaxWidth()) {
            KeypadControl(AppIcons.VolumeUp, str(R.string.speaker), if (speaker) AccentGreen else Color.White, onToggleSpeaker)
            KeypadControl(
                if (muted) AppIcons.MicOff else AppIcons.Mic,
                str(R.string.mute),
                if (muted) AccentGreen else Color.White,
                onToggleMute
            )
            KeypadControl(AppIcons.Dialpad, str(R.string.hide), AccentGreen, onClose)
        }
    }
}

/** Klavye panelindeki alt sıra hücresi: dairesiz ikon + etiket. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.KeypadControl(
    icon: ImageVector,
    label: String,
    tint: Color,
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
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.size(4.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Color.White, maxLines = 1)
    }
}


// ---------------------------------------------------------------------------------------------
// Gelen arama: yukarı sürüklemeyle açılan hızlı mesaj paneli
// ---------------------------------------------------------------------------------------------

/**
 * Alttan açılan hızlı mesaj paneli (uygulama içi; açılması hiçbir dış uygulamaya geçirmez).
 * Panel açıkken ve kutu boşken çağrı kesilmez. Kutuya ilk karakter girildiğinde [onStartTyping] bir kez
 * çağrılır. Hazır mesaj veya yazılan metin [onSend] ile, hatırlatma [onRemind] ile bildirilir.
 * Yazmadan kapatılırsa ([onDismiss]) çağrı devam eder. Kapatma: boş alana dokunma, geri tuşu veya paneli aşağı sürükleme.
 */
@Composable
fun QuickReplySheet(
    remindLabel: String,
    replies: List<String>,
    onRemind: () -> Unit,
    onSend: (String) -> Unit,
    onStartTyping: () -> Unit,
    onDismiss: () -> Unit,
    canWrite: Boolean = true,
    statusText: String? = null
) {
    var draft by rememberSaveable { mutableStateOf("") }
    var typingReported by rememberSaveable { mutableStateOf(false) }
    val appear = remember { Animatable(0f) }
    LaunchedEffect(Unit) { appear.animateTo(1f, tween(240)) }
    val density = LocalDensity.current
    val dismissDrag = remember(density) { with(density) { 72.dp.toPx() } }
    val rowTextColor = Color.White
    val surface = Color(0xFF1C1C1E)
    val divider = Color.White.copy(alpha = 0.10f)

    BackHandler { onDismiss() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f * appear.value))
            .pointerInput(Unit) { detectTapGestures { onDismiss() } }
            // Klavye açılınca panel klavyenin üstünde kalır.
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp)
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
                .graphicsLayer { translationY = (1f - appear.value) * size.height }
                .clip(RoundedCornerShape(24.dp))
                .background(surface)
                // Panele dokunmak zemin (kapatma) dokunuşuna gitmez.
                .pointerInput(Unit) { detectTapGestures { } }
                // Aşağı sürükleyerek kapatma
                .pointerInput(Unit) {
                    var total = 0f
                    detectVerticalDragGestures(
                        onDragStart = { total = 0f },
                        onDragEnd = { if (total >= dismissDrag) onDismiss() },
                        onDragCancel = { },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            total += dy
                        }
                    )
                }
        ) {
            // Tutamaç
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.35f))
            )
            if (statusText != null) {
                Text(
                    statusText,
                    fontSize = 14.sp,
                    color = Color(0xFFD0D0D0),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)
                )
            }
            // Seçenekler kaydırılabilir; yazma satırı her zaman görünür kalır.
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                // 1 saat sonra hatırlat
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button, onClick = { safely(onRemind) })
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(18.dp)
                            .border(1.6.dp, rowTextColor.copy(alpha = 0.75f), CircleShape)
                    )
                    Spacer(Modifier.width(14.dp))
                    Text(remindLabel, fontSize = 16.sp, color = rowTextColor)
                }
                replies.forEach { msg ->
                    Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
                    Text(
                        msg,
                        fontSize = 16.sp,
                        color = rowTextColor,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clickable(role = Role.Button, onClick = { safely { onSend(msg) } })
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(divider))
            // Panel içi yazma kutusu + gönder düğmesi
            val canSend = canWrite && draft.isNotBlank()
            Row(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                BasicTextField(
                    value = draft,
                    onValueChange = { text ->
                        draft = text
                        if (!typingReported && text.isNotEmpty()) {
                            typingReported = true
                            safely(onStartTyping)
                        }
                    },
                    enabled = canWrite,
                    textStyle = TextStyle(color = rowTextColor, fontSize = 16.sp),
                    cursorBrush = SolidColor(AccentGreen),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    maxLines = 4,
                    modifier = Modifier.weight(1f),
                    decorationBox = { field ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color.White.copy(alpha = 0.10f))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (draft.isEmpty()) {
                                Text(
                                    if (canWrite) str(R.string.write_a_new_message) else str(R.string.hidden_number),
                                    fontSize = 16.sp,
                                    color = rowTextColor.copy(alpha = 0.55f)
                                )
                            }
                            field()
                        }
                    }
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (canSend) AccentGreen else Color.White.copy(alpha = 0.10f))
                        .clickable(enabled = canSend, role = Role.Button, onClick = { safely { onSend(draft.trim()) } }),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.Send,
                        contentDescription = str(R.string.send),
                        tint = if (canSend) Color.Black else Color.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
