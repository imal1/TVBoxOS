package com.github.tvbox.osc.ui.compose.settings

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.tv.material3.Text
import com.github.tvbox.osc.data.RoomAccess
import com.github.tvbox.osc.ui.compose.components.TvLoadingStateView
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.compose.components.TvButtonVariant
import com.github.tvbox.osc.ui.compose.components.TvFocusButton
import com.github.tvbox.osc.ui.compose.components.TvIcon
import com.github.tvbox.osc.ui.compose.components.TvIconKind
import com.github.tvbox.osc.ui.compose.components.TvQrCodeBox
import com.github.tvbox.osc.ui.compose.data.TvWave2Repository
import com.github.tvbox.osc.ui.compose.focus.FocusAnchor
import com.github.tvbox.osc.ui.compose.focus.FocusAnchorCoordinator
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.focus.FocusRestoreResult
import com.github.tvbox.osc.ui.compose.focus.onDirectionKeyDown
import com.github.tvbox.osc.ui.compose.focus.rememberTvFocusRegistry
import com.github.tvbox.osc.ui.compose.focus.tvFocusTarget
import com.github.tvbox.osc.ui.compose.home.HomeRecommendMode
import com.github.tvbox.osc.ui.compose.nav.TvInternalCommandBus
import com.github.tvbox.osc.ui.compose.search.SearchViewMode
import com.github.tvbox.osc.ui.compose.theme.LocalTvMaterialBinding
import com.github.tvbox.osc.ui.compose.theme.TvGlassPanel
import com.github.tvbox.osc.ui.compose.theme.TvMaterialMode
import com.github.tvbox.osc.ui.compose.theme.TvMaterialState
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import com.github.tvbox.osc.ui.compose.theme.tvHazeSource
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * Module 6: tvOS Split-Pane Settings Screen.
 * Right pane: 11 core settings + hidden Debug Mode (unlocked by confirming version 3x in About).
 * Left pane: live description, current effective value, and status for the focused setting.
 * Single-layer GlassPanel modal (with same-layer History switcher in ConfigUrl modal) + strict focus trap.
 */
