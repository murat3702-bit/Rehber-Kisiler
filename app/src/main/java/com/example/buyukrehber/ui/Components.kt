package com.example.buyukrehber.ui

import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Siyah (OLED) temada canlı, açık temada koyu yeşil. */
fun callGreen(darkTheme: Boolean): Color =
    if (darkTheme) Color(0xFF4ADE80) else Color(0xFF2E7D32)

/** BottomSheet aksiyon kutucuklarındaki ikon rengi (yeşil). */
fun actionIconGreen(darkTheme: Boolean): Color =
    if (darkTheme) Color(0xFF34C759) else Color(0xFF2E7D32)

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

/** Dairesel kişi avatarı: rehber fotoğrafı varsa onu, yoksa renkli daire + kişi ikonu gösterir. */
@Composable
fun Avatar(name: String, photoUri: String?, size: Dp) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, photoUri) {
        value = if (photoUri == null) {
            null
        } else {
            withContext(Dispatchers.IO) {
                try {
                    context.contentResolver.openInputStream(Uri.parse(photoUri))?.use { stream ->
                        BitmapFactory.decodeStream(stream)?.asImageBitmap()
                    }
                } catch (e: Exception) {
                    null
                }
            }
        }
    }
    val color = AvatarPalette[(name.hashCode() and 0x7fffffff) % AvatarPalette.size]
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
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
