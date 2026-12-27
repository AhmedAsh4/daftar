package dev.ahmedashraaff.daftar.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Swap FontFamily.SansSerif for bundled Inter (Latin) + IBM Plex Sans Arabic / Noto Kufi Arabic
 * font resources in res/font/ when adding custom fonts.
 *
 * Tip: Apply fontFeatureSettings = "tnum" on currency amounts for crisp vertical alignment.
 */
val DaftarFontFamily: FontFamily = FontFamily.SansSerif
val DaftarMonoFamily: FontFamily = FontFamily.Monospace

// Letters keep their normal spacing: pulling them together breaks joined Arabic and cuts the last digit off an amount.
val DaftarTypography = Typography(
    // The amount being typed.
    displayLarge = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 56.sp,
        lineHeight = 60.sp,
        letterSpacing = (-2).sp,
        fontFeatureSettings = "tnum",
    ),
    // A balance on its own page.
    displaySmall = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 42.sp,
        fontFeatureSettings = "tnum",
    ),
    // A question that has the page to itself.
    headlineMedium = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        fontFeatureSettings = "tnum",
    ),
    // The name of a tab.
    headlineSmall = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 34.sp,
        fontFeatureSettings = "tnum",
    ),
    // The name of any other page.
    titleLarge = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyLarge = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyMedium = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    bodySmall = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    labelLarge = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = DaftarFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
)
