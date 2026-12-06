package uz.bibo.demo

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object BrandColors {
    val Purple = Color(0xFF7000FF)
    val PurpleTextLight = Color(0xFF6200DB)
    val PurpleTextDark = Color(0xFFB49BFF)
    val SuccessLight = Color(0xFF0B7A3B)
    val SuccessDark = Color(0xFF5DD58F)
}

private val LightColors = lightColorScheme(
    primary = BrandColors.Purple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEEE8FD),
    onPrimaryContainer = BrandColors.PurpleTextLight,
    background = Color.White,
    onBackground = Color(0xFF15121F),
    surface = Color.White,
    onSurface = Color(0xFF15121F),
    surfaceVariant = Color(0xFFF6F4FB),
    onSurfaceVariant = Color(0xFF575368),
    outline = Color(0xFFE4E0EE),
    outlineVariant = Color(0xFFE4E0EE),
    secondaryContainer = Color(0xFFEEE8FD),
    onSecondaryContainer = BrandColors.PurpleTextLight,
    surfaceContainer = Color(0xFFF6F4FB),
    surfaceContainerHigh = Color(0xFFF6F4FB),
    surfaceContainerHighest = Color(0xFFEEE8FD),
)

private val DarkColors = darkColorScheme(
    primary = BrandColors.Purple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF241E38),
    onPrimaryContainer = BrandColors.PurpleTextDark,
    background = Color(0xFF0E0C15),
    onBackground = Color(0xFFF3F1F8),
    surface = Color(0xFF0E0C15),
    onSurface = Color(0xFFF3F1F8),
    surfaceVariant = Color(0xFF1B1728),
    onSurfaceVariant = Color(0xFFA9A4BB),
    outline = Color(0xFF2E2843),
    outlineVariant = Color(0xFF2E2843),
    secondaryContainer = Color(0xFF241E38),
    onSecondaryContainer = BrandColors.PurpleTextDark,
    surfaceContainer = Color(0xFF1B1728),
    surfaceContainerHigh = Color(0xFF1B1728),
    surfaceContainerHighest = Color(0xFF241E38),
)

@Composable
fun BiboTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
