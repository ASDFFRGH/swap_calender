package jp.swapcalendar

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val lightColors = lightColorScheme(
    primary = Color(0xFF0A695D),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDF2EB),
    onPrimaryContainer = Color(0xFF123F36),
    secondary = Color(0xFF476460),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2EEEB),
    onSecondaryContainer = Color(0xFF1B3C37),
    background = Color(0xFFF4F7F6),
    onBackground = Color(0xFF122B30),
    surface = Color.White,
    onSurface = Color(0xFF122B30),
    surfaceVariant = Color(0xFFE8EFED),
    onSurfaceVariant = Color(0xFF4B6264),
    surfaceContainerLow = Color(0xFFF1F6F4),
    surfaceContainer = Color(0xFFE9F1EE),
    surfaceContainerHigh = Color(0xFFE3EEEA),
    surfaceContainerHighest = Color(0xFFDCE9E5),
    outline = Color(0xFF718684),
    outlineVariant = Color(0xFFD5E2DE),
    error = Color(0xFFA43643),
    errorContainer = Color(0xFFFBE8EA),
    onErrorContainer = Color(0xFF792530),
)

private val darkColors = darkColorScheme(
    primary = Color(0xFF79D9C3),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF153C36),
    onPrimaryContainer = Color(0xFFD0F3E9),
    secondary = Color(0xFFADCBC5),
    onSecondary = Color(0xFF19352F),
    secondaryContainer = Color(0xFF294640),
    onSecondaryContainer = Color(0xFFD2ECE5),
    background = Color(0xFF101C20),
    onBackground = Color(0xFFE5F0EE),
    surface = Color(0xFF18292D),
    onSurface = Color(0xFFE5F0EE),
    surfaceVariant = Color(0xFF293E41),
    onSurfaceVariant = Color(0xFFB1C6C4),
    surfaceContainerLow = Color(0xFF152529),
    surfaceContainer = Color(0xFF1D3034),
    surfaceContainerHigh = Color(0xFF263A3D),
    surfaceContainerHighest = Color(0xFF30464A),
    outline = Color(0xFF809894),
    outlineVariant = Color(0xFF354D4E),
    error = Color(0xFFFFB3BA),
    errorContainer = Color(0xFF641F2C),
    onErrorContainer = Color(0xFFFFD9DF),
)

private val typography = Typography().let { defaults ->
    val tabularNumbers = "'tnum'"
    Typography(
        headlineLarge = defaults.headlineLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = tabularNumbers),
        headlineMedium = defaults.headlineMedium.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = tabularNumbers),
        headlineSmall = defaults.headlineSmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = tabularNumbers),
        titleLarge = defaults.titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = defaults.titleMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = tabularNumbers),
    )
}

private val shapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

@Composable
internal fun SwapCalendarTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) darkColors else lightColors,
        typography = typography,
        shapes = shapes,
        content = content,
    )
}
