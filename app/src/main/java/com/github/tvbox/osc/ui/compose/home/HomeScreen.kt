package com.github.tvbox.osc.ui.compose.home

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.github.tvbox.osc.ui.compose.components.TopBarSourceFocusKey
import com.github.tvbox.osc.ui.compose.components.TvButtonVariant
import com.github.tvbox.osc.ui.compose.components.TvEmptyStateView
import com.github.tvbox.osc.ui.compose.components.TvErrorStateView
import com.github.tvbox.osc.ui.compose.components.TvFocusButton
import com.github.tvbox.osc.ui.compose.components.TvIcon
import com.github.tvbox.osc.ui.compose.components.TvIconKind
import com.github.tvbox.osc.ui.compose.components.TvLoadingStateView
import com.github.tvbox.osc.ui.compose.components.TvPosterCard
import com.github.tvbox.osc.ui.compose.components.TvPosterCardModel
import com.github.tvbox.osc.ui.compose.components.TvTopBar
import com.github.tvbox.osc.ui.compose.components.TvTopBarAction
import com.github.tvbox.osc.ui.compose.components.TvTopBarTab
import com.github.tvbox.osc.ui.compose.focus.FocusAnchor
import com.github.tvbox.osc.ui.compose.focus.FocusAnchorCoordinator
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.focus.FocusRestoreResult
import com.github.tvbox.osc.ui.compose.focus.rememberTvFocusRegistry
import com.github.tvbox.osc.ui.compose.focus.tvFocusTarget
import com.github.tvbox.osc.ui.compose.theme.LocalTvMaterialBinding
import com.github.tvbox.osc.ui.compose.theme.TvGlassDock
import com.github.tvbox.osc.ui.compose.theme.TvGlassPanel
import com.github.tvbox.osc.ui.compose.theme.TvMaterialMode
import com.github.tvbox.osc.ui.compose.theme.TvTokens
import com.github.tvbox.osc.ui.compose.theme.tvHazeSource
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.rememberHazeState
import kotlinx.coroutines.delay

/**
 * Module 1: Home Screen — Android TV TopBar + Upper-Right Debounced Hero Backdrop
 * + Left Real-Metadata Hero (collapses on Row 2+) + Apple TV 5-column Liquid Glass / Fallback Dock.
 */
