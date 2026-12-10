package com.github.tvbox.osc.ui.compose.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.github.tvbox.osc.ui.compose.theme.TvGlassDock
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import dev.chrisbanes.haze.HazeState

@Composable
fun TvLoadingStateView(
    title: String,
    hazeState: HazeState?,
    modifier: Modifier = Modifier,
    columns: Int = TvTokens.Layout.HomeShelfColumns,
) {
    TvGlassDock(
        hazeState = hazeState,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = TvTokens.SafeInset.Horizontal),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                color = TvTokens.Colors.TextPrimary,
                fontSize = TvTokens.Type.SectionTitle,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(TvTokens.Layout.CardGapHome),
            ) {
                repeat(columns.coerceIn(1, 7)) {
                    TvPosterSkeletonCard(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
fun TvEmptyStateView(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    primaryActionLabel: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    primaryActionModifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        TvIcon(kind = TvIconKind.Film, tint = TvTokens.Colors.TextSecondary, size = 34.dp)
        Text(
            text = title,
            color = TvTokens.Colors.TextPrimary,
            fontSize = TvTokens.Type.ModalTitle,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            color = TvTokens.Colors.TextMuted,
            fontSize = TvTokens.Type.Body,
            textAlign = TextAlign.Center,
        )
        if (primaryActionLabel != null && onPrimaryAction != null) {
            Spacer(modifier = Modifier.height(4.dp))
            TvFocusButton(
                text = primaryActionLabel,
                onClick = onPrimaryAction,
                variant = TvButtonVariant.Primary,
                modifier = primaryActionModifier,
            )
        }
    }
}

@Composable
fun TvErrorStateView(
    title: String,
    subtitle: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    retryLabel: String = "重试加载",
    retryModifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    secondaryModifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
    ) {
        TvIcon(kind = TvIconKind.Alert, tint = TvTokens.Colors.Danger, size = 34.dp)
        Text(
            text = title,
            color = TvTokens.Colors.TextPrimary,
            fontSize = TvTokens.Type.ModalTitle,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            color = TvTokens.Colors.TextMuted,
            fontSize = TvTokens.Type.Body,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TvFocusButton(
                text = retryLabel,
                onClick = onRetry,
                variant = TvButtonVariant.Primary,
                modifier = retryModifier,
            )
            if (secondaryActionLabel != null && onSecondaryAction != null) {
                TvFocusButton(
                    text = secondaryActionLabel,
                    onClick = onSecondaryAction,
                    variant = TvButtonVariant.Default,
                    modifier = secondaryModifier,
                )
            }
        }
    }
}
