package com.anand.notes.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/*
 * Midnight Plum - deep purple and near-black, with a soft lilac light mode.
 *
 * Ported from midnight-plum.css. Token names follow the CSS custom properties
 * (--bg, --surface, --ink, --accent, --c-plum ...) so the two stay easy to compare.
 *
 * Use it through MidnightPlumTheme(darkTheme) { ... }. Inside, read tokens with
 * MaterialTheme.plum, or through the standard MaterialTheme.colorScheme roles.
 */

@Immutable
class PlumPalette(
    val isDark: Boolean,
    /** Page background (--bg) and the slightly lifted variant (--bg-2). */
    val bg: Color,
    val bg2: Color,
    /** Cards, sheets and rows (--surface) and the raised fills (--surface-2, --surface-3). */
    val surface: Color,
    val surface2: Color,
    val surface3: Color,
    /** Hairline borders (--line) and stronger borders (--line-2). */
    val line: Color,
    val line2: Color,
    /** Main text (--ink) through to the faintest text (--ink-4). */
    val ink: Color,
    val ink2: Color,
    val ink3: Color,
    val ink4: Color,
    /** Plum highlight (--accent) and the two gradient stops (--accent-2, --accent-3). */
    val accent: Color,
    val accent2: Color,
    val accent3: Color,
    /** --accent-soft: the translucent accent wash used for pressed and selected states. */
    val accentSoft: Color,
    /** --accent-soft flattened onto its usual surface, for places that need an opaque colour. */
    val accentContainer: Color,
    val onAccent: Color,
    /** Gradient and text colour of the primary call-to-action (.btn.primary). */
    val ctaBrush: Brush,
    val onCta: Color,
    val glow: Color,
    val danger: Color,
    /** --danger flattened onto the surface, for opaque error containers. */
    val dangerContainer: Color,
    val ok: Color,
    val warn: Color,
    val scrim: Color,
    /** Note / card colours in the order plum, rose, coral, amber, sage, teal, ocean, slate. */
    val noteColors: List<Color>,
    /** The soft purple glow behind top areas (--hero): two radial washes. */
    private val heroInner: Color,
    private val heroMid: Color,
    private val heroMidStop: Float,
    private val heroSecondary: Color
) {
    /**
     * Card colour for a note category. The app has no per-note colour yet, so each built-in
     * category maps to one of the Midnight Plum note colours and custom categories get a
     * stable colour derived from their name.
     */
    fun categoryColor(category: String): Color = noteColors[
        when (category) {
            "General" -> 0
            "Personal" -> 1
            "Important" -> 2
            "Ideas" -> 3
            "Home" -> 4
            "Work" -> 6
            else -> (category.hashCode() and Int.MAX_VALUE) % noteColors.size
        }
    ]

    internal fun heroLayers(): HeroLayers = HeroLayers(heroInner, heroMid, heroMidStop, heroSecondary)
}

internal class HeroLayers(
    val inner: Color,
    val mid: Color,
    val midStop: Float,
    val secondary: Color
)

val PlumDark = PlumPalette(
    isDark = true,
    bg = Color(0xFF0C0911),
    bg2 = Color(0xFF120D19),
    surface = Color(0xFF17111F),
    surface2 = Color(0xFF1F1729),
    surface3 = Color(0xFF2A2036),
    line = Color(0xFFE8D8FF).copy(alpha = 0.09f),
    line2 = Color(0xFFE8D8FF).copy(alpha = 0.16f),
    ink = Color(0xFFF4EEFB),
    ink2 = Color(0xFFBFB3CE),
    ink3 = Color(0xFF8C809C),
    ink4 = Color(0xFF5F5570),
    accent = Color(0xFFB98CFF),
    accent2 = Color(0xFF8B5CF6),
    accent3 = Color(0xFF5B2EB8),
    accentSoft = Color(0xFFB98CFF).copy(alpha = 0.14f),
    accentContainer = Color(0xFF2E223E),
    onAccent = Color(0xFF170A2A),
    ctaBrush = Brush.linearGradient(
        0f to Color(0xFFC29BFF),
        0.6f to Color(0xFF8B5CF6),
        1f to Color(0xFF6D3FD0)
    ),
    onCta = Color(0xFF12061F),
    glow = Color(0xFF8B5CF6).copy(alpha = 0.32f),
    danger = Color(0xFFFF7A8A),
    dangerContainer = Color(0xFF37202E),
    ok = Color(0xFF6EE7A8),
    warn = Color(0xFFFFC66E),
    scrim = Color(0xFF05020A).copy(alpha = 0.62f),
    noteColors = listOf(
        Color(0xFF2B1A40), Color(0xFF3A1A2B), Color(0xFF3B2019), Color(0xFF372A12),
        Color(0xFF1B2C21), Color(0xFF12302E), Color(0xFF16263F), Color(0xFF23242C)
    ),
    heroInner = Color(0xFF7B4BD0).copy(alpha = 0.38f),
    heroMid = Color(0xFF4A2380).copy(alpha = 0.16f),
    heroMidStop = 0.38f,
    heroSecondary = Color(0xFFB95AC8).copy(alpha = 0.16f)
)

