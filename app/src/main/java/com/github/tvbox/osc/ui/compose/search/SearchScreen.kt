package com.github.tvbox.osc.ui.compose.search

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.tv.material3.Text
import com.github.tvbox.osc.event.ServerEvent
import com.github.tvbox.osc.ui.compose.components.TvButtonVariant
import com.github.tvbox.osc.ui.compose.components.TvEmptyStateView
import com.github.tvbox.osc.ui.compose.components.TvErrorStateView
import com.github.tvbox.osc.ui.compose.components.TvFocusButton
import com.github.tvbox.osc.ui.compose.components.TvIconKind
import com.github.tvbox.osc.ui.compose.components.TvLoadingStateView
import com.github.tvbox.osc.ui.compose.components.TvPosterCard
import com.github.tvbox.osc.ui.compose.components.TvPosterCardModel
import com.github.tvbox.osc.ui.compose.components.TvQrCodeBox
import com.github.tvbox.osc.ui.compose.focus.FocusAnchor
import com.github.tvbox.osc.ui.compose.focus.FocusAnchorCoordinator
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.focus.FocusRestoreResult
import com.github.tvbox.osc.ui.compose.focus.rememberTvFocusRegistry
import com.github.tvbox.osc.ui.compose.focus.tvFocusTarget
import com.github.tvbox.osc.ui.compose.theme.LocalTvMaterialBinding
import com.github.tvbox.osc.ui.compose.theme.TvGlassPanel
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import com.github.tvbox.osc.ui.compose.theme.tvHazeSource
import dev.chrisbanes.haze.rememberHazeState
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * Module 4: Three-Column 10-Foot Search Screen.
 * Left: input display + 6-column A–Z/0–9 soft keyboard + backspace/clear/submit + 9978 LAN QR card.
 * Middle: real hot words / live input suggestions.
 * Right: List / 3-column Thumbnail view quick-toggle (synced with Settings) + concurrent cross-source results.
 */
