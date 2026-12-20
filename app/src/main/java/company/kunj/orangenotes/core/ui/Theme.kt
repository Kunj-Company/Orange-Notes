package company.kunj.orangenotes.core.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import company.kunj.orangenotes.core.data.ThemeMode
import company.kunj.orangenotes.core.model.ParagraphStyle

/** iOS-style semantic palette with an orange accent where Apple Notes uses yellow. Read via OrangeTheme.colors. */
@Immutable
data class OrangeColors(
    val isDark: Boolean,
    val accent: Color,
    val onAccent: Color,
    val groupedBackground: Color,
    val card: Color,
    val paper: Color,
    val label: Color,
    val secondaryLabel: Color,
    val tertiaryLabel: Color,
    val separator: Color,
    val fill: Color,
    val red: Color, val blue: Color, val purple: Color, val pink: Color, val mint: Color, val green: Color,
    val gray: Color, val gray3: Color,
    val glassTint: Color,
    val glassStroke: Color,
    /** Fixed orange for the "orange" highlight, whatever the theme's accent is. */
    val orange: Color = if (isDark) Color(0xFFFF9230) else Color(0xFFFF8D28),
) {
    /** Highlight hue by name from HighlightColors. */
    fun highlight(name: String?): Color = when (name) {
        "purple" -> purple; "pink" -> pink; "mint" -> mint; "blue" -> blue; else -> orange
    }
}

val LightOrangeColors = OrangeColors(
    isDark = false, accent = Color(0xFFFF8D28), onAccent = Color.White,
    groupedBackground = Color(0xFFF2F2F7), card = Color.White, paper = Color.White,
    label = Color.Black, secondaryLabel = Color(0x993C3C43), tertiaryLabel = Color(0x4D3C3C43),
    separator = Color(0x4A3C3C43), fill = Color(0xFFE5E5EA),
    red = Color(0xFFFF383C), blue = Color(0xFF0088FF), purple = Color(0xFFCB30E0), pink = Color(0xFFFF2D55),
    mint = Color(0xFF00C8B3), green = Color(0xFF34C759), gray = Color(0xFF8E8E93), gray3 = Color(0xFFC7C7CC),
    glassTint = Color(0xB8FFFFFF), glassStroke = Color(0x99FFFFFF),
)

val DarkOrangeColors = OrangeColors(
    isDark = true, accent = Color(0xFFFF9230), onAccent = Color.White,
    groupedBackground = Color.Black, card = Color(0xFF1C1C1E), paper = Color.Black,
    label = Color.White, secondaryLabel = Color(0x99EBEBF5), tertiaryLabel = Color(0x4DEBEBF5),
    separator = Color(0x99545458), fill = Color(0xFF2C2C2E),
    red = Color(0xFFFF4245), blue = Color(0xFF0091FF), purple = Color(0xFFDB34F2), pink = Color(0xFFFF375F),
    mint = Color(0xFF00DAC3), green = Color(0xFF30D158), gray = Color(0xFF8E8E93), gray3 = Color(0xFF48484A),
    glassTint = Color(0x99282828), glassStroke = Color(0x33FFFFFF),
)

val LocalOrangeColors = staticCompositionLocalOf { LightOrangeColors }

/** The light variant of the current colour theme (used for "light note backgrounds" in dark mode). */
val LocalLightThemeColors = staticCompositionLocalOf { LightOrangeColors }

/** iOS Dynamic Type sizes ("Large") in sp. */
object OrangeType {
    val largeTitle = TextStyle(fontSize = 34.sp, fontWeight = FontWeight.Bold, lineHeight = 41.sp)
    val title2 = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
    val title3 = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp)
    val headline = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
    val body = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp)
    val callout = TextStyle(fontSize = 16.sp, lineHeight = 21.sp)
    val subheadline = TextStyle(fontSize = 15.sp, lineHeight = 20.sp)
    val footnote = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
    val caption = TextStyle(fontSize = 12.sp, lineHeight = 16.sp)

    /** Editor paragraph styles. */
    fun paragraph(style: ParagraphStyle): TextStyle = when (style) {
        ParagraphStyle.TITLE -> TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp)
        ParagraphStyle.HEADING -> TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp)
        ParagraphStyle.SUBHEADING -> TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 25.sp)
        ParagraphStyle.BODY -> body
        ParagraphStyle.MONOSPACED -> TextStyle(fontSize = 16.sp, fontFamily = FontFamily.Monospace, lineHeight = 22.sp)
    }
}

object OrangeTheme {
    val colors: OrangeColors @Composable get() = LocalOrangeColors.current
}

@Composable
fun OrangeTheme(mode: ThemeMode = ThemeMode.SYSTEM, colorTheme: String = ColorTheme.ORANGE.name, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val context = androidx.compose.ui.platform.LocalContext.current
    val theme = ColorTheme.of(colorTheme)
    val target = androidx.compose.runtime.remember(theme, dark) { ColorThemes.palette(theme, dark, context) }
    val light = androidx.compose.runtime.remember(theme) { ColorThemes.palette(theme, false, context) }
    // Switching theme or light/dark morphs the main colours over a short tween instead of snapping.
    val spec = androidx.compose.animation.core.tween<Color>(380)
    @Composable fun anim(c: Color) = androidx.compose.animation.animateColorAsState(c, spec, label = "theme").value
    val c = target.copy(
        accent = anim(target.accent), onAccent = anim(target.onAccent), groupedBackground = anim(target.groupedBackground),
        card = anim(target.card), paper = anim(target.paper), label = anim(target.label), fill = anim(target.fill),
        glassTint = anim(target.glassTint),
    )
    val m3 = if (dark) darkColorScheme(primary = c.accent, onPrimary = c.onAccent, background = c.groupedBackground, surface = c.card, onSurface = c.label, onBackground = c.label, error = c.red, surfaceContainer = c.card, surfaceContainerHigh = c.fill, secondary = c.accent, tertiary = c.accent)
    else lightColorScheme(primary = c.accent, onPrimary = c.onAccent, background = c.groupedBackground, surface = c.card, onSurface = c.label, onBackground = c.label, error = c.red, surfaceContainer = c.card, surfaceContainerHigh = c.card, secondary = c.accent, tertiary = c.accent)
    CompositionLocalProvider(LocalOrangeColors provides c, LocalLightThemeColors provides light) {
        MaterialTheme(colorScheme = m3, content = content)
    }
}
