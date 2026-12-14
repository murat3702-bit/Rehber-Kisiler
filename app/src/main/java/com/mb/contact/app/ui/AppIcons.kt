package com.mb.contact.app.ui

import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.unit.dp

/**
 * material-icons-core içinde olmayan iki sade ikon (mesaj balonu, kopyala).
 * Ağır "material-icons-extended" bağımlılığını eklememek için yol verisiyle tanımlanır.
 */
private fun simpleIcon(name: String, pathData: String): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(pathData),
        fill = SolidColor(Color.Black)
    ).build()

/**
 * İnce çizgili (outline) ikon: dolgu yok, 1.8 birimlik yuvarlak uçlu çizgi. Kişi detay ekranındaki
 * WhatsApp / e-posta / adres / özel gün / kopyala ikonları için; renk Icon(tint = ...) ile verilir.
 */
private fun outlineIcon(name: String, pathData: String, strokeWidth: Float = 1.8f): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addPath(
        pathData = addPathNodes(pathData),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).build()

/**
 * Gelen arama düğmelerindeki yuvarlak hatlı, dolgun ahize. Aynı yol; Reddet'te yatay (0°),
 * Cevapla'da 225° döndürülmüş (kulaklık sol üstte, ağızlık sağ altta).
 */
private const val ROUNDED_HANDSET =
    "M12,8.5C7.9,8.5 4.6,9.7 2.9,11.3C2.3,11.9 2.1,12.8 2.5,13.6L3.1,14.8C3.5,15.5 4.3,15.8 5.1,15.6L7.6,14.9C8.3,14.7 8.8,14.1 8.8,13.4L8.9,11.9C10.9,11.4 13.1,11.4 15.1,11.9L15.2,13.4C15.2,14.1 15.7,14.7 16.4,14.9L18.9,15.6C19.7,15.8 20.5,15.5 20.9,14.8L21.5,13.6C21.9,12.8 21.7,11.9 21.1,11.3C19.4,9.7 16.1,8.5 12,8.5Z"

private fun handsetIcon(name: String, rotation: Float): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).addGroup(rotate = rotation, pivotX = 12f, pivotY = 12f)
        .addPath(pathData = addPathNodes(ROUNDED_HANDSET), fill = SolidColor(Color.Black))
        .clearGroup()
        .build()

object AppIcons {

    /** Çizgili mesaj balonu (WhatsApp "Mesaj gönder"). */
    val OutlinedMessage: ImageVector by lazy {
        outlineIcon(
            "OutlinedMessage",
            "M5,3h14c1.1,0 2,0.9 2,2v10c0,1.1 -0.9,2 -2,2H8l-5,4V5c0,-1.1 0.9,-2 2,-2z" +
                "M7.5,8h9M7.5,12h5.5"
        )
    }

    /** Çizgili telefon ahizesi (WhatsApp "Sesli ara"). */
    val OutlinedCall: ImageVector by lazy {
        outlineIcon(
            "OutlinedCall",
            "M21,16.92v3a2,2 0 0 1 -2.18,2 19.79,19.79 0 0 1 -8.63,-3.07 19.5,19.5 0 0 1 -6,-6 19.79,19.79 0 0 1 -3.07,-8.67A2,2 0 0 1 3.11,2h3a2,2 0 0 1 2,1.72 12.84,12.84 0 0 0 0.7,2.81 2,2 0 0 1 -0.45,2.11L7.09,9.91a16,16 0 0 0 6,6l1.27,-1.27a2,2 0 0 1 2.11,-0.45 12.84,12.84 0 0 0 2.81,0.7A2,2 0 0 1 21,16.92z"
        )
    }

    /** Çizgili video kamera (WhatsApp "Görüntülü ara"). */
    val OutlinedVideocam: ImageVector by lazy {
        outlineIcon(
            "OutlinedVideocam",
            "M3,6h11c1.1,0 2,0.9 2,2v8c0,1.1 -0.9,2 -2,2H3c-1.1,0 -2,-0.9 -2,-2V8c0,-1.1 0.9,-2 2,-2z" +
                "M23,7.5l-7,4.5 7,4.5z"
        )
    }

    /** Çizgili zarf (e-posta). */
    val OutlinedMail: ImageVector by lazy {
        outlineIcon(
            "OutlinedMail",
            "M4,4h16c1.1,0 2,0.9 2,2v12c0,1.1 -0.9,2 -2,2H4c-1.1,0 -2,-0.9 -2,-2V6c0,-1.1 0.9,-2 2,-2z" +
                "M22,6l-10,7L2,6"
        )
    }

