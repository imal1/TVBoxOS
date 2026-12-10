package com.github.tvbox.osc.ui.compose.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.OpticalSizeValue
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource

/**
 * Attaches Haze backdrop capture ONLY when regular-surface LiquidGlass is active.
 * In SolidFallback mode, no Haze node is attached to keep GPU cost minimal.
 */
fun Modifier.tvHazeSource(
    hazeState: HazeState?,
    materialState: TvMaterialState,
): Modifier {
    return if (materialState.isGlassEnabledOnRegularSurface && hazeState != null) {
        this.hazeSource(hazeState)
    } else {
        this
    }
}

/**
 * Apple TV style top-rounded, straight-bottom truncated shelf dock.
 * Uses local Haze glass when LiquidGlass is resolved; skips Haze completely in SolidFallback.
 */
@Composable
fun TvGlassDock(
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    materialState: TvMaterialState = LocalTvMaterialBinding.current.state,
    content: @Composable BoxScope.() -> Unit,
) {
    val activeHaze = if (materialState.isGlassEnabledOnRegularSurface) hazeState else null
    val useGlass = activeHaze != null
    val dockStyle = remember {
        GlassStyle {
            shape(TvTokens.Radii.DockShape)
            optics { copy(blurRadius = OpticalSizeValue.Fixed(TvTokens.Blur.DockRadius)) }
            tint(TvTokens.Colors.GlassDockTint)
        }
    }
    val borderColor = if (useGlass) TvTokens.Colors.GlassDockBorder else TvTokens.Colors.FallbackDockBorder
    val bgBrush = if (useGlass) TvTokens.Colors.GlassDockBrush else TvTokens.Colors.FallbackDockBrush

    val surfaceModifier = if (activeHaze != null) {
        modifier
            .clip(TvTokens.Radii.DockShape)
            .hazeGlass(HazeInput.Backdrop(activeHaze), dockStyle)
            .background(bgBrush, TvTokens.Radii.DockShape)
            .drawTopAndSideBorder(borderColor, TvTokens.Radii.DockTop, 1.dp)
    } else {
        modifier
            .clip(TvTokens.Radii.DockShape)
            .background(bgBrush, TvTokens.Radii.DockShape)
            .drawTopAndSideBorder(borderColor, TvTokens.Radii.DockTop, 1.dp)
    }

    Box(modifier = surfaceModifier, content = content)
}

/**
 * Rounded floating panel / single-layer modal surface for regular (non-video) screens.
 */
@Composable
fun TvGlassPanel(
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    materialState: TvMaterialState = LocalTvMaterialBinding.current.state,
    content: @Composable BoxScope.() -> Unit,
) {
    val activeHaze = if (materialState.isGlassEnabledOnRegularSurface) hazeState else null
    val useGlass = activeHaze != null
    val panelStyle = remember {
        GlassStyle {
            shape(TvTokens.Radii.ModalShape)
            optics { copy(blurRadius = OpticalSizeValue.Fixed(TvTokens.Blur.PanelRadius)) }
            tint(TvTokens.Colors.GlassPanelBg)
        }
    }
    val bgColor = if (useGlass) TvTokens.Colors.GlassPanelBg else TvTokens.Colors.FallbackPanelBg
    val borderColor = if (useGlass) TvTokens.Colors.GlassPanelBorder else TvTokens.Colors.FallbackPanelBorder

    val surfaceModifier = if (activeHaze != null) {
        modifier
            .clip(TvTokens.Radii.ModalShape)
            .hazeGlass(HazeInput.Backdrop(activeHaze), panelStyle)
            .background(bgColor, TvTokens.Radii.ModalShape)
            .border(1.dp, borderColor, TvTokens.Radii.ModalShape)
    } else {
        modifier
            .clip(TvTokens.Radii.ModalShape)
            .background(bgColor, TvTokens.Radii.ModalShape)
            .border(1.dp, borderColor, TvTokens.Radii.ModalShape)
    }

    Box(modifier = surfaceModifier, content = content)
}

/**
 * Strictly non-blurred panel surface for VOD / Live player overlays over SurfaceView / TextureView.
 * Accepts no HazeState so real-time blur can never be introduced over hardware video layers.
 */
@Composable
fun TvVideoDrawerSurface(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .clip(TvTokens.Radii.ModalShape)
            .background(TvTokens.Colors.VideoDrawerBg, TvTokens.Radii.ModalShape)
            .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.ModalShape),
        content = content,
    )
}

private fun Modifier.drawTopAndSideBorder(
    color: Color,
    topCornerRadius: Dp,
    strokeWidth: Dp,
): Modifier = drawWithContent {
    drawContent()
    val strokePx = strokeWidth.toPx()
    val half = strokePx / 2f
    val r = topCornerRadius.toPx().coerceAtMost(size.width / 2f).coerceAtMost(size.height)
    val path = Path().apply {
        moveTo(half, size.height)
        lineTo(half, r)
        quadraticTo(half, half, r, half)
        lineTo(size.width - r, half)
        quadraticTo(size.width - half, half, size.width - half, r)
        lineTo(size.width - half, size.height)
    }
    drawPath(path = path, color = color, style = Stroke(width = strokePx))
    // Subtle top specular highlight edge
    drawLine(
        color = Color.White.copy(alpha = 0.18f),
        start = Offset(r, strokePx),
        end = Offset(size.width - r, strokePx),
        strokeWidth = strokePx,
    )
}
