package dev.typeroot.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColors = darkColorScheme(
    primary = Color(0xFF9AA5FF),
    onPrimary = Color(0xFF141B52),
    primaryContainer = Color(0xFF2B357A),
    onPrimaryContainer = Color(0xFFE0E4FF),
    secondary = Color(0xFF9EC5FE),
    onSecondary = Color(0xFF0A2A4E),
    background = Color(0xFF0E0F13),
    onBackground = Color(0xFFEAEBF0),
    surface = Color(0xFF15171E),
    onSurface = Color(0xFFEAEBF0),
    surfaceVariant = Color(0xFF1F222C),
    onSurfaceVariant = Color(0xFFA7ACBA),
    error = Color(0xFFFF8989),
    onError = Color(0xFF56000A),
    errorContainer = Color(0xFF4D1B20),
    onErrorContainer = Color(0xFFFFDADA),
    outline = Color(0xFF333847)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF434CE6),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE2E4FF),
    onPrimaryContainer = Color(0xFF10165C),
    secondary = Color(0xFF3B66A8),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF15171E),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF15171E),
    surfaceVariant = Color(0xFFECEEF6),
    onSurfaceVariant = Color(0xFF545A6B),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFE5E5),
    onErrorContainer = Color(0xFF5C0A0A),
    outline = Color(0xFFD5D9E4)
)

@Composable
fun TypeRootTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
