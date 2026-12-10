package com.github.tvbox.osc.ui.compose.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.tv.material3.Text
import com.github.tvbox.osc.ui.compose.components.TvButtonVariant
import com.github.tvbox.osc.ui.compose.components.TvFocusButton
import com.github.tvbox.osc.ui.compose.components.TvIcon
import com.github.tvbox.osc.ui.compose.components.TvIconKind
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import com.github.tvbox.osc.util.PlayerType

/**
 * Module 8: Standalone Live TV Player Compose Overlay.
 * STRICTLY uses solid/gradient scrims over the native video surface — NEVER Haze blur,
 * NO fake EPG program guides, NO fake channel logos.
 */
@Composable
fun LivePlayerOverlay(
    state: LivePlayerUiState,
    onSelectBrowsingGroup: (Int) -> Unit,
    onSelectChannel: (groupIndex: Int, channelIndex: Int) -> Unit,
    onOpenPasswordForGroup: (Int) -> Unit,
    onSubmitPassword: (String) -> Unit,
    onCancelPassword: () -> Unit,
    onSelectSettingCategory: (LiveSettingCategory) -> Unit,
    onSelectSourceIndex: (Int) -> Unit,
    onSelectScale: (Int) -> Unit,
    onSelectPlayerType: (Int) -> Unit,
    onSelectTimeout: (Int) -> Unit,
    onTogglePreference: (Int) -> Unit,
    onRetryLoad: () -> Unit,
    onRetryCurrentStream: () -> Unit,
    onOpenChannelDrawer: () -> Unit,
    onExit: () -> Unit,
    onDrawerInteraction: () -> Unit,
) {
    val hasPasswordDialog = state.passwordPrompt != null

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Load Status (Loading / Empty / Error) — reachable focus exits
        when (val load = state.loadStatus) {
            is LiveLoadStatus.Loading -> {
                SolidCenterCard(
                    title = load.message,
                    subtitle = null,
                    isError = false,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            is LiveLoadStatus.Empty -> {
                val exitFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    runCatching { exitFocus.requestFocus() }
                }
                SolidCenterActionCard(
                    title = load.message,
                    subtitle = "请在设置中配置包含直播源的接口地址",
                    primaryLabel = "返回",
                    onPrimary = onExit,
                    primaryFocus = exitFocus,
                    secondaryLabel = "重试",
                    onSecondary = onRetryLoad,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            is LiveLoadStatus.Error -> {
                val retryFocus = remember { FocusRequester() }
                LaunchedEffect(Unit) {
                    withFrameNanos { }
                    runCatching { retryFocus.requestFocus() }
                }
                SolidCenterActionCard(
                    title = "直播加载失败",
                    subtitle = load.message,
                    primaryLabel = "重新加载",
                    onPrimary = onRetryLoad,
                    primaryFocus = retryFocus,
                    secondaryLabel = "返回",
                    onSecondary = onExit,
                    modifier = Modifier.align(Alignment.Center),
                )
            }

            LiveLoadStatus.Ready -> Unit
        }

        // 2. Buffering / Stream Failure Feedback (only when no drawer/password blocks it)
        if (state.loadStatus == LiveLoadStatus.Ready && state.drawerMode == LiveDrawerMode.None && !hasPasswordDialog) {
            if (state.streamErrorBanner != null) {
                val retryFocus = remember { FocusRequester() }
                LaunchedEffect(state.streamErrorBanner) {
                    withFrameNanos { }
                    runCatching { retryFocus.requestFocus() }
                }
                SolidCenterActionCard(
                    title = "播放连接失败",
                    subtitle = state.streamErrorBanner,
                    primaryLabel = "重试当前频道",
                    onPrimary = onRetryCurrentStream,
                    primaryFocus = retryFocus,
                    secondaryLabel = "频道列表",
                    onSecondary = onOpenChannelDrawer,
                    modifier = Modifier.align(Alignment.Center),
                )
            } else if (state.isBuffering) {
                SolidCenterCard(
                    title = "正在连接直播流...",
                    subtitle = state.currentChannel?.channelName,
                    isError = false,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
        }

        // 3. 3-second Channel Info Banner (shifts to TopStart when right SettingDrawer is open)
        state.channelBannerText?.let { banner ->
            val bannerAlign = if (state.drawerMode == LiveDrawerMode.SettingDrawer) {
                Alignment.TopStart
            } else {
                Alignment.TopEnd
            }
            Box(
                modifier = Modifier
                    .align(bannerAlign)
                    .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical)
                    .clip(TvTokens.Radii.PillShape)
                    .background(TvTokens.Colors.VideoDrawerBg)
                    .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.PillShape)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                Text(
                    text = banner,
                    color = Color.White,
                    fontSize = TvTokens.Type.Body,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // 4. Optional Live Clock & Real Net Speed HUD (bottom-right safe area)
        if (state.loadStatus == LiveLoadStatus.Ready &&
            (state.preferences.showTime || state.preferences.showNetSpeed)
        ) {
            val hudAlign = if (state.drawerMode == LiveDrawerMode.SettingDrawer) {
                Alignment.BottomStart
            } else {
                Alignment.BottomEnd
            }
            Row(
                modifier = Modifier
                    .align(hudAlign)
                    .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical)
                    .clip(TvTokens.Radii.PillShape)
                    .background(Color(0xB80B0E15))
                    .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.PillShape)
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.preferences.showTime && state.clockText.isNotBlank()) {
                    Text(
                        text = state.clockText,
                        color = Color.White,
                        fontSize = TvTokens.Type.Caption,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (state.preferences.showNetSpeed && state.netSpeedText.isNotBlank()) {
                    Text(
                        text = state.netSpeedText,
                        color = TvTokens.Colors.AccentCyan,
                        fontSize = TvTokens.Type.Caption,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        }

        // 5. Left Channel Drawer (Group + Channel dual columns, pure solid scrim, zero blur)
        if (state.drawerMode == LiveDrawerMode.ChannelDrawer) {
            LeftChannelDrawer(
                state = state,
                blockFocus = hasPasswordDialog,
                onSelectBrowsingGroup = onSelectBrowsingGroup,
                onSelectChannel = onSelectChannel,
                onOpenPasswordForGroup = onOpenPasswordForGroup,
                onInteraction = onDrawerInteraction,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }

        // 6. Right Setting Drawer (5 setting categories + option column, pure solid scrim, zero blur)
        if (state.drawerMode == LiveDrawerMode.SettingDrawer) {
            RightSettingDrawer(
                state = state,
                onSelectCategory = onSelectSettingCategory,
                onSelectSourceIndex = onSelectSourceIndex,
                onSelectScale = onSelectScale,
                onSelectPlayerType = onSelectPlayerType,
                onSelectTimeout = onSelectTimeout,
                onTogglePreference = onTogglePreference,
                onInteraction = onDrawerInteraction,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        // 7. Single-Layer Password Dialog for Locked Groups (focus trapped, pauses auto-hide)
        state.passwordPrompt?.let { prompt ->
            LivePasswordModal(
                prompt = prompt,
                onSubmit = onSubmitPassword,
                onCancel = onCancelPassword,
            )
        }
    }
}

@Composable
private fun LeftChannelDrawer(
    state: LivePlayerUiState,
    blockFocus: Boolean,
    onSelectBrowsingGroup: (Int) -> Unit,
    onSelectChannel: (groupIndex: Int, channelIndex: Int) -> Unit,
    onOpenPasswordForGroup: (Int) -> Unit,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val groupListState = rememberLazyListState()
    val channelListState = rememberLazyListState()
    val initialChannelFocus = remember { FocusRequester() }
    val initialGroupFocus = remember { FocusRequester() }

    val targetChIdx = if (state.browsingGroupIndex == state.playingGroupIndex && state.playingChannelIndex >= 0) {
        state.playingChannelIndex
    } else {
        0
    }

    LaunchedEffect(state.drawerMode, blockFocus) {
        if (blockFocus) return@LaunchedEffect
        val grp = state.browsingGroupIndex.coerceIn(0, (state.groups.size - 1).coerceAtLeast(0))
        if (state.groups.isNotEmpty()) groupListState.scrollToItem(grp)
        val channels = state.browsingChannels
        if (channels.isNotEmpty()) {
            channelListState.scrollToItem(targetChIdx.coerceIn(0, channels.lastIndex))
            withFrameNanos { }
            if (!runCatching { initialChannelFocus.requestFocus() }.getOrDefault(false)) {
                runCatching { initialGroupFocus.requestFocus() }
            }
        } else {
            withFrameNanos { }
            runCatching { initialGroupFocus.requestFocus() }
        }
    }

    Row(
        modifier = modifier
            .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical)
            .fillMaxHeight()
            .width(440.dp)
            .clip(TvTokens.Radii.CardShape)
            .background(TvTokens.Colors.VideoDrawerBg)
            .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.CardShape)
            .padding(14.dp)
            .focusProperties {
                onEnter = {
                    if (blockFocus) cancelFocusChange()
                }
            },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Column A: Channel Groups
        Column(
            modifier = Modifier
                .width(148.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "频道分组",
                color = TvTokens.Colors.TextSecondary,
                fontSize = TvTokens.Type.Caption,
                fontWeight = FontWeight.SemiBold,
            )
            LazyColumn(
                state = groupListState,
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(state.groups, key = { idx, g -> "${g.groupIndex}_${g.groupName}_$idx" }) { idx, group ->
                    val isSelected = idx == state.browsingGroupIndex
                    val isLocked = state.isGroupLocked(idx)
                    DrawerRowItem(
                        title = group.groupName,
                        badge = null,
                        icon = if (isLocked) TvIconKind.Lock else null,
                        selected = isSelected,
                        onClick = { onSelectBrowsingGroup(idx) },
                        onFocused = onInteraction,
                        modifier = if (idx == state.browsingGroupIndex) {
                            Modifier.focusRequester(initialGroupFocus)
                        } else {
                            Modifier
                        },
                    )
                }
            }
        }

        // Column B: Channels in selected group (no fake EPG / no fake logos)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val activeGroup = state.groups.getOrNull(state.browsingGroupIndex)
            Text(
                text = activeGroup?.groupName ?: "频道列表",
                color = Color.White,
                fontSize = TvTokens.Type.Caption,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (state.isGroupLocked(state.browsingGroupIndex)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TvIcon(kind = TvIconKind.Lock, tint = TvTokens.Colors.Warning, size = 24.dp)
                        Text(
                            text = "该分组已加密",
                            color = Color.White,
                            fontSize = TvTokens.Type.Body,
                            fontWeight = FontWeight.SemiBold,
                        )
                        TvFocusButton(
                            text = "输入密码解锁",
                            icon = TvIconKind.Lock,
                            variant = TvButtonVariant.Primary,
                            onClick = { onOpenPasswordForGroup(state.browsingGroupIndex) },
                        )
                    }
                }
            } else {
                val channels = state.browsingChannels
                LazyColumn(
                    state = channelListState,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    itemsIndexed(channels, key = { idx, ch -> "${ch.groupIndex}_${ch.channelIndex}_$idx" }) { idx, channel ->
                        val isPlaying = state.playingGroupIndex == channel.groupIndex &&
                            state.playingChannelIndex == channel.channelIndex
                        DrawerRowItem(
                            title = "${channel.channelNum}  ${channel.channelName}",
                            badge = if (channel.sourceCount > 1) "${channel.sourceCount}线" else null,
                            icon = null,
                            selected = isPlaying,
                            onClick = { onSelectChannel(channel.groupIndex, channel.channelIndex) },
                            onFocused = onInteraction,
                            modifier = if (idx == targetChIdx) {
                                Modifier.focusRequester(initialChannelFocus)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RightSettingDrawer(
    state: LivePlayerUiState,
    onSelectCategory: (LiveSettingCategory) -> Unit,
    onSelectSourceIndex: (Int) -> Unit,
    onSelectScale: (Int) -> Unit,
    onSelectPlayerType: (Int) -> Unit,
    onSelectTimeout: (Int) -> Unit,
    onTogglePreference: (Int) -> Unit,
    onInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val firstCategoryFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstCategoryFocus.requestFocus() }
    }

    Row(
        modifier = modifier
            .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical)
            .fillMaxHeight()
            .width(420.dp)
            .clip(TvTokens.Radii.CardShape)
            .background(TvTokens.Colors.VideoDrawerBg)
            .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.CardShape)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Left column: 5 Setting Categories
        Column(
            modifier = Modifier
                .width(134.dp)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "直播设置",
                color = TvTokens.Colors.TextSecondary,
                fontSize = TvTokens.Type.Caption,
                fontWeight = FontWeight.SemiBold,
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                itemsIndexed(LiveSettingCategory.entries, key = { _, cat -> cat.name }) { idx, category ->
                    DrawerRowItem(
                        title = category.label,
                        badge = null,
                        icon = null,
                        selected = state.selectedSettingCategory == category,
                        onClick = { onSelectCategory(category) },
                        onFocused = {
                            onInteraction()
                            if (state.selectedSettingCategory != category) {
                                onSelectCategory(category)
                            }
                        },
                        modifier = if (idx == 0) Modifier.focusRequester(firstCategoryFocus) else Modifier,
                    )
                }
            }
        }

        // Right column: Options for active category
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = state.selectedSettingCategory.label,
                color = Color.White,
                fontSize = TvTokens.Type.Caption,
                fontWeight = FontWeight.Bold,
            )
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f),
            ) {
                when (state.selectedSettingCategory) {
                    LiveSettingCategory.SourceLine -> {
                        val channel = state.currentChannel ?: return@LazyColumn
                        itemsIndexed(channel.playableSourceIndices(), key = { _, index -> "src_$index" }) { _, idx ->
                            DrawerRowItem(
                                title = channel.sourceLabel(idx),
                                badge = null,
                                icon = null,
                                selected = idx == state.playingSourceIndex,
                                onClick = { onSelectSourceIndex(idx) },
                                onFocused = onInteraction,
                            )
                        }
                    }

                    LiveSettingCategory.Scale -> {
                        itemsIndexed(LivePlayerStateMachine.SCALE_LABELS, key = { idx, _ -> "sc_$idx" }) { idx, label ->
                            DrawerRowItem(
                                title = label,
                                badge = null,
                                icon = null,
                                selected = idx == state.preferences.scaleType,
                                onClick = { onSelectScale(idx) },
                                onFocused = onInteraction,
                            )
                        }
                    }

                    LiveSettingCategory.PlayerEngine -> {
                        itemsIndexed(LivePlayerStateMachine.PLAYER_LABELS, key = { idx, _ -> "pl_$idx" }) { idx, label ->
                            val targetType = if (idx == 0) PlayerType.SYSTEM else PlayerType.MEDIA3
                            DrawerRowItem(
                                title = label,
                                badge = null,
                                icon = null,
                                selected = state.preferences.playerType == targetType,
                                onClick = { onSelectPlayerType(targetType) },
                                onFocused = onInteraction,
                            )
                        }
                    }

                    LiveSettingCategory.Timeout -> {
                        itemsIndexed(LivePlayerStateMachine.TIMEOUT_LABELS, key = { idx, _ -> "to_$idx" }) { idx, label ->
                            DrawerRowItem(
                                title = label,
                                badge = null,
                                icon = null,
                                selected = idx == state.preferences.timeoutIndex,
                                onClick = { onSelectTimeout(idx) },
                                onFocused = onInteraction,
                            )
                        }
                    }

                    LiveSettingCategory.Preferences -> {
                        val values = listOf(
                            state.preferences.showTime,
                            state.preferences.showNetSpeed,
                            state.preferences.channelReverse,
                            state.preferences.crossGroup,
                        )
                        itemsIndexed(LivePlayerStateMachine.PREF_LABELS, key = { idx, _ -> "pref_$idx" }) { idx, label ->
                            val enabled = values[idx]
                            DrawerRowItem(
                                title = label,
                                badge = if (enabled) "开" else "关",
                                icon = null,
                                selected = enabled,
                                onClick = { onTogglePreference(idx) },
                                onFocused = onInteraction,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LivePasswordModal(
    prompt: LivePasswordPrompt,
    onSubmit: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val inputState = remember(prompt.groupIndex) { TextFieldState() }
    val firstDigit = remember { FocusRequester() }

    LaunchedEffect(prompt.groupIndex) {
        withFrameNanos { }
        firstDigit.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(80f)
            .background(TvTokens.Colors.ModalScrim)
            .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(min = 420.dp, max = 520.dp)
                .clip(TvTokens.Radii.CardShape)
                .background(TvTokens.Colors.VideoDrawerBg)
                .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.CardShape)
                .focusGroup()
                .focusProperties {
                    onExit = { cancelFocusChange() }
                }
                .padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvIcon(kind = TvIconKind.Lock, tint = TvTokens.Colors.Warning, size = 20.dp)
                Text(
                    text = "解锁分组：${prompt.groupName}",
                    color = Color.White,
                    fontSize = TvTokens.Type.ModalTitle,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = "请输入该分组访问密码（按返回键取消并保持锁定）",
                color = TvTokens.Colors.TextSecondary,
                fontSize = TvTokens.Type.Caption,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(TvTokens.Radii.SmallShape)
                    .background(Color(0x1EFFFFFF))
                    .border(1.5.dp, Color(0x55FFFFFF), TvTokens.Radii.SmallShape)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BasicSecureTextField(
                    state = inputState,
                    textObfuscationMode = TextObfuscationMode.Hidden,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    onKeyboardAction = { onSubmit(inputState.text.toString()) },
                    textStyle = TextStyle(color = Color.White, fontSize = TvTokens.Type.Body),
                    cursorBrush = SolidColor(TvTokens.Colors.AccentBlue),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            listOf("12345", "67890").forEach { digits ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    digits.forEach { digit ->
                        val focus = if (digit == '1') Modifier.focusRequester(firstDigit) else Modifier
                        TvFocusButton(text = digit.toString(), modifier = Modifier.weight(1f).then(focus), onClick = {
                            inputState.edit { replace(selection.min, selection.max, digit.toString()) }
                        })
                    }
                }
            }
            prompt.errorMessage?.let { err ->
                Text(
                    text = err,
                    color = TvTokens.Colors.Danger,
                    fontSize = TvTokens.Type.Caption,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvFocusButton(text = "删除", onClick = {
                    inputState.edit {
                        val start = if (selection.collapsed && selection.start > 0) {
                            Character.offsetByCodePoints(asCharSequence(), selection.start, -1)
                        } else selection.min
                        replace(start, selection.max, "")
                    }
                })
                Spacer(modifier = Modifier.width(10.dp))
                TvFocusButton(text = "取消", onClick = onCancel)
                Spacer(modifier = Modifier.width(10.dp))
                TvFocusButton(
                    text = "确认解锁",
                    variant = TvButtonVariant.Primary,
                    onClick = { onSubmit(inputState.text.toString()) },
                )
            }
        }
    }
}

@Composable
private fun DrawerRowItem(
    title: String,
    badge: String?,
    icon: TvIconKind?,
    selected: Boolean,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val bg = when {
        isFocused -> TvTokens.Colors.FocusFill
        selected -> TvTokens.Colors.AccentBlueFill
        else -> Color(0x12FFFFFF)
    }
    val border = when {
        isFocused -> TvTokens.Colors.FocusRing
        selected -> TvTokens.Colors.AccentBlueBorder
        else -> Color(0x1AFFFFFF)
    }
    val textColor = if (isFocused) TvTokens.Colors.FocusInk else Color.White

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(TvTokens.Radii.SmallShape)
            .background(bg, TvTokens.Radii.SmallShape)
            .border(if (isFocused || selected) 1.5.dp else 1.dp, border, TvTokens.Radii.SmallShape)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                TvIcon(
                    kind = icon,
                    tint = if (isFocused) TvTokens.Colors.FocusInk else TvTokens.Colors.Warning,
                    size = 14.dp,
                )
            }
            Text(
                text = title,
                color = textColor,
                fontSize = TvTokens.Type.Caption,
                fontWeight = if (isFocused || selected) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (badge != null) {
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = badge,
                color = if (isFocused) Color(0xFF1A62CC) else TvTokens.Colors.TextSecondary,
                fontSize = TvTokens.Type.Badge,
                fontWeight = FontWeight.SemiBold,
            )
        }
        if (selected) {
            Spacer(modifier = Modifier.width(6.dp))
            TvIcon(
                kind = TvIconKind.Check,
                tint = if (isFocused) Color(0xFF1A62CC) else TvTokens.Colors.AccentBlue,
                size = 14.dp,
            )
        }
    }
}

@Composable
private fun SolidCenterCard(
    title: String,
    subtitle: String?,
    isError: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(TvTokens.Radii.CardShape)
            .background(TvTokens.Colors.VideoDrawerBg)
            .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.CardShape)
            .padding(horizontal = 24.dp, vertical = 14.dp),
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

@Composable
private fun SolidCenterActionCard(
    title: String,
    subtitle: String,
    primaryLabel: String,
    onPrimary: () -> Unit,
    primaryFocus: FocusRequester,
    secondaryLabel: String?,
    onSecondary: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .widthIn(min = 380.dp, max = 560.dp)
            .clip(TvTokens.Radii.CardShape)
            .background(TvTokens.Colors.VideoDrawerBg)
            .border(1.dp, TvTokens.Colors.VideoDrawerBorder, TvTokens.Radii.CardShape)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            color = Color.White,
            fontSize = TvTokens.Type.SectionTitle,
            fontWeight = FontWeight.Bold,
        )
        Text(
            text = subtitle,
            color = TvTokens.Colors.TextSecondary,
            fontSize = TvTokens.Type.Caption,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvFocusButton(
                text = primaryLabel,
                variant = TvButtonVariant.Primary,
                onClick = onPrimary,
                modifier = Modifier.focusRequester(primaryFocus),
            )
            if (secondaryLabel != null && onSecondary != null) {
                TvFocusButton(text = secondaryLabel, onClick = onSecondary)
            }
        }
    }
}
