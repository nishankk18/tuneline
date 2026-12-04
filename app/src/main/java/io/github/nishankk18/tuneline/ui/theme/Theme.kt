package io.github.nishankk18.tuneline.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Typography
import androidx.tv.material3.darkColorScheme

/** One color theme. Every screen reads its colors through [Palette], so switching is instant. */
data class AppTheme(
    val id: String,
    val name: String,
    val description: String,
    val background: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val surfaceFocus: Color,
    /** Focus borders, highlights, the main button when focused. */
    val primary: Color,
    /** Selected/filled controls at rest (white text on top). */
    val primaryDeep: Color,
    /** Readable text/icons on [primary] (dark on light primaries like gold or white). */
    val onPrimary: Color,
    /** Progress bars, catch-up marks, small highlights. */
    val accent: Color,
    val text: Color,
    val textDim: Color,
    val textFaint: Color,
    /** Darkest tint, used with transparency behind overlays (menus, info bar, dialogs). */
    val overlay: Color,
)

object Themes {
    val Midnight = AppTheme(
        "midnight", "Midnight", "Navy and lavender",
        background = Color(0xFF0A0B12), surface = Color(0xFF141624), surfaceHigh = Color(0xFF1D2033), surfaceFocus = Color(0xFF2A2E48),
        primary = Color(0xFF8B7CFF), primaryDeep = Color(0xFF5B4BD6), onPrimary = Color.White, accent = Color(0xFF3DD9EB),
        text = Color(0xFFF3F4FA), textDim = Color(0xFFA6AAC2), textFaint = Color(0xFF6E7290), overlay = Color(0xFF070810),
    )
    val Amethyst = AppTheme(
        "amethyst", "Amethyst", "Purple on true black",
        background = Color(0xFF0C0B0E), surface = Color(0xFF17151B), surfaceHigh = Color(0xFF211E26), surfaceFocus = Color(0xFF2E2A35),
        primary = Color(0xFF9D7BFF), primaryDeep = Color(0xFF6A4BD6), onPrimary = Color.White, accent = Color(0xFFC4B5FD),
        text = Color(0xFFF4F2F7), textDim = Color(0xFFABA6B3), textFaint = Color(0xFF726D7A), overlay = Color(0xFF08070A),
    )
    val Cinema = AppTheme(
        "cinema", "Cinema", "Black with bold red",
        background = Color(0xFF0A0A0A), surface = Color(0xFF161616), surfaceHigh = Color(0xFF212121), surfaceFocus = Color(0xFF2E2E2E),
        primary = Color(0xFFE50914), primaryDeep = Color(0xFFB20710), onPrimary = Color.White, accent = Color(0xFFE50914),
        text = Color(0xFFF5F5F5), textDim = Color(0xFFA3A3A3), textFaint = Color(0xFF6B6B6B), overlay = Color(0xFF050505),
    )
    val Graphite = AppTheme(
        "graphite", "Graphite", "Minimal black and white",
        background = Color(0xFF0E0E0F), surface = Color(0xFF19191B), surfaceHigh = Color(0xFF242427), surfaceFocus = Color(0xFF333337),
        primary = Color(0xFFECECEC), primaryDeep = Color(0xFF4A4A50), onPrimary = Color(0xFF111111), accent = Color(0xFFFFFFFF),
        text = Color(0xFFF5F5F5), textDim = Color(0xFFA1A1A6), textFaint = Color(0xFF6A6A70), overlay = Color(0xFF070708),
    )
    val Gold = AppTheme(
        "gold", "Gold", "Charcoal with warm gold",
        background = Color(0xFF0F0E0C), surface = Color(0xFF1A1916), surfaceHigh = Color(0xFF25231F), surfaceFocus = Color(0xFF34312B),
        primary = Color(0xFFE5A00D), primaryDeep = Color(0xFF8A5E00), onPrimary = Color(0xFF1A1306), accent = Color(0xFFF2B632),
        text = Color(0xFFF6F3EE), textDim = Color(0xFFADA79C), textFaint = Color(0xFF746F66), overlay = Color(0xFF080706),
    )
    val Emerald = AppTheme(
        "emerald", "Emerald", "Near-black with green",
        background = Color(0xFF0B0F0D), surface = Color(0xFF151A17), surfaceHigh = Color(0xFF1F2521), surfaceFocus = Color(0xFF2B332E),
        primary = Color(0xFF1DB954), primaryDeep = Color(0xFF14833C), onPrimary = Color(0xFF04210F), accent = Color(0xFF1ED760),
        text = Color(0xFFF2F6F3), textDim = Color(0xFFA3ADA7), textFaint = Color(0xFF6A746E), overlay = Color(0xFF060907),
    )
    val Sunset = AppTheme(
        "sunset", "Sunset", "Warm dark with coral",
        background = Color(0xFF110C0A), surface = Color(0xFF1C1512), surfaceHigh = Color(0xFF271E1A), surfaceFocus = Color(0xFF362923),
        primary = Color(0xFFFF7A45), primaryDeep = Color(0xFFB5481C), onPrimary = Color(0xFF2A1105), accent = Color(0xFFFFB347),
        text = Color(0xFFFBF4F0), textDim = Color(0xFFB5A69E), textFaint = Color(0xFF7C6D65), overlay = Color(0xFF0A0605),
    )
    val Rose = AppTheme(
        "rose", "Rose", "Plum black with pink",
        background = Color(0xFF110B0E), surface = Color(0xFF1C1418), surfaceHigh = Color(0xFF271C22), surfaceFocus = Color(0xFF36272F),
        primary = Color(0xFFFF4F8B), primaryDeep = Color(0xFFB52A5C), onPrimary = Color.White, accent = Color(0xFFFF9EC0),
        text = Color(0xFFFBF2F6), textDim = Color(0xFFB5A3AC), textFaint = Color(0xFF7C6A73), overlay = Color(0xFF0A0608),
    )