@Composable
fun SettingsScreen(
    routeKey: String,
    resumeSignal: Int,
    focusCoordinator: FocusAnchorCoordinator,
    onReloadMaterialState: () -> TvMaterialState,
    onNavigateBack: (needsHomeReload: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val materialBinding = LocalTvMaterialBinding.current
    val materialState = materialBinding.state
    val hazeState = rememberHazeState()
    val focusRegistry = rememberTvFocusRegistry()

    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val initialSnapshot by produceState<SettingSnapshot?>(null, owner) {
        try {
            value = RoomAccess.withSettingsAccess {
                TvWave2Repository.readSettingSnapshot(context, materialState)
            }
        } catch (failure: IllegalStateException) {
            if (!RoomAccess.isRecoveryPending()) throw failure
        }
    }
    val initialSnap = initialSnapshot ?: run {
        TvLoadingStateView("正在读取设置", hazeState)
        return
    }
    val viewModel = remember(owner) {
        ViewModelProvider(
            owner,
            SettingsViewModel.Factory(initialSnap),
        )["settings_main", SettingsViewModel::class.java]
    }
    val uiState = viewModel.uiState
    val activeModal = uiState.activeModal

    val backBtnKey = remember { FocusItemKey.forAction("settings_back") }
    var pushedConfigDraft by remember { mutableStateOf<String?>(null) }
    var previousActiveModal by remember { mutableStateOf<SettingEntryId?>(null) }

    fun openEntryModal(entry: SettingEntryId) {
        if (viewModel.uiState.activeModal == entry) return
        if (viewModel.uiState.activeModal == null) {
            val triggerKey = FocusItemKey.forAction("setting_${entry.name}")
            val slot = uiState.visibleEntries.indexOf(entry)
            focusCoordinator.pushModalTrigger(
                routeKey,
                FocusAnchor(routeKey = routeKey, zone = "list", stableKey = triggerKey, slotIndex = slot),
            )
        }
        viewModel.openModal(entry)
    }

    fun closeEntryModal() {
        viewModel.closeModal()
    }

    // Unified modal-close hook: guarantees BOTH sync and async (e.g. backup restore) dismissals
    // pop the saved modal trigger anchor and restore focus to the triggering setting row.
    LaunchedEffect(activeModal) {
        if (previousActiveModal != null && activeModal == null) {
            focusCoordinator.popModalTrigger(routeKey)
        }
        previousActiveModal = activeModal
    }

    // Consume pending LAN/clipboard config URL draft and open ConfigUrl modal for explicit confirmation
    LaunchedEffect(resumeSignal) {
        val draft = TvInternalCommandBus.consumePendingSettingsConfigDraft()
        if (!draft.isNullOrBlank()) {
            pushedConfigDraft = draft
            openEntryModal(SettingEntryId.ConfigUrl)
        }
    }

    // Back key: close modal first; otherwise leave Settings and tell TvMainActivity whether to reload Home
    BackHandler {
        if (activeModal != null) {
            closeEntryModal()
        } else {
            viewModel.leave(onNavigateBack)
        }
    }

    // Receive LAN 9978 config URL push into ConfigUrl modal draft ONLY (never silently overwrite Hawk)
    DisposableEffect(viewModel) {
        val subscriber = object {
            @Subscribe(threadMode = ThreadMode.MAIN)
            fun onRefresh(event: RefreshEvent) {
                if (event.type == RefreshEvent.TYPE_API_URL_CHANGE) {
                    val url = TvInternalCommandBus.validateConfigDraftUrl(event.obj as? String) ?: return
                    pushedConfigDraft = url
                    viewModel.stateMachine.setFeedback("收到局域网配置草稿，请确认后保存")
                    openEntryModal(SettingEntryId.ConfigUrl)
                }
            }
        }
        EventBus.getDefault().register(subscriber)
        onDispose {
            runCatching { EventBus.getDefault().unregister(subscriber) }
        }
    }

    val restoreGeneration by SettingsRestores.shared.generation.collectAsState()
    LaunchedEffect(resumeSignal, materialState, restoreGeneration) {
        viewModel.refreshSnapshot(context, materialState)
    }

    val entryFocusKeys = remember(uiState.visibleEntries) {
        uiState.visibleEntries.map { FocusItemKey.forAction("setting_${it.name}") }
    }
    val listState = rememberLazyListState()
    val zoneItems = remember(entryFocusKeys) {
        mapOf(
            "header" to listOf(backBtnKey),
            "list" to entryFocusKeys,
        )
    }

    // Restore focus to trigger row after closing a modal, or initial focus to first row
    LaunchedEffect(resumeSignal, activeModal, uiState.visibleEntries.size) {
        if (activeModal != null) return@LaunchedEffect
        val firstKey = entryFocusKeys.firstOrNull() ?: backBtnKey
        if (focusCoordinator.hasPendingRestore(routeKey)) {
            when (
                val res = focusCoordinator.resolveRestoreTargetByZone(
                    routeKey = routeKey,
                    zoneItems = zoneItems,
                    isLoading = false,
                    fallbackTargetKey = firstKey,
                    consumeImmediately = false,
                )
            ) {
                is FocusRestoreResult.Target -> {
                    val targetIndex = entryFocusKeys.indexOf(res.stableKey)
                    if (targetIndex >= 0) {
                        listState.scrollToItem(targetIndex)
                    }
                    withFrameNanos { }
                    if (!focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                    if (focusRegistry.requestFocus(res.stableKey)) {
                        focusCoordinator.confirmRestoreConsumed(routeKey)
                    } else {
                        withFrameNanos { }
                        if (!focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                        if (focusRegistry.requestFocus(res.stableKey) || focusRegistry.requestFocus(firstKey)) {
                            focusCoordinator.confirmRestoreConsumed(routeKey)
                        }
                    }
                }

                is FocusRestoreResult.Fallback -> {
                    withFrameNanos { }
                    if (!focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                    if (focusRegistry.requestFocus(res.targetKey)) {
                        focusCoordinator.confirmRestoreConsumed(routeKey)
                    }
                }

                else -> Unit
            }
        } else if (!viewModel.initialFocusApplied) {
            withFrameNanos { }
            if (focusRegistry.requestFocus(firstKey)) {
                viewModel.initialFocusApplied = true
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvTokens.Colors.Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .tvHazeSource(hazeState, materialState)
                .padding(
                    horizontal = TvTokens.SafeInset.Horizontal,
                    vertical = TvTokens.SafeInset.Vertical,
                )
                .focusProperties {
                    onEnter = {
                        if (activeModal != null) cancelFocusChange()
                    }
                },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvFocusButton(
                        text = "返回",
                        icon = TvIconKind.Back,
                        onClick = { viewModel.leave(onNavigateBack) },
                        modifier = Modifier.tvFocusTarget(
                            key = backBtnKey,
                            registry = focusRegistry,
                            onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                        ),
                    )
                    Text(
                        text = "系统设置",
                        color = Color.White,
                        fontSize = TvTokens.Type.SectionTitle,
                        fontWeight = FontWeight.Bold,
                    )
                }

                uiState.feedbackMessage?.let { msg ->
                    Box(
                        modifier = Modifier
                            .clip(TvTokens.Radii.PillShape)
                            .background(TvTokens.Colors.AccentBlueFill)
                            .border(1.dp, TvTokens.Colors.AccentBlueBorder, TvTokens.Radii.PillShape)
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = msg,
                            color = Color.White,
                            fontSize = TvTokens.Type.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // tvOS Split-Pane Body: Left context panel + Right interactive settings list
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Left Pane: focused setting icon, title, current value, description
                TvGlassPanel(
                    hazeState = hazeState,
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight(),
                ) {
                    val focused = uiState.focusedEntry
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.Start,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(TvTokens.Radii.CardShape)
                                .background(TvTokens.Colors.AccentBlueFill)
                                .border(1.dp, TvTokens.Colors.AccentBlueBorder, TvTokens.Radii.CardShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            TvIcon(
                                kind = iconForSetting(focused),
                                tint = Color.White,
                                size = 26.dp,
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = focused.title,
                            color = Color.White,
                            fontSize = TvTokens.Type.HeroTitleCompact,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "当前值：${viewModel.stateMachine.currentValueLabel(focused)}",
                            color = TvTokens.Colors.AccentBlue,
                            fontSize = TvTokens.Type.Body,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = focused.description,
                            color = TvTokens.Colors.TextSecondary,
                            fontSize = TvTokens.Type.Body,
                        )
                        if (focused == SettingEntryId.MaterialMode && !materialState.capabilities.supportsLiquidGlass) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "当前设备窗口硬件加速或内存能力受限，自动档将保持纯色渲染；偏好仍可正常切换保存。",
                                color = TvTokens.Colors.TextMuted,
                                fontSize = TvTokens.Type.Caption,
                            )
                        }
                        if (uiState.needsHomeReload) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "核心配置已更新，按返回键回首页时将自动重载。",
                                color = Color(0xFF93C5FD),
                                fontSize = TvTokens.Type.Caption,
                            )
                        }
                    }
                }

                // Right Pane: Vertical scrollable settings list
                TvGlassPanel(
                    hazeState = hazeState,
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight(),
                ) {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(uiState.visibleEntries, key = { it.name }) { entry ->
                            val rowKey = FocusItemKey.forAction("setting_${entry.name}")
                            val valueText = viewModel.stateMachine.currentValueLabel(entry)
                            SettingListRow(
                                title = entry.title,
                                value = valueText,
                                icon = iconForSetting(entry),
                                onClick = {
                                    if (entry == SettingEntryId.DebugMode) {
                                        viewModel.toggleDebugOpen(context, materialState)
                                    } else {
                                        openEntryModal(entry)
                                    }
                                },
                                onFocused = {
                                    viewModel.onEntryFocused(entry)
                                    focusCoordinator.onUserMovedFocus(routeKey)
                                },
                                modifier = Modifier.tvFocusTarget(
                                    key = rowKey,
                                    registry = focusRegistry,
                                ),
                            )
                        }
                    }
                }
            }
        }

        // Single-Layer Settings Modal
        if (activeModal != null) {
            SettingsSingleLayerModal(
                entry = activeModal,
                uiState = uiState,
                viewModel = viewModel,
                materialState = materialState,
                hazeState = hazeState,
                pushedConfigDraft = pushedConfigDraft,
                onClearPushedDraft = { pushedConfigDraft = null },
                onSelectMaterialMode = { mode ->
                    viewModel.selectMaterialMode(context, materialState, mode) { onReloadMaterialState() }
                },
                onDismiss = { closeEntryModal() },
            )
        }
    }
}