@Composable
fun SearchScreen(
    routeKey: String,
    initialQuery: String?,
    resumeSignal: Int,
    focusCoordinator: FocusAnchorCoordinator,
    onNavigateBack: () -> Unit,
    onOpenDetail: (sourceKey: String, vodId: String) -> Unit,
) {
    val activity = LocalContext.current as? Activity
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val viewModel = remember(owner) {
        ViewModelProvider(owner)[SearchViewModel::class.java]
    }
    val materialState = LocalTvMaterialBinding.current.state
    val hazeState = rememberHazeState()
    val focusRegistry = rememberTvFocusRegistry()
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()

    val uiState = viewModel.uiState

    val backBtnKey = remember { FocusItemKey.forAction("search_back") }
    val searchBtnKey = remember { FocusItemKey.forAction("search_submit") }
    val viewToggleKey = remember { FocusItemKey.forAction("search_view_toggle") }
    val retryBtnKey = remember { FocusItemKey.forAction("search_retry") }
    val firstKeyBtnKey = remember { FocusItemKey.forAction("kb_A") }

    var applyingInitialFocus by remember { mutableStateOf(false) }
    fun onUserFocused() {
        if (applyingInitialFocus) return
        focusCoordinator.onUserMovedFocus(routeKey)
        viewModel.pendingFocusFirstResult = false
    }

    // Subscribe to real-time LAN remote search events
    DisposableEffect(viewModel, activity) {
        val subscriber = object {
            @Subscribe(threadMode = ThreadMode.MAIN)
            fun onServerEvent(event: ServerEvent) {
                if (event.type == ServerEvent.SERVER_SEARCH) {
                    val title = event.obj as? String ?: return
                    viewModel.handleRemoteSearchKeyword(activity, title)
                }
            }
        }
        EventBus.getDefault().register(subscriber)
        onDispose {
            runCatching { EventBus.getDefault().unregister(subscriber) }
        }
    }

    LaunchedEffect(initialQuery, activity) {
        viewModel.ensureBootstrapped(activity, initialQuery)
    }

    LaunchedEffect(resumeSignal) {
        if (resumeSignal > 0) {
            viewModel.syncPreferencesOnResume()
        }
    }

    val zoneItems = remember(uiState.results, uiState.displayedWords) {
        mapOf(
            "header" to listOf(backBtnKey, viewToggleKey),
            "keyboard" to SearchStateMachine.KEYBOARD_KEYS.map { FocusItemKey.forAction("kb_$it") } + listOf(searchBtnKey),
            "words" to uiState.displayedWords.indices.map { FocusItemKey.forAction("word_$it") },
            "results" to uiState.results.map { it.stableKey },
            "state" to listOf(retryBtnKey, searchBtnKey),
        )
    }

    // Focus restore after returning from Detail, or initial focus to 'A' key (or first result if initialQuery loaded)
    LaunchedEffect(resumeSignal, uiState.resultState, uiState.results.size, uiState.viewMode) {
        val isLoading = uiState.resultState == SearchResultState.Loading && uiState.results.isEmpty()
        if (focusCoordinator.hasPendingRestore(routeKey)) {
            val fallback = when {
                uiState.results.isNotEmpty() -> uiState.results.first().stableKey
                uiState.resultState is SearchResultState.Error -> retryBtnKey
                else -> firstKeyBtnKey
            }
            when (
                val res = focusCoordinator.resolveRestoreTargetByZone(
                    routeKey = routeKey,
                    zoneItems = zoneItems,
                    isLoading = isLoading,
                    fallbackTargetKey = fallback,
                    consumeImmediately = false,
                )
            ) {
                is FocusRestoreResult.Target -> {
                    if (res.zone == "results") {
                        val idx = uiState.results.indexOfFirst { it.stableKey == res.stableKey }
                        if (idx >= 0) {
                            val clampedScrollIdx = res.scrollIndex.coerceIn(0, uiState.results.lastIndex)
                            val clampedOffset = res.scrollOffset.coerceAtLeast(0)
                            if (uiState.viewMode == SearchViewMode.List) {
                                listState.scrollToItem(clampedScrollIdx, clampedOffset)
                                withFrameNanos { }
                                val isVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                                if (!isVisible) {
                                    listState.scrollToItem(idx)
                                }
                            } else {
                                gridState.scrollToItem(clampedScrollIdx, clampedOffset)
                                withFrameNanos { }
                                val isVisible = gridState.layoutInfo.visibleItemsInfo.any { it.index == idx }
                                if (!isVisible) {
                                    gridState.scrollToItem(idx)
                                }
                            }
                        }
                    }
                    withFrameNanos { }
                    if (!focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                    if (focusRegistry.requestFocus(res.stableKey)) {
                        focusCoordinator.confirmRestoreConsumed(routeKey)
                    } else {
                        withFrameNanos { }
                        if (!focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                        if (focusRegistry.requestFocus(res.stableKey) || focusRegistry.requestFocus(fallback)) {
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

                FocusRestoreResult.WaitingForData,
                FocusRestoreResult.None,
                -> Unit
            }
        } else if (!viewModel.initialFocusApplied) {
            val target = if (uiState.results.isNotEmpty()) uiState.results.first().stableKey else firstKeyBtnKey
            withFrameNanos { }
            applyingInitialFocus = true
            if (focusRegistry.requestFocus(target)) {
                viewModel.initialFocusApplied = true
            }
            applyingInitialFocus = false
        }
    }

    // Move focus to the first search result after tapping a hot word / suggestion, unless user moved focus away
    LaunchedEffect(uiState.results.firstOrNull()?.stableKey, viewModel.pendingFocusFirstResult, uiState.viewMode) {
        if (!viewModel.pendingFocusFirstResult) return@LaunchedEffect
        val firstResult = uiState.results.firstOrNull() ?: return@LaunchedEffect
        withFrameNanos { }
        if (!viewModel.pendingFocusFirstResult) return@LaunchedEffect
        if (focusRegistry.requestFocus(firstResult.stableKey)) {
            viewModel.pendingFocusFirstResult = false
        } else {
            withFrameNanos { }
            if (viewModel.pendingFocusFirstResult && focusRegistry.requestFocus(firstResult.stableKey)) {
                viewModel.pendingFocusFirstResult = false
            }
        }
    }

    fun openResultWithAnchor(index: Int, item: SearchHitItem) {
        val scrollIdx = if (uiState.viewMode == SearchViewMode.List) {
            listState.firstVisibleItemIndex
        } else {
            gridState.firstVisibleItemIndex
        }
        val scrollOff = if (uiState.viewMode == SearchViewMode.List) {
            listState.firstVisibleItemScrollOffset
        } else {
            gridState.firstVisibleItemScrollOffset
        }
        focusCoordinator.saveAnchor(
            FocusAnchor(
                routeKey = routeKey,
                zone = "results",
                stableKey = item.stableKey,
                slotIndex = index,
                scrollIndex = scrollIdx,
                scrollOffset = scrollOff,
            ),
        )
        onOpenDetail(item.sourceKey, item.vodId)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvTokens.Colors.Background)
            .tvHazeSource(hazeState, materialState)
            .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = TvTokens.SafeInset.Vertical),
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top bar: Back + Search title + View mode quick switch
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
                        onClick = onNavigateBack,
                        modifier = Modifier.tvFocusTarget(
                            key = backBtnKey,
                            registry = focusRegistry,
                            onFocused = { onUserFocused() },
                        ),
                    )
                    Text(
                        text = "全站聚合搜索",
                        color = Color.White,
                        fontSize = TvTokens.Type.SectionTitle,
                        fontWeight = FontWeight.Bold,
                    )
                    if (uiState.activeQuery.isNotBlank()) {
                        val statusBadge = when {
                            uiState.pendingSourceCount > 0 ->
                                "正在检索「${uiState.activeQuery}」(${uiState.totalSourceCount - uiState.pendingSourceCount}/${uiState.totalSourceCount} 源 · ${uiState.results.size} 条)"
                            uiState.failedSourceCount > 0 && uiState.results.isNotEmpty() ->
                                "「${uiState.activeQuery}」共 ${uiState.results.size} 条（${uiState.failedSourceCount} 源超时/失败）"
                            else ->
                                "「${uiState.activeQuery}」共 ${uiState.results.size} 条"
                        }
                        Box(
                            modifier = Modifier
                                .clip(TvTokens.Radii.PillShape)
                                .background(Color(0x14FFFFFF))
                                .border(1.dp, Color(0x24FFFFFF), TvTokens.Radii.PillShape)
                                .padding(horizontal = 10.dp, vertical = 3.dp),
                        ) {
                            Text(
                                text = statusBadge,
                                color = TvTokens.Colors.TextSecondary,
                                fontSize = TvTokens.Type.Caption,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                TvFocusButton(
                    text = "视图：${uiState.viewMode.label}",
                    icon = TvIconKind.Sort,
                    selected = uiState.viewMode == SearchViewMode.Grid,
                    onClick = { viewModel.toggleViewMode() },
                    modifier = Modifier.tvFocusTarget(
                        key = viewToggleKey,
                        registry = focusRegistry,
                        onFocused = { onUserFocused() },
                    ),
                )
            }

            // Three-column body
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Column 1: Input box + 6-column A-Z/0-9 Soft Keyboard + Actions + 9978 LAN QR
                TvGlassPanel(
                    hazeState = hazeState,
                    modifier = Modifier
                        .width(282.dp)
                        .fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(TvTokens.Radii.SmallShape)
                                .background(Color(0x18FFFFFF))
                                .border(1.dp, Color(0x30FFFFFF), TvTokens.Radii.SmallShape)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = uiState.inputText.ifBlank { "输入片名首字母或扫码远程输入" },
                                color = if (uiState.inputText.isBlank()) TvTokens.Colors.TextMuted else Color.White,
                                fontSize = TvTokens.Type.Body,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TvFocusButton(
                                text = "搜索",
                                icon = TvIconKind.Search,
                                variant = TvButtonVariant.Primary,
                                enabled = uiState.inputText.isNotBlank(),
                                onClick = { viewModel.submitSearch(activity, focusFirstResult = true) },
                                modifier = Modifier
                                    .weight(1f)
                                    .tvFocusTarget(
                                        key = searchBtnKey,
                                        registry = focusRegistry,
                                        onFocused = { onUserFocused() },
                                    ),
                            )
                            TvFocusButton(
                                text = "退格",
                                modifier = Modifier.onFocusChanged { if (it.isFocused) onUserFocused() },
                                onClick = { viewModel.backspace() },
                            )
                            TvFocusButton(
                                text = "清空",
                                modifier = Modifier.onFocusChanged { if (it.isFocused) onUserFocused() },
                                onClick = { viewModel.clearInput() },
                            )
                        }

                        // 6-column A–Z / 0–9 soft keyboard
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(6),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                        ) {
                            itemsIndexed(
                                items = SearchStateMachine.KEYBOARD_KEYS,
                                key = { _, ch -> ch },
                            ) { _, ch ->
                                SoftKeyCell(
                                    label = ch,
                                    onClick = { viewModel.appendChar(ch) },
                                    modifier = Modifier.tvFocusTarget(
                                        key = FocusItemKey.forAction("kb_$ch"),
                                        registry = focusRegistry,
                                        onFocused = { onUserFocused() },
                                    ),
                                )
                            }
                        }

                        // Compact LAN 9978 Remote Search QR Card
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(TvTokens.Radii.SmallShape)
                                .background(Color(0x10FFFFFF))
                                .border(1.dp, Color(0x1FFFFFFF), TvTokens.Radii.SmallShape)
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TvQrCodeBox(
                                content = if (viewModel.lanAvailable) viewModel.lanAddress else "",
                                size = 76.dp,
                                emptyLabel = "未连接",
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "扫码远程输入",
                                    color = TvTokens.Colors.TextPrimary,
                                    fontSize = TvTokens.Type.Caption,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (viewModel.lanAvailable) viewModel.lanAddress else "局域网服务未就绪",
                                    color = TvTokens.Colors.AccentBlue,
                                    fontSize = TvTokens.Type.Badge,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                // Column 2: Hot words / Live Suggestions
                TvGlassPanel(
                    hazeState = hazeState,
                    modifier = Modifier
                        .width(176.dp)
                        .fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (uiState.isShowingSuggestions) "搜索联想" else "热门搜索",
                            color = TvTokens.Colors.TextSecondary,
                            fontSize = TvTokens.Type.Caption,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val words = uiState.displayedWords
                        if (words.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = when {
                                        uiState.suggestionsLoading -> "正在联想..."
                                        uiState.inputText.isNotBlank() -> "暂无匹配联想"
                                        else -> "暂无热词"
                                    },
                                    color = TvTokens.Colors.TextMuted,
                                    fontSize = TvTokens.Type.Caption,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                itemsIndexed(
                                    items = words,
                                    key = { idx, w -> "$w#$idx" },
                                ) { idx, word ->
                                    WordRowItem(
                                        word = word,
                                        selected = word == uiState.activeQuery,
                                        onClick = { viewModel.submitSearch(activity, word, focusFirstResult = true) },
                                        modifier = Modifier.tvFocusTarget(
                                            key = FocusItemKey.forAction("word_$idx"),
                                            registry = focusRegistry,
                                            onFocused = { onUserFocused() },
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }

                // Column 3: Cross-Source Results (List or 3-Column Thumbnail Grid)
                TvGlassPanel(
                    hazeState = hazeState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    when (val resState = uiState.resultState) {
                        SearchResultState.Idle -> {
                            TvEmptyStateView(
                                title = "输入关键词或选择热词开始搜索",
                                subtitle = "支持左侧软键盘、热词联想及手机扫码远程推送关键词",
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        SearchResultState.Loading -> {
                            TvLoadingStateView(
                                title = "正在并发检索「${uiState.activeQuery}」...",
                                hazeState = hazeState,
                                columns = 3,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        SearchResultState.Empty -> {
                            TvEmptyStateView(
                                title = "未找到「${uiState.activeQuery}」相关影片",
                                subtitle = if (uiState.totalSourceCount == 0) {
                                    "当前配置暂无可搜索数据源"
                                } else {
                                    "已检索 ${uiState.totalSourceCount} 个数据源，可尝试更换关键词"
                                },
                                primaryActionLabel = "重新检索",
                                onPrimaryAction = { viewModel.submitSearch(activity, uiState.activeQuery) },
                                primaryActionModifier = Modifier.tvFocusTarget(
                                    key = retryBtnKey,
                                    registry = focusRegistry,
                                    onFocused = { onUserFocused() },
                                ),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        is SearchResultState.Error -> {
                            TvErrorStateView(
                                title = "搜索请求失败",
                                subtitle = resState.message,
                                onRetry = { viewModel.submitSearch(activity, uiState.activeQuery) },
                                retryModifier = Modifier.tvFocusTarget(
                                    key = retryBtnKey,
                                    registry = focusRegistry,
                                    onFocused = { onUserFocused() },
                                ),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        SearchResultState.Content -> {
                            if (uiState.viewMode == SearchViewMode.List) {
                                LazyColumn(
                                    state = listState,
                                    contentPadding = PaddingValues(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    itemsIndexed(
                                        items = uiState.results,
                                        key = { _, item -> item.stableKey },
                                    ) { index, item ->
                                        SearchResultListRow(
                                            item = item,
                                            onClick = { openResultWithAnchor(index, item) },
                                            modifier = Modifier.tvFocusTarget(
                                                key = item.stableKey,
                                                registry = focusRegistry,
                                                onFocused = { onUserFocused() },
                                            ),
                                        )
                                    }
                                }
                            } else {
                                // 3-column thumbnail grid with extra padding for 1.075x focus scale
                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(3),
                                    state = gridState,
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(16.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    itemsIndexed(
                                        items = uiState.results,
                                        key = { _, item -> item.stableKey },
                                    ) { index, item ->
                                        TvPosterCard(
                                            model = TvPosterCardModel(
                                                key = item.stableKey,
                                                title = item.title,
                                                posterUrl = item.posterUrl,
                                                badgeTopLeft = item.year,
                                                badgeBottomRight = item.remarks,
                                                subText = item.sourceName,
                                            ),
                                            onClick = { openResultWithAnchor(index, item) },
                                            onFocused = { onUserFocused() },
                                            modifier = Modifier.tvFocusTarget(
                                                key = item.stableKey,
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

@Composable
private fun SoftKeyCell(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .clip(TvTokens.Radii.SmallShape)
            .background(
                if (isFocused) TvTokens.Colors.FocusFill else Color(0x14FFFFFF),
                TvTokens.Radii.SmallShape,
            )
            .border(
                if (isFocused) 1.5.dp else 1.dp,
                if (isFocused) TvTokens.Colors.FocusRing else Color(0x1EFFFFFF),
                TvTokens.Radii.SmallShape,
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (isFocused) TvTokens.Colors.FocusInk else TvTokens.Colors.TextPrimary,
            fontSize = TvTokens.Type.Body,
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun WordRowItem(
    word: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val bg = when {
        isFocused -> TvTokens.Colors.FocusFill
        selected -> TvTokens.Colors.AccentBlueFill
        else -> Color(0x10FFFFFF)
    }
    val border = when {
        isFocused -> TvTokens.Colors.FocusRing
        selected -> TvTokens.Colors.AccentBlueBorder
        else -> Color(0x1AFFFFFF)
    }
    val fg = when {
        isFocused -> TvTokens.Colors.FocusInk
        selected -> Color.White
        else -> TvTokens.Colors.TextPrimary
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(TvTokens.Radii.SmallShape)
            .background(bg, TvTokens.Radii.SmallShape)
            .border(if (isFocused || selected) 1.5.dp else 1.dp, border, TvTokens.Radii.SmallShape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Text(
            text = word,
            color = fg,
            fontSize = TvTokens.Type.Caption,
            fontWeight = if (isFocused || selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SearchResultListRow(
    item: SearchHitItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(TvTokens.Radii.CardShape)
            .background(
                if (isFocused) TvTokens.Colors.FocusFill else Color(0x12FFFFFF),
                TvTokens.Radii.CardShape,
            )
            .border(
                if (isFocused) 1.5.dp else 1.dp,
                if (isFocused) TvTokens.Colors.FocusRing else Color(0x1EFFFFFF),
                TvTokens.Radii.CardShape,
            )
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = item.title,
                color = if (isFocused) TvTokens.Colors.FocusInk else Color.White,
                fontSize = TvTokens.Type.Body,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta = listOfNotNull(item.sourceName, item.typeName, item.year).joinToString(" · ")
            Text(
                text = meta,
                color = if (isFocused) Color(0xB80B0E14) else TvTokens.Colors.AccentBlue,
                fontSize = TvTokens.Type.Caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!item.remarks.isNullOrBlank()) {
            Text(
                text = item.remarks,
                color = if (isFocused) TvTokens.Colors.FocusInk else TvTokens.Colors.TextSecondary,
                fontSize = TvTokens.Type.Caption,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 12.dp),
            )
        }
    }
}
