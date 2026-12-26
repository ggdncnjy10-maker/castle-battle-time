package com.castlebattle.time.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Exact royal medieval wood & gold palette extracted from game.html CSS :root.
 */
object RoyalColors {
    val BgDeep = Color(0xFF120B07)
    val BgVelvet = Color(0xFF1B1210)
    val WoodDark = Color(0xFF2A1810)
    val WoodMid = Color(0xFF3D2316)
    val WoodLight = Color(0xFF5A3420)
    val GoldDeep = Color(0xFF8C6419)
    val GoldMid = Color(0xFFC99A32)
    val GoldBright = Color(0xFFF7D97E)
    val GoldGlow = Color(0x59F7D97E)
    val Ivory = Color(0xFFFBF2DC)
    val Muted = Color(0xFFCBB894)
    val Danger = Color(0xFFE53935)
    val DangerDark = Color(0xFF8E1B1B)
    val Ok = Color(0xFF22C55E)
    val OkDark = Color(0xFF14532D)
    val PanelScrim = Color(0xCC120B07)
}

private val RoyalColorScheme = darkColorScheme(
    primary = RoyalColors.GoldMid,
    onPrimary = RoyalColors.BgDeep,
    secondary = RoyalColors.WoodLight,
    onSecondary = RoyalColors.Ivory,
    background = RoyalColors.BgDeep,
    onBackground = RoyalColors.Ivory,
    surface = RoyalColors.WoodDark,
    onSurface = RoyalColors.Ivory,
    error = RoyalColors.Danger,
    onError = RoyalColors.Ivory
)

@Composable
fun CastleBattleTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RoyalColorScheme,
        content = content
    )
}