private fun iconForSetting(entry: SettingEntryId): TvIconKind = when (entry) {
    SettingEntryId.HomeSource -> TvIconKind.Home
    SettingEntryId.ConfigUrl -> TvIconKind.Push
    SettingEntryId.MaterialMode -> TvIconKind.Sparkle
    SettingEntryId.HomeRecommend -> TvIconKind.Film
    SettingEntryId.SearchView -> TvIconKind.Search
    SettingEntryId.PlayerEngine -> TvIconKind.Play
    SettingEntryId.RenderType -> TvIconKind.Live
    SettingEntryId.ScaleType -> TvIconKind.Filter
    SettingEntryId.DnsOverHttps -> TvIconKind.Lock
    SettingEntryId.BackupRestore -> TvIconKind.History
    SettingEntryId.About -> TvIconKind.Alert
    SettingEntryId.DebugMode -> TvIconKind.Settings
}

@Composable
private fun SettingListRow(
    title: String,
    value: String,
    icon: TvIconKind,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(TvTokens.Radii.CardShape)
            .background(
                if (isFocused) TvTokens.Colors.FocusFill else Color(0x10FFFFFF),
                TvTokens.Radii.CardShape,
            )
            .border(
                if (isFocused) 1.5.dp else 1.dp,
                if (isFocused) TvTokens.Colors.FocusRing else Color(0x1CFFFFFF),
                TvTokens.Radii.CardShape,
            )
            .onFocusChanged { if (it.isFocused) onFocused() }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TvIcon(
                kind = icon,
                tint = if (isFocused) TvTokens.Colors.FocusInk else TvTokens.Colors.TextSecondary,
                size = 16.dp,
            )
            Text(
                text = title,
                color = if (isFocused) TvTokens.Colors.FocusInk else Color.White,
                fontSize = TvTokens.Type.Body,
                fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            )
        }
        Text(
            text = value,
            color = if (isFocused) Color(0xFF1A62CC) else TvTokens.Colors.TextSecondary,
            fontSize = TvTokens.Type.Caption,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp),
        )
    }
}

