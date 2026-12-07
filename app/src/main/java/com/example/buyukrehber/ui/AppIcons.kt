package com.example.buyukrehber.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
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
private fun outlineIcon(name: String, pathData: String): ImageVector =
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
        strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round
    ).build()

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

    /** Cevapsız arama oku. */
    val CallMissed: ImageVector by lazy {
        simpleIcon("CallMissed", "M19.59,7L12,14.59 6.41,9H11V7H3v8h2v-4.59l7,7 9,-9z")
    }
}