    /** Çizgili konum iğnesi (adres). */
    val OutlinedLocation: ImageVector by lazy {
        outlineIcon(
            "OutlinedLocation",
            "M20,10c0,6.5 -8,12 -8,12s-8,-5.5 -8,-12a8,8 0 0 1 16,0z" +
                "M12,7a3,3 0 1 0 0,6a3,3 0 1 0 0,-6z"
        )
    }

    /** Çizgili hediye kutusu (doğum günü ve özel günler). */
    val OutlinedGift: ImageVector by lazy {
        outlineIcon(
            "OutlinedGift",
            "M20,12v10H4V12M2,7h20v5H2zM12,22V7" +
                "M12,7H7.5a2.5,2.5 0 0 1 0,-5C11,2 12,7 12,7z" +
                "M12,7h4.5a2.5,2.5 0 0 0 0,-5C13,2 12,7 12,7z"
        )
    }

    /** Çizgili kopyala (iki sayfa). */
    val OutlinedCopy: ImageVector by lazy {
        outlineIcon(
            "OutlinedCopy",
            "M11,9h8c1.1,0 2,0.9 2,2v8c0,1.1 -0.9,2 -2,2h-8c-1.1,0 -2,-0.9 -2,-2v-8c0,-1.1 0.9,-2 2,-2z" +
                "M5,15H4c-1.1,0 -2,-0.9 -2,-2V4c0,-1.1 0.9,-2 2,-2h9c1.1,0 2,0.9 2,2v1"
        )
    }

    /** Dolu mesaj balonu. */
    val MessageBubble: ImageVector by lazy {
        simpleIcon(
            "MessageBubble",
            "M20,2H4c-1.1,0 -2,0.9 -2,2v18l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2z"
        )
    }

    /** Üst üste iki sayfa (kopyala). */
    val ContentCopy: ImageVector by lazy {
        simpleIcon(
            "ContentCopy",
            "M16,1L4,1c-1.1,0 -2,0.9 -2,2v14h2L4,3h12L16,1z" +
                "M19,5L8,5c-1.1,0 -2,0.9 -2,2v14c0,1.1 0.9,2 2,2h11c1.1,0 2,-0.9 2,-2L21,7c0,-1.1 -0.9,-2 -2,-2z" +
                "M19,21L8,21L8,7h11v14z"
        )
    }

    /** Video kamera (Icons.Rounded.Videocam karşılığı; material-icons-extended gerektirmez). */
    val Videocam: ImageVector by lazy {
        simpleIcon(
            "Videocam",
            "M17,10.5V7c0,-0.55 -0.45,-1 -1,-1H4c-0.55,0 -1,0.45 -1,1v10c0,0.55 0.45,1 1,1h12c0.55,0 1,-0.45 1,-1v-3.5l4,4v-11l-4,4z"
        )
    }

    /**
     * Satırlı sohbet balonu: WhatsApp bölümünü çağrıştıran genel bir ikon (yeşil tonla boyanır;
     * marka logosunun kopyası değildir).
     */
    val ChatCall: ImageVector by lazy {
        simpleIcon(
            "ChatCall",
            "M20,2H4c-1.1,0 -1.99,0.9 -1.99,2L2,22l4,-4h14c1.1,0 2,-0.9 2,-2V4c0,-1.1 -0.9,-2 -2,-2z" +
                "M6,9h12v2H6V9zM14,14H6v-2h8v2zM18,8H6V6h12v2z"
        )
    }

    /** Üste dayalı ok (en üste taşı). */
    val MoveToTop: ImageVector by lazy {
        simpleIcon(
            "MoveToTop",
            "M8,11h3v10h2V11h3l-4,-4 -4,4zM4,3v2h16V3H4z"
        )
    }

    /** Noktalı tuş takımı (3×3 + alt nokta). */
    val Dialpad: ImageVector by lazy {
        simpleIcon(
            "Dialpad",
            "M12,19c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" +
                "M6,1c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" +
                "M6,7c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" +
                "M6,13c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" +
                "M18,5c1.1,0 2,-0.9 2,-2s-0.9,-2 -2,-2 -2,0.9 -2,2 0.9,2 2,2z" +
                "M12,13c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" +
                "M18,13c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" +
                "M18,7c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" +
                "M12,7c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z" +
                "M12,1c-1.1,0 -2,0.9 -2,2s0.9,2 2,2 2,-0.9 2,-2 -0.9,-2 -2,-2z"
        )
    }

