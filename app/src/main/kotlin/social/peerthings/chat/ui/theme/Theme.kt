package social.peerthings.chat.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Brand = Color(0xFF1F7A6D)
private val BrandLight = Color(0xFF5FC2B2)

private val Light = lightColorScheme(
    primary = Brand, onPrimary = Color.White,
    primaryContainer = Color(0xFFD3EFEA), onPrimaryContainer = Color(0xFF00382F),
    secondary = Color(0xFF4A6360), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3ECEA), onSecondaryContainer = Color(0xFF1B2A28),
    background = Color(0xFFF7F9FB), onBackground = Color(0xFF151C1E),
    surface = Color(0xFFF7F9FB), onSurface = Color(0xFF151C1E),
    surfaceVariant = Color(0xFFE6ECEE), onSurfaceVariant = Color(0xFF41494B),
    surfaceContainer = Color(0xFFFFFFFF), surfaceContainerHigh = Color(0xFFEEF2F3),
    outline = Color(0xFF8A9497), outlineVariant = Color(0xFFD5DDDF),
    error = Color(0xFFB3261E), onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = BrandLight, onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF0F5248), onPrimaryContainer = Color(0xFFCDEFE8),
    secondary = Color(0xFFB1CCC8), onSecondary = Color(0xFF1C3532),
    secondaryContainer = Color(0xFF2B3B39), onSecondaryContainer = Color(0xFFD9E6E3),
    background = Color(0xFF0E1416), onBackground = Color(0xFFE1E6E8),
    surface = Color(0xFF0E1416), onSurface = Color(0xFFE1E6E8),
    surfaceVariant = Color(0xFF263033), onSurfaceVariant = Color(0xFFBFC8CB),
    surfaceContainer = Color(0xFF172022), surfaceContainerHigh = Color(0xFF1F2A2C),
    outline = Color(0xFF899295), outlineVariant = Color(0xFF3A4447),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410),
)

/** Big, readable type: the base size is 18sp, larger than most apps, for older eyes. */
private val Type = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 18.sp, lineHeight = 26.sp),
    bodyMedium = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodySmall = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun PeerChatTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
}
