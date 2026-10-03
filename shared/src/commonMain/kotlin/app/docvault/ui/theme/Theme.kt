package app.docvault.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

val LocalDvColors = staticCompositionLocalOf { LightColors }
val LocalDvTypography = staticCompositionLocalOf { DvTypography() }

/** Access point for screens: `DocVaultTheme.colors.textPrimary`, `DocVaultTheme.type.cardTitle`. */
object DocVaultTheme {
    val colors: DvColors @Composable get() = LocalDvColors.current
    val type: DvTypography @Composable get() = LocalDvTypography.current
}

/**
 * Follows the system appearance (DSN-5; no in-app override in v1). Material 3 components are mapped
 * onto the DocVault tokens so stock components (sheets, snackbars) already look right.
 */
@Composable
fun DocVaultTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val c = if (darkTheme) DarkColors else LightColors
    val scheme = (if (darkTheme) darkColorScheme() else lightColorScheme()).copy(
        primary = c.brandPrimary,
        onPrimary = c.textOnBrand,
        primaryContainer = c.brandTint,
        onPrimaryContainer = c.brandPressed,
        background = c.bgCanvas,
        onBackground = c.textPrimary,
        surface = c.bgSurface,
        onSurface = c.textPrimary,
        surfaceVariant = c.bgSubtle,
        onSurfaceVariant = c.textSecondary,
        surfaceContainer = c.bgSurface,
        outline = c.borderDefault,
        outlineVariant = c.borderDefault,
        error = c.statusError,
        onError = c.textOnBrand,
        errorContainer = c.errorTint.background,
        onErrorContainer = c.errorTint.content,
    )
    val t = DvTypography()
    CompositionLocalProvider(LocalDvColors provides c, LocalDvTypography provides t) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
