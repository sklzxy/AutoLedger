package com.autoledger.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 主色：靛蓝；辅助：暖橙，用来点亮「记一笔」等关键动作 */
val BrandIndigo = Color(0xFF4C5FD5)
val BrandIndigoDark = Color(0xFF3A4BC0)
val AccentAmber = Color(0xFFE8A33D)
val IncomeGreen = Color(0xFF12A150)
val ExpenseRed = Color(0xFFE0533D)

private val LightColors = lightColorScheme(
    primary = BrandIndigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE3E7FF),
    onPrimaryContainer = Color(0xFF1B2380),
    secondary = Color(0xFF5C6480),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7E9F5),
    onSecondaryContainer = Color(0xFF1B1F33),
    tertiary = AccentAmber,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFF1DC),
    onTertiaryContainer = Color(0xFF4A3000),
    background = Color(0xFFF5F6FB),
    onBackground = Color(0xFF1A1B21),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1B21),
    surfaceVariant = Color(0xFFEDF0F9),
    onSurfaceVariant = Color(0xFF5A5F6E),
    outline = Color(0xFFC9CDDA),
    outlineVariant = Color(0xFFE2E5EF),
    error = Color(0xFFD93A32),
    onError = Color.White
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFAEB8FF),
    onPrimary = Color(0xFF1B2380),
    primaryContainer = Color(0xFF2C368F),
    onPrimaryContainer = Color(0xFFE3E7FF),
    secondary = Color(0xFFBFC5DD),
    onSecondary = Color(0xFF272B3C),
    secondaryContainer = Color(0xFF353A4D),
    onSecondaryContainer = Color(0xFFE7E9F5),
    tertiary = Color(0xFFF3C078),
    onTertiary = Color(0xFF3D2A00),
    tertiaryContainer = Color(0xFF5A3F00),
    onTertiaryContainer = Color(0xFFFFE7BE),
    background = Color(0xFF0F1014),
    onBackground = Color(0xFFE4E5EA),
    surface = Color(0xFF181A20),
    onSurface = Color(0xFFE4E5EA),
    surfaceVariant = Color(0xFF23262F),
    onSurfaceVariant = Color(0xFFB9BDC9),
    outline = Color(0xFF4A4E5A),
    outlineVariant = Color(0xFF2E323C),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3A0A08)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 13.5.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium)
)

@Composable
fun AutoLedgerTheme(
    dark: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        shapes = AppShapes,
        typography = AppTypography,
        content = content
    )
}
