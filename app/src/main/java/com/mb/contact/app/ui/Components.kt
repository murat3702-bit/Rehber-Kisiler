package com.mb.contact.app.ui

import kotlin.math.roundToInt
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.foundation.layout.requiredSize
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.offset
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import android.content.Context
import android.graphics.BitmapFactory
import android.util.LruCache
import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Giden arama oku: tüm vurgu renklerinde ve temalarda sabit yeşil (yeşil temadaki değer). */
val OutgoingCallColor = Color(0xFF34C759)

/** Engellenmiş numara ikonu (kırmızı). */
val BlockedIconRed = Color(0xFFFF3B30)

/** Siyah (OLED) temada canlı, açık temada koyu yeşil. */
@Composable
fun callGreen(darkTheme: Boolean): Color = accentPalette(LocalAccent.current, darkTheme).call

/** BottomSheet aksiyon kutucuklarındaki ikon rengi (yeşil). */
@Composable
fun actionIconGreen(darkTheme: Boolean): Color = accentPalette(LocalAccent.current, darkTheme).action

/** Kişi detayındaki WhatsApp / e-posta / adres / özel gün ikonları: üstteki ana aksiyonlardan daha yumuşak yeşil. */
@Composable
fun detailSoftGreen(darkTheme: Boolean): Color = accentPalette(LocalAccent.current, darkTheme).soft

/** Satır sonundaki kopyala ikonları: göz yormayan nötr açık gri (koyu temada #A3A3A3). */
fun copyIconGray(darkTheme: Boolean): Color =
    if (darkTheme) Color(0xFFA3A3A3) else Color(0xFF757575)

/**
 * BottomSheet aksiyon kutucuklarındaki etiket rengi: koyu (OLED) temada beyaz.
 * Açık temada kutucuklar beyaz olduğundan yazı okunabilsin diye siyah kullanılır.
 */
fun actionLabelColor(darkTheme: Boolean): Color =
    if (darkTheme) Color(0xFFFFFFFF) else Color(0xFF000000)

private val AvatarPalette = listOf(
    Color(0xFFF4693B),
    Color(0xFF3B82F6),
    Color(0xFF10B981),
    Color(0xFF8B5CF6),
    Color(0xFFEC4899),
    Color(0xFF0EA5A4),
    Color(0xFFD97706)
)

/** Buton metinleri sabit/standart boyuttadır. */
@Composable
fun ButtonLabel(text: String) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
}

/**
 * Avatar önbelleği: aynı fotoğraf kaydırırken tekrar tekrar çözülmesin. Bitmap'ler en fazla ~192 px'e
 * (liste avatarı 56 dp, kart avatarı 72 dp için yeterli) küçültülerek (inSampleSize) çözülür; çözülemeyen adresler de hatırlanır.
 */
internal object AvatarCache {
    private const val TARGET_PX = 192
    private val cache = LruCache<String, ImageBitmap>(300)

    /** Fotoğraf değişince artar: URI aynı kalsa da avatarlar yeniden okunur. */
    var version by mutableIntStateOf(0)
        private set

    fun invalidate() {
        cache.evictAll()
        synchronized(this) { missing.clear() }
        version++
    }
    private val missing = HashSet<String>()

    /** Büyük avatarlar (arama ekranı) ayrı anahtarla, kendi boyutlarına göre çözülür. */
    private fun key(uri: String, targetPx: Int) = if (targetPx <= TARGET_PX) uri else "$uri#$targetPx"

    fun get(uri: String, targetPx: Int = TARGET_PX): ImageBitmap? = cache.get(key(uri, targetPx))

    @Synchronized
    fun isMissing(uri: String): Boolean = uri in missing

    fun load(context: Context, uri: String, targetPx: Int = TARGET_PX): ImageBitmap? {
        val target = maxOf(targetPx, TARGET_PX)
        val cacheKey = key(uri, target)
        cache.get(cacheKey)?.let { return it }
        val parsed = Uri.parse(uri)
        val result = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            while (longest / (sample * 2) >= target) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            context.contentResolver.openInputStream(parsed)?.use {
                BitmapFactory.decodeStream(it, null, opts)?.asImageBitmap()
            }
        } catch (e: Exception) {
            null
        }
        if (result != null) {
            cache.put(cacheKey, result)
        } else {
            synchronized(this) { missing += uri }
        }
        return result
    }
}

/**
 * Kişi adından rozet harfleri: ilk ad + son ad baş harfleri (tek kelimede tek harf), Türkçe büyük harfle.
 * "Soyad, Ad" biçimindeki adlar "Ad Soyad" sırasına çevrilir. Harf/rakam bulunamazsa boş döner.
 */
fun avatarInitials(name: String): String {
    val tr = java.util.Locale("tr")
    val ordered = if (name.contains(',')) {
        name.substringAfter(',').trim() + " " + name.substringBefore(',').trim()
    } else {
        name
    }
    val firsts = ordered.split(Regex("\\s+")).mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }
    if (firsts.isEmpty()) return ""
    val picked = if (firsts.size == 1) listOf(firsts.first()) else listOf(firsts.first(), firsts.last())
    return picked.joinToString("") { it.toString().uppercase(tr) }
}

