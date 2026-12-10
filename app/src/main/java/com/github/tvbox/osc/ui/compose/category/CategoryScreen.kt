package com.github.tvbox.osc.ui.compose.category

import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.tv.material3.Text
import com.github.tvbox.osc.ui.compose.components.TopBarSourceFocusKey
import com.github.tvbox.osc.ui.compose.components.TvButtonVariant
import com.github.tvbox.osc.ui.compose.components.TvEmptyStateView
import com.github.tvbox.osc.ui.compose.components.TvErrorStateView
import com.github.tvbox.osc.ui.compose.components.TvFocusButton
import com.github.tvbox.osc.ui.compose.components.TvIconKind
import com.github.tvbox.osc.ui.compose.components.TvLoadingStateView
import com.github.tvbox.osc.ui.compose.components.TvPosterCard
import com.github.tvbox.osc.ui.compose.components.TvPosterCardModel
import com.github.tvbox.osc.ui.compose.components.TvTopBar
import com.github.tvbox.osc.ui.compose.components.TvTopBarAction
import com.github.tvbox.osc.ui.compose.components.TvTopBarTab
import com.github.tvbox.osc.ui.compose.data.CategoryFilterDimension
import com.github.tvbox.osc.ui.compose.data.CategoryTabModel
import com.github.tvbox.osc.ui.compose.data.TvRepository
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
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.launch

/**
 * Module 2: Category 5-column poster grid + Menu/button dynamic filter modal + pagination.
 * State (selectedFilters, loaded pages, items) lives in NavBackStackEntry-scoped CategoryViewModel.
 */