@Composable
private fun SettingsSingleLayerModal(
    entry: SettingEntryId,
    uiState: SettingsUiState,
    viewModel: SettingsViewModel,
    materialState: TvMaterialState,
    hazeState: HazeState?,
    pushedConfigDraft: String?,
    onClearPushedDraft: () -> Unit,
    onSelectMaterialMode: (TvMaterialMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val firstFocus = remember(entry, uiState.configModalSubView) { FocusRequester() }

    LaunchedEffect(entry, uiState.configModalSubView) {
        withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(60f)
            .background(TvTokens.Colors.ModalScrim)
            .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical),
        contentAlignment = Alignment.Center,
    ) {
        TvGlassPanel(
            hazeState = hazeState,
            modifier = Modifier
                .widthIn(min = 520.dp, max = 720.dp)
                .heightIn(max = 460.dp)
                .focusGroup()
                .focusProperties {
                    onExit = { cancelFocusChange() }
                },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val focusCloseInitially =
                    entry == SettingEntryId.HomeSource && uiState.snapshot.availableSources.isEmpty()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = entry.title,
                        color = Color.White,
                        fontSize = TvTokens.Type.ModalTitle,
                        fontWeight = FontWeight.Bold,
                    )
                    TvFocusButton(
                        text = "关闭",
                        onClick = onDismiss,
                        modifier = if (focusCloseInitially) Modifier.focusRequester(firstFocus) else Modifier,
                    )
                }

                when (entry) {
                    SettingEntryId.HomeSource -> {
                        val sources = uiState.snapshot.availableSources
                        if (sources.isEmpty()) {
                            Text(
                                text = "当前配置暂无可用数据源，请先配置接口地址。",
                                color = TvTokens.Colors.TextMuted,
                                fontSize = TvTokens.Type.Body,
                            )
                        } else {
                            ChoiceOptionList(
                                choices = sources,
                                selectedValue = uiState.snapshot.homeSourceKey,
                                firstFocus = firstFocus,
                                onSelect = { key ->
                                    viewModel.selectHomeSource(context, materialState, key)
                                },
                                modifier = Modifier.weight(1f, fill = false),
                            )
                        }
                    }

                    SettingEntryId.ConfigUrl -> {
                        ConfigUrlModalBody(
                            uiState = uiState,
                            pushedConfigDraft = pushedConfigDraft,
                            onClearPushedDraft = onClearPushedDraft,
                            firstFocus = firstFocus,
                            onSwitchSubView = { viewModel.switchConfigSubView(it) },
                            onSaveUrl = { url -> viewModel.saveConfigUrl(context, materialState, url) },
                            onDeleteHistory = { url, done -> viewModel.deleteConfigHistory(context, materialState, url, done) },
                        )
                    }

                    SettingEntryId.MaterialMode -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = "设备能力：硬件加速=${if (materialState.capabilities.hardwareAccelerated) "是" else "否"} · 低内存=${if (materialState.capabilities.isLowRamDevice) "是" else "否"} · 当前渲染：${uiState.snapshot.materialEffectiveLabel}",
                                color = TvTokens.Colors.TextSecondary,
                                fontSize = TvTokens.Type.Caption,
                            )
                            TvMaterialMode.entries.forEachIndexed { idx, mode ->
                                ChoiceOptionRow(
                                    title = mode.label,
                                    subtitle = mode.description,
                                    selected = uiState.snapshot.materialMode == mode,
                                    onClick = { onSelectMaterialMode(mode) },
                                    modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                                )
                            }
                        }
                    }

                    SettingEntryId.HomeRecommend -> {
                        ChoiceOptionList(
                            choices = HomeRecommendMode.entries.map { SettingChoice(it, it.label) },
                            selectedValue = uiState.snapshot.homeRecMode,
                            firstFocus = firstFocus,
                            onSelect = { mode ->
                                viewModel.selectHomeRecommend(context, materialState, mode)
                            },
                        )
                    }

                    SettingEntryId.SearchView -> {
                        ChoiceOptionList(
                            choices = SearchViewMode.entries.map { SettingChoice(it, it.label) },
                            selectedValue = uiState.snapshot.searchViewMode,
                            firstFocus = firstFocus,
                            onSelect = { mode ->
                                viewModel.selectSearchView(context, materialState, mode)
                            },
                        )
                    }

                    SettingEntryId.PlayerEngine -> {
                        ChoiceOptionList(
                            choices = viewModel.stateMachine.availablePlayerChoices(),
                            selectedValue = uiState.snapshot.playerType,
                            firstFocus = firstFocus,
                            onSelect = { type ->
                                viewModel.selectPlayerType(context, materialState, type)
                            },
                        )
                    }

                    SettingEntryId.RenderType -> {
                        ChoiceOptionList(
                            choices = SettingsStateMachine.RENDER_CHOICES,
                            selectedValue = uiState.snapshot.renderType,
                            firstFocus = firstFocus,
                            onSelect = { type ->
                                viewModel.selectRenderType(context, materialState, type)
                            },
                        )
                    }

                    SettingEntryId.ScaleType -> {
                        ChoiceOptionList(
                            choices = SettingsStateMachine.SCALE_CHOICES,
                            selectedValue = uiState.snapshot.scaleType,
                            firstFocus = firstFocus,
                            onSelect = { type ->
                                viewModel.selectScaleType(context, materialState, type)
                            },
                        )
                    }

                    SettingEntryId.DnsOverHttps -> {
                        ChoiceOptionList(
                            choices = SettingsStateMachine.DOH_CHOICES,
                            selectedValue = uiState.snapshot.dohIndex,
                            firstFocus = firstFocus,
                            onSelect = { idx ->
                                viewModel.selectDoh(context, materialState, idx)
                            },
                        )
                    }

                    SettingEntryId.BackupRestore -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "备份保存在应用私有目录（SQLite + Hawk），最多保留 10 份",
                                    color = TvTokens.Colors.TextSecondary,
                                    fontSize = TvTokens.Type.Caption,
                                )
                                TvFocusButton(
                                    text = if (viewModel.isBusyBackup) "处理中..." else "立即备份",
                                    variant = TvButtonVariant.Primary,
                                    enabled = !viewModel.isBusyBackup,
                                    onClick = { viewModel.createBackupNow(context, materialState) },
                                    modifier = Modifier.focusRequester(firstFocus),
                                )
                            }
                            if (uiState.snapshot.backupFolders.isEmpty()) {
                                Text(
                                    text = "暂无历史备份，点击「立即备份」创建首份备份。",
                                    color = TvTokens.Colors.TextMuted,
                                    fontSize = TvTokens.Type.Body,
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.heightIn(max = 240.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    items(uiState.snapshot.backupFolders, key = { it }) { folder ->
                                        ChoiceOptionRow(
                                            title = folder,
                                            subtitle = "点击从此备份恢复数据库与配置偏好",
                                            selected = false,
                                            onClick = {
                                                viewModel.restoreBackupFolder(
                                                    context = context,
                                                    folderName = folder,
                                                )
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SettingEntryId.About -> {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ChoiceOptionRow(
                                title = "版本：v${uiState.snapshot.appVersionName} (${uiState.snapshot.appVersionCode})",
                                subtitle = uiState.feedbackMessage ?: "连续按确认键 3 次可解锁隐藏的调试模式入口",
                                selected = uiState.debugUnlocked,
                                onClick = { viewModel.onAboutVersionTapped() },
                                modifier = Modifier.focusRequester(firstFocus),
                            )
                            Text(
                                text = "局域网服务：${uiState.snapshot.serverAddress.ifBlank { "未就绪" }}",
                                color = TvTokens.Colors.TextSecondary,
                                fontSize = TvTokens.Type.Caption,
                            )
                            Text(
                                text = "TVBoxOS 电视端影音播放器",
                                color = TvTokens.Colors.TextMuted,
                                fontSize = TvTokens.Type.Caption,
                            )
                        }
                    }

                    SettingEntryId.DebugMode -> {
                        ChoiceOptionRow(
                            title = if (uiState.snapshot.debugOpen) "调试模式：已开启" else "调试模式：已关闭",
                            subtitle = "点击切换调试日志与 WebView 嗅探调试开关",
                            selected = uiState.snapshot.debugOpen,
                            onClick = { viewModel.toggleDebugOpen(context, materialState) },
                            modifier = Modifier.focusRequester(firstFocus),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ConfigUrlModalBody(
    uiState: SettingsUiState,
    pushedConfigDraft: String?,
    onClearPushedDraft: () -> Unit,
    firstFocus: FocusRequester,
    onSwitchSubView: (ConfigModalSubView) -> Unit,
    onSaveUrl: (String) -> Unit,
    onDeleteHistory: (String, (Int) -> Unit) -> Unit,
) {
    val textFieldState = rememberTextFieldState(initialText = uiState.snapshot.apiUrl)

    LaunchedEffect(uiState.snapshot.apiUrl) {
        if (textFieldState.text.toString() != uiState.snapshot.apiUrl) {
            textFieldState.setTextAndPlaceCursorAtEnd(uiState.snapshot.apiUrl)
        }
    }

    LaunchedEffect(pushedConfigDraft) {
        if (!pushedConfigDraft.isNullOrBlank()) {
            textFieldState.setTextAndPlaceCursorAtEnd(pushedConfigDraft)
            onClearPushedDraft()
        }
    }

    if (uiState.configModalSubView == ConfigModalSubView.Input) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvQrCodeBox(
                    content = uiState.snapshot.serverAddress,
                    size = 112.dp,
                    emptyLabel = "服务未就绪",
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "支持 http://、https:// 或 clan:// 地址，也可扫码推送：",
                        color = TvTokens.Colors.TextSecondary,
                        fontSize = TvTokens.Type.Caption,
                    )
                    Text(
                        text = uiState.snapshot.serverAddress.ifBlank { "局域网服务未就绪" },
                        color = TvTokens.Colors.AccentBlue,
                        fontSize = TvTokens.Type.Caption,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(TvTokens.Radii.SmallShape)
                            .background(Color(0x1EFFFFFF))
                            .border(1.5.dp, Color(0x4DFFFFFF), TvTokens.Radii.SmallShape)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        BasicTextField(
                            state = textFieldState,
                            lineLimits = TextFieldLineLimits.SingleLine,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            onKeyboardAction = { onSaveUrl(textFieldState.text.toString()) },
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = TvTokens.Type.Body,
                            ),
                            cursorBrush = SolidColor(TvTokens.Colors.AccentBlue),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(firstFocus),
                        )
                    }
                }
            }

            uiState.feedbackMessage?.let { msg ->
                Text(
                    text = msg,
                    color = TvTokens.Colors.Danger,
                    fontSize = TvTokens.Type.Caption,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvFocusButton(
                    text = "历史配置 (${uiState.snapshot.apiHistory.size})",
                    icon = TvIconKind.History,
                    enabled = uiState.snapshot.apiHistory.isNotEmpty(),
                    onClick = { onSwitchSubView(ConfigModalSubView.History) },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvFocusButton(text = "清空", onClick = { textFieldState.setTextAndPlaceCursorAtEnd("") })
                    TvFocusButton(
                        text = "确定保存",
                        variant = TvButtonVariant.Primary,
                        onClick = { onSaveUrl(textFieldState.text.toString()) },
                    )
                }
            }
        }
    } else {
        val history = uiState.snapshot.apiHistory
        val listState = rememberLazyListState()
        val neighborFocus = remember { FocusRequester() }
        var pendingSlot by remember { mutableStateOf<Int?>(null) }
        var focusGeneration by remember { mutableIntStateOf(0) }
        LaunchedEffect(pendingSlot, history) {
            val slot = pendingSlot ?: return@LaunchedEffect
            if (history.isEmpty()) {
                firstFocus.requestFocus()
            } else {
                val index = slot.coerceIn(history.indices)
                if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                    listState.scrollToItem(index)
                }
                withFrameNanos { }
                if (pendingSlot == slot) neighborFocus.requestFocus()
            }
            pendingSlot = null
        }
        Column(
            modifier = Modifier.onDirectionKeyDown {
                focusGeneration++
                pendingSlot = null
            },
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "历史配置地址（确认直接应用，右侧可逐项删除）",
                    color = TvTokens.Colors.TextSecondary,
                    fontSize = TvTokens.Type.Caption,
                )
                TvFocusButton(
                    text = "返回输入",
                    icon = TvIconKind.Back,
                    onClick = { onSwitchSubView(ConfigModalSubView.Input) },
                    modifier = if (uiState.snapshot.apiHistory.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
                )
            }
            if (uiState.snapshot.apiHistory.isEmpty()) {
                Text(
                    text = "暂无历史配置记录",
                    color = TvTokens.Colors.TextMuted,
                    fontSize = TvTokens.Type.Body,
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.heightIn(max = 260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(history.size, key = { history[it] }) { idx ->
                        val url = history[idx]
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ChoiceOptionRow(
                                title = url,
                                subtitle = null,
                                selected = url == uiState.snapshot.apiUrl,
                                onClick = { onSaveUrl(url) },
                                modifier = Modifier
                                    .weight(1f)
                                    .then(if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier),
                            )
                            TvFocusButton(
                                text = "删除",
                                icon = TvIconKind.Trash,
                                variant = TvButtonVariant.Danger,
                                onClick = {
                                    val origin = ++focusGeneration
                                    onDeleteHistory(url) { size ->
                                        if (origin == focusGeneration) pendingSlot = historySlotAfterDelete(idx, history.size, size)
                                    }
                                },
                                modifier = if (pendingSlot?.coerceIn(history.indices) == idx) {
                                    Modifier.focusRequester(neighborFocus)
                                } else Modifier,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> ChoiceOptionList(
    choices: List<SettingChoice<T>>,
    selectedValue: T,
    firstFocus: FocusRequester,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier = modifier.heightIn(max = 300.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(choices.indices.toList()) { idx ->
            val choice = choices[idx]
            ChoiceOptionRow(
                title = choice.label,
                subtitle = choice.subtitle,
                selected = choice.value == selectedValue,
                onClick = { onSelect(choice.value) },
                modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
    }
}

@Composable
private fun ChoiceOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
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
        else -> Color(0x1EFFFFFF)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(TvTokens.Radii.CardShape)
            .background(bg, TvTokens.Radii.CardShape)
            .border(if (isFocused || selected) 1.5.dp else 1.dp, border, TvTokens.Radii.CardShape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                color = if (isFocused) TvTokens.Colors.FocusInk else Color.White,
                fontSize = TvTokens.Type.Body,
                fontWeight = if (isFocused || selected) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = if (isFocused) Color(0xB80B0E14) else TvTokens.Colors.TextSecondary,
                    fontSize = TvTokens.Type.Caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            Spacer(modifier = Modifier.width(8.dp))
            TvIcon(
                kind = TvIconKind.Check,
                tint = if (isFocused) Color(0xFF1A62CC) else TvTokens.Colors.AccentBlue,
                size = 16.dp,
            )
        }
    }
}
