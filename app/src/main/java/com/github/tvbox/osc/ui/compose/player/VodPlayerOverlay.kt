package com.github.tvbox.osc.ui.compose.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.github.tvbox.osc.ui.compose.components.TvButtonVariant
import com.github.tvbox.osc.ui.compose.components.TvFocusButton
import com.github.tvbox.osc.ui.compose.components.TvIcon
import com.github.tvbox.osc.ui.compose.components.TvIconKind
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import java.util.Locale

/**
 * Module 7: Standalone VOD Player Compose Overlay.
 * STRICTLY uses solid/gradient scrims over the native video surface — NEVER Haze real-time blur
 * in either Auto or Fallback material modes.
 */
@Composable
fun VodPlayerOverlay(
    state: VodPlayerUiState,
    onTogglePlayPause: () -> Unit,
    onSeekStep: (direction: Int) -> Unit,
    onPlayPrev: () -> Unit,
    onPlayNext: () -> Unit,
    onTimelineConfirm: (Boolean) -> Boolean,
    onRetry: () -> Unit,
    onReplay: () -> Unit,
    onSelectEpisode: (String, Int) -> Unit,
    onDecreaseSkipStart: () -> Unit,
    onDecreaseSkipEnd: () -> Unit,
    onCycleScale: () -> Unit,
    onCycleSpeed: () -> Unit,
    onCyclePlayer: () -> Unit,
    onCycleSkipStart: () -> Unit,
    onCycleSkipEnd: () -> Unit,
    onCycleSkipStep: () -> Unit,
    onSelectParse: (String) -> Unit,
    onToggleTools: () -> Unit,
    onInteraction: () -> Unit,
) {
    val playPauseFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }

    val settingsFocus = remember { FocusRequester() }
    var previousMode by remember { mutableStateOf(VodOverlayMode.Hidden) }

    LaunchedEffect(state.overlayMode, state.status is VodPlaybackStatus.Error) {
        val wasTools = previousMode == VodOverlayMode.Tools
        previousMode = state.overlayMode
        if (state.status is VodPlaybackStatus.Error) {
            withFrameNanos { }
            runCatching { retryFocus.requestFocus() }
        } else if (state.overlayMode != VodOverlayMode.Hidden) {
            withFrameNanos { }
            if (wasTools || state.overlayMode == VodOverlayMode.Tools) settingsFocus.requestFocus()
            else playPauseFocus.requestFocus()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Center Loading / Buffering / Error Scrim (pure solid dark surface, no blur)
        when (val status = state.status) {
            is VodPlaybackStatus.Loading -> {
                CenterStatusBadge(
                    title = status.message,
                    subtitle = "${state.title} ${state.episodeLabel}".trim(),
                    isError = false,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            VodPlaybackStatus.Buffering -> {
                CenterStatusBadge(
                    title = "正在缓冲...",
                    subtitle = null,
                    isError = false,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            is VodPlaybackStatus.Error -> {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(TvTokens.Radii.CardShape)
                        .background(TvTokens.Colors.VideoDrawerBg)
                        .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.CardShape)
                        .padding(horizontal = 28.dp, vertical = 20.dp),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvIcon(kind = TvIconKind.Alert, tint = TvTokens.Colors.Danger, size = 20.dp)
                            Text(
                                text = status.message,
                                color = Color.White,
                                fontSize = TvTokens.Type.SectionTitle,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            TvFocusButton(
                                text = "重新加载",
                                variant = TvButtonVariant.Primary,
                                onClick = {
                                    onInteraction()
                                    onRetry()
                                },
                                modifier = Modifier.focusRequester(retryFocus),
                            )
                            if (state.hasNextEpisode) {
                                TvFocusButton(
                                    text = "下一集",
                                    onClick = {
                                        onInteraction()
                                        onPlayNext()
                                    },
                                )
                            }
                            TvFocusButton(
                                text = "内核：${VodPlayerStateMachine.playerLabel(state.config.playerType)}",
                                onClick = {
                                    onInteraction()
                                    onCyclePlayer()
                                },
                            )
                        }
                    }
                }
            }

            else -> Unit
        }

        // 2. Center Seek Preview Pill (pure solid surface, no blur)
        state.seekPreview?.let { preview ->
            val sign = if (preview.deltaMs >= 0) "+" else "-"
            val deltaSec = kotlin.math.abs(preview.deltaMs) / 1000L
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(TvTokens.Radii.PillShape)
                    .background(TvTokens.Colors.VideoDrawerBg)
                    .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.PillShape)
                    .padding(horizontal = 24.dp, vertical = 12.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (deltaSec > 0) "${sign}${deltaSec}s" else "定位",
                        color = TvTokens.Colors.AccentCyan,
                        fontSize = TvTokens.Type.Body,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "${VodPlayerStateMachine.formatDurationMs(preview.targetMs)} / ${VodPlayerStateMachine.formatDurationMs(preview.durationMs)}",
                        color = Color.White,
                        fontSize = TvTokens.Type.SectionTitle,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // 2b. Transient toast when overlay is hidden (e.g. seeking on unknown-duration stream)
        if (state.overlayMode == VodOverlayMode.Hidden && state.seekPreview == null) {
            state.statusToast?.takeIf { it.isNotBlank() }?.let { toastText ->
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .clip(TvTokens.Radii.PillShape)
                        .background(TvTokens.Colors.VideoDrawerBg)
                        .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.PillShape)
                        .padding(horizontal = 22.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = toastText,
                        color = Color.White,
                        fontSize = TvTokens.Type.Body,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // 3. Top & Bottom Pure-Gradient Control Overlay (NO Haze blur)
        if (state.overlayMode != VodOverlayMode.Hidden) {
            // Top Gradient Scrim
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(
                        TvTokens.Colors.VideoScrimTopBrush,
                    )
                    .padding(
                        start = TvTokens.SafeInset.Horizontal,
                        end = TvTokens.SafeInset.Horizontal,
                        top = TvTokens.SafeInset.Vertical,
                        bottom = 26.dp,
                    ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "${state.title}  ${state.episodeLabel}".trim().ifBlank { "正在播放" },
                            color = Color.White,
                            fontSize = TvTokens.Type.SectionTitle,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val hintText = state.statusToast ?: if (state.overlayMode == VodOverlayMode.Controls) {
                            if (state.durationMs > 0) "时间轴按确认进入或结束定位 · 菜单键展开设置 · 返回键收起"
                            else "时长未知，暂不支持定位 · 菜单键展开设置 · 返回键收起"
                        } else {
                            "返回键收起设置，回到播放控制"
                        }
                        Text(
                            text = hintText,
                            color = TvTokens.Colors.TextSecondary,
                            fontSize = TvTokens.Type.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusChip(
                            text = VodPlayerStateMachine.playerLabel(state.config.playerType),
                            accent = TvTokens.Colors.AccentBlue,
                        )
                        StatusChip(
                            text = String.format(Locale.US, "%.2gx", state.config.speed),
                            accent = TvTokens.Colors.AccentCyan,
                        )
                    }
                }
            }

            // Bottom Gradient Scrim + Controls & Tools
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        TvTokens.Colors.VideoScrimBottomBrush,
                    )
                    .padding(
                        start = TvTokens.SafeInset.Horizontal + 6.dp,
                        end = TvTokens.SafeInset.Horizontal + 6.dp,
                        top = 28.dp,
                        bottom = TvTokens.SafeInset.Vertical + 3.dp,
                    ),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Main Transport Row: Play/Pause + Time + Focusable Timeline Bar + Tools Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvFocusButton(
                            text = if (state.isPlaying) "暂停" else "播放",
                            icon = if (state.isPlaying) TvIconKind.Pause else TvIconKind.Play,
                            variant = TvButtonVariant.Primary,
                            onClick = {
                                onInteraction()
                                onTogglePlayPause()
                            },
                            modifier = Modifier
                                .focusRequester(playPauseFocus)
                                .onFocusChanged { if (it.isFocused) onInteraction() },
                        )

                        Text(
                            text = state.formattedPosition,
                            color = Color.White,
                            fontSize = TvTokens.Type.Caption,
                            fontWeight = FontWeight.SemiBold,
                        )

                        VodTimelineBar(
                            positionMs = state.positionMs,
                            durationMs = state.durationMs,
                            bufferedPercent = state.bufferedPercent,
                            onSeekStep = { dir ->
                                onInteraction()
                                onSeekStep(dir)
                            },
                            onConfirm = onTimelineConfirm,
                            onFocused = onInteraction,
                            modifier = Modifier.weight(1f),
                        )

                        Text(
                            text = state.formattedDuration,
                            color = TvTokens.Colors.TextSecondary,
                            fontSize = TvTokens.Type.Caption,
                            fontWeight = FontWeight.Medium,
                        )

                        TvFocusButton(
                            text = if (state.overlayMode == VodOverlayMode.Tools) "收起设置" else "播放设置",
                            icon = TvIconKind.Settings,
                            selected = state.overlayMode == VodOverlayMode.Tools,
                            onClick = {
                                onInteraction()
                                onToggleTools()
                            },
                            modifier = Modifier.focusRequester(settingsFocus).onFocusChanged { if (it.isFocused) onInteraction() },
                        )
                    }

                    // Expanded Tools Panel (Solid surface card over gradient, zero blur)
                    if (state.overlayMode == VodOverlayMode.Tools) {
                        var panel by remember { mutableStateOf<VodContentPanel?>(null) }
                        var line by remember(state.currentLine) { mutableStateOf(state.currentLine) }
                        val hasSynopsis = state.synopsis.isNotBlank()
                        val hasEpisodes = state.lines.any { it.episodes.isNotEmpty() }
                        val infoFocus = remember { FocusRequester() }
                        val episodesFocus = remember { FocusRequester() }
                        val toolsList = rememberLazyListState()
                        val focusScope = rememberCoroutineScope()
                        BackHandler(enabled = panel != null) {
                            val fromSynopsis = panel == VodContentPanel.Synopsis
                            panel = null
                            onInteraction()
                            focusScope.launch {
                                toolsList.scrollToItem(if (fromSynopsis || !hasSynopsis) 0 else 1)
                                withFrameNanos { }
                                (if (fromSynopsis) infoFocus else episodesFocus).requestFocus()
                            }
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(TvTokens.Radii.CardShape)
                                .background(TvTokens.Colors.VideoDrawerBg)
                                .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.CardShape)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            LazyRow(
                                state = toolsList,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(end = 8.dp),
                            ) {
                                if (hasSynopsis) item(key = "synopsis") {
                                    TvFocusButton("简介", {
                                        onInteraction()
                                        panel = if (panel == VodContentPanel.Synopsis) null else VodContentPanel.Synopsis
                                    }, modifier = Modifier.focusRequester(infoFocus), selected = panel == VodContentPanel.Synopsis)
                                }
                                if (hasEpisodes) item(key = "episodes") {
                                    TvFocusButton("选集与线路", {
                                        onInteraction()
                                        panel = if (panel == VodContentPanel.Episodes) null else VodContentPanel.Episodes
                                    }, modifier = Modifier.focusRequester(episodesFocus), selected = panel == VodContentPanel.Episodes)
                                }
                                item(key = "prev") {
                                    TvFocusButton(
                                        text = "上一集",
                                        enabled = state.hasPrevEpisode,
                                        onClick = {
                                            onInteraction()
                                            onPlayPrev()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                                item(key = "next") {
                                    TvFocusButton(
                                        text = "下一集",
                                        enabled = state.hasNextEpisode,
                                        onClick = {
                                            onInteraction()
                                            onPlayNext()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                                item(key = "replay") {
                                    TvFocusButton(
                                        text = "重播",
                                        onClick = {
                                            onInteraction()
                                            onReplay()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                                item(key = "scale") {
                                    TvFocusButton(
                                        text = "比例：${VodPlayerStateMachine.scaleLabel(state.config.scaleType)}",
                                        onClick = {
                                            onInteraction()
                                            onCycleScale()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                                item(key = "speed") {
                                    TvFocusButton(
                                        text = "倍速：${String.format(Locale.US, "%.2gx", state.config.speed)}",
                                        onClick = {
                                            onInteraction()
                                            onCycleSpeed()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                                item(key = "player") {
                                    TvFocusButton(
                                        text = "内核：${VodPlayerStateMachine.playerLabel(state.config.playerType)}",
                                        onClick = {
                                            onInteraction()
                                            onCyclePlayer()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                                item(key = "skip_start") {
                                    TvFocusButton(
                                        text = "片头：${VodPlayerStateMachine.formatDurationMs(state.config.skipStartSec * 1000L)}",
                                        onClick = {
                                            onInteraction()
                                            onCycleSkipStart()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                                item(key = "skip_end") {
                                    TvFocusButton(
                                        text = "片尾：${VodPlayerStateMachine.formatDurationMs(state.config.skipEndSec * 1000L)}",
                                        onClick = {
                                            onInteraction()
                                            onCycleSkipEnd()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                                item(key = "decrease_start") {
                                    TvFocusButton("减少片头", onDecreaseSkipStart, enabled = state.config.skipStartSec > 0)
                                }
                                item(key = "decrease_end") {
                                    TvFocusButton("减少片尾", onDecreaseSkipEnd, enabled = state.config.skipEndSec > 0)
                                }
                                item(key = "skip_step") {
                                    TvFocusButton(
                                        text = "步长：${state.config.skipStepSec}s",
                                        onClick = {
                                            onInteraction()
                                            onCycleSkipStep()
                                        },
                                        modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                    )
                                }
                            }

                            if (panel == VodContentPanel.Synopsis && hasSynopsis) {
                                Text(state.synopsis, color = Color.White, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            }
                            if (panel == VodContentPanel.Episodes && hasEpisodes) {
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(state.lines, key = { it.key }) { choice ->
                                        TvFocusButton(choice.key, {
                                            onInteraction()
                                            line = choice.key
                                        }, selected = choice.key == line)
                                    }
                                }
                                val episodes = state.lines.firstOrNull { it.key == line }?.episodes.orEmpty()
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    items(episodes.size) { index ->
                                        TvFocusButton(episodes[index].ifBlank { "第${index + 1}集" }, {
                                            onSelectEpisode(line, index)
                                        }, selected = line == state.currentLine && index == state.currentEpisode)
                                    }
                                }
                            }

                            // Conditional Parse Interface Row (only when current play item uses VIP/JX parse list)
                            if (state.showParseRow && state.parseChoices.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "解析接口",
                                        color = TvTokens.Colors.TextSecondary,
                                        fontSize = TvTokens.Type.Caption,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        items(state.parseChoices, key = { it.name }) { parse ->
                                            TvFocusButton(
                                                text = parse.name,
                                                selected = parse.selected,
                                                onClick = {
                                                    onInteraction()
                                                    onSelectParse(parse.name)
                                                },
                                                modifier = Modifier.onFocusChanged { if (it.isFocused) onInteraction() },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CenterStatusBadge(
    title: String,
    subtitle: String?,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(TvTokens.Radii.CardShape)
            .background(TvTokens.Colors.VideoDrawerBg)
            .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.CardShape)
            .padding(horizontal = 24.dp, vertical = 14.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                color = if (isError) TvTokens.Colors.Danger else Color.White,
                fontSize = TvTokens.Type.Body,
                fontWeight = FontWeight.SemiBold,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = TvTokens.Colors.TextSecondary,
                    fontSize = TvTokens.Type.Caption,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StatusChip(
    text: String,
    accent: Color,
) {
    Box(
        modifier = Modifier
            .clip(TvTokens.Radii.PillShape)
            .background(Color(0x990B0E15))
            .border(1.dp, accent.copy(alpha = 0.55f), TvTokens.Radii.PillShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = TvTokens.Type.Badge,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private enum class VodContentPanel { Synopsis, Episodes }

@Composable
private fun VodTimelineBar(
    positionMs: Long,
    durationMs: Long,
    bufferedPercent: Int,
    onSeekStep: (direction: Int) -> Unit,
    onConfirm: (Boolean) -> Boolean,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    var seeking by remember(durationMs > 0L) { mutableStateOf(false) }
    BackHandler(enabled = seeking) { seeking = false; onFocused() }
    val playFraction = if (durationMs > 0L) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val bufferFraction = (bufferedPercent.coerceIn(0, 100) / 100f)

    Box(
        modifier = modifier
            .height(24.dp)
            .clip(TvTokens.Radii.PillShape)
            .background(if (seeking) TvTokens.Colors.AccentBlueFill else if (isFocused) Color(0x28FFFFFF) else Color.Transparent)
            .border(
                width = if (isFocused) 1.5.dp else 0.dp,
                color = if (isFocused) TvTokens.Colors.FocusRing else Color.Transparent,
                shape = TvTokens.Radii.PillShape,
            )
            .onFocusChanged { if (it.isFocused) onFocused() else seeking = false }
            .onPreviewKeyEvent { keyEvent ->
                if (seeking && keyEvent.type == KeyEventType.KeyDown) {
                    when (keyEvent.key) {
                        Key.DirectionLeft -> {
                            onSeekStep(-1)
                            true
                        }

                        Key.DirectionRight -> {
                            onSeekStep(1)
                            true
                        }

                        else -> false
                    }
                } else {
                    false
                }
            }
            .clickable(interactionSource = interactionSource, indication = null) {
                seeking = onConfirm(seeking)
                onFocused()
            }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        // Track background
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isFocused) 7.dp else 5.dp)
                .clip(TvTokens.Radii.PillShape)
                .background(Color(0x38FFFFFF)),
        ) {
            if (bufferFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(bufferFraction)
                        .fillMaxHeight()
                        .background(Color(0x55FFFFFF)),
                )
            }
            if (playFraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(playFraction)
                        .fillMaxHeight()
                        .background(TvTokens.Colors.AccentCyan),
                )
            }
        }
    }
}