/**
 * Dairesel kişi avatarı: rehber fotoğrafı varsa (önbellekli, küçültülmüş) onu, yoksa renkli daire + kişi ikonu gösterir.
 * [initials] true ise fotoğraf hiç yüklenmez/çizilmez; aynı renkli dairede kişinin baş harfleri gösterilir
 * (baş harf yoksa varsayılan kişi ikonu).
 */
@Composable
fun Avatar(name: String, photoUri: String?, size: Dp, highRes: Boolean = false, initials: Boolean = false) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // highRes: avatar kendi piksel boyutunda çözülür (büyük dairede bulanıklık olmasın).
    val targetPx = if (highRes) with(density) { size.roundToPx() } else 0
    // Önbellekte varsa ilk karede hazır gelir: kaydırırken yanıp sönme / yeniden çözme olmaz.
    val shownUri = if (initials) null else photoUri
    val bitmap by produceState<ImageBitmap?>(
        initialValue = shownUri?.let { AvatarCache.get(it, targetPx) },
        shownUri, targetPx, AvatarCache.version
    ) {
        val uri = shownUri
        if (uri == null) {
            value = null
            return@produceState
        }
        val hit = AvatarCache.get(uri, targetPx)
        if (hit != null) {
            value = hit
            return@produceState
        }
        value = null
        if (!AvatarCache.isMissing(uri)) {
            value = withContext(Dispatchers.IO) { AvatarCache.load(context, uri, targetPx) }
        }
    }
    val color = remember(name) { AvatarPalette[(name.hashCode() and 0x7fffffff) % AvatarPalette.size] }
    val bmp = bitmap

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color),
        contentAlignment = Alignment.Center
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val letters = if (initials) remember(name) { avatarInitials(name) } else ""
            if (letters.isNotEmpty()) {
                Text(
                    text = letters,
                    // Boyuta orantılı, sistem yazı ölçeğinden bağımsız; daire içinde ortalı.
                    style = TextStyle(
                        fontSize = with(density) { (size * if (letters.length > 1) 0.38f else 0.46f).toSp() },
                        lineHeight = with(density) { (size * 0.46f).toSp() },
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
                    ),
                    maxLines = 1
                )
            } else {
                Icon(
                    Icons.Rounded.Person,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.55f)
                )
            }
        }
    }
}

/**
 * Sağ kenardaki dikey harf şeridi. Dokununca/sürükleyince [onPick] ilgili harfle çağrılır.
 *
 * - Dokunma/sürükleme alanı görünür harf sütunundan geniştir ([TOUCH_WIDTH]); harfler sağ kenarda
 *   eskisi gibi durur, alanın geri kalanı görünmezdir.
 * - Dokunma yüksekliği şerit sınırlarına sabitlenir; uç harflerde sıçrama olmaz.
 * - Harf yalnızca değiştiğinde kaydırma ve hafif dokunsal geri bildirim tetiklenir.
 * - Şeride basılıyken harf, solda tema vurgu renginde büyük bir rozette gösterilir.
 */
@Composable
fun AlphabetStrip(
    letters: List<String>,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var heightPx by remember { mutableStateOf(0) }
    var active by remember { mutableStateOf<String?>(null) }
    var bubbleVisible by remember { mutableStateOf(false) }
    var bubbleLetter by remember { mutableStateOf("") }
    var bubbleCenterY by remember { mutableStateOf(0f) }
    var pressed by remember { mutableStateOf(false) }
    val currentLetters by rememberUpdatedState(letters)
    val currentOnPick by rememberUpdatedState(onPick)
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    fun pickAt(y: Float) {
        val list = currentLetters
        if (list.isEmpty()) return
        val h = if (heightPx > 0) heightPx else 1
        // Üst/alt sınırın dışındaki dokunuşlar ilk/son harfe sabitlenir.
        val cy = y.coerceIn(0f, (h - 1).toFloat())
        val idx = ((cy / h) * list.size).toInt().coerceIn(0, list.size - 1)
        val letter = list[idx]
        if (letter != active) {
            active = letter
            bubbleLetter = letter
            bubbleCenterY = (idx + 0.5f) / list.size * h
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            currentOnPick(letter)
        }
    }

    Box(
        modifier = modifier
            .width(TOUCH_WIDTH)
            .heightIn(max = (letters.size * 20).dp)
            .fillMaxHeight()
            .onSizeChanged { heightPx = it.height }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    pressed = true
                    bubbleVisible = true
                    pickAt(down.position.y)
                    do {
                        val event = awaitPointerEvent()
                        event.changes.forEach { change ->
                            if (change.pressed) {
                                pickAt(change.position.y)
                                change.consume()
                            }
                        }
                    } while (event.changes.any { it.pressed })
                    active = null
                    pressed = false
                    // Rozet çok kısa bir süre sonra sönerek kaybolur.
                    scope.launch {
                        delay(250L)
                        if (!pressed) bubbleVisible = false
                    }
                }
            }
    ) {
        // Görünür harf sütunu: sağ kenarda, eski genişlikte.
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(28.dp)
                .fillMaxHeight(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            letters.forEach { letter ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = letter,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.outline
                    )
                }
            }
        }

        // Harf rozeti: parmağın/şeridin solunda, seçili harfin hizasında.
        AnimatedVisibility(
            visible = bubbleVisible,
            enter = fadeIn(tween(60)),
            exit = fadeOut(tween(220)),
            // requiredSize: şeridin dar (40 dp) ölçüsü rozeti küçültmesin.
            modifier = Modifier.requiredSize(BUBBLE_SIZE).offset {
                val size = BUBBLE_SIZE.roundToPx()
                val gap = BUBBLE_GAP.roundToPx()
                val maxY = (heightPx - size).coerceAtLeast(0)
                IntOffset(
                    x = -(size + gap),
                    y = (bubbleCenterY - size / 2f).toInt().coerceIn(0, maxY)
                )
            }
        ) {
            Box(
                modifier = Modifier
                    .size(BUBBLE_SIZE)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                BubbleLetter(bubbleLetter, with(density) { BUBBLE_LETTER_SIZE.toPx() })
            }
        }
    }
}

