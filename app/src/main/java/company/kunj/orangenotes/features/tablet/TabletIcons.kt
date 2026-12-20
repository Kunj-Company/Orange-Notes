package company.kunj.orangenotes.features.tablet

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** SF "sidebar.left" look-alike: a rounded window with a narrow left column. */
val SidebarIcon: ImageVector by lazy {
    ImageVector.Builder("SidebarLeft", 24.dp, 24.dp, 24f, 24f).apply {
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.7f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
            moveTo(6f, 4.5f); horizontalLineTo(18f)
            arcToRelative(2.8f, 2.8f, 0f, false, true, 2.8f, 2.8f)
            verticalLineTo(16.7f)
            arcToRelative(2.8f, 2.8f, 0f, false, true, -2.8f, 2.8f)
            horizontalLineTo(6f)
            arcToRelative(2.8f, 2.8f, 0f, false, true, -2.8f, -2.8f)
            verticalLineTo(7.3f)
            arcToRelative(2.8f, 2.8f, 0f, false, true, 2.8f, -2.8f)
            close()
            moveTo(9.6f, 4.8f); verticalLineTo(19.2f)
        }
        path(stroke = SolidColor(Color.Black), strokeLineWidth = 1.5f, strokeLineCap = StrokeCap.Round) {
            moveTo(5.6f, 8.2f); horizontalLineTo(7.2f)
            moveTo(5.6f, 10.8f); horizontalLineTo(7.2f)
            moveTo(5.6f, 13.4f); horizontalLineTo(7.2f)
        }
    }.build()
}
