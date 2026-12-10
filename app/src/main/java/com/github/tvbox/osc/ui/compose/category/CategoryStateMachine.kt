package com.github.tvbox.osc.ui.compose.category

import com.github.tvbox.osc.ui.compose.data.CategoryFilterDimension
import com.github.tvbox.osc.ui.compose.home.HomeCardItem

data class CategoryPageRequest(
    val generation: Long,
    val sourceKey: String,
    val typeId: String,
    val page: Int,
    val filterSelect: Map<String, String>,
)

object CategoryRequestSpec {
    fun buildQueryParams(
        sourceType: Int,
        typeId: String,
        page: Int,
        filterSelect: Map<String, String>,
    ): LinkedHashMap<String, String> {
        val params = LinkedHashMap<String, String>()
        params["ac"] = if (sourceType == 0) "videolist" else "detail"
        params["t"] = typeId
        params["pg"] = page.toString()
        for ((key, value) in filterSelect) {
            if (key.isNotBlank() && value.isNotBlank()) {
                params[key] = value
            }
        }
        return params
    }
}

sealed interface CategoryLoadState {
    data object Loading : CategoryLoadState
    data object Content : CategoryLoadState
    data object Empty : CategoryLoadState
    data class Error(val message: String) : CategoryLoadState
}

sealed interface CategoryAppendState {
    data object Idle : CategoryAppendState
    data object Loading : CategoryAppendState
    data class Error(val message: String) : CategoryAppendState
    data object End : CategoryAppendState
}

data class CategoryUiState(
    val sourceKey: String,
    val sourceName: String,
    val typeId: String,
    val typeName: String,
    val filters: List<CategoryFilterDimension>,
    val selectedFilters: Map<String, String> = emptyMap(),
    val items: List<HomeCardItem> = emptyList(),
    val page: Int = 0,
    val pageCount: Int = 1,
    val loadState: CategoryLoadState = CategoryLoadState.Loading,
    val appendState: CategoryAppendState = CategoryAppendState.Idle,
) {
    val hasFilters: Boolean
        get() = filters.isNotEmpty()

    val hasMore: Boolean
        get() = page > 0 && page < pageCount && appendState != CategoryAppendState.End

    fun activeFilterTags(): List<Pair<String, String>> {
        val tags = ArrayList<Pair<String, String>>()
        for (dim in filters) {
            val selectedVal = selectedFilters[dim.key] ?: continue
            if (selectedVal.isBlank()) continue
            val display = dim.options.firstOrNull { it.machineValue == selectedVal }?.displayName ?: selectedVal
            tags.add(dim.name to display)
        }
        return tags
    }
}

