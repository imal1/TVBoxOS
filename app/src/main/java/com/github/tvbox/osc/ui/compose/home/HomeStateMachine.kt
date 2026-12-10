package com.github.tvbox.osc.ui.compose.home

import com.github.tvbox.osc.ui.compose.detail.DetailMetadata
import com.github.tvbox.osc.ui.compose.data.CategoryTabModel
import com.github.tvbox.osc.ui.compose.theme.TvTokens

enum class HomeRecommendMode(
    val hawkValue: Int,
    val label: String,
) {
    DoubanHot(0, "豆瓣热播"),
    SiteRecommend(1, "站点推荐"),
    WatchHistory(2, "观看历史");

    fun next(): HomeRecommendMode = when (this) {
        DoubanHot -> SiteRecommend
        SiteRecommend -> WatchHistory
        WatchHistory -> DoubanHot
    }

    companion object {
        fun fromHawk(value: Int): HomeRecommendMode =
            entries.firstOrNull { it.hawkValue == value } ?: DoubanHot
    }
}

data class HomeCardItem(
    val stableKey: String,
    val sourceKey: String?,
    val vodId: String?,
    val title: String,
    val posterUrl: String?,
    val year: String?,
    val remarks: String?,
    val vodClass: String?,
    val synopsis: String?,
    val sourceName: String?,
    val isDoubanItem: Boolean,
    val director: String? = null,
    val actor: String? = null,
)

sealed interface HomeConfigStatus {
    data object Loading : HomeConfigStatus
    data object EmptyConfig : HomeConfigStatus
    data class Error(val message: String) : HomeConfigStatus
    data object Ready : HomeConfigStatus
}

sealed interface HomeShelfState {
    data object Loading : HomeShelfState
    data object Empty : HomeShelfState
    data class Error(val message: String) : HomeShelfState
    data class Content(val items: List<HomeCardItem>) : HomeShelfState
}

data class HomeUiState(
    val configStatus: HomeConfigStatus = HomeConfigStatus.Loading,
    val sourceKey: String = "",
    val sourceName: String = "",
    val tabs: List<CategoryTabModel> = emptyList(),
    val categoryLoadError: String? = null,
    val recommendMode: HomeRecommendMode = HomeRecommendMode.DoubanHot,
    val shelfState: HomeShelfState = HomeShelfState.Loading,
    val focusedIndex: Int = 0,
    val heroCollapsed: Boolean = false,
) {
    val focusedItem: HomeCardItem?
        get() {
            val content = shelfState as? HomeShelfState.Content ?: return null
            if (content.items.isEmpty()) return null
            return content.items[focusedIndex.coerceIn(0, content.items.lastIndex)]
        }
}

class HomeStateMachine(
    initialMode: HomeRecommendMode = HomeRecommendMode.DoubanHot,
    private val shelfColumns: Int = TvTokens.Layout.HomeShelfColumns,
) {
    private var generation: Long = 0L

    var state: HomeUiState = HomeUiState(recommendMode = initialMode)
        private set

    fun currentGeneration(): Long = generation

    fun onRetryConfig(): Long {
        generation++
        state = state.copy(
            configStatus = HomeConfigStatus.Loading,
            sourceKey = "",
            sourceName = "",
            tabs = emptyList(),
            shelfState = HomeShelfState.Loading,
            focusedIndex = 0,
            heroCollapsed = false,
        )
        return generation
    }

    fun onConfigEmpty() {
        generation++
        state = state.copy(
            configStatus = HomeConfigStatus.EmptyConfig,
            sourceKey = "",
            sourceName = "",
            tabs = emptyList(),
            shelfState = HomeShelfState.Empty,
            focusedIndex = 0,
            heroCollapsed = false,
        )
    }

    fun onConfigFailed(message: String) {
        generation++
        state = state.copy(
            configStatus = HomeConfigStatus.Error(message.ifBlank { "拉取配置失败" }),
            shelfState = HomeShelfState.Error(message.ifBlank { "拉取配置失败" }),
        )
    }

    fun onConfigReady(
        sourceKey: String,
        sourceName: String,
        tabs: List<CategoryTabModel>,
    ): Long {
        generation++
        state = state.copy(
            configStatus = HomeConfigStatus.Ready,
            sourceKey = sourceKey,
            sourceName = sourceName,
            tabs = tabs,
            categoryLoadError = null,
            shelfState = HomeShelfState.Loading,
            focusedIndex = 0,
            heroCollapsed = false,
        )
        return generation
    }

    fun onTabsLoaded(tabs: List<CategoryTabModel>, error: String? = null) {
        state = state.copy(tabs = tabs, categoryLoadError = error)
    }

    fun selectRecommendMode(mode: HomeRecommendMode): Long {
        generation++
        state = state.copy(
            recommendMode = mode,
            shelfState = HomeShelfState.Loading,
            focusedIndex = 0,
            heroCollapsed = false,
        )
        return generation
    }

    fun cycleRecommendMode(): Long = selectRecommendMode(state.recommendMode.next())

    fun startShelfReload(): Long {
        generation++
        state = state.copy(
            shelfState = HomeShelfState.Loading,
        )
        return generation
    }

    fun onShelfLoaded(requestGeneration: Long, items: List<HomeCardItem>): Boolean {
        if (requestGeneration != generation) return false
        val clampedFocus = if (items.isEmpty()) 0 else state.focusedIndex.coerceIn(0, items.lastIndex)
        state = state.copy(
            shelfState = if (items.isEmpty()) HomeShelfState.Empty else HomeShelfState.Content(items),
            focusedIndex = clampedFocus,
            heroCollapsed = clampedFocus >= shelfColumns,
        )
        return true
    }

    fun onShelfFailed(requestGeneration: Long, message: String): Boolean {
        if (requestGeneration != generation) return false
        state = state.copy(
            shelfState = HomeShelfState.Error(message.ifBlank { "加载推荐片单失败" }),
        )
        return true
    }

    fun onCardFocused(index: Int) {
        val items = (state.shelfState as? HomeShelfState.Content)?.items ?: return
        if (items.isEmpty()) return
        val clamped = index.coerceIn(0, items.lastIndex)
        state = state.copy(
            focusedIndex = clamped,
            heroCollapsed = clamped >= shelfColumns,
        )
    }

    fun onCardConfirmed(item: HomeCardItem): DetailMetadata {
        val hasSiteIdentity = !item.isDoubanItem && !item.sourceKey.isNullOrBlank() && !item.vodId.isNullOrBlank()
        return DetailMetadata(
            sourceKey = if (hasSiteIdentity) item.sourceKey.orEmpty() else "",
            vodId = if (hasSiteIdentity) item.vodId.orEmpty() else item.stableKey,
            sourceName = item.sourceName.orEmpty(),
            title = item.title,
            posterUrl = item.posterUrl,
            year = item.year,
            remarks = item.remarks,
            type = item.vodClass,
            synopsis = item.synopsis,
            director = item.director,
            actor = item.actor,
        )
    }
}
