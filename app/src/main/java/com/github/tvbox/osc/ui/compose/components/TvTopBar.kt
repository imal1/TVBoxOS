package com.github.tvbox.osc.ui.compose.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.focus.TvFocusRegistry
import com.github.tvbox.osc.ui.compose.focus.tvFocusTarget
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

data class TvTopBarTab(
    val id: String,
    val label: String,
    val focusKey: String = FocusItemKey.forTab(id),
)

enum class TvTopBarAction(
    val entryId: String,
    val label: String,
    val icon: TvIconKind,
) {
    Search("search", "搜索", TvIconKind.Search),
    Live("live", "直播", TvIconKind.Live),
    History("history", "历史", TvIconKind.History),
    Collect("collect", "收藏", TvIconKind.Collect),
    Push("push", "推送", TvIconKind.Push),
    Settings("settings", "设置", TvIconKind.Settings);

    val focusKey: String
        get() = FocusItemKey.forEntry(entryId)
}

/**
 * Shared Android TV Top Bar matching docs/design-delivery/prototype/styles.css & app.js.
 * Keeps all interactive controls inside 1920x1080 overscan safe insets (horizontal >= 48dp, top >= 27dp).
 */
@Composable
fun TvTopBar(
    tabs: List<TvTopBarTab>,
    activeTabId: String,
    onSelectTab: (TvTopBarTab) -> Unit,
    onAction: (TvTopBarAction) -> Unit,
    focusRegistry: TvFocusRegistry,
    modifier: Modifier = Modifier,
    sourceName: String? = null,
    activeAction: TvTopBarAction? = null,
    onFocusKeyChanged: ((String) -> Unit)? = null,
) {
    var clockText by remember { mutableStateOf(formatCurrentTime()) }
    LaunchedEffect(Unit) {
        while (true) {
            clockText = formatCurrentTime()
            delay(1_000L)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .zIndex(25f)
            .padding(
                start = TvTokens.SafeInset.Horizontal,
                end = TvTokens.SafeInset.Horizontal,
                top = TvTokens.SafeInset.Vertical,
                bottom = 8.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Left: Search pill + horizontal category tabs
        Row(
            modifier = Modifier.weight(1f, fill = false),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TopBarSearchPill(
                active = activeAction == TvTopBarAction.Search,
                onClick = { onAction(TvTopBarAction.Search) },
                modifier = Modifier.tvFocusTarget(
                    key = TvTopBarAction.Search.focusKey,
                    registry = focusRegistry,
                    onFocused = { onFocusKeyChanged?.invoke(TvTopBarAction.Search.focusKey) },
                ),
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items(tabs, key = { it.id }) { tab ->
                    TopBarCategoryTab(
                        label = tab.label,
                        selected = tab.id == activeTabId,
                        onClick = { onSelectTab(tab) },
                        modifier = Modifier.tvFocusTarget(
                            key = tab.focusKey,
                            registry = focusRegistry,
                            onFocused = { onFocusKeyChanged?.invoke(tab.focusKey) },
                        ),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // Right: App/Source tag + 5 circular action buttons + live clock
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val tagText = if (!sourceName.isNullOrBlank()) "TVBox · $sourceName" else "TVBox"
            Box(
                modifier = Modifier
                    .widthIn(max = 136.dp)
                    .clip(TvTokens.Radii.PillShape)
                    .background(Color(0x0FFFFFFF))
                    .border(1.dp, Color(0x17FFFFFF), TvTokens.Radii.PillShape)
                    .padding(horizontal = 9.dp, vertical = 4.dp),
            ) {
                Text(
                    text = tagText,
                    color = TvTokens.Colors.TextMuted,
                    fontSize = TvTokens.Type.Badge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            listOf(
                TvTopBarAction.Live,
                TvTopBarAction.History,
                TvTopBarAction.Collect,
                TvTopBarAction.Push,
                TvTopBarAction.Settings,
            ).forEach { action ->
                TopBarCircularIconButton(
                    action = action,
                    selected = activeAction == action,
                    onClick = { onAction(action) },
                    modifier = Modifier.tvFocusTarget(
                        key = action.focusKey,
                        registry = focusRegistry,
                        onFocused = { onFocusKeyChanged?.invoke(action.focusKey) },
                    ),
                )
            }

            Text(
                text = clockText,
                color = Color(0xE0F5F7FA),
                fontSize = TvTokens.Type.TopBarClock,
                fontWeight = FontWeight.Normal,
                maxLines = 1,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun TopBarSearchPill(
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) TvTokens.Focus.ButtonScale else 1f,
        animationSpec = tween(TvTokens.Motion.FocusDurationMs, easing = TvTokens.Motion.EaseSpring),
        label = "searchPillScale",
    )

    val bg = when {
        isFocused -> TvTokens.Colors.FocusFill
        active -> TvTokens.Colors.AccentBlueFill
        else -> Color.Transparent
    }
    val border = when {
        isFocused -> TvTokens.Colors.FocusRing
        active -> TvTokens.Colors.AccentBlue
        else -> Color.Transparent
    }
    val fg = when {
        isFocused -> TvTokens.Colors.FocusInk
        active -> Color.White
        else -> TvTokens.Colors.TextSecondary
    }

    Row(
        modifier = modifier
            .zIndex(if (isFocused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(TvTokens.Radii.PillShape)
            .background(bg, TvTokens.Radii.PillShape)
            .border(1.5.dp, border, TvTokens.Radii.PillShape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TvIcon(kind = TvIconKind.Search, tint = fg, size = 15.dp)
        Text(
            text = "搜索",
            color = fg,
            fontSize = TvTokens.Type.TopBarTab,
            fontWeight = if (isFocused || active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
        if (active) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isFocused) Color(0xFF1A62CC) else TvTokens.Colors.AccentBlue),
            )
        }
    }
}

@Composable
private fun TopBarCategoryTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) TvTokens.Focus.TabScale else 1f,
        animationSpec = tween(TvTokens.Motion.FocusDurationMs, easing = TvTokens.Motion.EaseSpring),
        label = "tabScale",
    )

    val bg = when {
        isFocused -> TvTokens.Colors.FocusTabBg
        else -> Color.Transparent
    }
    val border = when {
        isFocused -> TvTokens.Colors.FocusRing
        else -> Color.Transparent
    }
    val textColor = when {
        isFocused || selected -> Color.White
        else -> Color(0x9EEBF0F8)
    }

    Column(
        modifier = modifier
            .zIndex(if (isFocused) 2f else 0f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(TvTokens.Radii.PillShape)
            .background(bg, TvTokens.Radii.PillShape)
            .border(if (isFocused) 2.dp else 0.dp, border, TvTokens.Radii.PillShape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = TvTokens.Type.TopBarTab,
            fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(3.dp))
        // Android TV active tab short indicator (preserved even when focused to distinguish active+focused vs unfocused+focused)
        Box(
            modifier = Modifier
                .width(18.dp)
                .height(2.5.dp)
                .clip(TvTokens.Radii.PillShape)
                .background(
                    when {
                        selected && isFocused -> TvTokens.Colors.AccentBlue
                        selected -> Color.White
                        else -> Color.Transparent
                    },
                ),
        )
    }
}

@Composable
private fun TopBarCircularIconButton(
    action: TvTopBarAction,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isFocused) TvTokens.Focus.IconButtonScale else 1f,
        animationSpec = tween(TvTokens.Motion.FocusDurationMs, easing = TvTokens.Motion.EaseSpring),
        label = "iconBtnScale",
    )

    val bg = when {
        isFocused -> TvTokens.Colors.FocusFill
        selected -> TvTokens.Colors.AccentBlueFill
        else -> Color(0x14FFFFFF)
    }
    val border = when {
        isFocused -> TvTokens.Colors.FocusRing
        selected -> TvTokens.Colors.AccentBlue
        else -> Color.Transparent
    }
    val iconTint = when {
        isFocused && selected -> Color(0xFF1A62CC)
        isFocused -> TvTokens.Colors.FocusInk
        selected -> Color.White
        else -> Color(0xC7F0F4FA)
    }

    Box(
        modifier = Modifier.zIndex(if (isFocused) 10f else 0f),
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(
            modifier = modifier
                .size(32.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(CircleShape)
                .background(bg, CircleShape)
                .border(if (isFocused || selected) 1.5.dp else 0.dp, border, CircleShape)
                .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            TvIcon(kind = action.icon, tint = iconTint, size = 15.dp)
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 3.dp)
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(if (isFocused) Color(0xFF1A62CC) else TvTokens.Colors.AccentBlue),
                )
            }
        }

        if (isFocused) {
            Box(
                modifier = Modifier
                    .offset(y = 37.dp)
                    .clip(TvTokens.Radii.SmallShape)
                    .background(Color(0xEB0C1018))
                    .border(1.dp, Color(0x2EFFFFFF), TvTokens.Radii.SmallShape)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            ) {
                Text(
                    text = action.label,
                    color = Color.White,
                    fontSize = TvTokens.Type.Badge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun formatCurrentTime(): String {
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}
