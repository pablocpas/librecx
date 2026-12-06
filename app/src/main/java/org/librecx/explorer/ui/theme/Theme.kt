package org.librecx.explorer.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import org.librecx.explorer.data.model.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = CxOrangePrimaryLight,
    onPrimary = CxOnPrimaryLight,
    primaryContainer = CxPrimaryContainerLight,
    onPrimaryContainer = CxOnPrimaryContainerLight,
    secondary = CxTealSecondaryLight,
    onSecondary = CxOnSecondaryLight,
    secondaryContainer = CxSecondaryContainerLight,
    onSecondaryContainer = CxOnSecondaryContainerLight,
    tertiary = CxTertiaryLight,
    onTertiary = CxOnTertiaryLight,
    tertiaryContainer = CxTertiaryContainerLight,
    onTertiaryContainer = CxOnTertiaryContainerLight,
    background = CxSurfaceLight,
    onBackground = CxOnSurfaceLight,
    surface = CxSurfaceLight,
    onSurface = CxOnSurfaceLight,
    surfaceVariant = CxSurfaceContainerLight,
    onSurfaceVariant = CxOnSurfaceVariantLight,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = CxSurfaceContainerLowLight,
    surfaceContainer = CxSurfaceContainerLight,
    surfaceContainerHigh = CxSurfaceContainerHighLight,
    surfaceContainerHighest = Color(0xFFECE4DC),
    outline = CxOutlineLight,
    outlineVariant = CxOutlineVariantLight
)

private val DarkColorScheme = darkColorScheme(
    primary = CxOrangePrimaryDark,
    onPrimary = CxOnPrimaryDark,
    primaryContainer = CxPrimaryContainerDark,
    onPrimaryContainer = CxOnPrimaryContainerDark,
    secondary = CxTealSecondaryDark,
    onSecondary = CxOnSecondaryDark,
    secondaryContainer = CxSecondaryContainerDark,
    onSecondaryContainer = CxOnSecondaryContainerDark,
    tertiary = CxTertiaryDark,
    onTertiary = CxOnTertiaryDark,
    tertiaryContainer = CxTertiaryContainerDark,
    onTertiaryContainer = CxOnTertiaryContainerDark,
    background = CxSurfaceDark,
    onBackground = CxOnSurfaceDark,
    surface = CxSurfaceDark,
    onSurface = CxOnSurfaceDark,
    surfaceVariant = CxSurfaceContainerDark,
    onSurfaceVariant = CxOnSurfaceVariantDark,
    surfaceContainerLowest = Color(0xFF0E0D0C),
    surfaceContainerLow = CxSurfaceContainerLowDark,
    surfaceContainer = CxSurfaceContainerDark,
    surfaceContainerHigh = CxSurfaceContainerHighDark,
    surfaceContainerHighest = Color(0xFF332F2B),
    outline = CxOutlineDark,
    outlineVariant = CxOutlineVariantDark
)

@Composable
fun LibreCxTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LibreCxTypography,
        content = content
    )
}
