package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class FreedomGlassColors(
    val isDark: Boolean,
    val bgTop: Color, val bgBottom: Color, val orbGlow: Color,
    val glassSurface: Color, val glassSurfaceElevated: Color, val glassBorder: Color,
    val divider: Color, val navSurface: Color, val primaryAccent: Color,
    val onPrimaryAccent: Color, val primarySoft: Color, val devotionalGold: Color,
    val lotusRose: Color, val lavenderTile: Color, val roseTile: Color, val amberTile: Color,
    val heroScrimStart: Color, val heroScrimMid: Color, val heroScrimEnd: Color,
    val textPrimary: Color, val textSecondary: Color, val textMuted: Color,
    val shieldActive: Color, val lockedAmber: Color, val dangerCoral: Color
)

private val DarkGlassPalette = FreedomGlassColors(
    true, ForestDarkBgTop, ForestDarkBgBottom, ForestDarkOrbGlow,
    ForestDarkGlassSurface, ForestDarkGlassSurfaceElevated, ForestDarkGlassBorder,
    ForestDarkDivider, ForestDarkNavSurface, ForestDarkPrimary, ForestDarkOnPrimary,
    ForestDarkPrimarySoft, DevotionalGoldDark, LotusRoseDark, LavenderTileDark, RoseTileDark,
    AmberTileDark, HeroScrimDarkStart, HeroScrimDarkMid, HeroScrimDarkEnd,
    ForestDarkTextPrimary, ForestDarkTextSecondary, ForestDarkTextMuted,
    ShieldActiveDark, LockedAmberDark, DangerCoralDark
)
private val LightGlassPalette = FreedomGlassColors(
    false, ForestLightBgTop, ForestLightBgBottom, ForestLightOrbGlow,
    ForestLightGlassSurface, ForestLightGlassSurfaceElevated, ForestLightGlassBorder,
    ForestLightDivider, ForestLightNavSurface, ForestLightPrimary, ForestLightOnPrimary,
    ForestLightPrimarySoft, DevotionalGoldLight, LotusRoseLight, LavenderTileLight, RoseTileLight,
    AmberTileLight, HeroScrimDarkStart, HeroScrimDarkMid, HeroScrimDarkEnd,
    ForestLightTextPrimary, ForestLightTextSecondary, ForestLightTextMuted,
    ShieldActiveLight, LockedAmberLight, DangerCoralLight
)

val LocalFreedomGlassColors = staticCompositionLocalOf { DarkGlassPalette }
object FreedomGlass {
    val colors: FreedomGlassColors
        @Composable get() = LocalFreedomGlassColors.current
}

private val FreedomDarkColorScheme = darkColorScheme(
    primary = ForestDarkPrimary, onPrimary = ForestDarkOnPrimary,
    primaryContainer = Color(0xFF1C294A), onPrimaryContainer = ForestDarkTextPrimary,
    secondary = ShieldActiveDark, onSecondary = Color(0xFF061E1A),
    tertiary = LotusRoseDark, background = ForestDarkBgBottom,
    onBackground = ForestDarkTextPrimary, surface = ForestDarkGlassSurface,
    onSurface = ForestDarkTextPrimary, surfaceVariant = Color(0xFF192746),
    onSurfaceVariant = ForestDarkTextSecondary, outline = ForestDarkGlassBorder,
    error = DangerCoralDark, errorContainer = StatusDangerContainerDark
)
private val FreedomLightColorScheme = lightColorScheme(
    primary = ForestLightPrimary, onPrimary = ForestLightOnPrimary,
    primaryContainer = Color(0xFFE6ECF7), onPrimaryContainer = ForestLightTextPrimary,
    secondary = ShieldActiveLight, onSecondary = Color(0xFFFFFDF8),
    tertiary = LotusRoseLight, background = ForestLightBgTop,
    onBackground = ForestLightTextPrimary, surface = ForestLightGlassSurface,
    onSurface = ForestLightTextPrimary, surfaceVariant = Color(0xFFF3E8D8),
    onSurfaceVariant = ForestLightTextSecondary, outline = ForestLightGlassBorder,
    error = DangerCoralLight, errorContainer = StatusDangerContainerLight
)

@Composable
fun AIContentGuardTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val palette = if (darkTheme) DarkGlassPalette else LightGlassPalette
    val scheme = if (darkTheme) FreedomDarkColorScheme else FreedomLightColorScheme
    CompositionLocalProvider(LocalFreedomGlassColors provides palette) {
        MaterialTheme(colorScheme = scheme, typography = Typography, content = content)
    }
}
