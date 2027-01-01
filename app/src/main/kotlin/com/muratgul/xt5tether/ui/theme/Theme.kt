package com.muratgul.xt5tether.ui.theme

import android.content.Context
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

enum class AppThemeMode(val label: String) {
    DARK("Karanlık"),
    LIGHT("Açık"),
    SYSTEM("Sistem")
}

object ThemePreferences {
    private const val PREFS = "xt5_theme_prefs"
    private const val KEY_MODE = "theme_mode"

    fun load(context: Context): AppThemeMode {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MODE, AppThemeMode.DARK.name)
        return runCatching { AppThemeMode.valueOf(name ?: AppThemeMode.DARK.name) }
            .getOrDefault(AppThemeMode.DARK)
    }

    fun save(context: Context, mode: AppThemeMode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MODE, mode.name)
            .apply()
    }
}

private val StudioDarkColors = darkColorScheme(
    primary = Color(0xFF10B981),
    onPrimary = Color(0xFF042F21),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF082F49),
    background = Color(0xFF0C0E12),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF161A20),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1F242D),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF2A313D),
    error = Color(0xFFEF4444),
    onError = Color.White
)

private val StudioLightColors = lightColorScheme(
    primary = Color(0xFF059669),
    onPrimary = Color.White,
    secondary = Color(0xFF0284C7),
    onSecondary = Color.White,
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE9ECEF),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFD5DBE3),
    error = Color(0xFFDC2626),
    onError = Color.White
)

private val StudioTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.3).sp
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.3.sp
    )
)

@Composable
fun Xt5TetherTheme(
    mode: AppThemeMode,
    content: @Composable () -> Unit
) {
    val isDark = when (mode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (isDark) StudioDarkColors else StudioLightColors,
        typography = StudioTypography,
        content = content
    )
}
