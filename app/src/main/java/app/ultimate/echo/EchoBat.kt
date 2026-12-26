package app.ultimate.echo

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

internal val EchoBat by lazy {
    ImageVector.Builder("EchoBat", 24.dp, 24.dp, 24f, 24f).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(0f, 5f)
            quadTo(6f, 5f, 9.5f, 10f)
            lineTo(10f, 5f)
            lineTo(11.5f, 7.5f)
            lineTo(12.5f, 7.5f)
            lineTo(14f, 5f)
            lineTo(14.5f, 10f)
            quadTo(18f, 5f, 24f, 5f)
            quadTo(21f, 8f, 22f, 13f)
            quadTo(18f, 11f, 17f, 16f)
            quadTo(14f, 14f, 12f, 20f)
            quadTo(10f, 14f, 7f, 16f)
            quadTo(6f, 11f, 2f, 13f)
            quadTo(3f, 8f, 0f, 5f)
            close()
        }
    }.build()
}