class CategoryStateMachine(
    private val sourceKey: String,
    private val sourceName: String,
    private val typeId: String,
    private val typeName: String,
    private val filters: List<CategoryFilterDimension>,
) {
    private var generation: Long = 0L
    private var inFlightAppendPage: Int? = null

    var state: CategoryUiState = CategoryUiState(
        sourceKey = sourceKey,
        sourceName = sourceName,
        typeId = typeId,
        typeName = typeName,
        filters = filters,
    )
        private set

    fun loadInitialPage(): CategoryPageRequest {
        generation++
        inFlightAppendPage = null
        state = state.copy(
            items = emptyList(),
            page = 0,
            pageCount = 1,
            loadState = CategoryLoadState.Loading,
            appendState = CategoryAppendState.Idle,
        )
        return CategoryPageRequest(
            generation = generation,
            sourceKey = sourceKey,
            typeId = typeId,
            page = 1,
            filterSelect = state.selectedFilters,
        )
    }

    fun applyFilters(newFilterSelect: Map<String, String>): CategoryPageRequest {
        val cleaned = LinkedHashMap<String, String>()
        for ((k, v) in newFilterSelect) {
            if (k.isNotBlank() && v.isNotBlank()) {
                cleaned[k] = v
            }
        }
        generation++
        inFlightAppendPage = null
        state = state.copy(
            selectedFilters = cleaned,
            items = emptyList(),
            page = 0,
            pageCount = 1,
            loadState = CategoryLoadState.Loading,
            appendState = CategoryAppendState.Idle,
        )
        return CategoryPageRequest(
            generation = generation,
            sourceKey = sourceKey,
            typeId = typeId,
            page = 1,
            filterSelect = cleaned,
        )
    }

    fun resetFilters(): CategoryPageRequest = applyFilters(emptyMap())

    fun requestNextPage(): CategoryPageRequest? {
        if (state.loadState != CategoryLoadState.Content) return null
        if (state.appendState == CategoryAppendState.Loading || state.appendState == CategoryAppendState.End) {
            return null
        }
        val nextPage = state.page + 1
        if (nextPage > state.pageCount) {
            state = state.copy(appendState = CategoryAppendState.End)
            return null
        }
        inFlightAppendPage = nextPage
        state = state.copy(appendState = CategoryAppendState.Loading)
        return CategoryPageRequest(
            generation = generation,
            sourceKey = sourceKey,
            typeId = typeId,
            page = nextPage,
            filterSelect = state.selectedFilters,
        )
    }

    fun retryAppendPage(): CategoryPageRequest? {
        if (state.appendState !is CategoryAppendState.Error) return null
        val nextPage = state.page + 1
        if (nextPage > state.pageCount) {
            state = state.copy(appendState = CategoryAppendState.End)
            return null
        }
        inFlightAppendPage = nextPage
        state = state.copy(appendState = CategoryAppendState.Loading)
        return CategoryPageRequest(
            generation = generation,
            sourceKey = sourceKey,
            typeId = typeId,
            page = nextPage,
            filterSelect = state.selectedFilters,
        )
    }

    fun onPageLoaded(
        request: CategoryPageRequest,
        items: List<HomeCardItem>,
        pageCount: Int,
    ): Boolean {
        if (request.generation != generation) return false
        if (request.sourceKey != sourceKey || request.typeId != typeId) return false
        if (request.page > 1 && inFlightAppendPage != request.page) return false

        inFlightAppendPage = null
        val safePageCount = maxOf(pageCount, request.page, 1)

        val validItems = items
            .filter { !it.sourceKey.isNullOrBlank() && !it.vodId.isNullOrBlank() }
            .distinctBy { it.stableKey }

        if (request.page == 1) {
            if (validItems.isEmpty()) {
                state = state.copy(
                    items = emptyList(),
                    page = 1,
                    pageCount = 1,
                    loadState = CategoryLoadState.Empty,
                    appendState = CategoryAppendState.End,
                )
            } else {
                val appendStatus = if (request.page >= safePageCount) {
                    CategoryAppendState.End
                } else {
                    CategoryAppendState.Idle
                }
                state = state.copy(
                    items = validItems,
                    page = 1,
                    pageCount = safePageCount,
                    loadState = CategoryLoadState.Content,
                    appendState = appendStatus,
                )
            }
            return true
        }

        // Appending page > 1: deduplicate both within the incoming page and against existing items
        val existingKeys = state.items.mapTo(HashSet()) { it.stableKey }
        val newItems = validItems.filter { it.stableKey !in existingKeys }
        val merged = state.items + newItems
        val reachedEnd = validItems.isEmpty() || request.page >= safePageCount
        state = state.copy(
            items = merged,
            page = request.page,
            pageCount = safePageCount,
            loadState = CategoryLoadState.Content,
            appendState = if (reachedEnd) CategoryAppendState.End else CategoryAppendState.Idle,
        )
        return true
    }

    fun onPageFailed(request: CategoryPageRequest, message: String): Boolean {
        if (request.generation != generation) return false
        if (request.sourceKey != sourceKey || request.typeId != typeId) return false
        val safeMsg = message.ifBlank { "加载分类列表失败" }
        inFlightAppendPage = null
        if (request.page == 1) {
            state = state.copy(
                items = emptyList(),
                loadState = CategoryLoadState.Error(safeMsg),
                appendState = CategoryAppendState.Idle,
            )
        } else {
            // Preserve existing cards and scroll position on append failure
            state = state.copy(
                appendState = CategoryAppendState.Error(safeMsg),
            )
        }
        return true
    }
}
