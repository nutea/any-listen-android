package io.github.nutea.anylisten.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nutea.anylisten.ui.LocalMotionEnabled
import io.github.nutea.anylisten.ui.systemMotionEnabled

// Surface is the page, surfaceContainer the raised group, surfaceVariant a recessed control.
// Specify the whole neutral ramp so Material sheets and dialogs never fall back to purple grey.
private val Light = lightColorScheme(
    primary = Color(0xFF4F50CE), onPrimary = Color.White,
    primaryContainer = Color(0xFFE5E6FF), onPrimaryContainer = Color(0xFF30359C),
    secondary = Color(0xFF555C78), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E9F6), onSecondaryContainer = Color(0xFF343951),
    tertiary = Color(0xFF086C79), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD5F1F3), onTertiaryContainer = Color(0xFF084D55),
    background = Color(0xFFF6F6FA), onBackground = Color(0xFF17171D),
    surface = Color(0xFFF6F6FA), onSurface = Color(0xFF17171D),
    surfaceVariant = Color(0xFFEAEAF0), onSurfaceVariant = Color(0xFF61616F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF0F0F5),
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFEDEDF3),
    surfaceContainerHighest = Color(0xFFE4E4EB), surfaceTint = Color(0xFF4F50CE),
    outline = Color(0xFF777785), outlineVariant = Color(0xFFDADAE3),
    inverseSurface = Color(0xFF282832), inverseOnSurface = Color(0xFFFBFBFE),
    inversePrimary = Color(0xFFC0C2FF),
    error = Color(0xFFBB223E), errorContainer = Color(0xFFFFE7EA), onErrorContainer = Color(0xFF8A1632),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB6B8FF), onPrimary = Color(0xFF202264),
    primaryContainer = Color(0xFF32356B), onPrimaryContainer = Color(0xFFE2E3FF),
    secondary = Color(0xFFC0C3DE), onSecondary = Color(0xFF282D46),
    secondaryContainer = Color(0xFF303143), onSecondaryContainer = Color(0xFFE6E7F8),
    tertiary = Color(0xFF80D4DF), onTertiary = Color(0xFF07373C),
    tertiaryContainer = Color(0xFF153D43), onTertiaryContainer = Color(0xFFC2F4F8),
    background = Color(0xFF0E0E13), onBackground = Color(0xFFF6F6FC),
    surface = Color(0xFF0E0E13), onSurface = Color(0xFFF6F6FC),
    surfaceVariant = Color(0xFF25252F), onSurfaceVariant = Color(0xFFB0B0BE),
    surfaceContainerLowest = Color(0xFF070709), surfaceContainerLow = Color(0xFF17171E),
    surfaceContainer = Color(0xFF1D1D25), surfaceContainerHigh = Color(0xFF292A34),
    surfaceContainerHighest = Color(0xFF363641), surfaceTint = Color(0xFFB6B8FF),
    outline = Color(0xFF888897), outlineVariant = Color(0xFF373740),
    inverseSurface = Color(0xFFF8F8FD), inverseOnSurface = Color(0xFF1B1B23),
    inversePrimary = Color(0xFF4F50CE),
    error = Color(0xFFFF9AA7), errorContainer = Color(0xFF511B28), onErrorContainer = Color(0xFFFFDDE2),
)

private fun text(size: Int, leading: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) =
    TextStyle(fontWeight = weight, fontSize = size.sp, lineHeight = leading.sp, letterSpacing = tracking.sp)

private val Type = Typography(
    headlineLarge = text(30, 38, FontWeight.Bold, -.6f),
    headlineMedium = text(24, 31, FontWeight.Bold, -.35f),
    headlineSmall = text(21, 28, FontWeight.SemiBold, -.2f),
    titleLarge = text(20, 27, FontWeight.SemiBold, -.2f),
    titleMedium = text(17, 23, FontWeight.SemiBold, -.12f),
    titleSmall = text(15, 21, FontWeight.Medium),
    bodyLarge = text(16, 23), bodyMedium = text(14, 20), bodySmall = text(13, 18),
    labelLarge = text(14, 19, FontWeight.Medium),
    labelMedium = text(12, 17, FontWeight.Medium), labelSmall = text(11, 15, FontWeight.Medium),
)

private val ListenShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp), small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun AnyListenTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val motion = systemMotionEnabled()
    MaterialTheme(
        colorScheme = if (darkTheme) Dark else Light,
        typography = Type,
        shapes = ListenShapes,
    ) {
        CompositionLocalProvider(LocalDarkTheme provides darkTheme, LocalMotionEnabled provides motion, content = content)
    }
}