@Composable
fun HomeScreen(
    routeKey: String,
    useCacheConfig: Boolean,
    configReloadSignal: Int,
    resumeSignal: Int,
    focusCoordinator: FocusAnchorCoordinator,
    onOpenCategory: (typeId: String, typeName: String) -> Unit,
    onOpenDetail: (sourceKey: String, vodId: String) -> Unit,
    onOpenSearch: (query: String?) -> Unit,
    onOpenLive: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenCollect: () -> Unit,
    onOpenPush: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val viewModel = remember(owner) {
        ViewModelProvider(owner)[HomeViewModel::class.java]
    }
    val materialBinding = LocalTvMaterialBinding.current
    val materialState = materialBinding.state
    val hazeState = rememberHazeState()
    val focusRegistry = rememberTvFocusRegistry()
    val gridState = rememberLazyGridState()

    val uiState = viewModel.uiState

    val modeButtonKeys = remember { HomeRecommendMode.entries.associateWith { FocusItemKey.forAction("home_mode_${it.name}") } }
    val selectedModeKey = modeButtonKeys.getValue(uiState.recommendMode)
    val retryButtonKey = remember { FocusItemKey.forAction("home_retry") }
    val emptySettingsKey = remember { FocusItemKey.forAction("home_empty_settings") }

    // Initial load or explicit config reload (survives NavBackStackEntry re-entry without re-loading)
    LaunchedEffect(configReloadSignal) {
        val act = activity ?: return@LaunchedEffect
        viewModel.ensureLoaded(
            activity = act,
            useCache = useCacheConfig,
            configReloadSignal = configReloadSignal,
        )
    }

    // Refresh recent watch history / synced mode when returning to Home
    LaunchedEffect(resumeSignal) {
        if (resumeSignal > 0) {
            viewModel.syncOnResume()
        }
    }

    // Debounced Hero Backdrop URL (220ms) to avoid flashing during rapid horizontal D-Pad moves
    val focusedPosterUrl = uiState.focusedItem?.posterUrl
    var debouncedBackdropUrl by remember { mutableStateOf(focusedPosterUrl) }
    LaunchedEffect(focusedPosterUrl) {
        if (debouncedBackdropUrl == null && focusedPosterUrl != null) {
            debouncedBackdropUrl = focusedPosterUrl
        } else {
            delay(220L)
            debouncedBackdropUrl = focusedPosterUrl
        }
    }

    val topBarTabs = remember(uiState.tabs) {
        buildList {
            add(TvTopBarTab(id = "mine", label = "我的"))
            uiState.tabs.forEach { cat ->
                add(TvTopBarTab(id = cat.id, label = cat.name))
            }
        }
    }

    val currentShelfItems = (uiState.shelfState as? HomeShelfState.Content)?.items.orEmpty()
    val zoneItems = remember(topBarTabs, currentShelfItems, modeButtonKeys, retryButtonKey, emptySettingsKey) {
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
            "hero" to modeButtonKeys.values.toList(),
            "state" to listOf(emptySettingsKey, retryButtonKey),
            "shelf" to currentShelfItems.map { it.stableKey },
        )
    }

    // Restore focus after returning from Detail / Category / Settings / Player Activity
    LaunchedEffect(resumeSignal, uiState.shelfState, uiState.configStatus) {
        val isLoading = uiState.configStatus == HomeConfigStatus.Loading || uiState.shelfState == HomeShelfState.Loading
        if (focusCoordinator.hasPendingRestore(routeKey)) {
            val fallback = when {
                currentShelfItems.isNotEmpty() -> currentShelfItems.first().stableKey
                uiState.configStatus == HomeConfigStatus.EmptyConfig -> emptySettingsKey
                uiState.configStatus is HomeConfigStatus.Error || uiState.shelfState is HomeShelfState.Error -> retryButtonKey
                else -> TvTopBarAction.Settings.focusKey
            }
            when (
                val result = focusCoordinator.resolveRestoreTargetByZone(
                    routeKey = routeKey,
                    zoneItems = zoneItems,
                    isLoading = isLoading,
                    fallbackTargetKey = fallback,
                    consumeImmediately = false,
                )
            ) {
                is FocusRestoreResult.Target -> {
                    if (result.zone == "shelf") {
                        val cardIdx = currentShelfItems.indexOfFirst { it.stableKey == result.stableKey }
                        if (cardIdx >= 0) {
                            gridState.scrollToItem(cardIdx)
                        }
                    }
                    withFrameNanos { }
                    if (!focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                    if (focusRegistry.requestFocus(result.stableKey)) {
                        focusCoordinator.confirmRestoreConsumed(routeKey)
                    } else {
                        withFrameNanos { }
                        if (!focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                        if (focusRegistry.requestFocus(result.stableKey) || focusRegistry.requestFocus(fallback)) {
                            focusCoordinator.confirmRestoreConsumed(routeKey)
                        }
                    }
                }

                is FocusRestoreResult.Fallback -> {
                    withFrameNanos { }
                    if (!focusCoordinator.hasPendingRestore(routeKey)) return@LaunchedEffect
                    if (focusRegistry.requestFocus(result.targetKey)) {
                        focusCoordinator.confirmRestoreConsumed(routeKey)
                    }
                }

                FocusRestoreResult.WaitingForData,
                FocusRestoreResult.None,
                -> Unit
            }
        } else if (!viewModel.initialCardFocusApplied && !isLoading) {
            val defaultTarget = when {
                currentShelfItems.isNotEmpty() -> currentShelfItems.first().stableKey
                uiState.configStatus == HomeConfigStatus.EmptyConfig -> emptySettingsKey
                uiState.configStatus is HomeConfigStatus.Error || uiState.shelfState is HomeShelfState.Error -> retryButtonKey
                else -> selectedModeKey
            }
            withFrameNanos { }
            if (focusRegistry.requestFocus(defaultTarget)) {
                viewModel.initialCardFocusApplied = true
            }
        }
    }

    fun leaveWithAnchor(zone: String, key: String, slotIndex: Int, navigate: () -> Unit) {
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
        navigate()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvTokens.Colors.Background),
    ) {
        // Upper-right Hero Poster Backdrop + obsidian scrim (captured by Haze ONLY when LiquidGlass is active)
        HomeHeroBackdrop(
            posterUrl = debouncedBackdropUrl,
            modifier = Modifier
                .fillMaxSize()
                .tvHazeSource(hazeState, materialState),
        )

        Column(
            modifier = Modifier.fillMaxSize(),
        ) {
            TvTopBar(
                tabs = topBarTabs,
                activeTabId = "mine",
                sourceKey = uiState.sourceKey,
                onSourceChanged = viewModel::refreshHomeSource,
                sourceName = uiState.sourceName.takeIf { it.isNotBlank() },
                onSelectTab = { tab ->
                    if (tab.id != "mine") {
                        leaveWithAnchor("topbar", tab.focusKey, -1) {
                            onOpenCategory(tab.id, tab.label)
                        }
                    }
                },
                onAction = { action ->
                    val nav = when (action) {
                        TvTopBarAction.Search -> { { onOpenSearch(null) } }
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
                    if (key == TopBarSourceFocusKey) viewModel.initialCardFocusApplied = true
                    focusCoordinator.onUserMovedFocus(routeKey)
                },
            )

            // Config-level empty or error states
            when (val cfg = uiState.configStatus) {
                HomeConfigStatus.EmptyConfig -> {
                    TvEmptyStateView(
                        title = "尚未配置数据源",
                        subtitle = "请前往设置填写或扫码推送接口配置地址后开始浏览",
                        primaryActionLabel = "前往设置配置源",
                        onPrimaryAction = {
                            leaveWithAnchor("state", emptySettingsKey, -1, onOpenSettings)
                        },
                        primaryActionModifier = Modifier.tvFocusTarget(
                            key = emptySettingsKey,
                            registry = focusRegistry,
                            onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }

                is HomeConfigStatus.Error -> {
                    TvErrorStateView(
                        title = "配置加载失败",
                        subtitle = cfg.message,
                        onRetry = { activity?.let { viewModel.reload(it, useCache = false) } },
                        retryModifier = Modifier.tvFocusTarget(
                            key = retryButtonKey,
                            registry = focusRegistry,
                            onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                        ),
                        secondaryActionLabel = "前往设置切换源",
                        onSecondaryAction = {
                            leaveWithAnchor("state", emptySettingsKey, -1, onOpenSettings)
                        },
                        secondaryModifier = Modifier.tvFocusTarget(
                            key = emptySettingsKey,
                            registry = focusRegistry,
                            onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }

                HomeConfigStatus.Loading -> {
                    HomeHeroInfoSection(
                        uiState = uiState,
                        modeButtonKeys = modeButtonKeys,
                        focusRegistry = focusRegistry,
                        onSelectMode = viewModel::selectRecommendMode,
                        onUserFocus = { focusCoordinator.onUserMovedFocus(routeKey) },
                    )
                    TvLoadingStateView(
                        title = "正在加载配置与首页推荐...",
                        hazeState = hazeState,
                        columns = TvTokens.Layout.HomeShelfColumns,
                        modifier = Modifier.weight(1f),
                    )
                }

                HomeConfigStatus.Ready -> {
                    HomeHeroInfoSection(
                        uiState = uiState,
                        modeButtonKeys = modeButtonKeys,
                        focusRegistry = focusRegistry,
                        onSelectMode = viewModel::selectRecommendMode,
                        onUserFocus = {
                            viewModel.initialCardFocusApplied = true
                            focusCoordinator.onUserMovedFocus(routeKey)
                        },
                    )

                    // Shelf Area (Loading / Empty / Error / 5-column Apple TV Glass Dock)
                    when (val shelf = uiState.shelfState) {
                        HomeShelfState.Loading -> {
                            TvLoadingStateView(
                                title = "正在加载「${uiState.recommendMode.label}」...",
                                hazeState = hazeState,
                                columns = TvTokens.Layout.HomeShelfColumns,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        HomeShelfState.Empty -> {
                            val emptyMsg = when (uiState.recommendMode) {
                                HomeRecommendMode.WatchHistory -> "观看影片后将在此展示最近 10 条观影记录"
                                HomeRecommendMode.SiteRecommend -> "当前数据源首页未返回推荐影片，可切换推荐模式或进入分类浏览"
                                HomeRecommendMode.DoubanHot -> "暂未获取到豆瓣热播列表，请检查网络或切换推荐模式"
                            }
                            TvEmptyStateView(
                                title = "暂无「${uiState.recommendMode.label}」内容",
                                subtitle = emptyMsg,
                                primaryActionLabel = "切换推荐模式",
                                onPrimaryAction = {
                                    focusRegistry.requestFocus(selectedModeKey)
                                },
                                primaryActionModifier = Modifier.tvFocusTarget(
                                    key = retryButtonKey,
                                    registry = focusRegistry,
                                    onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        is HomeShelfState.Error -> {
                            TvErrorStateView(
                                title = "「${uiState.recommendMode.label}」加载失败",
                                subtitle = shelf.message,
                                onRetry = { viewModel.retryShelf() },
                                retryModifier = Modifier.tvFocusTarget(
                                    key = retryButtonKey,
                                    registry = focusRegistry,
                                    onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                ),
                                secondaryActionLabel = "前往设置切换源",
                                onSecondaryAction = {
                                    leaveWithAnchor("state", emptySettingsKey, -1, onOpenSettings)
                                },
                                secondaryModifier = Modifier.tvFocusTarget(
                                    key = emptySettingsKey,
                                    registry = focusRegistry,
                                    onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                ),
                                modifier = Modifier.weight(1f),
                            )
                        }

                        is HomeShelfState.Content -> {
                            val items = shelf.items
                            val rowCount = ((items.size + TvTokens.Layout.HomeShelfColumns - 1) / TvTokens.Layout.HomeShelfColumns).coerceAtLeast(1)
                            TvGlassDock(
                                hazeState = hazeState,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .padding(horizontal = TvTokens.SafeInset.Horizontal),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 2.dp, vertical = 2.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = uiState.recommendMode.label,
                                                color = TvTokens.Colors.TextPrimary,
                                                fontSize = TvTokens.Type.SectionTitle,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(TvTokens.Radii.PillShape)
                                                    .background(Color(0x1FFFFFFF))
                                                    .border(1.dp, Color(0x29FFFFFF), TvTokens.Radii.PillShape)
                                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = "${items.size} 部 · 共 $rowCount 行",
                                                    color = TvTokens.Colors.TextSecondary,
                                                    fontSize = TvTokens.Type.Badge,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }
                                        Text(
                                            text = "方向键 ↓ 展开更多行 · 确认进入",
                                            color = TvTokens.Colors.TextMuted,
                                            fontSize = TvTokens.Type.Caption,
                                        )
                                    }

                                    BoxWithConstraints(Modifier.fillMaxSize()) {
                                        val captionLines = if (uiState.recommendMode == HomeRecommendMode.WatchHistory) 2 else 1
                                        val captionHeight = with(LocalDensity.current) { 24.sp.toDp() + 5.dp } * captionLines
                                        val rowHeight = (maxHeight - 10.dp - TvTokens.SafeInset.Vertical) / TvTokens.Focus.CardScale
                                        val posterWidth = (rowHeight - captionHeight).coerceAtLeast(1.dp) * TvTokens.Layout.PosterAspectRatio
                                        LazyVerticalGrid(
                                            columns = GridCells.Fixed(TvTokens.Layout.HomeShelfColumns),
                                            state = gridState,
                                            contentPadding = PaddingValues(top = 10.dp, bottom = 36.dp, start = 6.dp, end = 6.dp),
                                            horizontalArrangement = Arrangement.spacedBy(TvTokens.Layout.CardGapHome),
                                            verticalArrangement = Arrangement.spacedBy(14.dp),
                                            modifier = Modifier.fillMaxSize(),
                                        ) {
                                            itemsIndexed(
                                                items = items,
                                                key = { idx, item -> "${item.stableKey}#$idx" },
                                            ) { index, item ->
                                                TvPosterCard(
                                                    maxPosterWidth = posterWidth,
                                                    model = TvPosterCardModel(
                                                        key = item.stableKey,
                                                        title = item.title,
                                                        posterUrl = item.posterUrl,
                                                        badgeTopLeft = item.year,
                                                        badgeBottomRight = item.remarks,
                                                        subText = if (uiState.recommendMode == HomeRecommendMode.WatchHistory) item.sourceName else null,
                                                    ),
                                                    onClick = {
                                                        val effect = viewModel.stateMachine.onCardConfirmed(item) ?: return@TvPosterCard
                                                        leaveWithAnchor("shelf", item.stableKey, index) {
                                                            when (effect) {
                                                                is HomeEffect.OpenDetail -> onOpenDetail(effect.sourceKey, effect.vodId)
                                                                is HomeEffect.OpenSearch -> onOpenSearch(effect.query)
                                                            }
                                                        }
                                                    },
                                                    onFocused = {
                                                        focusCoordinator.onUserMovedFocus(routeKey)
                                                        viewModel.onCardFocused(index)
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
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeroBackdrop(
    posterUrl: String?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(TvTokens.Colors.Background)) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .fillMaxWidth(0.63f)
                .fillMaxHeight(0.70f),
        ) {
            Crossfade(
                targetState = posterUrl,
                animationSpec = tween(TvTokens.Motion.BackdropDurationMs, easing = TvTokens.Motion.EaseOut),
                label = "heroBackdropCrossfade",
            ) { url ->
                if (!url.isNullOrBlank()) {
                    val platformContext = LocalPlatformContext.current
                    val request = remember(platformContext, url) {
                        ImageRequest.Builder(platformContext)
                            .data(url)
                            .crossfade(true)
                            .build()
                    }
                    AsyncImage(
                        model = request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = 0.78f },
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(Color(0x52243452), Color.Transparent),
                                ),
                            ),
                    )
                }
            }

            // Left feather scrim into #07090D
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            colorStops = arrayOf(
                                0.00f to TvTokens.Colors.Background,
                                0.16f to TvTokens.Colors.Background.copy(alpha = 0.92f),
                                0.38f to TvTokens.Colors.Background.copy(alpha = 0.56f),
                                0.70f to TvTokens.Colors.Background.copy(alpha = 0.14f),
                                1.00f to TvTokens.Colors.Background.copy(alpha = 0.24f),
                            ),
                        ),
                    ),
            )
            // Bottom & top feather scrim into #07090D
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.00f to TvTokens.Colors.Background.copy(alpha = 0.42f),
                                0.48f to TvTokens.Colors.Background.copy(alpha = 0.22f),
                                0.82f to TvTokens.Colors.Background.copy(alpha = 0.88f),
                                1.00f to TvTokens.Colors.Background,
                            ),
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun HomeHeroInfoSection(
    uiState: HomeUiState,
    modeButtonKeys: Map<HomeRecommendMode, String>,
    focusRegistry: com.github.tvbox.osc.ui.compose.focus.TvFocusRegistry,
    onSelectMode: (HomeRecommendMode) -> Unit,
    onUserFocus: () -> Unit,
) {
    val focused = uiState.focusedItem
    val collapsed = uiState.heroCollapsed

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = TvTokens.SafeInset.Horizontal,
                end = TvTokens.SafeInset.Horizontal,
                top = if (collapsed) 2.dp else 8.dp,
                bottom = if (collapsed) 6.dp else 10.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(if (collapsed) 3.dp else 6.dp),
    ) {
        AnimatedVisibility(
            visible = !collapsed,
            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HomeRecommendMode.entries.forEach { mode ->
                    TvFocusButton(
                        text = mode.label,
                        fontSize = TvTokens.Type.RecommendationTab,
                        selected = mode == uiState.recommendMode,
                        underlineSelected = true,
                        enabled = uiState.configStatus == HomeConfigStatus.Ready,
                        onClick = { onSelectMode(mode) },
                        modifier = Modifier.tvFocusTarget(
                            key = modeButtonKeys.getValue(mode),
                            registry = focusRegistry,
                            onFocused = onUserFocus,
                        ),
                    )
                }
            }
        }

        Text(
            text = focused?.title ?: uiState.sourceName.ifBlank { "TVBox" },
            color = Color.White,
            fontSize = if (collapsed) TvTokens.Type.HeroTitleCompact else TvTokens.Type.HeroTitle,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 520.dp),
        )

        if (uiState.configStatus == HomeConfigStatus.Ready && uiState.shelfState !is HomeShelfState.Error) {
            uiState.categoryLoadError?.let { reason ->
                Text(
                    text = "${uiState.sourceName} · $reason",
                    color = TvTokens.Colors.Warning,
                    fontSize = TvTokens.Type.Caption,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Real metadata line only (no fake ratings, duration, or Dolby/HDR badges)
        if (focused != null && (!focused.year.isNullOrBlank() || !focused.remarks.isNullOrBlank() || !focused.vodClass.isNullOrBlank())) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!focused.year.isNullOrBlank()) {
                    Text(
                        text = focused.year,
                        color = TvTokens.Colors.TextSecondary,
                        fontSize = TvTokens.Type.Caption,
                        fontWeight = FontWeight.Medium,
                    )
                }
                if (!focused.remarks.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(TvTokens.Radii.SmallShape)
                            .background(Color(0x2E5EA6FF))
                            .border(1.dp, Color(0x595EA6FF), TvTokens.Radii.SmallShape)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = focused.remarks,
                            color = Color(0xFFB4D5FF),
                            fontSize = TvTokens.Type.Caption,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!focused.vodClass.isNullOrBlank()) {
                    Text(
                        text = focused.vodClass,
                        color = TvTokens.Colors.TextSecondary,
                        fontSize = TvTokens.Type.Caption,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = !collapsed && !focused?.synopsis.isNullOrBlank(),
            enter = fadeIn(tween(180)) + expandVertically(tween(220)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(200)),
        ) {
            Text(
                text = focused?.synopsis.orEmpty(),
                color = TvTokens.Colors.TextSecondary,
                fontSize = TvTokens.Type.Body,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 480.dp),
            )
        }
    }
}
