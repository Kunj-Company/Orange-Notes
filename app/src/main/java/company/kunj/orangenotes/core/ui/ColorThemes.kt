package company.kunj.orangenotes.core.ui

import android.content.Context
import android.os.Build
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Colour themes. Each one is an accent (light / dark) and, for some, its own paper and background tones; everything else
 * keeps the iOS system palette. Stored by name in AppSettings.colorTheme, so removing or renaming one falls back to ORANGE.
 */
enum class ColorTheme(val title: String, val subtitle: String) {
    ORANGE("Orange", "The original"),
    CLASSIC("Classic", "Notes yellow"),
    SAKURA("Sakura", "Cherry blossom pink"),
    MATCHA("Matcha", "Calm tea green"),
    OCEAN("Ocean", "Deep sea blue"),
    LAVENDER("Lavender", "Soft violet"),
    GRAPHITE("Graphite", "Quiet monochrome"),
    PAPER("Paper", "Warm sepia pages"),
    KUNJ("Kunj", "Off-white, ink and orange"),
    MIDNIGHT("Midnight", "Navy nights, sky blue"),
    WALLPAPER("Wallpaper", "Follows your wallpaper");

    /** Wallpaper colours need Android 12. */
    val available: Boolean get() = this != WALLPAPER || Build.VERSION.SDK_INT >= 31

    companion object {
        fun of(name: String?): ColorTheme = entries.firstOrNull { it.name == name }?.takeIf { it.available } ?: ORANGE
    }
}

object ColorThemes {
    /** The full palette for [theme] in light or dark. [context] is needed only for WALLPAPER. */
    fun palette(theme: ColorTheme, dark: Boolean, context: Context? = null): OrangeColors {
        val base = if (dark) DarkOrangeColors else LightOrangeColors
        fun accent(light: Long, darkC: Long, onLight: Color = Color.White, onDark: Color = Color.White) =
            base.copy(accent = Color(if (dark) darkC else light), onAccent = if (dark) onDark else onLight)
        return when (theme) {
            ColorTheme.ORANGE -> base
            ColorTheme.CLASSIC -> accent(0xFFE3A400, 0xFFFFD60A, onLight = Color(0xFF1C1C1E), onDark = Color(0xFF1C1C1E))
            ColorTheme.SAKURA -> accent(0xFFE8457A, 0xFFFF6A9B)
            ColorTheme.MATCHA -> accent(0xFF2E9C5A, 0xFF4CCB7C)
            ColorTheme.OCEAN -> accent(0xFF0A72F0, 0xFF3D9BFF)
            ColorTheme.LAVENDER -> accent(0xFF7B5BE6, 0xFFA48BFF)
            ColorTheme.GRAPHITE -> accent(0xFF3A3A3C, 0xFFD1D1D6, onDark = Color(0xFF1C1C1E))
            ColorTheme.PAPER -> if (dark) base.copy(
                accent = Color(0xFFDB9A5C), groupedBackground = Color(0xFF16130F), card = Color(0xFF231F19), paper = Color(0xFF16130F),
                label = Color(0xFFF3ECDF), fill = Color(0xFF2E2921), separator = Color(0x99554D40), glassTint = Color(0x99272219),
            ) else base.copy(
                accent = Color(0xFFA8622A), groupedBackground = Color(0xFFF2ECE1), card = Color(0xFFFBF7EF), paper = Color(0xFFFBF7EF),
                label = Color(0xFF221D16), fill = Color(0xFFE8E0D0), separator = Color(0x4A5A4A33), glassTint = Color(0xC2FBF7EF),
            )
            ColorTheme.KUNJ -> if (dark) base.copy(
                accent = Color(0xFFFF8F3A), groupedBackground = Color(0xFF0D0D0C), card = Color(0xFF1B1A18), paper = Color(0xFF0D0D0C),
                label = Color(0xFFF5F2EA), fill = Color(0xFF2A2825),
            ) else base.copy(
                accent = Color(0xFFFF7A1A), groupedBackground = Color(0xFFF3F0E7), card = Color(0xFFFCFAF4), paper = Color(0xFFFCFAF4),
                label = Color(0xFF111111), fill = Color(0xFFE7E2D5), glassTint = Color(0xC2FCFAF4),
            )
            ColorTheme.MIDNIGHT -> if (dark) base.copy(
                accent = Color(0xFF64B5FF), groupedBackground = Color(0xFF090E1A), card = Color(0xFF131B2C), paper = Color(0xFF090E1A),
                fill = Color(0xFF1D2740), separator = Color(0x99344263), glassTint = Color(0x99162038),
            ) else base.copy(
                accent = Color(0xFF2F6BD8), groupedBackground = Color(0xFFEDF1F7), card = Color.White, paper = Color.White, fill = Color(0xFFDDE3EE),
            )
            ColorTheme.WALLPAPER -> {
                if (context == null || Build.VERSION.SDK_INT < 31) base
                else {
                    val scheme = if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
                    base.copy(accent = scheme.primary, onAccent = scheme.onPrimary)
                }
            }
        }
    }
}
