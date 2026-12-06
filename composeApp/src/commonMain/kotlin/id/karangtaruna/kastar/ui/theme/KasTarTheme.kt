package id.karangtaruna.kastar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Sistem Warna Semantik KasTar v3 (Spesifikasi §8):
 * - Biru: Identitas & aksi utama
 * - Hijau: Uang masuk (Income)
 * - Merah/Coral: Uang keluar (Expense) & tindakan berbahaya
 * - Ungu: Iuran & tagihan anggota
 * - Oranye/Amber: Peringatan, jatuh tempo, pengingat backup
 * - Cyan/Teal: Informasi akun kas & pindah uang (Transfer)
 *
 * Seluruh warna dijamin memiliki kontras memadai (WCAG AA) terhadap container/teks pasangannya.
 */
@Immutable
data class KasTarSemanticColors(
    val brandBlue: Color,
    val brandBlueContainer: Color,
    val onBrandBlueContainer: Color,
    val incomeGreen: Color,
    val incomeContainer: Color,
    val onIncomeContainer: Color,
    val expenseRed: Color,
    val expenseContainer: Color,
    val onExpenseContainer: Color,
    val duesPurple: Color,
    val duesContainer: Color,
    val onDuesContainer: Color,
    val warningAmber: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val transferTeal: Color,
    val transferContainer: Color,
    val onTransferContainer: Color,
    val cardBorder: Color,
    val reducedMotion: Boolean
)

private val LightSemanticColors = KasTarSemanticColors(
    brandBlue = Color(0xFF1D4ED8),
    brandBlueContainer = Color(0xFFDBEAFE),
    onBrandBlueContainer = Color(0xFF1E3A8A),
    incomeGreen = Color(0xFF047857),
    incomeContainer = Color(0xFFD1FAE5),
    onIncomeContainer = Color(0xFF064E3B),
    expenseRed = Color(0xFFB91C1C),
    expenseContainer = Color(0xFFFEE2E2),
    onExpenseContainer = Color(0xFF7F1D1D),
    duesPurple = Color(0xFF6D28D9),
    duesContainer = Color(0xFFEDE9FE),
    onDuesContainer = Color(0xFF4C1D95),
    warningAmber = Color(0xFFB45309),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF78350F),
    transferTeal = Color(0xFF0E7490),
    transferContainer = Color(0xFFCFFAFE),
    onTransferContainer = Color(0xFF164E63),
    cardBorder = Color(0xFFE2E8F0),
    reducedMotion = false
)

private val DarkSemanticColors = KasTarSemanticColors(
    brandBlue = Color(0xFF60A5FA),
    brandBlueContainer = Color(0xFF1E3A8A),
    onBrandBlueContainer = Color(0xFFDBEAFE),
    incomeGreen = Color(0xFF34D399),
    incomeContainer = Color(0xFF064E3B),
    onIncomeContainer = Color(0xFFD1FAE5),
    expenseRed = Color(0xFFF87171),
    expenseContainer = Color(0xFF7F1D1D),
    onExpenseContainer = Color(0xFFFEE2E2),
    duesPurple = Color(0xFFA78BFA),
    duesContainer = Color(0xFF4C1D95),
    onDuesContainer = Color(0xFFEDE9FE),
    warningAmber = Color(0xFFFBBF24),
    warningContainer = Color(0xFF78350F),
    onWarningContainer = Color(0xFFFEF3C7),
    transferTeal = Color(0xFF22D3EE),
    transferContainer = Color(0xFF164E63),
    onTransferContainer = Color(0xFFCFFAFE),
    cardBorder = Color(0xFF334155),
    reducedMotion = false
)

private val LightMaterialColors = lightColorScheme(
    primary = Color(0xFF1D4ED8),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = Color(0xFF0E7490),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCFFAFE),
    onSecondaryContainer = Color(0xFF164E63),
    tertiary = Color(0xFF6D28D9),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFEDE9FE),
    onTertiaryContainer = Color(0xFF4C1D95),
    error = Color(0xFFB91C1C),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF475569)
)

private val DarkMaterialColors = darkColorScheme(
    primary = Color(0xFF60A5FA),
    onPrimary = Color(0xFF0F172A),
    primaryContainer = Color(0xFF1E3A8A),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = Color(0xFF22D3EE),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF164E63),
    onSecondaryContainer = Color(0xFFCFFAFE),
    tertiary = Color(0xFFA78BFA),
    onTertiary = Color(0xFF1E1B4B),
    tertiaryContainer = Color(0xFF4C1D95),
    onTertiaryContainer = Color(0xFFEDE9FE),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
    errorContainer = Color(0xFF7F1D1D),
    onErrorContainer = Color(0xFFFEE2E2),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF111827),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFFCBD5E1)
)

val LocalKasTarColors = staticCompositionLocalOf { LightSemanticColors }

object KasTarThemeTokens {
    val colors: KasTarSemanticColors
        @Composable get() = LocalKasTarColors.current
}

@Composable
fun KasTarTheme(
    darkThemePreference: String = "SYSTEM",
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (darkThemePreference.uppercase()) {
        "DARK" -> true
        "LIGHT" -> false
        else -> systemDark
    }
    val semantic = (if (useDark) DarkSemanticColors else LightSemanticColors)
        .copy(reducedMotion = reducedMotion)
    val scheme = if (useDark) DarkMaterialColors else LightMaterialColors

    CompositionLocalProvider(LocalKasTarColors provides semantic) {
        MaterialTheme(
            colorScheme = scheme,
            content = content
        )
    }
}
