package com.github.tvbox.osc.ui.compose.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.darkColorScheme

data class TvMaterialBinding(
    val state: TvMaterialState,
    val onSelectMode: (TvMaterialMode) -> Unit,
)

val LocalTvMaterialBinding = staticCompositionLocalOf {
    TvMaterialBinding(
        state = TvMaterialState(
            preference = TvMaterialMode.Auto,
            capabilities = TvDeviceMaterialCapabilities(hardwareAccelerated = false, isLowRamDevice = false),
            effectiveRegularMaterial = TvResolvedMaterial.SolidFallback,
        ),
        onSelectMode = {},
    )
}

private val TvDarkColorScheme = darkColorScheme(
    primary = TvTokens.Colors.FocusFill,
    onPrimary = TvTokens.Colors.FocusInk,
    secondary = TvTokens.Colors.AccentBlue,
    onSecondary = Color.White,
    tertiary = TvTokens.Colors.AccentCyan,
    onTertiary = TvTokens.Colors.FocusInk,
    background = TvTokens.Colors.Background,
    onBackground = TvTokens.Colors.TextPrimary,
    surface = TvTokens.Colors.Surface1,
    onSurface = TvTokens.Colors.TextPrimary,
    surfaceVariant = TvTokens.Colors.Surface2,
    onSurfaceVariant = TvTokens.Colors.TextSecondary,
    error = TvTokens.Colors.Danger,
    onError = Color.White,
    border = TvTokens.Colors.GlassPanelBorder,
)

@Composable
fun TvTheme(
    materialBinding: TvMaterialBinding = LocalTvMaterialBinding.current,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalTvMaterialBinding provides materialBinding) {
        MaterialTheme(
            colorScheme = TvDarkColorScheme,
            content = content,
        )
    }
}
