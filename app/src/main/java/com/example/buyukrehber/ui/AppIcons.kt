package com.example.buyukrehber.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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

object AppIcons {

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
