package company.kunj.orangenotes.features.widget

import android.content.Context
import androidx.compose.ui.graphics.Color
import company.kunj.orangenotes.core.ui.ColorTheme
import company.kunj.orangenotes.core.ui.ColorThemes

/** The accent widgets draw with, kept in step with the app's colour theme by WidgetUpdater. */
internal object WidgetTheme {
    @Volatile var accentDay: Color = Color(0xFFFF8D28); private set
    @Volatile var accentNight: Color = Color(0xFFFF9230); private set
    @Volatile var onAccentDay: Color = Color.White; private set
    @Volatile var onAccentNight: Color = Color.White; private set

    /** Returns true when the colours changed. */
    fun apply(themeName: String, context: Context): Boolean {
        val t = ColorTheme.of(themeName)
        val day = ColorThemes.palette(t, false, context); val night = ColorThemes.palette(t, true, context)
        val changed = day.accent != accentDay || night.accent != accentNight
        accentDay = day.accent; accentNight = night.accent; onAccentDay = day.onAccent; onAccentNight = night.onAccent
        return changed
    }
}
