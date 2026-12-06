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
}