/**
 * Rozet harfi: satır kutusu yerine harfin görünür (mürekkep) yüksekliği daire merkezine oturtulur.
 * Büyük harfler satır kutusunda yukarıda kalır; "İ", "Ğ", "Ö", "Ü" üstte, "Ç", "Ş" altta taşıntı yapar.
 * Bu taşıntılar em oranıyla hesaba katılır, böylece harfin tamamı dairenin tam ortasında görünür.
 */
@Composable
private fun BubbleLetter(letter: String, fontPx: Float) {
    var layout by remember(letter) { mutableStateOf<TextLayoutResult?>(null) }
    val capHeight = 0.70f
    val above = capHeight + when (letter) {
        "İ", "Ğ" -> 0.22f
        "Ö", "Ü" -> 0.20f
        else -> 0f
    }
    val below = when (letter) {
        "Ç", "Ş" -> 0.17f
        else -> 0f
    }
    val isLetter = letter.length == 1 && letter[0].isLetter()
    Text(
        text = letter,
        style = TextStyle(
            fontSize = with(LocalDensity.current) { fontPx.toSp() },
            lineHeight = with(LocalDensity.current) { fontPx.toSp() },
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onPrimary,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.Both
            )
        ),
        onTextLayout = { layout = it },
        modifier = Modifier.offset {
            val l = layout
            if (l == null || !isLetter) {
                IntOffset.Zero
            } else {
                // Taban çizgisi şu an: metin kutusunun tepesi + baseline. Hedef: mürekkep orta noktası = kutu ortası.
                val inkCenterAboveBaseline = (above - below) / 2f * fontPx
                val dy = inkCenterAboveBaseline + l.size.height / 2f - l.firstBaseline
                IntOffset(0, dy.roundToInt())
            }
        }
    )
}

/** Harf şeridinin görünmez dokunma alanı genişliği (görünür sütun 28 dp). */
private val TOUCH_WIDTH = 40.dp
private val BUBBLE_SIZE = 64.dp
private val BUBBLE_GAP = 20.dp
private val BUBBLE_LETTER_SIZE = 30.dp

/** İzin isteme ekranı (rehber ve arama geçmişi için ortak). */
@Composable
fun PermissionPrompt(
    title: String,
    message: String,
    buttonText: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            title,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = message,
            fontSize = 16.sp,
            lineHeight = 24.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onClick,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
        ) {
            ButtonLabel(buttonText)
        }
    }
}


// ---------------------------------------------------------------------------------------------
// Üst ikon şeridi: kompakt yükseklik + okunaklılık için yarı saydam zemin
// ---------------------------------------------------------------------------------------------

/** Üst ikon şeridinin (durum çubuğu hariç) kompakt yüksekliği; IconButton'un 48 dp dokunma alanı. */
val TopBarHeight = 48.dp

/** Listelerin üst boşluğu: durum çubuğu + ikon şeridi. İlk satır şeridin altında gizli kalmaz. */
@Composable
fun topBarInset(): Dp =
    WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + TopBarHeight

/**
 * Listenin üstünde yüzen ikon şeridi zemini: arkadan geçen yazılar ikonlarla karışmasın diye
 * %88 opak arka plan rengi, altta yumuşakça saydamlaşır. İçerik (ikonlar) her zaman net ve tıklanabilir.
 */
@Composable
fun TopScrim(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val bg = MaterialTheme.colorScheme.background
    Box(
        modifier.background(
            Brush.verticalGradient(
                0f to bg.copy(alpha = 0.88f),
                0.8f to bg.copy(alpha = 0.88f),
                1f to Color.Transparent
            )
        )
    ) { content() }
}
