package id.arus.personal

import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.shape.RoundedCornerShape

private val Light = lightColorScheme(
    primary = Color(0xFF006B59), onPrimary = Color.White,
    primaryContainer = Color(0xFFB5F1D9), onPrimaryContainer = Color(0xFF00382E),
    secondary = Color(0xFF46645C), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E8DE), onSecondaryContainer = Color(0xFF2D4B43),
    tertiary = Color(0xFF76593A), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDDB7), onTertiaryContainer = Color(0xFF5B401F),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF7F9F5), onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF7F9F5), onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDBE5DE), onSurfaceVariant = Color(0xFF3F4943),
    outline = Color(0xFF6F7A73), outlineVariant = Color(0xFFBFC9C1),
    inverseSurface = Color(0xFF2C322E), inverseOnSurface = Color(0xFFF0F2ED),
    surfaceContainer = Color(0xFFEDF2EC), surfaceContainerHigh = Color(0xFFE6ECE5)
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9AD5BD), onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF005142), onPrimaryContainer = Color(0xFFB5F1D9),
    secondary = Color(0xFFB8CCC1), onSecondary = Color(0xFF223A32),
    secondaryContainer = Color(0xFF374F46), onSecondaryContainer = Color(0xFFD5E8DE),
    tertiary = Color(0xFFE5C19B), onTertiary = Color(0xFF432C12),
    tertiaryContainer = Color(0xFF5B401F), onTertiaryContainer = Color(0xFFFFDDB7),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF101714), onBackground = Color(0xFFE0E6DF),
    surface = Color(0xFF101714), onSurface = Color(0xFFE0E6DF),
    surfaceVariant = Color(0xFF3F4943), onSurfaceVariant = Color(0xFFBFC9C1),
    outline = Color(0xFF89938C), outlineVariant = Color(0xFF3F4943),
    inverseSurface = Color(0xFFE0E6DF), inverseOnSurface = Color(0xFF2C322E),
    surfaceContainer = Color(0xFF1B2420), surfaceContainerHigh = Color(0xFF27312B)
)
private val Type = Typography(
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold)
)
private val Shape = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(28.dp), extraLarge = RoundedCornerShape(32.dp)
)

@Composable fun ArusTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = Type, shapes = Shape, content = content)
}
