package com.bitchat.android.core.ui.icon

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** RelayAid shield and mesh glyph; legacy accessor retained for existing callers. */
val BitChatIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "RelayAid", defaultWidth = 24.dp, defaultHeight = 24.dp,
        viewportWidth = 64f, viewportHeight = 64f,
    ).apply {
        group(translationX = -22f, translationY = -22f) {
            path(fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 4f) {
                moveTo(54f, 28f)
                lineTo(76f, 37f)
                lineTo(76f, 52f)
                curveTo(76f, 66f, 66f, 76f, 54f, 81f)
                curveTo(42f, 76f, 32f, 66f, 32f, 52f)
                lineTo(32f, 37f)
                close()
                moveTo(43f, 48f)
                lineTo(65f, 48f)
                lineTo(54f, 66f)
                close()
            }
            for ((x, y) in listOf(43f to 48f, 65f to 48f, 54f to 66f)) {
                path(fill = SolidColor(Color.Black)) {
                    moveTo(x + 5f, y)
                    arcTo(5f, 5f, 0f, true, false, x - 5f, y)
                    arcTo(5f, 5f, 0f, true, false, x + 5f, y)
                    close()
                }
            }
        }
    }.build()
}
