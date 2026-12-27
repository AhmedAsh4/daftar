package dev.ahmedashraaff.daftar.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// --- Core Brand Palette ---
val DeepInk = Color(0xFF0F172A)
val DeepInkDarker = Color(0xFF0B1220)
val Slate800 = Color(0xFF1E293B)
val Slate700 = Color(0xFF334155)
val Slate600 = Color(0xFF475569)
val Slate500 = Color(0xFF64748B)
val Slate400 = Color(0xFF94A3B8)
val Slate300 = Color(0xFFCBD5E1)
val Slate200 = Color(0xFFE2E8F0)
val Slate100 = Color(0xFFF1F5F9)
val WarmIvory = Color(0xFFF8FAFC)
val PureWhite = Color(0xFFFFFFFF)

val MarigoldAmber = Color(0xFFF59E0B)
val MarigoldAmberLight = Color(0xFFFBBF24)
val MarigoldAmberDark = Color(0xFFD97706)
val PendingTextLight = Color(0xFFB45309) // amber-700, AA on ivory
val MarigoldAmberContainerLight = Color(0xFFFEF3C7)
val MarigoldAmberOnContainerLight = Color(0xFF78350F)
val MarigoldAmberContainerDark = Color(0xFF451A03)

val SteelBlue = Color(0xFF3B82F6)
val SteelBlueDark = Color(0xFF2563EB) // blue-600, AA on ivory
val SteelBlueLight = Color(0xFF60A5FA)
val SteelBlueContainerLight = Color(0xFFDBEAFE)
val SteelBlueOnContainerLight = Color(0xFF1E3A8A)
val SteelBlueContainerDark = Color(0xFF172554)

// --- Accounts, each kind in its own colour ---
val WalletTeal = Color(0xFF0F766E)

// --- Semantic Finance Palette ---
val IncomeEmeraldLight = Color(0xFF047857) // emerald-700, AA on ivory
val IncomeEmeraldDark = Color(0xFF34D399)
val ExpenseCoralLight = Color(0xFFDC2626)
val ExpenseCoralDark = Color(0xFFF87171)
val GoldAssetLight = Color(0xFFB4860B)
val GoldAssetDark = Color(0xFFFACC15)

@Immutable
data class DaftarSemanticColors(
    val income: Color,
    val expense: Color,
    val transfer: Color,
    val pending: Color,
    val goldAsset: Color,
    /** What is left of a ring once the named parts are drawn. */
    val rest: Color,
)

val LightDaftarSemanticColors = DaftarSemanticColors(
    income = IncomeEmeraldLight,
    expense = ExpenseCoralLight,
    transfer = SteelBlueDark,
    pending = PendingTextLight,
    goldAsset = GoldAssetLight,
    rest = Slate300,
)

val DarkDaftarSemanticColors = DaftarSemanticColors(
    income = IncomeEmeraldDark,
    expense = ExpenseCoralDark,
    transfer = SteelBlueLight,
    pending = MarigoldAmberLight,
    goldAsset = GoldAssetDark,
    rest = Slate600,
)

val LocalDaftarSemanticColors = staticCompositionLocalOf { LightDaftarSemanticColors }