val PlumLight = PlumPalette(
    isDark = false,
    bg = Color(0xFFFAF7FD),
    bg2 = Color(0xFFF3EEF9),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFF4EFFA),
    surface3 = Color(0xFFE9E1F3),
    line = Color(0xFF3C1E64).copy(alpha = 0.09f),
    line2 = Color(0xFF3C1E64).copy(alpha = 0.16f),
    ink = Color(0xFF1C1325),
    ink2 = Color(0xFF594C69),
    ink3 = Color(0xFF85799A),
    ink4 = Color(0xFFB3A9C2),
    accent = Color(0xFF6D3FD0),
    accent2 = Color(0xFF7C4DE0),
    accent3 = Color(0xFF4E22A8),
    accentSoft = Color(0xFF6D3FD0).copy(alpha = 0.10f),
    accentContainer = Color(0xFFF0ECFA),
    onAccent = Color(0xFFFFFFFF),
    ctaBrush = Brush.linearGradient(
        0f to Color(0xFF7C4DE0),
        1f to Color(0xFF4E22A8)
    ),
    onCta = Color(0xFFFFFFFF),
    glow = Color(0xFF7C4DE0).copy(alpha = 0.22f),
    danger = Color(0xFFD33A55),
    dangerContainer = Color(0xFFF9E3E7),
    ok = Color(0xFF1E9E61),
    warn = Color(0xFFB7791F),
    scrim = Color(0xFF1C102A).copy(alpha = 0.38f),
    noteColors = listOf(
        Color(0xFFEFE5FC), Color(0xFFFCE6EF), Color(0xFFFDE9E2), Color(0xFFFBF1D8),
        Color(0xFFE4F2E7), Color(0xFFDDF2F0), Color(0xFFE2EBFB), Color(0xFFECEDF2)
    ),
    heroInner = Color(0xFFA078F0).copy(alpha = 0.26f),
    heroMid = Color(0xFFA078F0).copy(alpha = 0.08f),
    heroMidStop = 0.40f,
    heroSecondary = Color(0xFFE696DC).copy(alpha = 0.18f)
)

fun plumPalette(dark: Boolean): PlumPalette = if (dark) PlumDark else PlumLight

val LocalPlum = staticCompositionLocalOf { PlumDark }

/** Midnight Plum tokens for the current theme: `MaterialTheme.plum.accent`, `.ink2`, ... */
val MaterialTheme.plum: PlumPalette
    @Composable
    @ReadOnlyComposable
    get() = LocalPlum.current

/**
 * The soft purple glow behind top areas (the CSS --hero background): the page colour with two
 * radial washes, one from the top-left and one from the top-right edge.
 */
fun Modifier.plumHero(palette: PlumPalette): Modifier = drawBehind {
    val hero = palette.heroLayers()
    val w = size.width
    val h = size.height
    drawRect(palette.bg)
    drawRect(
        Brush.radialGradient(
            0f to hero.inner,
            hero.midStop to hero.mid,
            0.7f to Color.Transparent,
            center = Offset(w * 0.15f, -h * 0.10f),
            radius = (w * 1.2f + h * 0.7f) / 2f
        )
    )
    drawRect(
        Brush.radialGradient(
            0f to hero.secondary,
            0.6f to Color.Transparent,
            center = Offset(w * 1.10f, 0f),
            radius = (w * 0.9f + h * 0.6f) / 2f
        )
    )
}

// ---------------------------------------------------------------- type

/** Noto Serif (the system serif) for display text, Roboto (the system sans) for everything else. */
private val PlumSerif = FontFamily.Serif
private val PlumSans = FontFamily.SansSerif

