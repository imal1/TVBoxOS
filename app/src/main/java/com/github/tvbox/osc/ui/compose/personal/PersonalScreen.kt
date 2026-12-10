package com.github.tvbox.osc.ui.compose.personal

import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.tv.material3.Text
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.compose.components.TvButtonVariant
import com.github.tvbox.osc.ui.compose.components.TvEmptyStateView
import com.github.tvbox.osc.ui.compose.components.TvErrorStateView
import com.github.tvbox.osc.ui.compose.components.TvFocusButton
import com.github.tvbox.osc.ui.compose.components.TvIconKind
import com.github.tvbox.osc.ui.compose.components.TvLoadingStateView
import com.github.tvbox.osc.ui.compose.components.TvPosterCard
import com.github.tvbox.osc.ui.compose.components.TvPosterCardModel
import com.github.tvbox.osc.ui.compose.components.TvQrCodeBox
import com.github.tvbox.osc.ui.compose.data.TvWave2Repository
import com.github.tvbox.osc.ui.compose.focus.FocusAnchor
import com.github.tvbox.osc.ui.compose.focus.FocusAnchorCoordinator
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.focus.FocusRestoreResult
import com.github.tvbox.osc.ui.compose.focus.onDirectionKeyDown
import com.github.tvbox.osc.ui.compose.focus.rememberTvFocusRegistry
import com.github.tvbox.osc.ui.compose.focus.tvFocusTarget
import com.github.tvbox.osc.ui.compose.theme.LocalTvMaterialBinding
import com.github.tvbox.osc.ui.compose.theme.TvGlassPanel
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import com.github.tvbox.osc.ui.compose.theme.tvHazeSource
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * Module 5: Personal Hub — History / Collect / LAN Push (9978) with TopBar Tab Switching,
 * Item-by-Item Delete Mode (no bulk clear, commit-on-DB-success, smooth post-delete focus),
 * explicit error + retry states, and safe draft-only routing for config URLs.
 */
