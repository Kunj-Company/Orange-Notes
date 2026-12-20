package company.kunj.orangenotes.features.widget

import android.graphics.Bitmap
import company.kunj.orangenotes.core.AppGraph
import company.kunj.orangenotes.features.attachments.AttachmentBitmaps

/** Small, square, centre-cropped bitmaps for widget thumbnails (kept tiny: RemoteViews has a total bitmap budget). */
internal object WidgetImages {
    suspend fun square(attachmentId: String?, px: Int = 144): Bitmap? {
        if (attachmentId.isNullOrEmpty()) return null
        return runCatching {
            val a = AppGraph.repo.getAttachment(attachmentId) ?: return null
            val src = AttachmentBitmaps.load(a, px * 2) ?: return null
            val side = minOf(src.width, src.height)
            val crop = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
            Bitmap.createScaledBitmap(crop, px, px, true)
        }.getOrNull()
    }

    /** Wide banner (about 2.4:1) for the Note widget. */
    suspend fun banner(attachmentId: String?, widthPx: Int = 480): Bitmap? {
        if (attachmentId.isNullOrEmpty()) return null
        return runCatching {
            val a = AppGraph.repo.getAttachment(attachmentId) ?: return null
            val src = AttachmentBitmaps.load(a, widthPx) ?: return null
            val h = (src.width / 2.4f).toInt().coerceAtMost(src.height)
            val crop = Bitmap.createBitmap(src, 0, (src.height - h) / 2, src.width, h)
            val scale = widthPx.toFloat() / crop.width
            if (scale < 1f) Bitmap.createScaledBitmap(crop, widthPx, (crop.height * scale).toInt().coerceAtLeast(1), true) else crop
        }.getOrNull()
    }
}
