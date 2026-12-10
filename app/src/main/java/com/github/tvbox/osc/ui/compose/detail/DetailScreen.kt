package com.github.tvbox.osc.ui.compose.detail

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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.compose.components.TvButtonVariant
import com.github.tvbox.osc.ui.compose.components.TvEmptyStateView
import com.github.tvbox.osc.ui.compose.components.TvErrorStateView
import com.github.tvbox.osc.ui.compose.components.TvFocusButton
import com.github.tvbox.osc.ui.compose.components.TvIcon
import com.github.tvbox.osc.ui.compose.components.TvIconKind
import com.github.tvbox.osc.ui.compose.components.TvLoadingStateView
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
import org.greenrobot.eventbus.EventBus
import org.greenrobot.eventbus.Subscribe
import org.greenrobot.eventbus.ThreadMode

/**
 * Module 3: Video Detail + Plain-Text Credits + Line/Episode/Reverse + Collect + Cross-Source Quick Search.
 * Uses NavBackStackEntry-scoped DetailViewModel for atomic generation publication, request cancellation,
 * playback session binding, and Room serialization.
 */
@Composable
fun DetailScreen(
    routeKey: String,
    initialSourceKey: String,
    initialVodId: String,
    card: DetailMetadata? = null,
    resumeSignal: Int,
    focusCoordinator: FocusAnchorCoordinator,
    onNavigateBack: () -> Unit,
    onLaunchPlay: (vodInfo: VodInfo, sourceKey: String) -> Unit,
) {
    val materialState = LocalTvMaterialBinding.current.state
    val hazeState = rememberHazeState()
    val focusRegistry = rememberTvFocusRegistry()

    val owner = checkNotNull(LocalViewModelStoreOwner.current)
    val viewModel = remember(owner, initialSourceKey, initialVodId) {
        ViewModelProvider(
            owner,
            DetailViewModel.Factory(initialSourceKey, initialVodId),
        )["detail_${initialSourceKey}_$initialVodId", DetailViewModel::class.java]
    }
    val uiState = viewModel.uiState
    val showQuickSearchModal = viewModel.isQuickSearchModalOpen

    val backBtnKey = remember { FocusItemKey.forAction("detail_back") }
    val playBtnKey = remember { FocusItemKey.forAction("detail_play") }
    val quickSearchBtnKey = remember { FocusItemKey.forAction("detail_quick_search") }
    val reverseBtnKey = remember { FocusItemKey.forAction("detail_reverse") }
    val collectBtnKey = remember { FocusItemKey.forAction("detail_collect") }
    val retryBtnKey = remember { FocusItemKey.forAction("detail_retry") }

    // Listen to PlayActivity playback progress & playerCfg sync via EventBus (session-verified inside ViewModel)
    DisposableEffect(viewModel) {
        val subscriber = object {
            @Subscribe(threadMode = ThreadMode.MAIN)
            fun onRefresh(event: RefreshEvent) {
                viewModel.onRefreshEventFromPlayer(event)
            }
        }
        EventBus.getDefault().register(subscriber)
        onDispose {
            runCatching { EventBus.getDefault().unregister(subscriber) }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.ensureLoaded(initialSourceKey, initialVodId, card)
    }

    // Re-read Room collect/history when returning from PlayActivity
    LaunchedEffect(resumeSignal) {
        if (resumeSignal > 0) {
            viewModel.refreshLocalStateOnResume()
        }
    }

    val zoneItems = remember(uiState.lines, uiState.displayEpisodes, uiState.hasPlayableData, uiState.canCollect) {
        mapOf(
            "header" to listOf(backBtnKey),
            "actions" to buildList {
                if (uiState.hasPlayableData) {
                    add(playBtnKey)
                }
                add(quickSearchBtnKey)
                if (uiState.hasPlayableData) {
                    add(reverseBtnKey)
                }
                if (uiState.canCollect) add(collectBtnKey)
            },
            "state" to listOf(retryBtnKey, backBtnKey),
            "lines" to uiState.lines.map { FocusItemKey.forAction("line_${it.flag}") },
            "episodes" to uiState.displayEpisodes.map { it.stableKey },
        )
    }

    // Focus restoration after PlayActivity / QuickSearch modal, or default focus to Play (or QuickSearch if no playable data)
    LaunchedEffect(resumeSignal, showQuickSearchModal, uiState.loadState, uiState.hasPlayableData) {
        if (showQuickSearchModal) return@LaunchedEffect
        val isLoading = uiState.loadState == DetailLoadState.Loading
        if (focusCoordinator.hasPendingRestore(routeKey)) {
            val fallback = when {
                uiState.hasPlayableData -> playBtnKey
                uiState.loadState == DetailLoadState.Content -> quickSearchBtnKey
                uiState.loadState is DetailLoadState.Error -> retryBtnKey
                else -> backBtnKey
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
        } else if (!viewModel.initialFocusApplied && !isLoading) {
            val defaultTarget = when {
                uiState.hasPlayableData -> playBtnKey
                uiState.loadState == DetailLoadState.Content -> quickSearchBtnKey
                uiState.loadState is DetailLoadState.Error -> retryBtnKey
                else -> backBtnKey
            }
            withFrameNanos { }
            if (focusRegistry.requestFocus(defaultTarget)) {
                viewModel.initialFocusApplied = true
            }
        }
    }

    fun launchSelectedPlay(anchorKey: String, anchorZone: String, anchorSlot: Int) {
        focusCoordinator.saveAnchor(
            FocusAnchor(
                routeKey = routeKey,
                zone = anchorZone,
                stableKey = anchorKey,
                slotIndex = anchorSlot,
            ),
        )
        viewModel.launchSelectedPlay(onLaunchPlay)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(TvTokens.Colors.Background),
    ) {
        DetailAmbientBackdrop(
            posterUrl = uiState.metadata?.posterUrl,
            modifier = Modifier
                .fillMaxSize()
                .tvHazeSource(hazeState, materialState),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = TvTokens.SafeInset.Horizontal,
                    vertical = TvTokens.SafeInset.Vertical,
                )
                .focusProperties {
                    onEnter = {
                        if (showQuickSearchModal) cancelFocusChange()
                    }
                },
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TvFocusButton(
                    text = "返回",
                    icon = TvIconKind.Back,
                    onClick = onNavigateBack,
                    modifier = Modifier.tvFocusTarget(
                        key = backBtnKey,
                        registry = focusRegistry,
                        onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                    ),
                )
                viewModel.storageError?.let { error ->
                    TvFocusButton(
                        text = "${error.message}，重试",
                        onClick = { viewModel.retryStorageAction(onLaunchPlay) },
                    )
                }
                uiState.metadata?.let { meta ->
                    Box(
                        modifier = Modifier
                            .clip(TvTokens.Radii.PillShape)
                            .background(Color(0x14FFFFFF))
                            .border(1.dp, Color(0x24FFFFFF), TvTokens.Radii.PillShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "来源：${meta.sourceName}",
                            color = TvTokens.Colors.TextSecondary,
                            fontSize = TvTokens.Type.Caption,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            when (val load = uiState.loadState) {
                DetailLoadState.Loading -> {
                    TvLoadingStateView(
                        title = "正在加载影片详情...",
                        hazeState = hazeState,
                        columns = 5,
                        modifier = Modifier.weight(1f),
                    )
                }

                DetailLoadState.Empty -> {
                    TvEmptyStateView(
                        title = "未找到该影片详情",
                        subtitle = "数据源可能已下线或移除了该条目",
                        primaryActionLabel = "返回上一页",
                        onPrimaryAction = onNavigateBack,
                        primaryActionModifier = Modifier.tvFocusTarget(
                            key = retryBtnKey,
                            registry = focusRegistry,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                }

                is DetailLoadState.Error -> {
                    TvErrorStateView(
                        title = "影片详情加载失败",
                        subtitle = load.message,
                        onRetry = { viewModel.loadTarget(uiState.sourceKey, uiState.vodId) },
                        retryModifier = Modifier.tvFocusTarget(
                            key = retryBtnKey,
                            registry = focusRegistry,
                        ),
                        secondaryActionLabel = "返回上一页",
                        onSecondaryAction = onNavigateBack,
                        modifier = Modifier.weight(1f),
                    )
                }

                DetailLoadState.Content -> {
                    val meta = uiState.metadata!!
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        DetailPosterBox(
                            posterUrl = meta.posterUrl,
                            title = meta.title,
                            modifier = Modifier.width(148.dp),
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = meta.title,
                                color = Color.White,
                                fontSize = TvTokens.Type.HeroTitleCompact,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )

                            val chips = buildList {
                                meta.year?.let { add(it) }
                                meta.area?.let { add(it) }
                                meta.lang?.let { add(it) }
                                meta.type?.let { add(it) }
                                meta.remarks?.let { add(it) }
                            }
                            if (chips.isNotEmpty()) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    chips.take(5).forEach { chip ->
                                        Box(
                                            modifier = Modifier
                                                .clip(TvTokens.Radii.SmallShape)
                                                .background(Color(0x17FFFFFF))
                                                .border(1.dp, Color(0x21FFFFFF), TvTokens.Radii.SmallShape)
                                                .padding(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = chip,
                                                color = TvTokens.Colors.TextSecondary,
                                                fontSize = TvTokens.Type.Caption,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            if (meta.director != null || meta.actor != null) {
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    meta.director?.let { dir ->
                                        Text(
                                            text = "导演：$dir",
                                            color = TvTokens.Colors.TextSecondary,
                                            fontSize = TvTokens.Type.Caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    meta.actor?.let { actor ->
                                        Text(
                                            text = "主演：$actor",
                                            color = TvTokens.Colors.TextSecondary,
                                            fontSize = TvTokens.Type.Caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }

                            meta.synopsis?.let { desc ->
                                Text(
                                    text = desc,
                                    color = TvTokens.Colors.TextMuted,
                                    fontSize = TvTokens.Type.Body,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            Spacer(modifier = Modifier.height(2.dp))

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TvFocusButton(
                                    text = if (uiState.hasPlayableData) "立即播放" else "暂无播放源",
                                    icon = TvIconKind.Play,
                                    variant = TvButtonVariant.Primary,
                                    enabled = uiState.hasPlayableData,
                                    onClick = { launchSelectedPlay(playBtnKey, "actions", 0) },
                                    modifier = Modifier.tvFocusTarget(
                                        key = playBtnKey,
                                        registry = focusRegistry,
                                        onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                    ),
                                )
                                TvFocusButton(
                                    text = "快速搜索",
                                    icon = TvIconKind.Search,
                                    onClick = {
                                        if (viewModel.openQuickSearch()) {
                                            focusCoordinator.pushModalTrigger(
                                                routeKey,
                                                FocusAnchor(routeKey = routeKey, zone = "actions", stableKey = quickSearchBtnKey),
                                            )
                                        }
                                    },
                                    modifier = Modifier.tvFocusTarget(
                                        key = quickSearchBtnKey,
                                        registry = focusRegistry,
                                        onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                    ),
                                )
                                TvFocusButton(
                                    text = if (uiState.reverseOrder) "已倒序" else "倒序",
                                    icon = TvIconKind.Sort,
                                    selected = uiState.reverseOrder,
                                    enabled = uiState.hasPlayableData,
                                    onClick = { viewModel.toggleReverseOrder() },
                                    modifier = Modifier.tvFocusTarget(
                                        key = reverseBtnKey,
                                        registry = focusRegistry,
                                        onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                    ),
                                )
                                TvFocusButton(
                                    text = if (uiState.isCollected) "已收藏" else "收藏",
                                    icon = TvIconKind.Collect,
                                    selected = uiState.isCollected,
                                    enabled = uiState.canCollect,
                                    onClick = { viewModel.toggleCollect() },
                                    modifier = Modifier.tvFocusTarget(
                                        key = collectBtnKey,
                                        registry = focusRegistry,
                                        onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                    ),
                                )
                            }
                        }
                    }

                    TvGlassPanel(
                        hazeState = hazeState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (!uiState.hasPlayableData) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "暂无播放数据，可尝试「快速搜索」切换其他数据源",
                                        color = TvTokens.Colors.TextMuted,
                                        fontSize = TvTokens.Type.Body,
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    LazyRow(
                                        modifier = Modifier.weight(1f),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        items(uiState.lines, key = { it.flag }) { line ->
                                            val isCurrentLine = line.flag == uiState.selectedLine?.flag
                                            val lineFocusKey = FocusItemKey.forAction("line_${line.flag}")
                                            TvFocusButton(
                                                text = "${line.flag} (${line.episodes.size})",
                                                selected = isCurrentLine,
                                                onClick = { viewModel.selectLine(line.flag) },
                                                modifier = Modifier.tvFocusTarget(
                                                    key = lineFocusKey,
                                                    registry = focusRegistry,
                                                    onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
                                                ),
                                            )
                                        }
                                    }
                                    Text(
                                        text = "选集即播",
                                        color = TvTokens.Colors.TextMuted,
                                        fontSize = TvTokens.Type.Caption,
                                        modifier = Modifier.padding(start = 10.dp),
                                    )
                                }

                                LazyVerticalGrid(
                                    columns = GridCells.Fixed(6),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                    contentPadding = PaddingValues(vertical = 2.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    itemsIndexed(
                                        items = uiState.displayEpisodes,
                                        key = { idx, ep -> "${ep.stableKey}#$idx" },
                                    ) { displayIdx, ep ->
                                        val isSelectedEp = ep.originalIndex == uiState.selectedEpisodeOriginalIndex
                                        EpisodeChipButton(
                                            label = ep.name,
                                            selected = isSelectedEp,
                                            onClick = {
                                                viewModel.selectEpisodeByOriginalIndex(ep.originalIndex)
                                                launchSelectedPlay(ep.stableKey, "episodes", displayIdx)
                                            },
                                            modifier = Modifier.tvFocusTarget(
                                                key = ep.stableKey,
                                                registry = focusRegistry,
                                                onFocused = { focusCoordinator.onUserMovedFocus(routeKey) },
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

        if (showQuickSearchModal) {
            BackHandler {
                viewModel.dismissQuickSearch()
                focusCoordinator.popModalTrigger(routeKey)
            }
            QuickSearchModal(
                hazeState = hazeState,
                words = uiState.quickSearchWords,
                activeWord = uiState.activeQuickSearchWord,
                results = uiState.quickSearchResults,
                searchState = uiState.quickSearchState,
                onSelectWord = { word -> viewModel.triggerQuickSearch(word) },
                onRetry = { viewModel.triggerQuickSearch(uiState.activeQuickSearchWord) },
                onPickHit = { hit ->
                    viewModel.dismissQuickSearch()
                    focusCoordinator.popModalTrigger(routeKey)
                    viewModel.loadTarget(hit.sourceKey, hit.vodId)
                },
                onDismiss = {
                    viewModel.dismissQuickSearch()
                    focusCoordinator.popModalTrigger(routeKey)
                },
            )
        }
    }
}

@Composable
private fun DetailAmbientBackdrop(
    posterUrl: String?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.background(TvTokens.Colors.Background)) {
        if (!posterUrl.isNullOrBlank()) {
            val platformContext = LocalPlatformContext.current
            val request = remember(platformContext, posterUrl) {
                ImageRequest.Builder(platformContext)
                    .data(posterUrl)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 0.24f },
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to TvTokens.Colors.Background.copy(alpha = 0.58f),
                            0.65f to TvTokens.Colors.Background.copy(alpha = 0.92f),
                            1.0f to TvTokens.Colors.Background,
                        ),
                    ),
                ),
        )
    }
}

private enum class DetailPosterState {
    Loading,
    Success,
    Failed,
}

@Composable
private fun DetailPosterBox(
    posterUrl: String?,
    title: String,
    modifier: Modifier = Modifier,
) {
    val trimmed = posterUrl?.trim().orEmpty()
    var state by remember(trimmed) {
        mutableStateOf(if (trimmed.isEmpty()) DetailPosterState.Failed else DetailPosterState.Loading)
    }

    Box(
        modifier = modifier
            .aspectRatio(TvTokens.Layout.PosterAspectRatio)
            .clip(TvTokens.Radii.CardShape)
            .background(TvTokens.Colors.CardFrameBrush)
            .border(1.5.dp, Color(0x38FFFFFF), TvTokens.Radii.CardShape),
        contentAlignment = Alignment.Center,
    ) {
        if (trimmed.isNotEmpty() && state != DetailPosterState.Failed) {
            val platformContext = LocalPlatformContext.current
            val request = remember(platformContext, trimmed) {
                ImageRequest.Builder(platformContext)
                    .data(trimmed)
                    .crossfade(true)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = title,
                contentScale = ContentScale.Crop,
                onLoading = { state = DetailPosterState.Loading },
                onSuccess = { state = DetailPosterState.Success },
                onError = { state = DetailPosterState.Failed },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (state == DetailPosterState.Loading && trimmed.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(
                                Color(0xFF1A2233),
                                Color(0xFF232F46),
                                Color(0xFF151C2B),
                            ),
                        ),
                    )
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            ) {
                TvIcon(kind = TvIconKind.Film, tint = TvTokens.Colors.TextMuted, size = 26.dp)
                Text(
                    text = "加载海报中...",
                    color = TvTokens.Colors.TextMuted,
                    fontSize = TvTokens.Type.Badge,
                )
            }
        } else if (state == DetailPosterState.Failed) {
            Column(
                modifier = Modifier.padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                TvIcon(kind = TvIconKind.Film, tint = TvTokens.Colors.TextSecondary, size = 26.dp)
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
                    text = if (trimmed.isEmpty()) "暂无海报" else "海报加载失败",
                    color = TvTokens.Colors.TextMuted,
                    fontSize = TvTokens.Type.Badge,
                )
            }
        }
    }
}

@Composable
private fun EpisodeChipButton(
    label: String,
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
        else -> Color(0x1FFFFFFF)
    }
    val fg = when {
        isFocused -> TvTokens.Colors.FocusInk
        selected -> Color.White
        else -> TvTokens.Colors.TextPrimary
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(TvTokens.Radii.SmallShape)
            .background(bg, TvTokens.Radii.SmallShape)
            .border(if (isFocused || selected) 1.5.dp else 1.dp, border, TvTokens.Radii.SmallShape)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(if (isFocused) Color(0xFF1A62CC) else TvTokens.Colors.AccentBlue),
            )
        }
        Text(
            text = label,
            color = fg,
            fontSize = TvTokens.Type.Caption,
            fontWeight = if (isFocused || selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun QuickSearchModal(
    hazeState: HazeState?,
    words: List<String>,
    activeWord: String,
    results: List<QuickSearchHit>,
    searchState: DetailQuickSearchState,
    onSelectWord: (String) -> Unit,
    onRetry: () -> Unit,
    onPickHit: (QuickSearchHit) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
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
                .widthIn(min = 540.dp, max = 720.dp)
                .heightIn(min = 280.dp, max = 440.dp)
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
                        text = "跨源快速搜索",
                        color = TvTokens.Colors.TextPrimary,
                        fontSize = TvTokens.Type.ModalTitle,
                        fontWeight = FontWeight.Bold,
                    )
                    TvFocusButton(
                        text = "关闭",
                        onClick = onDismiss,
                        modifier = if (words.isEmpty() && results.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
                    )
                }

                if (words.isNotEmpty()) {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(words.indices.toList()) { idx ->
                            val word = words[idx]
                            TvFocusButton(
                                text = word,
                                selected = word == activeWord,
                                onClick = { onSelectWord(word) },
                                modifier = if (idx == 0) Modifier.focusRequester(firstFocus) else Modifier,
                            )
                        }
                    }
                }

                when (searchState) {
                    DetailQuickSearchState.Loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "正在跨源搜索「$activeWord」...",
                                color = TvTokens.Colors.TextSecondary,
                                fontSize = TvTokens.Type.Body,
                            )
                        }
                    }

                    DetailQuickSearchState.Empty -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "其他支持快搜的数据源未找到同名结果",
                                color = TvTokens.Colors.TextMuted,
                                fontSize = TvTokens.Type.Body,
                            )
                        }
                    }

                    is DetailQuickSearchState.Error -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                        ) {
                            Text(
                                text = searchState.message,
                                color = TvTokens.Colors.Danger,
                                fontSize = TvTokens.Type.Body,
                            )
                            TvFocusButton(
                                text = "重试快搜",
                                variant = TvButtonVariant.Primary,
                                onClick = onRetry,
                            )
                        }
                    }

                    DetailQuickSearchState.Content,
                    DetailQuickSearchState.Idle,
                    -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(results, key = { it.stableKey }) { hit ->
                                val interactionSource = remember { MutableInteractionSource() }
                                val isFocused by interactionSource.collectIsFocusedAsState()
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(TvTokens.Radii.CardShape)
                                        .background(
                                            if (isFocused) TvTokens.Colors.FocusFill else Color(0x12FFFFFF),
                                            TvTokens.Radii.CardShape,
                                        )
                                        .border(
                                            if (isFocused) 1.5.dp else 1.dp,
                                            if (isFocused) TvTokens.Colors.FocusRing else Color(0x1FFFFFFF),
                                            TvTokens.Radii.CardShape,
                                        )
                                        .clickable(interactionSource = interactionSource, indication = null) {
                                            onPickHit(hit)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = hit.title,
                                            color = if (isFocused) TvTokens.Colors.FocusInk else TvTokens.Colors.TextPrimary,
                                            fontSize = TvTokens.Type.Body,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = hit.sourceName,
                                            color = if (isFocused) Color(0xB80B0E14) else TvTokens.Colors.AccentBlue,
                                            fontSize = TvTokens.Type.Caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (!hit.remarks.isNullOrBlank()) {
                                        Text(
                                            text = hit.remarks,
                                            color = if (isFocused) TvTokens.Colors.FocusInk else TvTokens.Colors.TextSecondary,
                                            fontSize = TvTokens.Type.Caption,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(start = 12.dp),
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
