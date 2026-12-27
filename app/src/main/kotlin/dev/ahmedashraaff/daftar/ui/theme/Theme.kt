package dev.ahmedashraaff.daftar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

// Cards sit on a grey page with no lines between them: background, surface for a card, surfaceVariant for what is
// pressed or filled inside one, and surfaceContainer for what slides over the page, such as a sheet.
private val DaftarLightColorScheme = lightColorScheme(
    primary = DeepInk,
    onPrimary = WarmIvory,
    primaryContainer = Slate200,
    onPrimaryContainer = DeepInk,
    secondary = MarigoldAmber,
    onSecondary = DeepInk,
    secondaryContainer = MarigoldAmberContainerLight,
    onSecondaryContainer = MarigoldAmberOnContainerLight,
    tertiary = SteelBlue,
    onTertiary = PureWhite,
    tertiaryContainer = SteelBlueContainerLight,
    onTertiaryContainer = SteelBlueOnContainerLight,
    background = Slate100,
    onBackground = DeepInk,
    surface = PureWhite,
    onSurface = DeepInk,
    surfaceVariant = Slate200,
    onSurfaceVariant = Slate600,
    outline = Slate500,
    outlineVariant = Slate200,
    surfaceContainerLowest = PureWhite,
    surfaceContainerLow = PureWhite,
    surfaceContainer = PureWhite,
    surfaceContainerHigh = PureWhite,
    surfaceContainerHighest = Slate200,
    error = ExpenseCoralLight,
    onError = PureWhite,
)

private val DaftarDarkColorScheme = darkColorScheme(
    primary = WarmIvory,
    onPrimary = DeepInk,
    primaryContainer = Slate700,
    onPrimaryContainer = WarmIvory,
    secondary = MarigoldAmber,
    onSecondary = DeepInk,
    secondaryContainer = MarigoldAmberContainerDark,
    onSecondaryContainer = MarigoldAmberLight,
    tertiary = SteelBlueLight,
    onTertiary = DeepInk,
    tertiaryContainer = SteelBlueContainerDark,
    onTertiaryContainer = SteelBlueContainerLight,
    background = DeepInkDarker,
    onBackground = WarmIvory,
    surface = Slate800,
    onSurface = WarmIvory,
    surfaceVariant = Slate700,
    onSurfaceVariant = Slate400,
    outline = Slate500,
    outlineVariant = Slate700,
    surfaceContainerLowest = DeepInkDarker,
    surfaceContainerLow = DeepInk,
    surfaceContainer = DeepInk,
    surfaceContainerHigh = DeepInk,
    surfaceContainerHighest = Slate700,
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
