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

/** Renders the widget layouts (fixed content) through RemoteViews to PNGs in <tmp>/orange-shots for review. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetShotTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private class Fixed(val body: @androidx.compose.runtime.Composable () -> Unit) : GlanceAppWidget() {
        override val sizeMode = SizeMode.Exact
        override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent { body() }
    }

    private fun render(name: String, size: DpSize, body: @androidx.compose.runtime.Composable () -> Unit) = runBlocking {
        val rv = Fixed(body).compose(ctx, size = size)
        val parent = FrameLayout(ctx)
        val v = rv.apply(ctx, parent)
        val d = ctx.resources.displayMetrics.density
        val w = (size.width.value * d).toInt(); val h = (size.height.value * d).toInt()
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
        val pad = (16 * d).toInt()
        val bmp = Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(0xFF5B7A99.toInt()); c.translate(pad.toFloat(), pad.toFloat()); v.draw(c)
        val dir = File(System.getProperty("java.io.tmpdir"), "orange-shots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val folder = FolderState("Notes", 12, WidgetPreviews.sampleRows, emptyMap())

    @Test fun folderWidgets() {
        render("widget-folder-medium", DpSize(320.dp, 170.dp)) { FolderWidgetContent(folder, "", LocalSize.current) }
        render("widget-folder-small", DpSize(160.dp, 170.dp)) { FolderWidgetContent(folder, "", LocalSize.current) }
        render("widget-folder-empty", DpSize(160.dp, 170.dp)) { FolderWidgetContent(FolderState("Work", 0, emptyList(), emptyMap()), "", LocalSize.current) }
    }

    @Test fun noteAndQuickWidgets() {
        val note = NoteState(WidgetPreviews.sampleNote, null)
        render("widget-note", DpSize(160.dp, 170.dp)) { NoteWidgetContent("x", note, LocalSize.current) }
        render("widget-note-large", DpSize(320.dp, 340.dp)) { NoteWidgetContent("x", note, LocalSize.current) }
        render("widget-quick-wide", DpSize(320.dp, 90.dp)) { QuickActionsContent(LocalSize.current, emptyList()) }
        render("widget-quick-large", DpSize(320.dp, 340.dp)) { QuickActionsContent(LocalSize.current, WidgetPreviews.sampleRows.take(3)) }
    }
}
