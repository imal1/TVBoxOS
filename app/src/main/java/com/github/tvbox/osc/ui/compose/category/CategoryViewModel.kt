package com.github.tvbox.osc.ui.compose.category

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.ui.compose.data.CategoryFilterDimension
import com.github.tvbox.osc.ui.compose.data.TvRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * NavBackStackEntry-scoped ViewModel for CategoryScreen.
 * Preserves active filters, loaded pages, and item list when navigating to Detail and back.
 */
class CategoryViewModel(
    val sourceKey: String,
    val sourceName: String,
    val typeId: String,
    val typeName: String,
    filters: List<CategoryFilterDimension>,
) : ViewModel() {

    val stateMachine = CategoryStateMachine(
        sourceKey = sourceKey,
        sourceName = sourceName,
        typeId = typeId,
        typeName = typeName,
        filters = filters,
    )

    var uiState by mutableStateOf(stateMachine.state)
        private set

    var hasInitialized: Boolean = false
        private set
    var initialFocusDone: Boolean = false

    private var activePageJob: Job? = null

    private fun syncState() {
        uiState = stateMachine.state
    }

    fun ensureLoaded() {
        if (hasInitialized) return
        hasInitialized = true
        loadInitialPage()
    }

    fun loadInitialPage() {
        activePageJob?.cancel()
        if (sourceKey.isNotBlank()) {
            val req = stateMachine.loadInitialPage()
            syncState()
            executePageRequest(req)
        } else {
            val req = stateMachine.loadInitialPage()
            stateMachine.onPageFailed(req, "未配置有效数据源")
            syncState()
        }
    }

    fun applyFilters(draft: Map<String, String>) {
        activePageJob?.cancel()
        val req = stateMachine.applyFilters(draft)
        syncState()
        executePageRequest(req)
    }

    fun resetFilters() {
        activePageJob?.cancel()
        val req = stateMachine.resetFilters()
        syncState()
        executePageRequest(req)
    }

    fun requestNextPage() {
        val nextReq = stateMachine.requestNextPage() ?: return
        syncState()
        executePageRequest(nextReq)
    }

    fun retryAppendPage() {
        val retryReq = stateMachine.retryAppendPage() ?: return
        syncState()
        executePageRequest(retryReq)
    }

    private fun executePageRequest(req: CategoryPageRequest) {
        activePageJob = viewModelScope.launch {
            val result = TvRepository.fetchCategoryPage(
                sourceKey = req.sourceKey,
                typeId = req.typeId,
                page = req.page,
                filterSelect = req.filterSelect,
            )
            result.onSuccess { parsed ->
                stateMachine.onPageLoaded(req, parsed.cards, parsed.pageCount)
            }.onFailure { err ->
                stateMachine.onPageFailed(req, err.message ?: "加载分类列表失败")
            }
            syncState()
        }
    }

    class Factory(
        private val sourceKey: String,
        private val sourceName: String,
        private val typeId: String,
        private val typeName: String,
        private val filters: List<CategoryFilterDimension>,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return CategoryViewModel(
                sourceKey = sourceKey,
                sourceName = sourceName,
                typeId = typeId,
                typeName = typeName,
                filters = filters,
            ) as T
        }
    }
}
