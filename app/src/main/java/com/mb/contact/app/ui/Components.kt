package com.mb.contact.app.ui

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

/** Giden arama oku: vurgu rengi (varsayılan yeşil). */
@Composable
fun outgoingCallColor(darkTheme: Boolean): Color = accentPalette(LocalAccent.current, darkTheme).outgoing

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

/** Dairesel kişi avatarı: rehber fotoğrafı varsa (önbellekli, küçültülmüş) onu, yoksa renkli daire + kişi ikonu gösterir. */
@Composable
fun Avatar(name: String, photoUri: String?, size: Dp, highRes: Boolean = false) {
    val context = LocalContext.current
    val density = LocalDensity.current
    // highRes: avatar kendi piksel boyutunda çözülür (büyük dairede bulanıklık olmasın).
    val targetPx = if (highRes) with(density) { size.roundToPx() } else 0
    // Önbellekte varsa ilk karede hazır gelir: kaydırırken yanıp sönme / yeniden çözme olmaz.
    val bitmap by produceState<ImageBitmap?>(
        initialValue = photoUri?.let { AvatarCache.get(it, targetPx) },
        photoUri, targetPx, AvatarCache.version
    ) {
        val uri = photoUri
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
            Icon(
                Icons.Rounded.Person,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(size * 0.55f)
            )
        }
    }
}

/**
 * Sağ kenardaki dikey harf şeridi. Dokununca/sürükleyince [onPick] ilgili harfle çağrılır.
 */
@Composable
fun AlphabetStrip(
    letters: List<String>,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var heightPx by remember { mutableStateOf(0) }
    var active by remember { mutableStateOf<String?>(null) }
    val currentLetters by rememberUpdatedState(letters)
    val currentOnPick by rememberUpdatedState(onPick)

    fun pickAt(y: Float) {
        val list = currentLetters
        if (list.isEmpty()) return
        val h = if (heightPx > 0) heightPx else 1
        val idx = ((y / h) * list.size).toInt().coerceIn(0, list.size - 1)
        val letter = list[idx]
        if (letter != active) {
            active = letter
            currentOnPick(letter)
        }
    }

    Column(
        modifier = modifier
            .width(28.dp)
            .heightIn(max = (letters.size * 20).dp)
            .fillMaxHeight()
            .onSizeChanged { heightPx = it.height }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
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
                }
            },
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
}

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