    val all = listOf(Midnight, Amethyst, Cinema, Graphite, Gold, Emerald, Sunset, Rose)
    val Default = Cinema

    fun byId(id: String?): AppTheme = all.firstOrNull { it.id == id } ?: Default
}

/**
 * The active theme's colors. Backed by snapshot state, so anything drawn with these recomposes
 * when the theme changes.
 */
object Palette {
    var theme: AppTheme by mutableStateOf(Themes.Default)

    val Background get() = theme.background
    val Surface get() = theme.surface
    val SurfaceHigh get() = theme.surfaceHigh
    val SurfaceFocus get() = theme.surfaceFocus
    val Primary get() = theme.primary
    val PrimaryDeep get() = theme.primaryDeep
    val OnPrimary get() = theme.onPrimary
    val Accent get() = theme.accent
    val Text get() = theme.text
    val TextDim get() = theme.textDim
    val TextFaint get() = theme.textFaint
    /** Darkest tint for overlays; use with transparency. */
    val Overlay get() = theme.overlay
    val Scrim get() = theme.overlay.copy(alpha = 0.8f)
    val ScrimLight get() = theme.overlay.copy(alpha = 0.53f)

    // Status colors stay the same in every theme.
    val Live = Color(0xFFFF4D6A)
    val Divider = Color(0x22FFFFFF)
    val Success = Color(0xFF4ADE80)
    val Warning = Color(0xFFFBBF24)

    /** Text/icon color that reads on [background]: dark on the primary fill when it's light. */
    fun contentOn(background: Color): Color = if (background == theme.primary) theme.onPrimary else theme.text
}

/** Overscan-safe padding for 10-foot layouts. */
object Safe {
    val H = 48.dp
    val V = 27.dp
}

private val base = Typography()

private val typography = base.copy(
    displaySmall = base.displaySmall.copy(fontWeight = FontWeight.SemiBold),
    headlineLarge = base.headlineLarge.copy(fontWeight = FontWeight.SemiBold),
    headlineMedium = base.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
    headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium),
    bodyLarge = base.bodyLarge.copy(lineHeight = 22.sp),
    bodyMedium = base.bodyMedium.copy(lineHeight = 20.sp),
)

@Composable
fun IptvTheme(content: @Composable () -> Unit) {
    val theme = Palette.theme
    val colors = remember(theme) {
        darkColorScheme(
            primary = theme.primary,
            onPrimary = theme.onPrimary,
            primaryContainer = theme.primaryDeep,
            onPrimaryContainer = Color.White,
            secondary = theme.accent,
            onSecondary = Color.Black,
            background = theme.background,
            onBackground = theme.text,
            surface = theme.surface,
            onSurface = theme.text,
            surfaceVariant = theme.surfaceHigh,
            onSurfaceVariant = theme.textDim,
            inverseSurface = theme.text,
            inverseOnSurface = theme.background,
            error = Palette.Live,
            border = theme.primary,
        )
    }
    MaterialTheme(colorScheme = colors, typography = typography) {
        // Text outside a Surface would otherwise default to black.
        CompositionLocalProvider(LocalContentColor provides Palette.Text, content = content)
    }
}

val CaptionStyle get() = TextStyle(fontSize = 12.sp, color = Palette.TextDim)
