package com.github.tvbox.osc.ui.compose.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.github.tvbox.osc.ui.compose.theme.TvTokens

data class TvPosterCardModel(
    val key: String,
    val title: String,
    val posterUrl: String?,
    val badgeTopLeft: String? = null,
    val badgeBottomRight: String? = null,
    val subText: String? = null,
)

private enum class PosterLoadState {
    Loading,
    Success,
    Failed,
}

/**
 * 2:3 vertical poster card with ContentScale.Crop, Coil 3 loading & broken fallback states,
 * 1.075x focus scale + 2.5dp luminous white focus ring, and independent AccentBlue selected mark.
 * Strictly renders only real data (no fabricated star ratings or watch progress bars).
 */
@Composable
fun TvPosterCard(
    model: TvPosterCardModel,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    deleteMode: Boolean = false,
    maxPosterWidth: Dp = Dp.Unspecified,
    onFocused: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) TvTokens.Focus.CardScale else 1f,
        animationSpec = tween(TvTokens.Motion.FocusDurationMs, easing = TvTokens.Motion.EaseSpring),
        label = "posterFocusScale",
    )

    val trimmedUrl = model.posterUrl?.trim().orEmpty()
    var loadState by remember(trimmedUrl) {
        mutableStateOf(if (trimmedUrl.isEmpty()) PosterLoadState.Failed else PosterLoadState.Loading)
    }

    val frameBorderWidth = when {
        isFocused -> TvTokens.Focus.RingWidth
        selected -> 2.dp
        else -> 1.dp
    }
    val frameBorderColor = when {
        isFocused -> TvTokens.Colors.FocusRing
        selected -> TvTokens.Colors.AccentBlue
        else -> TvTokens.Colors.CardFrameBorder
    }

    Column(
        modifier = modifier
            .zIndex(if (isFocused) 4f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (isFocused) 1f else 0.90f
            }
            .onFocusChanged { state ->
                if (state.isFocused) {
                    onFocused?.invoke()
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        verticalArrangement = Arrangement.spacedBy(5.dp),
        horizontalAlignment = if (maxPosterWidth == Dp.Unspecified) Alignment.Start else Alignment.CenterHorizontally,
    ) {

        Box(
            modifier = Modifier
                .widthIn(max = maxPosterWidth)
                .fillMaxWidth()
                .aspectRatio(TvTokens.Layout.PosterAspectRatio)
                .then(
                    if (isFocused) {
                        Modifier.shadow(
                            elevation = 16.dp,
                            shape = TvTokens.Radii.CardShape,
                            ambientColor = Color(0x66FFFFFF),
                            spotColor = Color(0x88FFFFFF),
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(TvTokens.Radii.CardShape)
                .background(TvTokens.Colors.CardFrameBrush)
                .border(frameBorderWidth, frameBorderColor, TvTokens.Radii.CardShape),
        ) {
            if (trimmedUrl.isNotEmpty() && loadState != PosterLoadState.Failed) {
                val platformContext = LocalPlatformContext.current
                val request = remember(platformContext, trimmedUrl) {
                    ImageRequest.Builder(platformContext)
                        .data(trimmedUrl)
                        .crossfade(true)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = model.title,
                    contentScale = ContentScale.Crop,
                    onLoading = { loadState = PosterLoadState.Loading },
                    onSuccess = { loadState = PosterLoadState.Success },
                    onError = { loadState = PosterLoadState.Failed },
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (loadState == PosterLoadState.Loading && trimmedUrl.isNotEmpty()) {
                PosterLoadingPlaceholder()
            } else if (loadState == PosterLoadState.Failed || trimmedUrl.isEmpty()) {
                PosterBrokenFallback(
                    title = model.title,
                    isEmptyUrl = trimmedUrl.isEmpty(),
                )
            }

            // Specular top-left glint matching prototype .poster-frame::after
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = 0.16f),
                                0.28f to Color.White.copy(alpha = 0.02f),
                                0.55f to Color.Transparent,
                            ),
                        ),
                    ),
            )

            // Top-left real metadata badge (e.g. year)
            if (!model.badgeTopLeft.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(TvTokens.Radii.SmallShape)
                        .background(TvTokens.Colors.BadgeDarkBg)
                        .border(0.75.dp, Color(0x26FFFFFF), TvTokens.Radii.SmallShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = model.badgeTopLeft,
                        color = TvTokens.Colors.TextPrimary,
                        fontSize = TvTokens.Type.Badge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Selected indicator (top-end) when selected and not in delete mode
            if (selected && !deleteMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(TvTokens.Radii.SmallShape)
                        .background(TvTokens.Colors.AccentBlue)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "当前",
                        color = Color.White,
                        fontSize = TvTokens.Type.Badge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }

            // Delete mode confirmation badge
            if (deleteMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(TvTokens.Radii.SmallShape)
                        .background(TvTokens.Colors.Danger.copy(alpha = 0.94f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = "确认删除",
                        color = Color.White,
                        fontSize = TvTokens.Type.Badge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }

            // Bottom-right real remark badge (e.g. vod_remarks or last watched episode)
            if (!model.badgeBottomRight.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(TvTokens.Radii.SmallShape)
                        .background(TvTokens.Colors.BadgeDarkBg)
                        .border(0.75.dp, Color(0x24FFFFFF), TvTokens.Radii.SmallShape)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = model.badgeBottomRight,
                        color = TvTokens.Colors.BadgeRemarkText,
                        fontSize = TvTokens.Type.Badge,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Text(
            text = model.title,
            color = if (isFocused) Color.White else TvTokens.Colors.TextSecondary,
            fontSize = TvTokens.Type.PosterTitle,
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )

        if (!model.subText.isNullOrBlank()) {
            Text(
                text = model.subText,
                color = TvTokens.Colors.TextMuted,
                fontSize = TvTokens.Type.Badge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

@Composable
private fun PosterLoadingPlaceholder() {
    val transition = rememberInfiniteTransition(label = "posterShimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.06f,
        targetValue = 0.14f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "shimmerAlpha",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White.copy(alpha = alpha)),
        contentAlignment = Alignment.Center,
    ) {
        TvIcon(kind = TvIconKind.Film, tint = Color.White.copy(alpha = 0.22f), size = 22.dp)
    }
}

@Composable
private fun PosterBrokenFallback(
    title: String,
    isEmptyUrl: Boolean,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF1D2536), Color(0xFF111621)),
                ),
            )
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        TvIcon(kind = TvIconKind.Film, tint = TvTokens.Colors.TextSecondary, size = 22.dp)
        Text(
            text = title,
            color = TvTokens.Colors.TextPrimary,
            fontSize = TvTokens.Type.Caption,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (isEmptyUrl) "暂无海报" else "海报加载失败",
            color = TvTokens.Colors.TextMuted,
            fontSize = TvTokens.Type.Badge,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * Shimmer skeleton placeholder card with identical 2:3 aspect ratio.
 */
@Composable
fun TvPosterSkeletonCard(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "skeletonShimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.05f,
        targetValue = 0.13f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(TvTokens.Layout.PosterAspectRatio)
            .clip(RoundedCornerShape(TvTokens.Radii.Card))
            .background(Color.White.copy(alpha = alpha)),
    )
}