@Composable
fun PersonalScreen(
    routeKey: String,
    initialTab: PersonalTab,
    resumeSignal: Int,
    focusCoordinator: FocusAnchorCoordinator,
    onNavigateBack: () -> Unit,
    onOpenDetail: (sourceKey: String, vodId: String) -> Unit,
    onOpenSearch: (keyword: String) -> Unit,
    onOpenSettingsWithConfigDraft: (draftUrl: String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val viewModel = remember(owner, initialTab) {
        ViewModelProvider(
            owner,
            PersonalViewModel.Factory(initialTab),
        )["personal_${initialTab.id}", PersonalViewModel::class.java]
    }
    val materialState = LocalTvMaterialBinding.current.state
    val hazeState = rememberHazeState()
    val focusRegistry = rememberTvFocusRegistry()
    val historyGridState = rememberLazyGridState()
    val collectGridState = rememberLazyGridState()

    val uiState = viewModel.uiState

    val backBtnKey = remember { FocusItemKey.forAction("personal_back") }
    val deleteToggleKey = remember { FocusItemKey.forAction("personal_delete_toggle") }
    val retryBtnKey = remember { FocusItemKey.forAction("personal_retry") }
    val pushClipboardKey = remember { FocusItemKey.forAction("personal_push_clipboard") }
    val pushRetryServerKey = remember { FocusItemKey.forAction("personal_push_retry_server") }

    // Back key exits deleteMode first before leaving the screen
    BackHandler(enabled = uiState.deleteMode) {
        viewModel.exitDeleteMode()
    }

    DisposableEffect(viewModel) {
        val subscriber = object {
            @Subscribe(threadMode = ThreadMode.MAIN)
            fun onRefresh(event: RefreshEvent) {
                if (event.type == RefreshEvent.TYPE_HISTORY_REFRESH) {
                    // Skip reload when triggered by our own smooth in-place delete
                    if (event.obj == TvWave2Repository.SELF_DELETE_ORIGIN) return
                    viewModel.refreshAll(showLoading = false)
                }
            }
        }
        EventBus.getDefault().register(subscriber)
        onDispose {
            runCatching { EventBus.getDefault().unregister(subscriber) }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.ensureLoaded()
    }

    LaunchedEffect(resumeSignal) {
        if (resumeSignal > 0) {
            viewModel.refreshAll(showLoading = false)
        }
    }

    val activeTabFocusKey = remember(uiState.activeTab) { FocusItemKey.forTab(uiState.activeTab.id) }
    val zoneItems = remember(uiState.historyItems, uiState.collectItems, uiState.activeTab) {
        mapOf(
            "tabs" to listOf(backBtnKey) + PersonalTab.entries.map { FocusItemKey.forTab(it.id) } + listOf(deleteToggleKey),
            "history" to uiState.historyItems.map { it.stableKey },
            "collect" to uiState.collectItems.map { it.stableKey },
            "push" to listOf(pushClipboardKey, pushRetryServerKey),
            "error" to listOf(retryBtnKey),
        )
    }

    LaunchedEffect(resumeSignal, uiState.committedGeneration, uiState.activeTab) {
        fun currentSnapshot() = uiState.committedGeneration != null &&
            uiState.committedGeneration == viewModel.uiState.committedGeneration
        if (!currentSnapshot()) return@LaunchedEffect
        if (focusCoordinator.hasPendingRestore(routeKey)) {
            val fallback = when (uiState.activeTab) {
                PersonalTab.History -> when {
                    uiState.historyError != null -> retryBtnKey
                    uiState.historyItems.isNotEmpty() -> uiState.historyItems.first().stableKey
                    else -> activeTabFocusKey
                }

                PersonalTab.Collect -> when {
                    uiState.collectError != null -> retryBtnKey
                    uiState.collectItems.isNotEmpty() -> uiState.collectItems.first().stableKey
                    else -> activeTabFocusKey
                }

                PersonalTab.Push -> if (uiState.serverAvailable) pushClipboardKey else pushRetryServerKey
            }
            when (
                val res = focusCoordinator.resolveRestoreTargetByZone(
                    routeKey = routeKey,
                    zoneItems = zoneItems,
                    isLoading = uiState.isLoading,
                    fallbackTargetKey = fallback,
                    consumeImmediately = false,
                )
            ) {
                is FocusRestoreResult.Target -> {
                    when (res.zone) {
                        "history" -> {
                            val idx = uiState.historyItems.indexOfFirst { it.stableKey == res.stableKey }
                            if (idx >= 0) historyGridState.scrollToItem(idx)
                        }

                        "collect" -> {
                            val idx = uiState.collectItems.indexOfFirst { it.stableKey == res.stableKey }
                            if (idx >= 0) collectGridState.scrollToItem(idx)
                        }
                    }
                    withFrameNanos { }
                    if (!currentSnapshot() || !focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                    if (focusRegistry.requestFocus(res.stableKey)) {
                        viewModel.initialFocusApplied = true
                        focusCoordinator.confirmRestoreConsumed(routeKey)
                    } else {
                        withFrameNanos { }
                        if (!currentSnapshot() || !focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                        if (focusRegistry.requestFocus(res.stableKey) || focusRegistry.requestFocus(fallback)) {
                            viewModel.initialFocusApplied = true
                            focusCoordinator.confirmRestoreConsumed(routeKey)
                        }
                    }
                }

                is FocusRestoreResult.Fallback -> {
                    withFrameNanos { }
                    if (!currentSnapshot() || !focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                    if (focusRegistry.requestFocus(res.targetKey)) {
                        viewModel.initialFocusApplied = true
                        focusCoordinator.confirmRestoreConsumed(routeKey)
                    }
                }

                FocusRestoreResult.WaitingForData,
                FocusRestoreResult.None,
                -> Unit
            }
        } else if (!viewModel.initialFocusApplied && !uiState.isLoading) {
            val target = when (uiState.activeTab) {
                PersonalTab.History -> when {
                    uiState.historyError != null -> retryBtnKey
                    uiState.historyItems.isNotEmpty() -> uiState.historyItems.first().stableKey
                    else -> activeTabFocusKey
                }

                PersonalTab.Collect -> when {
                    uiState.collectError != null -> retryBtnKey
                    uiState.collectItems.isNotEmpty() -> uiState.collectItems.first().stableKey
                    else -> activeTabFocusKey
                }

                PersonalTab.Push -> if (uiState.serverAvailable) pushClipboardKey else pushRetryServerKey
            }
            withFrameNanos { }
            if (currentSnapshot() && !viewModel.initialFocusApplied && focusRegistry.requestFocus(target)) {
                viewModel.initialFocusApplied = true
            }
        }
    }

    fun focusKeyAfterFrame(key: String) {
        val origin = viewModel.uiState.activeTab
        val originEpoch = viewModel.stateMachine.focusInteractionEpoch
        scope.launch {
            withFrameNanos { }
            if (viewModel.uiState.activeTab != origin || viewModel.stateMachine.focusInteractionEpoch != originEpoch) {
                return@launch
            }
            if (!focusRegistry.requestFocus(key)) {
                withFrameNanos { }
                if (viewModel.uiState.activeTab != origin || viewModel.stateMachine.focusInteractionEpoch != originEpoch) {
                    return@launch
                }
                if (!focusRegistry.requestFocus(key)) {
                    focusRegistry.requestFocus(activeTabFocusKey)
                }
            }
        }
    }

    fun submitClipboard() {
        val raw = runCatching {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (cm != null && cm.hasPrimaryClip() && cm.primaryClip != null && cm.primaryClip!!.itemCount > 0) {
                cm.primaryClip!!.getItemAt(0)?.coerceToText(context)?.toString()
            } else {
                null
            }
        }.getOrNull()

        when (val action = PersonalStateMachine.classifyClipboardPayload(raw)) {
            is PushClipboardAction.Invalid -> {
                viewModel.setPushFeedback(action.reason)
            }

            is PushClipboardAction.RouteConfigDraft -> {
                viewModel.setPushFeedback("检测到配置地址，请在设置弹窗中确认保存")
                onOpenSettingsWithConfigDraft(action.url)
            }

            is PushClipboardAction.OpenPushDetail -> {
                if (ApiConfig.get().getSource("push_agent") != null) {
                    focusCoordinator.saveAnchor(
                        FocusAnchor(routeKey = routeKey, zone = "push", stableKey = pushClipboardKey),
                    )
                    onOpenDetail("push_agent", action.url)
                } else {
                    viewModel.setPushFeedback("当前配置未包含 push_agent 推送源，无法解析推送链接；如需修改配置地址请前往「设置」")
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onDirectionKeyDown {
                viewModel.stateMachine.onDirectionKeyDown()
                viewModel.initialFocusApplied = true
                focusCoordinator.onUserMovedFocus(routeKey)
            }
            .background(TvTokens.Colors.Background)
            .tvHazeSource(hazeState, materialState),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            // Top bar with Back + History / Collect / LAN Push switcher + Delete mode toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = TvTokens.SafeInset.Horizontal,
                        end = TvTokens.SafeInset.Horizontal,
                        top = TvTokens.SafeInset.Vertical,
                        bottom = 10.dp,
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TvFocusButton(
                        text = "返回",
                        icon = TvIconKind.Back,
                        onClick = onNavigateBack,
                        modifier = Modifier.tvFocusTarget(
                            key = backBtnKey,
                            registry = focusRegistry,
                        ),
                    )
                    PersonalTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            PersonalTab.History -> TvIconKind.History
                            PersonalTab.Collect -> TvIconKind.Collect
                            PersonalTab.Push -> TvIconKind.Push
                        }
                        TvFocusButton(
                            text = tab.label,
                            icon = icon,
                            selected = uiState.activeTab == tab,
                            onClick = { viewModel.selectTab(tab) },
                            modifier = Modifier.tvFocusTarget(
                                key = FocusItemKey.forTab(tab.id),
                                registry = focusRegistry,
                            ),
                        )
                    }
                }

                if (uiState.activeTab != PersonalTab.Push) {
                    val hasItems = when (uiState.activeTab) {
                        PersonalTab.History -> uiState.historyItems.isNotEmpty()
                        PersonalTab.Collect -> uiState.collectItems.isNotEmpty()
                        PersonalTab.Push -> false
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val bannerText = uiState.actionFeedback
                            ?: if (uiState.deleteMode) "删除模式：按确认键逐项删除 · 按返回退出" else null
                        if (bannerText != null) {
                            Text(
                                text = bannerText,
                                color = TvTokens.Colors.Danger,
                                fontSize = TvTokens.Type.Caption,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        TvFocusButton(
                            text = if (uiState.deleteMode) "退出删除模式" else "逐项删除",
                            icon = TvIconKind.Trash,
                            variant = if (uiState.deleteMode) TvButtonVariant.Danger else TvButtonVariant.Default,
                            selected = uiState.deleteMode,
                            enabled = hasItems || uiState.deleteMode,
                            onClick = { viewModel.toggleDeleteMode() },
                            modifier = Modifier.tvFocusTarget(
                                key = deleteToggleKey,
                                registry = focusRegistry,
                            ),
                        )
                    }
                }
            }

            if (uiState.isLoading) {
                TvLoadingStateView(
                    title = "正在读取「${uiState.activeTab.label}」...",
                    hazeState = hazeState,
                    columns = 5,
                    modifier = Modifier.weight(1f),
                )
            } else {
                when (uiState.activeTab) {
                    PersonalTab.History -> {
                        if (uiState.historyError != null) {
                            TvErrorStateView(
                                title = "观看历史读取失败",
                                subtitle = uiState.historyError,
                                onRetry = { viewModel.refreshAll(showLoading = true) },
                                retryModifier = Modifier.tvFocusTarget(
                                    key = retryBtnKey,
                                    registry = focusRegistry,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        } else if (uiState.historyItems.isEmpty()) {
                            TvEmptyStateView(
                                title = "暂无观看历史",
                                subtitle = "播放影片后将自动记录在此处",
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(TvTokens.Layout.CategoryGridColumns),
                                state = historyGridState,
                                contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 10.dp, bottom = 38.dp),
                                horizontalArrangement = Arrangement.spacedBy(TvTokens.Layout.CardGapGrid),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                itemsIndexed(
                                    items = uiState.historyItems,
                                    key = { _, item -> item.stableKey },
                                ) { index, item ->
                                    TvPosterCard(
                                        model = TvPosterCardModel(
                                            key = item.stableKey,
                                            title = item.title,
                                            posterUrl = item.posterUrl,
                                            badgeTopLeft = item.year,
                                            badgeBottomRight = item.playNote?.let { "上次看到 $it" },
                                            subText = item.sourceName,
                                        ),
                                        deleteMode = uiState.deleteMode,
                                        onClick = {
                                            viewModel.onHistoryClicked(
                                                index = index,
                                                fallbackFocusKey = activeTabFocusKey,
                                                onOpenDetail = { sk, vid ->
                                                    focusCoordinator.saveAnchor(
                                                        FocusAnchor(
                                                            routeKey = routeKey,
                                                            zone = "history",
                                                            stableKey = item.stableKey,
                                                            slotIndex = index,
                                                            scrollIndex = historyGridState.firstVisibleItemIndex,
                                                            scrollOffset = historyGridState.firstVisibleItemScrollOffset,
                                                        ),
                                                    )
                                                    onOpenDetail(sk, vid)
                                                },
                                                onDeletedFocusNext = { nextKey ->
                                                    focusKeyAfterFrame(nextKey)
                                                },
                                            )
                                        },
                                        modifier = Modifier.tvFocusTarget(
                                            key = item.stableKey,
                                            registry = focusRegistry,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    PersonalTab.Collect -> {
                        if (uiState.collectError != null) {
                            TvErrorStateView(
                                title = "收藏列表读取失败",
                                subtitle = uiState.collectError,
                                onRetry = { viewModel.refreshAll(showLoading = true) },
                                retryModifier = Modifier.tvFocusTarget(
                                    key = retryBtnKey,
                                    registry = focusRegistry,
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        } else if (uiState.collectItems.isEmpty()) {
                            TvEmptyStateView(
                                title = "暂无收藏影片",
                                subtitle = "在影片详情页点击「收藏」即可添加到此处",
                                modifier = Modifier.weight(1f),
                            )
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(TvTokens.Layout.CategoryGridColumns),
                                state = collectGridState,
                                contentPadding = PaddingValues(start = 56.dp, end = 56.dp, top = 10.dp, bottom = 38.dp),
                                horizontalArrangement = Arrangement.spacedBy(TvTokens.Layout.CardGapGrid),
                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                itemsIndexed(
                                    items = uiState.collectItems,
                                    key = { _, item -> item.stableKey },
                                ) { index, item ->
                                    TvPosterCard(
                                        model = TvPosterCardModel(
                                            key = item.stableKey,
                                            title = item.title,
                                            posterUrl = item.posterUrl,
                                            badgeBottomRight = if (item.sourceAvailable) null else "原源已移除 · 确认搜索",
                                            subText = item.sourceName ?: item.sourceKey,
                                        ),
                                        deleteMode = uiState.deleteMode,
                                        onClick = {
                                            viewModel.onCollectClicked(
                                                index = index,
                                                fallbackFocusKey = activeTabFocusKey,
                                                onOpenDetail = { sk, vid ->
                                                    focusCoordinator.saveAnchor(
                                                        FocusAnchor(
                                                            routeKey = routeKey,
                                                            zone = "collect",
                                                            stableKey = item.stableKey,
                                                            slotIndex = index,
                                                            scrollIndex = collectGridState.firstVisibleItemIndex,
                                                            scrollOffset = collectGridState.firstVisibleItemScrollOffset,
                                                        ),
                                                    )
                                                    onOpenDetail(sk, vid)
                                                },
                                                onOpenSearch = { keyword ->
                                                    focusCoordinator.saveAnchor(
                                                        FocusAnchor(
                                                            routeKey = routeKey,
                                                            zone = "collect",
                                                            stableKey = item.stableKey,
                                                            slotIndex = index,
                                                            scrollIndex = collectGridState.firstVisibleItemIndex,
                                                            scrollOffset = collectGridState.firstVisibleItemScrollOffset,
                                                        ),
                                                    )
                                                    onOpenSearch(keyword)
                                                },
                                                onDeletedFocusNext = { nextKey ->
                                                    focusKeyAfterFrame(nextKey)
                                                },
                                            )
                                        },
                                        modifier = Modifier.tvFocusTarget(
                                            key = item.stableKey,
                                            registry = focusRegistry,
                                        ),
                                    )
                                }
                            }
                        }
                    }

                    PersonalTab.Push -> {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(
                                    start = TvTokens.SafeInset.Horizontal,
                                    end = TvTokens.SafeInset.Horizontal,
                                    bottom = TvTokens.SafeInset.Vertical,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            TvGlassPanel(
                                hazeState = hazeState,
                                modifier = Modifier.widthIn(min = 560.dp, max = 760.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    TvQrCodeBox(
                                        content = if (uiState.serverAvailable) uiState.serverAddress else "",
                                        size = 188.dp,
                                        emptyLabel = "网络/服务不可用",
                                    )
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "局域网扫码推送（默认 9978 端口）",
                                            color = Color.White,
                                            fontSize = TvTokens.Type.SectionTitle,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = if (uiState.serverAvailable) {
                                                "手机或电脑连接同一局域网后，扫描左侧二维码或在浏览器打开："
                                            } else {
                                                "当前局域网服务未监听或网络不可用，请检查设备联网后重试启动服务。"
                                            },
                                            color = TvTokens.Colors.TextSecondary,
                                            fontSize = TvTokens.Type.Body,
                                        )
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(TvTokens.Radii.SmallShape)
                                                .background(Color(0x16FFFFFF))
                                                .border(1.dp, Color(0x28FFFFFF), TvTokens.Radii.SmallShape)
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                        ) {
                                            Text(
                                                text = if (uiState.serverAvailable) uiState.serverAddress else "服务未就绪",
                                                color = if (uiState.serverAvailable) TvTokens.Colors.AccentBlue else TvTokens.Colors.Danger,
                                                fontSize = TvTokens.Type.Body,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                        Text(
                                            text = "支持推送播放直链与远程搜索关键词；也可直接读取本机剪贴板提交。",
                                            color = TvTokens.Colors.TextMuted,
                                            fontSize = TvTokens.Type.Caption,
                                        )
                                        uiState.pushFeedback?.let { msg ->
                                            Text(
                                                text = msg,
                                                color = TvTokens.Colors.AccentBlue,
                                                fontSize = TvTokens.Type.Caption,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            TvFocusButton(
                                                text = "读取剪贴板提交",
                                                icon = TvIconKind.Push,
                                                variant = TvButtonVariant.Primary,
                                                onClick = { submitClipboard() },
                                                modifier = Modifier.tvFocusTarget(
                                                    key = pushClipboardKey,
                                                    registry = focusRegistry,
                                                ),
                                            )
                                            TvFocusButton(
                                                text = "刷新/重启服务",
                                                icon = TvIconKind.Sparkle,
                                                onClick = { viewModel.retryStartLanServer() },
                                                modifier = Modifier.tvFocusTarget(
                                                    key = pushRetryServerKey,
                                                    registry = focusRegistry,
                                                ),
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
