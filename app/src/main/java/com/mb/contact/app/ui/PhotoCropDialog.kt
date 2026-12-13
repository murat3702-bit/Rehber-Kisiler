package com.mb.contact.app.ui

import com.mb.contact.app.str
import com.mb.contact.app.R
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

private const val MAX_SOURCE = 2048
private const val MAX_OUTPUT = 720

/** ImageDecoder EXIF yönünü kendisi uygular. */
private fun decode(context: Context, uri: Uri): Bitmap =
    ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > MAX_SOURCE) {
            val ratio = MAX_SOURCE.toFloat() / longest
            decoder.setTargetSize(
                (info.size.width * ratio).roundToInt().coerceAtLeast(1),
                (info.size.height * ratio).roundToInt().coerceAtLeast(1)
            )
        }
    }

/** Seçilen kare alanı JPEG olarak üretir (saydam alanlar beyaz olur). */
private fun crop(src: Bitmap, left: Float, top: Float, size: Float): ByteArray {
    val out = size.roundToInt().coerceIn(1, MAX_OUTPUT)
    val result = Bitmap.createBitmap(out, out, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(result)
    canvas.drawColor(android.graphics.Color.WHITE)
    val k = out / size
    canvas.drawBitmap(
        src, null,
        RectF(-left * k, -top * k, (src.width - left) * k, (src.height - top) * k),
        Paint(Paint.FILTER_BITMAP_FLAG)
    )
    return ByteArrayOutputStream().also { result.compress(Bitmap.CompressFormat.JPEG, 92, it) }.toByteArray()
}

/** Sürükle / iki parmakla yakınlaştır; yalnızca "Kaydet" ile sonuç döner. */
@Composable
fun PhotoCropDialog(uri: Uri, onCancel: () -> Unit, onConfirm: (ByteArray) -> Unit) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    // null: yükleniyor
    val loaded by produceState<Result<Bitmap>?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching { decode(context, uri) } }
    }
    val bitmap = loaded?.getOrNull()
    var zoom by remember(uri) { mutableFloatStateOf(1f) }
    // Çerçevenin merkezine denk gelen görsel noktası (görsel pikseli).
    var center by remember(uri) { mutableStateOf<Offset?>(null) }
    var side by remember { mutableFloatStateOf(0f) }

    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = colors.background) {
            Column(
                Modifier.fillMaxSize().padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    str(R.string.drag_and_pinch_with_two),
                    fontSize = 18.sp, color = colors.onSurface
                )
                BoxWithConstraints(
                    Modifier.weight(1f).fillMaxWidth().padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val boxSide = minOf(maxWidth, maxHeight)
                    side = with(LocalDensity.current) { boxSide.toPx() }
                    if (bitmap == null) {
                        Text(
                            if (loaded == null) str(R.string.loading) else str(R.string.couldn_t_open_the_image),
                            color = colors.onSurfaceVariant
                        )
                    } else {
                        val image = remember(bitmap) { bitmap.asImageBitmap() }
                        ComposeCanvas(
                            Modifier
                                .fillMaxWidth(boxSide / maxWidth)
                                .aspectRatio(1f)
                                .clipToBounds()
                                .pointerInput(bitmap) {
                                    detectTransformGestures { centroid, pan, gestureZoom, _ ->
                                        val w = size.width.toFloat()
                                        val base = w / minOf(bitmap.width, bitmap.height)
                                        val old = base * zoom
                                        val newZoom = (zoom * gestureZoom).coerceIn(1f, 8f)
                                        val new = base * newZoom
                                        val c = center ?: Offset(bitmap.width / 2f, bitmap.height / 2f)
                                        val fromMiddle = centroid - Offset(w / 2f, w / 2f)
                                        val moved = c + fromMiddle / old - (fromMiddle + pan) / new
                                        val half = w / new / 2f
                                        center = Offset(
                                            moved.x.coerceIn(half, maxOf(half, bitmap.width - half)),
                                            moved.y.coerceIn(half, maxOf(half, bitmap.height - half))
                                        )
                                        zoom = newZoom
                                    }
                                }
                        ) {
                            val scale = size.width / minOf(bitmap.width, bitmap.height) * zoom
                            val c = center ?: Offset(bitmap.width / 2f, bitmap.height / 2f)
                            val topLeft = Offset(size.width / 2f - c.x * scale, size.height / 2f - c.y * scale)
                            drawImage(
                                image,
                                dstOffset = IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()),
                                dstSize = IntSize((bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt())
                            )
                            // Dairenin dışı karartılır: kartta ve listede görünecek alan.
                            val shade = Path().apply {
                                fillType = PathFillType.EvenOdd
                                addRect(Rect(Offset.Zero, size))
                                addOval(Rect(Offset.Zero, size))
                            }
                            drawPath(shade, Color.Black.copy(alpha = 0.6f))
                            drawCircle(Color.White, radius = size.width / 2f - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = onCancel) { Text(str(R.string.cancel_2), fontSize = 18.sp) }
                    Button(
                        enabled = bitmap != null && side > 0f,
                        onClick = {
                            bitmap?.let { b ->
                                val size = minOf(b.width, b.height) / zoom
                                val c = center ?: Offset(b.width / 2f, b.height / 2f)
                                onConfirm(crop(b, c.x - size / 2f, c.y - size / 2f, size))
                            }
                        }
                    ) { Text(str(R.string.save), fontSize = 18.sp) }
                }
            }
        }
    }
}
