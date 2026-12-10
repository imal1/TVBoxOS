package com.github.tvbox.osc.ui.compose.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import com.github.tvbox.osc.ui.compose.theme.LocalTvMaterialBinding
import com.github.tvbox.osc.ui.compose.theme.TvTokens

enum class TvButtonVariant {
    Default,
    Primary,
    Danger,
}

/**
 * 10-Foot TV pill button with distinct Normal / Selected (#5EA6FF) / Focused (#F5F7FA inversion) / Disabled states.
 */
@Composable
fun TvFocusButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: TvIconKind? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    variant: TvButtonVariant = TvButtonVariant.Default,
    fontSize: TextUnit = TvTokens.Type.Button,
    underlineSelected: Boolean = false,
    trailingLabel: String? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val materialState = LocalTvMaterialBinding.current.state
    val scale by animateFloatAsState(
        targetValue = if (isFocused && enabled) TvTokens.Focus.ButtonScale else 1f,
        animationSpec = tween(TvTokens.Motion.FocusDurationMs, easing = TvTokens.Motion.EaseSpring),
        label = "tvButtonScale",
    )

    val pillBg = if (materialState.isGlassEnabledOnRegularSurface) {
        TvTokens.Colors.GlassPillBg
    } else {
        TvTokens.Colors.FallbackPillBg
    }

    val backgroundColor = when {
        !enabled -> Color(0x0FFFFFFF)
        isFocused -> TvTokens.Colors.FocusFill
        selected -> TvTokens.Colors.AccentBlueFill
        variant == TvButtonVariant.Primary -> TvTokens.Colors.AccentBlueFill
        variant == TvButtonVariant.Danger -> TvTokens.Colors.DangerFill
        else -> pillBg
    }
    val borderColor = when {
        !enabled -> Color(0x14FFFFFF)
        isFocused -> TvTokens.Colors.FocusRing
        selected -> TvTokens.Colors.AccentBlue
        variant == TvButtonVariant.Primary -> TvTokens.Colors.AccentBlueBorder
        variant == TvButtonVariant.Danger -> TvTokens.Colors.DangerBorder
        else -> TvTokens.Colors.GlassPillBorder
    }
    val contentColor = when {
        !enabled -> TvTokens.Colors.TextMuted
        isFocused -> TvTokens.Colors.FocusInk
        selected -> Color.White
        variant == TvButtonVariant.Danger -> Color(0xFFFFD5DA)
        else -> TvTokens.Colors.TextPrimary
    }

    Row(
        modifier = modifier
            .zIndex(if (isFocused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.55f
            }
            .clip(TvTokens.Radii.PillShape)
            .background(backgroundColor, TvTokens.Radii.PillShape)
            .border(if (isFocused || selected) 1.5.dp else 1.dp, borderColor, TvTokens.Radii.PillShape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                onClick = onClick,
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            TvIcon(kind = icon, tint = contentColor, size = 14.dp)
        }
        Text(
            text = text,
            modifier = if (trailingLabel != null || (selected && !underlineSelected)) Modifier.weight(1f, fill = false) else Modifier,
            color = contentColor,
            fontSize = fontSize,
            textDecoration = if (selected && underlineSelected) TextDecoration.Underline else null,
            fontWeight = if (isFocused || selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (trailingLabel != null) {
            Text(text = trailingLabel, color = contentColor, fontSize = fontSize, maxLines = 1)
        }
        if (selected && !underlineSelected) {
            TvIcon(
                kind = TvIconKind.Check,
                tint = if (isFocused) Color(0xFF1A62CC) else TvTokens.Colors.AccentBlue,
                size = 12.dp,
            )
        }
    }
}