@Composable
fun CategoryScreen(
    routeKey: String,
    typeId: String,
    typeName: String,
    resumeSignal: Int,
    focusCoordinator: FocusAnchorCoordinator,
    onNavigateHome: () -> Unit,
    onSelectCategory: (typeId: String, typeName: String) -> Unit,
    onOpenDetail: (sourceKey: String, vodId: String) -> Unit,
    onOpenSearch: () -> Unit,
    onOpenLive: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenCollect: () -> Unit,
    onOpenPush: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val materialState = LocalTvMaterialBinding.current.state
    val hazeState = rememberHazeState()
    val focusRegistry = rememberTvFocusRegistry()
    val homeSource = TvRepository.getHomeSource()
    val sourceKey = homeSource?.key.orEmpty()
    val sourceName = homeSource?.name.orEmpty().ifBlank { sourceKey }
    var routeSourceKey by rememberSaveable { mutableStateOf<String?>(sourceKey) }
    var preferredName by rememberSaveable { mutableStateOf(typeName) }
    var keepSourceFocus by rememberSaveable { mutableStateOf(false) }
    var reload by remember { mutableStateOf(0) }
    var refreshGrid by rememberSaveable { mutableStateOf(false) }
    var tabs by remember(sourceKey, reload) {
        mutableStateOf<List<CategoryTabModel>?>(
            TvRepository.getCachedTabs(sourceKey).takeIf { reload == 0 && !refreshGrid && it.isNotEmpty() },
        )
    }
    var tabsError by remember(sourceKey, reload) { mutableStateOf<String?>(null) }
    LaunchedEffect(sourceKey, reload) {
        if (tabs != null) return@LaunchedEffect
        if (sourceKey.isBlank()) {
            tabsError = "未配置有效数据源"
            return@LaunchedEffect
        }
        TvRepository.fetchSortAndSiteRec(sourceKey, includeSiteRecommend = false)
            .onSuccess { tabs = it.first }
            .onFailure { tabsError = it.message ?: "加载分类失败" }
    }
    val availableTabs = tabs.orEmpty()
    val activeTab = availableTabs.firstOrNull { sourceKey == routeSourceKey && it.id == typeId }
        ?: availableTabs.firstOrNull { it.name == preferredName }
        ?: availableTabs.firstOrNull()
    val activeId = activeTab?.id.orEmpty()
    val activeName = activeTab?.name.orEmpty()
    val gridState = key(sourceKey) { rememberLazyGridState() }

    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val viewModel = remember(owner, sourceKey, activeTab) {
        if (activeTab == null) return@remember null
        ViewModelProvider(
            owner,
            CategoryViewModel.Factory(
                sourceKey = sourceKey,
                sourceName = sourceName,
                typeId = activeId,
                typeName = activeName,
                filters = activeTab.filters,
            ),
        )["cat_${sourceKey.length}_${sourceKey}_$activeId", CategoryViewModel::class.java]
    }
    val uiState = viewModel?.uiState ?: CategoryUiState(
        sourceKey = sourceKey, sourceName = sourceName, typeId = "", typeName = "", filters = emptyList(),
        loadState = tabsError?.let { CategoryLoadState.Error(it) }
            ?: if (tabs == null) CategoryLoadState.Loading else CategoryLoadState.Empty,
    )
    var showFilterModal by rememberSaveable(sourceKey) { mutableStateOf(false) }
    var lastFocusedKey by remember { mutableStateOf(FocusItemKey.forAction("cat_filter")) }
    var lastFocusedZone by remember { mutableStateOf("controls") }

    val filterBtnKey = remember { FocusItemKey.forAction("cat_filter") }
    val retryBtnKey = remember { FocusItemKey.forAction("cat_retry") }
    val resetEmptyBtnKey = remember { FocusItemKey.forAction("cat_reset_empty") }
    val appendRetryBtnKey = remember { FocusItemKey.forAction("cat_append_retry") }

    fun openFilterModalWithAnchor() {
        if (!uiState.hasFilters || showFilterModal) return
        val triggerKey = if (focusRegistry.hasTarget(lastFocusedKey)) lastFocusedKey else filterBtnKey
        val triggerZone = if (triggerKey == filterBtnKey) "controls" else lastFocusedZone
        val slot = if (triggerZone == "grid") uiState.items.indexOfFirst { it.stableKey == triggerKey } else -1
        focusCoordinator.pushModalTrigger(
            routeKey,
            FocusAnchor(
                routeKey = routeKey,
                zone = triggerZone,
                stableKey = triggerKey,
                slotIndex = slot,
            ),
        )
        showFilterModal = true
    }

    // Load page 1 once per NavBackStackEntry (returning from Detail preserves filters & pagination)
    LaunchedEffect(viewModel) {
        if (viewModel == null) return@LaunchedEffect
        if (refreshGrid && viewModel.hasInitialized) {
            viewModel.loadInitialPage()
        } else {
            viewModel.ensureLoaded()
        }
        refreshGrid = false
    }

    // Auto-pagination when scrolled near the bottom of the 5-column grid
    val shouldLoadMore by remember(gridState) {
        derivedStateOf {
            val layoutInfo = gridState.layoutInfo
            val total = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - TvTokens.Layout.CategoryGridColumns
        }
    }
    LaunchedEffect(viewModel, shouldLoadMore, uiState.page, uiState.loadState, uiState.appendState) {
        if (shouldLoadMore && uiState.hasMore && uiState.appendState == CategoryAppendState.Idle) {
            viewModel?.requestNextPage()
        }
    }

    val topBarTabs = remember(availableTabs) {
        buildList {
            add(TvTopBarTab(id = "mine", label = "我的"))
            availableTabs.forEach { add(TvTopBarTab(id = it.id, label = it.name)) }
        }
    }

    val zoneItems = remember(topBarTabs, uiState.items, filterBtnKey, retryBtnKey, resetEmptyBtnKey) {
        mapOf(
            "topbar" to buildList {
                add(TvTopBarAction.Search.focusKey)
                topBarTabs.forEach { add(it.focusKey) }
                add(TopBarSourceFocusKey)
                add(TvTopBarAction.Live.focusKey)
                add(TvTopBarAction.History.focusKey)
                add(TvTopBarAction.Collect.focusKey)
                add(TvTopBarAction.Push.focusKey)
                add(TvTopBarAction.Settings.focusKey)
            },
            "controls" to listOf(filterBtnKey),
            "state" to listOf(retryBtnKey, resetEmptyBtnKey),
            "grid" to uiState.items.map { it.stableKey },
        )
    }

    // Restore focus on return from Detail / Filter modal, or apply initial focus to first card
    LaunchedEffect(viewModel, resumeSignal, showFilterModal, keepSourceFocus, uiState.loadState, uiState.items.size) {
        if (showFilterModal) return@LaunchedEffect
        val isLoading = uiState.loadState == CategoryLoadState.Loading
        val fallback = when {
            uiState.items.isNotEmpty() -> uiState.items.first().stableKey
            uiState.loadState is CategoryLoadState.Error -> retryBtnKey
            uiState.selectedFilters.isNotEmpty() || activeTab == null -> resetEmptyBtnKey
            else -> FocusItemKey.forTab(activeId)
        }
        if (focusCoordinator.hasPendingRestore(routeKey)) {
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
                    if (res.zone == "grid") {
                        val idx = uiState.items.indexOfFirst { it.stableKey == res.stableKey }
                        if (idx >= 0) {
                            gridState.scrollToItem(idx)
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
        } else if (viewModel?.initialFocusDone != true && !keepSourceFocus && !isLoading) {
            withFrameNanos { }
            if (!keepSourceFocus && focusRegistry.requestFocus(fallback)) {
                viewModel?.initialFocusDone = true
            }
        }
    }

    fun leaveWithAnchor(zone: String, key: String, slotIndex: Int, action: () -> Unit) {
        focusCoordinator.saveAnchor(
            FocusAnchor(
                routeKey = routeKey,
                zone = zone,
                stableKey = key,
                slotIndex = slotIndex,
                scrollIndex = gridState.firstVisibleItemIndex,
                scrollOffset = gridState.firstVisibleItemScrollOffset,
            ),
        )
        action()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvTokens.Colors.Background)
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type == KeyEventType.KeyDown && !showFilterModal) {
                    val nativeCode = keyEvent.nativeKeyEvent.keyCode
                    if ((nativeCode == AndroidKeyEvent.KEYCODE_MENU || nativeCode == AndroidKeyEvent.KEYCODE_M) && uiState.hasFilters) {
                        openFilterModalWithAnchor()
                        return@onPreviewKeyEvent true
                    }
                }
                false
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .tvHazeSource(hazeState, materialState)
                .focusProperties {
                    onEnter = {
                        if (showFilterModal) cancelFocusChange()
                    }
                },
        ) {
            TvTopBar(
                tabs = topBarTabs,
                activeTabId = activeId,
                sourceKey = sourceKey,
                onSourceChanged = {
                    routeSourceKey = null
                    activeTab?.let { preferredName = it.name }
                    keepSourceFocus = true
                    focusCoordinator.clearRoute(routeKey)
                    refreshGrid = true
                    reload++
                },
                sourceName = sourceName.takeIf { it.isNotBlank() },
                onSelectTab = { tab ->
                    if (tab.id == "mine") {
                        onNavigateHome()
                    } else if (tab.id != activeId) {
                        onSelectCategory(tab.id, tab.label)
                    }
                },
                onAction = { action ->
                    val nav = when (action) {
                        TvTopBarAction.Search -> onOpenSearch
                        TvTopBarAction.Live -> onOpenLive
                        TvTopBarAction.History -> onOpenHistory
                        TvTopBarAction.Collect -> onOpenCollect
                        TvTopBarAction.Push -> onOpenPush
                        TvTopBarAction.Settings -> onOpenSettings
                    }
                    leaveWithAnchor("topbar", action.focusKey, -1, nav)
                },
                focusRegistry = focusRegistry,
                onFocusKeyChanged = { key ->
                    if (key == TopBarSourceFocusKey) keepSourceFocus = true
                    lastFocusedKey = key
                    lastFocusedZone = "topbar"
                    focusCoordinator.onUserMovedFocus(routeKey)
                },
            )

            if (viewModel == null) {
                when (val state = uiState.loadState) {
                    is CategoryLoadState.Error -> TvErrorStateView(
                        title = "分类加载失败", subtitle = state.message, onRetry = { reload++ },
                        retryModifier = Modifier.tvFocusTarget(key = retryBtnKey, registry = focusRegistry),
                    )
                    CategoryLoadState.Empty -> TvEmptyStateView(
                        title = "当前数据源暂无分类", subtitle = "可切换数据源或重新加载",
                        primaryActionLabel = "重新加载", onPrimaryAction = { reload++ },
                        primaryActionModifier = Modifier.tvFocusTarget(key = resetEmptyBtnKey, registry = focusRegistry),
                    )
                    else -> TvLoadingStateView(title = "正在加载分类…", hazeState = hazeState)
                }
                return@Column
            }

            // Category Subbar: channel title, active filter chips, conditional Dynamic Filter button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = TvTokens.SafeInset.Horizontal, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${activeName}频道",
                        color = Color.White,
                        fontSize = TvTokens.Type.SectionTitle,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val activeTags = uiState.activeFilterTags()
                    if (activeTags.isEmpty()) {
                        FilterSummaryChip("全部影片")
                    } else {
                        activeTags.forEach { (dimName, displayVal) ->
                            FilterSummaryChip("$dimName：$displayVal")
                        }
                    }
                }

                if (uiState.hasFilters) {
                    TvFocusButton(
                        text = "动态筛选 (M)",
                        icon = TvIconKind.Filter,
                        variant = TvButtonVariant.Primary,
                        selected = uiState.selectedFilters.isNotEmpty(),
                        onClick = {
                            lastFocusedKey = filterBtnKey
                            lastFocusedZone = "controls"
                            openFilterModalWithAnchor()
                        },
                        modifier = Modifier.tvFocusTarget(
                            key = filterBtnKey,
                            registry = focusRegistry,
                            onFocused = {
                                lastFocusedKey = filterBtnKey
                                lastFocusedZone = "controls"
                                focusCoordinator.onUserMovedFocus(routeKey)
                            },
                        ),
                    )
                }
            }

            // Main 5-column poster grid or three-state overlay
            when (val load = uiState.loadState) {
                CategoryLoadState.Loading -> {
                    TvLoadingStateView(
                        title = "正在加载「$activeName」...",
                        hazeState = hazeState,
                        columns = TvTokens.Layout.CategoryGridColumns,
                        modifier = Modifier.weight(1f),
                    )
                }

                CategoryLoadState.Empty -> {
                    val hasActiveFilters = uiState.selectedFilters.isNotEmpty()
                    TvEmptyStateView(
                        title = if (hasActiveFilters) "当前筛选条件下暂无影片" else "「$activeName」暂无影片",
                        subtitle = if (hasActiveFilters) "可重置筛选条件或重新选择维度" else "当前数据源该分类未返回片单",
                        primaryActionLabel = if (hasActiveFilters) "重置筛选" else "重新加载",
                        onPrimaryAction = {
                            if (hasActiveFilters) {
                                viewModel.resetFilters()
                            } else {
                                viewModel.loadInitialPage()
                            }
                        },
                        primaryActionModifier = Modifier.tvFocusTarget(
                            key = resetEmptyBtnKey,
                            registry = focusRegistry,
                            onFocused = {
                                lastFocusedKey = resetEmptyBtnKey
                                lastFocusedZone = "state"
                                focusCoordinator.onUserMovedFocus(routeKey)
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }

                is CategoryLoadState.Error -> {
                    TvErrorStateView(
                        title = "「$activeName」加载失败",
                        subtitle = load.message,
                        onRetry = { viewModel.loadInitialPage() },
                        retryModifier = Modifier.tvFocusTarget(
                            key = retryBtnKey,
                            registry = focusRegistry,
                            onFocused = {
                                lastFocusedKey = retryBtnKey
                                lastFocusedZone = "state"
                                focusCoordinator.onUserMovedFocus(routeKey)
                            },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }

                CategoryLoadState.Content -> {
                    // Extra padding (56dp horizontal / 38dp bottom) reserves headroom for 1.075x focus scale inside 48dp/27dp overscan safe area.
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(TvTokens.Layout.CategoryGridColumns),
                        state = gridState,
                        contentPadding = PaddingValues(
                            start = 56.dp,
                            end = 56.dp,
                            top = 12.dp,
                            bottom = 38.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(TvTokens.Layout.CardGapGrid),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        itemsIndexed(
                            items = uiState.items,
                            key = { _, item -> item.stableKey },
                        ) { index, item ->
                            TvPosterCard(
                                model = TvPosterCardModel(
                                    key = item.stableKey,
                                    title = item.title,
                                    posterUrl = item.posterUrl,
                                    badgeTopLeft = item.year,
                                    badgeBottomRight = item.remarks,
                                ),
                                onClick = {
                                    val sk = item.sourceKey ?: return@TvPosterCard
                                    val vid = item.vodId ?: return@TvPosterCard
                                    leaveWithAnchor("grid", item.stableKey, index) {
                                        onOpenDetail(sk, vid)
                                    }
                                },
                                onFocused = {
                                    lastFocusedKey = item.stableKey
                                    lastFocusedZone = "grid"
                                    focusCoordinator.onUserMovedFocus(routeKey)
                                },
                                modifier = Modifier.tvFocusTarget(
                                    key = item.stableKey,
                                    registry = focusRegistry,
                                ),
                            )
                        }

                        // Footer row: loading / retry / end indicator
                        item(span = { GridItemSpan(TvTokens.Layout.CategoryGridColumns) }) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 8.dp, bottom = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                when (uiState.appendState) {
                                    CategoryAppendState.Loading -> {
                                        Text(
                                            text = "正在加载第 ${uiState.page + 1} 页...",
                                            color = TvTokens.Colors.TextSecondary,
                                            fontSize = TvTokens.Type.Body,
                                        )
                                    }

                                    is CategoryAppendState.Error -> {
                                        TvFocusButton(
                                            text = "下一页加载失败，确认重试",
                                            variant = TvButtonVariant.Primary,
                                            onClick = { viewModel.retryAppendPage() },
                                            modifier = Modifier.tvFocusTarget(
                                                key = appendRetryBtnKey,
                                                registry = focusRegistry,
                                                onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                            ),
                                        )
                                    }

                                    CategoryAppendState.End -> {
                                        Text(
                                            text = "已展示全部 ${uiState.items.size} 部影片",
                                            color = TvTokens.Colors.TextMuted,
                                            fontSize = TvTokens.Type.Caption,
                                        )
                                    }

                                    CategoryAppendState.Idle -> {
                                        TvFocusButton(
                                            text = "加载更多影片（第 ${uiState.page}/${uiState.pageCount} 页）",
                                            onClick = { viewModel.requestNextPage() },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Single-layer Dynamic Filter Modal (GlassPanel / Fallback)
        if (showFilterModal && viewModel != null) {
            BackHandler {
                showFilterModal = false
                focusCoordinator.popModalTrigger(routeKey)
            }
            CategoryFilterModal(
                hazeState = hazeState,
                typeName = activeName,
                dimensions = uiState.filters,
                initialSelected = uiState.selectedFilters,
                onApply = { draft ->
                    showFilterModal = false
                    focusCoordinator.popModalTrigger(routeKey)
                    viewModel.applyFilters(draft)
                    scope.launch { gridState.scrollToItem(0) }
                },
                onReset = {
                    showFilterModal = false
                    focusCoordinator.popModalTrigger(routeKey)
                    viewModel.resetFilters()
                    scope.launch { gridState.scrollToItem(0) }
                },
                onDismiss = {
                    showFilterModal = false
                    focusCoordinator.popModalTrigger(routeKey)
                },
            )
        }
    }
}

@Composable
private fun FilterSummaryChip(text: String) {
    Box(
        modifier = Modifier
            .clip(TvTokens.Radii.PillShape)
            .background(Color(0x14FFFFFF))
            .border(1.dp, Color(0x24FFFFFF), TvTokens.Radii.PillShape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
    ) {
        Text(
            text = text,
            color = Color(0xFFDCE5F2),
            fontSize = TvTokens.Type.Caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CategoryFilterModal(
    hazeState: HazeState?,
    typeName: String,
    dimensions: List<CategoryFilterDimension>,
    initialSelected: Map<String, String>,
    onApply: (Map<String, String>) -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember { mutableStateOf(initialSelected) }
    val firstOptionRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstOptionRequester.requestFocus() }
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
                .heightIn(max = 440.dp)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${typeName} · 动态筛选",
                        color = TvTokens.Colors.TextPrimary,
                        fontSize = TvTokens.Type.ModalTitle,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "蓝色/勾选为已选条件 · 白色为当前焦点",
                        color = TvTokens.Colors.TextMuted,
                        fontSize = TvTokens.Type.Caption,
                    )
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(dimensions.indices.toList()) { dimIdx ->
                        val dim = dimensions[dimIdx]
                        val activeVal = draft[dim.key].orEmpty()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = dim.name,
                                color = TvTokens.Colors.TextSecondary,
                                fontSize = TvTokens.Type.Caption,
                                fontWeight = FontWeight.SemiBold,
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                contentPadding = PaddingValues(vertical = 2.dp, horizontal = 2.dp),
                            ) {
                                items(dim.options.indices.toList()) { optIdx ->
                                    val opt = dim.options[optIdx]
                                    val isSelected = activeVal == opt.machineValue
                                    val reqMod = if (dimIdx == 0 && optIdx == 0) {
                                        Modifier.focusRequester(firstOptionRequester)
                                    } else {
                                        Modifier
                                    }
                                    TvFocusButton(
                                        text = opt.displayName,
                                        selected = isSelected,
                                        onClick = {
                                            val updated = LinkedHashMap(draft)
                                            if (opt.machineValue.isBlank()) {
                                                updated.remove(dim.key)
                                            } else {
                                                updated[dim.key] = opt.machineValue
                                            }
                                            draft = updated
                                        },
                                        modifier = reqMod,
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    TvFocusButton(text = "重置筛选", onClick = onReset)
                    TvFocusButton(text = "取消", onClick = onDismiss)
                    TvFocusButton(
                        text = "应用筛选",
                        variant = TvButtonVariant.Primary,
                        onClick = { onApply(draft) },
                    )
                }
            }
        }
    }
}
