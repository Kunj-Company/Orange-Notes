package company.kunj.orangenotes.features.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.LocalSize
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Renders the capture widgets (Today, Reminders, Pinned, Capture) through RemoteViews to <tmp>/orange-shots/widget2-*.png. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CaptureWidgetShotTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private class Fixed(val body: @androidx.compose.runtime.Composable () -> Unit) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { body() }
    }

    private fun render(name: String, size: DpSize, body: @androidx.compose.runtime.Composable () -> Unit) = runBlocking {
        val rv = Fixed(body).compose(ctx, size = size)
        val v = rv.apply(ctx, FrameLayout(ctx))
        val d = ctx.resources.displayMetrics.density
        val w = (size.width.value * d).toInt(); val h = (size.height.value * d).toInt()
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val pad = (16 * d).toInt()
        val bmp = Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(0xFF5B7A99.toInt()); c.translate(pad.toFloat(), pad.toFloat()); v.draw(c)
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "widget2-$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun today() {
        val s = CaptureWidgetPreviews.sampleToday(LocalDate.of(2026, 12, 21))
        render("today-small", DpSize(160.dp, 170.dp)) { TodayWidgetContent(s, LocalSize.current) }
        render("today-medium", DpSize(320.dp, 170.dp)) { TodayWidgetContent(s, LocalSize.current) }
        render("today-large", DpSize(320.dp, 340.dp)) { TodayWidgetContent(s, LocalSize.current) }
        render("today-empty", DpSize(160.dp, 170.dp)) { TodayWidgetContent(CaptureWidgetMapper.today(LocalDate.of(2026, 12, 21), null, emptyList()), LocalSize.current) }
    }

    @Test fun reminders() {
        val s = CaptureWidgetPreviews.sampleReminders
        render("reminders-small", DpSize(160.dp, 170.dp)) { RemindersWidgetContent(s, LocalSize.current) }
        render("reminders-large", DpSize(320.dp, 340.dp)) { RemindersWidgetContent(s, LocalSize.current) }
        render("reminders-empty", DpSize(160.dp, 170.dp)) { RemindersWidgetContent(RemindersWidgetState(emptyList(), 0, 0), LocalSize.current) }
    }

    @Test fun pinned() {
        val s = PinnedState(CaptureWidgetPreviews.samplePinned, emptyMap())
        render("pinned-medium", DpSize(320.dp, 170.dp)) { PinnedNotesContent(s, LocalSize.current) }
        render("pinned-large", DpSize(320.dp, 340.dp)) { PinnedNotesContent(s, LocalSize.current) }
        render("pinned-small", DpSize(160.dp, 170.dp)) { PinnedNotesContent(s, LocalSize.current) }
        val thumb = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888).apply {
            val c = Canvas(this)
            c.drawColor(0xFF7FB3D5.toInt())
            c.drawCircle(100f, 44f, 22f, android.graphics.Paint().apply { color = 0xFFFFE08A.toInt() })
            c.drawRect(0f, 96f, 144f, 144f, android.graphics.Paint().apply { color = 0xFF4E8F5A.toInt() })
        }
        val withThumb = PinnedState(CaptureWidgetPreviews.samplePinned, mapOf("p1" to thumb, "p4" to thumb))
        render("pinned-large-thumbs", DpSize(320.dp, 340.dp)) { PinnedNotesContent(withThumb, LocalSize.current) }
        render("pinned-medium-thumbs", DpSize(320.dp, 170.dp)) { PinnedNotesContent(withThumb, LocalSize.current) }
    }

    @Test fun capture() {
        render("capture-1x1", DpSize(76.dp, 76.dp)) { CaptureWidgetContent(LocalSize.current) }
        render("capture-2x1", DpSize(160.dp, 76.dp)) { CaptureWidgetContent(LocalSize.current) }
        render("capture-2x2", DpSize(160.dp, 170.dp)) { CaptureWidgetContent(LocalSize.current) }
    }
}
