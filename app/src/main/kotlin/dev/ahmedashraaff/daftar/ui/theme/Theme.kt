package dev.ahmedashraaff.daftar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

private val DaftarLightColorScheme = lightColorScheme(
    primary = DeepInk,
    onPrimary = WarmIvory,
    primaryContainer = Slate100,
    onPrimaryContainer = DeepInk,
    secondary = MarigoldAmber,
    onSecondary = DeepInk,
    secondaryContainer = MarigoldAmberContainerLight,
    onSecondaryContainer = MarigoldAmberOnContainerLight,
    tertiary = SteelBlue,
    onTertiary = PureWhite,
    tertiaryContainer = SteelBlueContainerLight,
    onTertiaryContainer = SteelBlueOnContainerLight,
    background = WarmIvory,
    onBackground = DeepInk,
    surface = PureWhite,
    onSurface = DeepInk,
    surfaceVariant = Slate100,
    onSurfaceVariant = Slate600,
    // Darker than the brand's border, so that fields and buttons can be seen: 3:1 at least.
    outline = Slate500,
    outlineVariant = Slate200,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = PureWhite,
    surfaceContainer = PureWhite,
    surfaceContainerHigh = PureWhite,
    surfaceContainerHighest = Slate100,
    error = ExpenseCoralLight,
    onError = PureWhite,
)

private val DaftarDarkColorScheme = darkColorScheme(
    primary = MarigoldAmber,
    onPrimary = DeepInk,
    primaryContainer = MarigoldAmberContainerDark,
    onPrimaryContainer = MarigoldAmberLight,
    secondary = SteelBlueLight,
    onSecondary = DeepInk,
    secondaryContainer = SteelBlueContainerDark,
    onSecondaryContainer = SteelBlueContainerLight,
    tertiary = WarmIvory,
    onTertiary = DeepInk,
    background = DeepInkDarker,
    onBackground = WarmIvory,
    surface = DeepInk,
    onSurface = WarmIvory,
    surfaceVariant = Slate800,
    onSurfaceVariant = Slate400,
    outline = Slate500,
    outlineVariant = Slate700,
    surfaceContainerLowest = DeepInkDarker,
    surfaceContainerLow = DeepInk,
    surfaceContainer = DeepInk,
    surfaceContainerHigh = Slate800,
    surfaceContainerHighest = Slate800,
    error = ExpenseCoralDark,
    onError = DeepInk,
)

object DaftarTheme {
    val semantic: DaftarSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalDaftarSemanticColors.current
}

@Composable
fun DaftarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DaftarDarkColorScheme else DaftarLightColorScheme

    val semanticColors = if (darkTheme) DarkDaftarSemanticColors else LightDaftarSemanticColors

    CompositionLocalProvider(LocalDaftarSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DaftarTypography,
            shapes = DaftarShapes,
            content = content,
        )
    }
}
