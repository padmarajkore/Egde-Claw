package ai.androidclaw.ui.theme

import ai.androidclaw.data.ThemePreference
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// ── Brand palette ────────────────────────────────────────────────────────────
// Violet
val BrandViolet       = Color(0xFF7C3AED)
val BrandVioletLight  = Color(0xFFEDE9FE)
val BrandVioletDeep   = Color(0xFF4C1D95)

// Teal / Cyan
val BrandTeal         = Color(0xFF06B6D4)
val BrandTealLight    = Color(0xFFCFFAFE)
val BrandTealDeep     = Color(0xFF0E7490)

// Neutral
val InkDeep           = Color(0xFF0B1120)
val InkBase           = Color(0xFF1E293B)
val InkMid            = Color(0xFF334155)
val SlateSubtle       = Color(0xFF475569)
val SlateMuted        = Color(0xFF94A3B8)
val SlateSoft         = Color(0xFFCBD5E1)

// Surface
val SurfaceDark       = Color(0xFF111827)
val SurfaceCardDark   = Color(0xFF1C2333)
val SurfaceElevated   = Color(0xFF252F42)
val SurfaceLight      = Color(0xFFF8FAFF)
val SurfaceCardLight  = Color(0xFFFFFFFF)

// Success
val EmeraldGreen      = Color(0xFF10B981)
val EmeraldGreenLight = Color(0xFFD1FAE5)

// Error / Warning
val RoseRed           = Color(0xFFEF4444)
val AmberOrange       = Color(0xFFF59E0B)

private val LightColors = lightColorScheme(
    primary             = BrandViolet,
    onPrimary           = Color.White,
    primaryContainer    = BrandVioletLight,
    onPrimaryContainer  = BrandVioletDeep,
    secondary           = BrandTeal,
    onSecondary         = Color.White,
    secondaryContainer  = BrandTealLight,
    onSecondaryContainer = BrandTealDeep,
    tertiary            = EmeraldGreen,
    onTertiary          = Color.White,
    tertiaryContainer   = EmeraldGreenLight,
    background          = SurfaceLight,
    surface             = SurfaceCardLight,
    onBackground        = InkDeep,
    onSurface           = InkBase,
    onSurfaceVariant    = SlateSubtle,
    outline             = SlateSoft,
    error               = RoseRed,
)

private val DarkColors = darkColorScheme(
    primary             = Color(0xFF9F75FF),
    onPrimary           = InkDeep,
    primaryContainer    = Color(0xFF3D1F8A),
    onPrimaryContainer  = Color(0xFFDDD6FE),
    secondary           = Color(0xFF22D3EE),
    onSecondary         = InkDeep,
    secondaryContainer  = Color(0xFF0E4560),
    onSecondaryContainer = Color(0xFFBAE6FD),
    tertiary            = Color(0xFF34D399),
    onTertiary          = InkDeep,
    tertiaryContainer   = Color(0xFF065F46),
    background          = InkDeep,
    surface             = SurfaceDark,
    surfaceVariant      = SurfaceCardDark,
    onBackground        = Color(0xFFF1F5F9),
    onSurface           = Color(0xFFE2E8F0),
    onSurfaceVariant    = SlateMuted,
    outline             = InkMid,
    error               = Color(0xFFFCA5A5),
)

@Composable
fun AndroidClawTheme(
    themePreference: ThemePreference = ThemePreference.System,
    content: @Composable () -> Unit,
) {
    val darkTheme =
        when (themePreference) {
            ThemePreference.System -> isSystemInDarkTheme()
            ThemePreference.Light  -> false
            ThemePreference.Dark   -> true
        }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content,
    )
}