    /** Son aramalar (saat + geri dönen ok; geçmiş). */
    val RecentCalls: ImageVector by lazy {
        simpleIcon(
            "RecentCalls",
            "M13,3c-4.97,0 -9,4.03 -9,9L1,12l3.89,3.89 0.07,0.14L9,12L6,12c0,-3.87 3.13,-7 7,-7s7,3.13 7,7 -3.13,7 -7,7" +
                "c-1.93,0 -3.68,-0.79 -4.94,-2.06l-1.42,1.42C8.27,19.99 10.51,21 13,21c4.97,0 9,-4.03 9,-9s-4.03,-9 -9,-9z" +
                "M12,8v5l4.28,2.54 0.72,-1.21 -3.5,-2.08L13.5,8L12,8z"
        )
    }

    // ---- Yüzen kapsül çubuk ikonları (Samsung tuş takımı çubuğu görünümü) ----

    /** Kapsül: noktalı tuş takımı (3×3 + alttaki tek nokta), dolgulu. */
    val CapsuleKeypad: ImageVector by lazy {
        simpleIcon(
            "CapsuleKeypad",
            "M5.65,3.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM10.65,3.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM15.65,3.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM5.65,8.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM10.65,8.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM15.65,8.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM5.65,13.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM10.65,13.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM15.65,13.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0zM10.65,18.5a1.35,1.35 0 1,0 2.7,0a1.35,1.35 0 1,0 -2.7,0z"
        )
    }

