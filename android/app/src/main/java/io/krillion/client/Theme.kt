package io.krillion.client

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val DarkScheme = darkColorScheme(
    primary = Color(0xFF4DE3FF),
    onPrimary = Color(0xFF00202B),
    primaryContainer = Color(0xFF0B4A63),
    onPrimaryContainer = Color(0xFFBFF3FF),
    secondary = Color(0xFFFFD166),
    onSecondary = Color(0xFF2B2000),
    secondaryContainer = Color(0xFF4A3A0B),
    onSecondaryContainer = Color(0xFFFFE7A8),
    tertiary = Color(0xFFFF9DB0),
    onTertiary = Color(0xFF3A0B18),
    background = Color(0xFF050A14),
    onBackground = Color(0xFFE6F1FA),
    surface = Color(0xFF0B1B2E),
    onSurface = Color(0xFFE6F1FA),
    surfaceVariant = Color(0xFF13293F),
    onSurfaceVariant = Color(0xFFB8CCDD),
    outline = Color(0xFF3C566B),
    error = Color(0xFFFF8A80),
    onError = Color(0xFF3A0000)
)

private val LightScheme = lightColorScheme(
    primary = Color(0xFF00677F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFB8EAFF),
    onPrimaryContainer = Color(0xFF001F28),
    secondary = Color(0xFF7A5900),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFE08A),
    onSecondaryContainer = Color(0xFF261A00),
    tertiary = Color(0xFFA23E56),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFFD9E0),
    onTertiaryContainer = Color(0xFF3F0015),
    background = Color(0xFFF3F9FD),
    onBackground = Color(0xFF0E1B25),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0E1B25),
    surfaceVariant = Color(0xFFE0EEF6),
    onSurfaceVariant = Color(0xFF3F515D),
    outline = Color(0xFF8FA3B0),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF)
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

/**
 * Material 3 Expressive theme.
 * Monet (dynamic colour) uses the wallpaper colours on Android 12+ when the toggle is on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun KrillionTheme(dark: Boolean, monet: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = when {
        monet && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> DarkScheme
        else -> LightScheme
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        shapes = AppShapes,
        content = content
    )
}