val PlumTypography = Typography(
    displayLarge = TextStyle(fontFamily = PlumSerif, fontWeight = FontWeight.Medium, fontSize = 44.sp, lineHeight = 48.sp, letterSpacing = (-0.02).em),
    displayMedium = TextStyle(fontFamily = PlumSerif, fontWeight = FontWeight.Medium, fontSize = 38.sp, lineHeight = 41.sp, letterSpacing = (-0.02).em),
    displaySmall = TextStyle(fontFamily = PlumSerif, fontWeight = FontWeight.Medium, fontSize = 34.sp, lineHeight = 37.sp, letterSpacing = (-0.02).em),
    headlineLarge = TextStyle(fontFamily = PlumSerif, fontWeight = FontWeight.Medium, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.02).em),
    headlineMedium = TextStyle(fontFamily = PlumSerif, fontWeight = FontWeight.Medium, fontSize = 26.sp, lineHeight = 30.sp, letterSpacing = (-0.01).em),
    headlineSmall = TextStyle(fontFamily = PlumSerif, fontWeight = FontWeight.Medium, fontSize = 22.sp, lineHeight = 27.sp, letterSpacing = (-0.01).em),
    titleLarge = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.SemiBold, fontSize = 19.sp, lineHeight = 25.sp, letterSpacing = (-0.01).em),
    titleMedium = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp),
    labelLarge = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.01.em),
    labelMedium = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = PlumSans, fontWeight = FontWeight.Medium, fontSize = 11.5.sp, lineHeight = 16.sp, letterSpacing = 0.02.em)
)

// ---------------------------------------------------------------- shapes (--r-sm / md / lg / xl)

val PlumShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

// ---------------------------------------------------------------- Material 3 colour roles

private fun PlumPalette.toColorScheme(): ColorScheme = if (isDark) {
    darkColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = accent,
        inversePrimary = accent3,
        secondary = accent2,
        onSecondary = Color.White,
        secondaryContainer = surface3,
        onSecondaryContainer = ink,
        tertiary = accent,
        onTertiary = onAccent,
        tertiaryContainer = surface2,
        onTertiaryContainer = ink,
        background = bg,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surface2,
        onSurfaceVariant = ink2,
        // Midnight Plum uses flat surfaces; tinting with the surface colour itself switches
        // Material's tonal-elevation overlay off.
        surfaceTint = surface,
        inverseSurface = ink,
        inverseOnSurface = bg,
        error = danger,
        onError = onAccent,
        errorContainer = dangerContainer,
        onErrorContainer = danger,
        outline = line2,
        outlineVariant = line,
        scrim = scrim,
        surfaceBright = surface3,
        surfaceDim = bg,
        surfaceContainerLowest = bg,
        surfaceContainerLow = bg2,
        surfaceContainer = surface,
        surfaceContainerHigh = surface2,
        surfaceContainerHighest = surface3
    )
} else {
    lightColorScheme(
        primary = accent,
        onPrimary = onAccent,
        primaryContainer = accentContainer,
        onPrimaryContainer = accent,
        inversePrimary = accent3,
        secondary = accent2,
        onSecondary = Color.White,
        secondaryContainer = surface3,
        onSecondaryContainer = ink,
        tertiary = accent,
        onTertiary = onAccent,
        tertiaryContainer = surface2,
        onTertiaryContainer = ink,
        background = bg,
        onBackground = ink,
        surface = surface,
        onSurface = ink,
        surfaceVariant = surface2,
        onSurfaceVariant = ink2,
        surfaceTint = surface,
        inverseSurface = ink,
        inverseOnSurface = bg,
        error = danger,
        onError = onAccent,
        errorContainer = dangerContainer,
        onErrorContainer = danger,
        outline = line2,
        outlineVariant = line,
        scrim = scrim,
        surfaceBright = surface,
        surfaceDim = bg2,
        surfaceContainerLowest = surface,
        surfaceContainerLow = bg,
        surfaceContainer = surface,
        surfaceContainerHigh = surface2,
        surfaceContainerHighest = surface3
    )
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Applies Midnight Plum: Material colour roles, type scale and shapes, the [PlumPalette] for
 * [MaterialTheme.plum], and matching system-bar colours and icon contrast.
 */
@Suppress("DEPRECATION")
@Composable
fun MidnightPlumTheme(darkTheme: Boolean, content: @Composable () -> Unit) {
    val palette = plumPalette(darkTheme)
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window
            if (window != null) {
                // Ignored on Android 15+, where the app draws edge to edge behind the bars.
                window.statusBarColor = palette.bg.toArgb()
                window.navigationBarColor = palette.bg.toArgb()
                WindowCompat.getInsetsController(window, view)?.apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }
    CompositionLocalProvider(LocalPlum provides palette) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(),
            typography = PlumTypography,
            shapes = PlumShapes,
            content = content
        )
    }
}