    /** Kapsül: ince çizgili ahize + sağ üste kıvrılan ok (son aramalar). */
    val CapsuleRecents: ImageVector by lazy {
        ImageVector.Builder(
            name = "CapsuleRecents",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            group(scaleX = 0.8f, scaleY = 0.8f, translationX = 0.4f, translationY = 2.6f) {
                addPath(
                    pathData = addPathNodes(
                        "M22,16.92v3a2,2 0 0,1 -2.18,2 19.79,19.79 0 0,1 -8.63,-3.07 19.5,19.5 0 0,1 -6,-6 " +
                            "19.79,19.79 0 0,1 -3.07,-8.67A2,2 0 0,1 4.11,2h3a2,2 0 0,1 2,1.72 12.84,12.84 0 0,0 0.7,2.81 " +
                            "2,2 0 0,1 -0.45,2.11L8.09,9.91a16,16 0 0,0 6,6l1.27,-1.27a2,2 0 0,1 2.11,-0.45 " +
                            "12.84,12.84 0 0,0 2.81,0.7A2,2 0 0,1 22,16.92z"
                    ),
                    fill = null,
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.9f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round
                )
            }
            addPath(
                pathData = addPathNodes("M11,9.6C11.4,7.2 13.6,5.8 18.2,5.4M15.6,3.2L18.6,5.3L16.8,8.4"),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }.build()
    }

    /** Kapsül: ince çizgili kişi (daire kafa + düz tabanlı omuz kubbesi). */
    val CapsuleContacts: ImageVector by lazy {
        outlineIcon(
            "CapsuleContacts",
            "M12,3.6a3.7,3.7 0 1,0 0.001,0z" +
                "M4.6,19.6v-0.6c0,-2.7 3.2,-4.6 7.4,-4.6s7.4,1.9 7.4,4.6v0.6z",
            strokeWidth = 1.6f
        )
    }

    /**
     * Çağrı kaydı simgesi: yuvarlak köşeli çerçeve içinde çift makara (kaset / sesli mesaj biçimi).
     * Çizgi ikon (dolgu yok, 2 birim kalınlık); diğer kontrol ikonlarıyla aynı 24 birimlik alan ve 28 dp boyut.
     * Renk Icon(tint = ...) ile verilir: kapalıyken beyaz, kayıtta kırmızı.
     */
    val RecordTape: ImageVector by lazy {
        ImageVector.Builder(
            name = "RecordTape",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Çerçeve
            addPath(
                pathData = addPathNodes("M5.5,5H18.5a3,3 0 0,1 3,3V16a3,3 0 0,1 -3,3H5.5a3,3 0 0,1 -3,-3V8a3,3 0 0,1 3,-3Z"),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
            // Sol ve sağ makara
            addPath(
                pathData = addPathNodes("M6.7,10.8a1.8,1.8 0 1,0 3.6,0a1.8,1.8 0 1,0 -3.6,0Z"),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
            addPath(
                pathData = addPathNodes("M13.7,10.8a1.8,1.8 0 1,0 3.6,0a1.8,1.8 0 1,0 -3.6,0Z"),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
            // Makaraları birleştiren alt çizgi
            addPath(
                pathData = addPathNodes("M8.5,14.6H15.5"),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }.build()
    }

    /**
     * Çağrı kaydı mikrofonu: yalnızca beyaz mikrofon (daire arka planı çağıran tarafta çizilir;
     * pasif gri #808080, kayıtta kırmızı #F44336). 512 birimlik görünüm alanı, daireyle birebir oranlı.
     */
    val RecordMic: ImageVector by lazy {
        ImageVector.Builder(
            name = "RecordMic",
            defaultWidth = 56.dp,
            defaultHeight = 56.dp,
            viewportWidth = 512f,
            viewportHeight = 512f
        ).apply {
            // Kapsül gövde
            addPath(
                pathData = addPathNodes("M187,157a69,69 0 0,1 138,0V253a69,69 0 0,1 -138,0Z"),
                fill = SolidColor(Color.White)
            )
            // U şeklindeki tutucu (yuvarlak uçlu çizgi)
            addPath(
                pathData = addPathNodes("M159,201V272a97,97 0 0,0 194,0V201"),
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 22f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
            // Sap
            addPath(
                pathData = addPathNodes("M245,368H267V402H245Z"),
                fill = SolidColor(Color.White)
            )
            // Taban
            addPath(
                pathData = addPathNodes("M190,426V410a12,12 0 0,1 12,-12H310a12,12 0 0,1 12,12V426Z"),
                fill = SolidColor(Color.White)
            )
        }.build()
    }

    /** Aşağı ok (akordiyon başlığı; açıkken döndürülür). */
    val ExpandMore: ImageVector by lazy {
        simpleIcon("ExpandMore", "M16.59,8.59L12,13.17 7.41,8.59 6,10l6,6 6,-6z")
    }

    /** Engelle (daire + çapraz çizgi). */
    val Block: ImageVector by lazy {
        simpleIcon(
            "Block",
            "M12,2C6.48,2 2,6.48 2,12s4.48,10 10,10 10,-4.48 10,-10S17.52,2 12,2zM4,12c0,-4.42 3.58,-8 8,-8 1.85,0 3.55,0.63 4.9,1.69L5.69,16.9C4.63,15.55 4,13.85 4,12z" +
                "M12,20c-1.85,0 -3.55,-0.63 -4.9,-1.69L18.31,7.1C19.37,8.45 20,10.15 20,12 20,16.42 16.42,20 12,20z"
        )
    }

    /** Kişi ekle (artı işaretli kişi). */
    val PersonAdd: ImageVector by lazy {
        simpleIcon(
            "PersonAdd",
            "M15,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4z" +
                "M6,10V7H4v3H1v2h3v3h2v-3h3v-2H6z" +
                "M15,14c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z"
        )
    }

    /** Çizgili yıldız (Favoriye ekle). */
    val StarOutline: ImageVector by lazy {
        outlineIcon(
            "StarOutline",
            "M12,3.4L14.6,9L20.6,9.7L16.1,13.8L17.4,19.7L12,16.7L6.6,19.7L7.9,13.8L3.4,9.7L9.4,9Z",
            strokeWidth = 1.9f
        )
    }

    /** Çizgili çöp kutusu (Sil). */
    val TrashOutline: ImageVector by lazy {
        outlineIcon(
            "TrashOutline",
            "M4,7H20M10,11V17M14,11V17M6,7L7,19C7.1,20.1 8,21 9.1,21H14.9C16,21 16.9,20.1 17,19L18,7" +
                "M9,7V4.6C9,4.3 9.3,4 9.6,4H14.4C14.7,4 15,4.3 15,4.6V7",
            strokeWidth = 1.9f
        )
    }

    /** Çöp kutusu (sil). */
    val Delete: ImageVector by lazy {
        simpleIcon(
            "Delete",
            "M6,19c0,1.1 0.9,2 2,2h8c1.1,0 2,-0.9 2,-2V7H6v12zM19,4h-3.5l-1,-1h-5l-1,1H5v2h14V4z"
        )
    }

    /** Sesli mesaj (iki makara). */
    val Voicemail: ImageVector by lazy {
        simpleIcon(
            "Voicemail",
            "M18.5,6C15.46,6 13,8.46 13,11.5c0,1.33 0.47,2.55 1.26,3.5H9.74C10.53,14.05 11,12.83 11,11.5 11,8.46 8.54,6 5.5,6S0,8.46 0,11.5 2.46,17 5.5,17h13c3.04,0 5.5,-2.46 5.5,-5.5S21.54,6 18.5,6z" +
                "M5.5,15C3.57,15 2,13.43 2,11.5S3.57,8 5.5,8 9,9.57 9,11.5 7.43,15 5.5,15z" +
                "M18.5,15c-1.93,0 -3.5,-1.57 -3.5,-3.5S16.57,8 18.5,8 22,9.57 22,11.5 20.43,15 18.5,15z"
        )
    }

    /** Geri silme tuşu. */
    val Backspace: ImageVector by lazy {
        simpleIcon(
            "Backspace",
            "M22,3H7c-0.69,0 -1.23,0.35 -1.59,0.88L0,12l5.41,8.11c0.36,0.53 0.9,0.89 1.59,0.89h15" +
                "c1.1,0 2,-0.9 2,-2V5c0,-1.1 -0.9,-2 -2,-2zM22,19H7.07L2.4,12l4.66,-7H22v14z" +
                "M10.41,17L14,13.41 17.59,17 19,15.59 15.41,12 19,8.41 17.59,7 14,10.59 10.41,7 9,8.41 12.59,12 9,15.59z"
        )
    }

    /** Giden arama oku (sağ üst). */
    val CallMade: ImageVector by lazy {
        simpleIcon("CallMade", "M9,5v2h6.59L4,18.59 5.41,20 17,8.41V15h2V5z")
    }

    /** Gelen arama oku (sol alt). */
    val CallReceived: ImageVector by lazy {
        simpleIcon("CallReceived", "M20,5.41L18.59,4 7,15.59V9H5v10h10v-2H8.41z")
    }

    /** Reddedilen arama: ince halka + çapraz çizgi; oklarla aynı ölçü ve kalınlık (2 birim). */
    val CallRejected: ImageVector by lazy {
        simpleIcon(
            "CallRejected",
            "M12,4a8,8 0,1 1,0 16a8,8 0,1 1,0 -16z" +
                "M12,6a6,6 0,1 0,0 12a6,6 0,1 0,0 -12z" +
                "M6.34,16.24L16.24,6.34L17.66,7.76L7.76,17.66z"
        )
    }

    /** Cevapsız arama oku. */
    val CallMissed: ImageVector by lazy {
        simpleIcon("CallMissed", "M19.59,7L12,14.59 6.41,9H11V7H3v8h2v-4.59l7,7 9,-9z")
    }

    /* Arama geçmişi iki renkli simgeleri: ahize ve ok ayrı katmandır, renk Icon(tint) ile verilir. */

    /** Giden arama oku ↗ (ahizenin sağ üst boşluğunda). */
    val LogArrowOut: ImageVector by lazy { strokeIcon("LogArrowOut", "M13.5,10.5L20,4M15,4h5v5") }

    /** Gelen arama oku ↙. */
    val LogArrowIn: ImageVector by lazy { strokeIcon("LogArrowIn", "M20.5,3.5L14,10M14,5v5h5") }

    /** Cevapsız arama: yatık ahizenin üstündeki kırık ok. */
    val LogArrowMissed: ImageVector by lazy { strokeIcon("LogArrowMissed", "M18,3.5L12.5,9L7,3.5M7,7.5v-4h4") }

    /** Cevapsız arama ahizesi (aşağı alınmış yatık ahize). */
    val LogMissedHandset: ImageVector by lazy {
        ImageVector.Builder("LogMissedHandset", 24.dp, 24.dp, 24f, 24f)
            .addGroup(scaleX = 0.9f, scaleY = 0.9f, pivotX = 12f, pivotY = 12f, translationY = 5f)
            .addPath(pathData = CallEnd.root.first().let { (it as VectorPath).pathData }, fill = SolidColor(Color.Black))
            .clearGroup()
            .build()
    }

    private fun strokeIcon(name: String, pathData: String): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
            .addPath(
                pathData = addPathNodes(pathData),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
            .build()

    /** Telefon ahizesi (dolu). */
    val Phone: ImageVector by lazy {
        simpleIcon(
            "Phone",
            "M6.62,10.79c1.44,2.83 3.76,5.14 6.59,6.59l2.2,-2.2c0.27,-0.27 0.67,-0.36 1.02,-0.24 1.12,0.37 2.33,0.57 3.57,0.57 0.55,0 1,0.45 1,1V20c0,0.55 -0.45,1 -1,1 -9.39,0 -17,-7.61 -17,-17 0,-0.55 0.45,-1 1,-1h3.5c0.55,0 1,0.45 1,1 0,1.25 0.2,2.45 0.57,3.57 0.11,0.35 0.03,0.74 -0.25,1.02l-2.2,2.2z"
        )
    }

    /** Aramayı kapat (yatık ahize). */
    val CallEnd: ImageVector by lazy {
        simpleIcon(
            "CallEnd",
            "M12,9c-1.6,0 -3.15,0.25 -4.6,0.72v3.1c0,0.39 -0.23,0.74 -0.56,0.9 -0.98,0.49 -1.87,1.12 -2.66,1.85 -0.18,0.18 -0.43,0.28 -0.7,0.28 -0.28,0 -0.53,-0.11 -0.71,-0.29L0.29,13.08c-0.18,-0.17 -0.29,-0.42 -0.29,-0.7 0,-0.28 0.11,-0.53 0.29,-0.71C3.34,8.78 7.46,7 12,7s8.66,1.78 11.71,4.67c0.18,0.18 0.29,0.43 0.29,0.71 0,0.28 -0.11,0.53 -0.29,0.71l-2.48,2.48c-0.18,0.18 -0.43,0.29 -0.71,0.29 -0.27,0 -0.52,-0.11 -0.7,-0.28 -0.79,-0.74 -1.69,-1.36 -2.67,-1.85 -0.33,-0.16 -0.56,-0.5 -0.56,-0.9v-3.1C15.15,9.25 13.6,9 12,9z"
        )
    }

    /** Gelen arama: Cevapla (yuvarlak hatlı, eğik ahize). */
    val IncomingAnswer: ImageVector by lazy { handsetIcon("IncomingAnswer", 225f) }

    /** Gelen arama: Reddet (yuvarlak hatlı, yatık ahize). */
    val IncomingDecline: ImageVector by lazy { handsetIcon("IncomingDecline", 0f) }

    /** Beklet (iki dikey çubuk). */
    val Pause: ImageVector by lazy {
        simpleIcon("Pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")
    }

    /** Bluetooth. */
    val Bluetooth: ImageVector by lazy {
        simpleIcon(
            "Bluetooth",
            "M17.71,7.71L12,2h-1v7.59L6.41,5 5,6.41 10.59,12 5,17.59 6.41,19 11,14.41V22h1l5.71,-5.71 -4.3,-4.29 4.3,-4.29zM13,5.83l1.88,1.88L13,9.59V5.83zM14.88,16.29L13,18.17v-3.76l1.88,1.88z"
        )
    }

    /** Hoparlör (ses dalgalı). */
    val VolumeUp: ImageVector by lazy {
        simpleIcon(
            "VolumeUp",
            "M3,9v6h4l5,5V4L7,9H3zM16.5,12c0,-1.77 -1.02,-3.29 -2.5,-4.03v8.05c1.48,-0.73 2.5,-2.25 2.5,-4.02zM14,3.23v2.06c2.89,0.86 5,3.54 5,6.71s-2.11,5.85 -5,6.71v2.06c4.01,-0.91 7,-4.49 7,-8.77s-2.99,-7.86 -7,-8.77z"
        )
    }

    /** Mikrofon (açık). */
    val Mic: ImageVector by lazy {
        simpleIcon(
            "Mic",
            "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3zM17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z"
        )
    }

    /** Mikrofon (kapalı / sessiz). */
    val MicOff: ImageVector by lazy {
        simpleIcon(
            "MicOff",
            "M19,11h-1.7c0,0.74 -0.16,1.43 -0.43,2.05l1.23,1.23c0.56,-0.98 0.9,-2.09 0.9,-3.28zM14.98,11.17c0,-0.06 0.02,-0.11 0.02,-0.17V5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v0.18l5.98,5.99zM4.27,3L3,4.27l6.01,6.01V11c0,1.66 1.33,3 2.99,3 0.22,0 0.44,-0.03 0.65,-0.08l1.66,1.66c-0.71,0.33 -1.5,0.52 -2.31,0.52 -2.76,0 -5.3,-2.1 -5.3,-5.1H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c0.91,-0.13 1.77,-0.45 2.54,-0.9L19.73,21 21,19.73 4.27,3z"
        )
    }
}
