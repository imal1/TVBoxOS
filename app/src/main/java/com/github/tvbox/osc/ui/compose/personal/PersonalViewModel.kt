package com.github.tvbox.osc.ui.compose.personal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.ui.compose.data.TvWave2Repository
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * NavBackStackEntry-scoped ViewModel for PersonalScreen (History / Collect / LAN Push).
 * Uses generation-isolated, cancellable refreshes and commit-after-DB-success deletes so stale
 * snapshots never resurrect deleted items and deletes never trigger Loading teardown.
 */
class PersonalViewModel(initialTab: PersonalTab) : ViewModel() {

    val stateMachine = PersonalStateMachine(initialTab = initialTab)
    var uiState by mutableStateOf(stateMachine.state)
        private set

    var initialFocusApplied: Boolean = false
    private var hasInitialized: Boolean = false
    private var refreshJob: Job? = null

    private fun syncState() {
        uiState = stateMachine.state
    }

    fun ensureLoaded() {
        if (hasInitialized) return
        hasInitialized = true
        refreshAll(showLoading = true)
    }

    fun refreshAll(showLoading: Boolean = false) {
        refreshJob?.cancel()
        val gen = stateMachine.beginRefresh(showLoading = showLoading)
        syncState()
        refreshJob = viewModelScope.launch {
            val historyRes = TvWave2Repository.fetchAllHistoryRecords()
            val collectRes = TvWave2Repository.fetchAllCollectRecords()
            val (addr, ok) = TvWave2Repository.getLanServerStatus()
            stateMachine.onDataLoaded(
                history = historyRes.getOrDefault(emptyList()),
                collect = collectRes.getOrDefault(emptyList()),
                serverAddress = addr,
                serverAvailable = ok,
                generation = gen,
                historyError = historyRes.exceptionOrNull()?.let { it.message ?: "读取观看历史失败" },
                collectError = collectRes.exceptionOrNull()?.let { it.message ?: "读取收藏列表失败" },
            )
            syncState()
        }
    }

    fun selectTab(tab: PersonalTab) {
        stateMachine.selectTab(tab)
        syncState()
        if (tab == PersonalTab.Push) {
            refreshLanServerStatus()
        }
    }

    fun toggleDeleteMode() {
        stateMachine.toggleDeleteMode()
        syncState()
    }

    fun exitDeleteMode() {
        stateMachine.exitDeleteMode()
        syncState()
    }

    fun refreshLanServerStatus() {
        val (addr, ok) = TvWave2Repository.getLanServerStatus()
        stateMachine.onServerStatusUpdated(addr, ok)
        syncState()
    }

    fun retryStartLanServer() {
        viewModelScope.launch {
            val (addr, ok) = TvWave2Repository.ensureLanServerRunning()
            stateMachine.onServerStatusUpdated(addr, ok)
            stateMachine.onPushFeedback(if (ok) "局域网服务已就绪：$addr" else "局域网服务启动失败，请检查网络连接")
            syncState()
        }
    }

    fun onHistoryClicked(
        index: Int,
        fallbackFocusKey: String,
        onOpenDetail: (sourceKey: String, vodId: String) -> Unit,
        onDeletedFocusNext: (nextFocusKey: String) -> Unit,
    ) {
        when (val effect = stateMachine.planHistoryClick(index, fallbackFocusKey)) {
            is PersonalOpenEffect.OpenDetail -> {
                onOpenDetail(effect.sourceKey, effect.vodId)
            }

            is PersonalOpenEffect.DeleteHistory -> {
                refreshJob?.cancel()
                stateMachine.markDeleting(effect.item.stableKey)
                syncState()
                viewModelScope.launch {
                    val res = TvWave2Repository.deleteHistoryRecord(effect.item.sourceKey, effect.item.vodId)
                    res.onSuccess {
                        val nextKey = stateMachine.commitHistoryDeleted(effect.item.stableKey, fallbackFocusKey)
                        syncState()
                        nextKey?.let(onDeletedFocusNext)
                    }.onFailure { err ->
                        stateMachine.onDeleteFailed("删除历史失败：${err.message ?: "数据库写入异常"}")
                        syncState()
                    }
                }
            }

            else -> Unit
        }
    }

    fun onCollectClicked(
        index: Int,
        fallbackFocusKey: String,
        onOpenDetail: (sourceKey: String, vodId: String) -> Unit,
        onOpenSearch: (keyword: String) -> Unit,
        onDeletedFocusNext: (nextFocusKey: String) -> Unit,
    ) {
        when (val effect = stateMachine.planCollectClick(index, fallbackFocusKey)) {
            is PersonalOpenEffect.OpenDetail -> {
                onOpenDetail(effect.sourceKey, effect.vodId)
            }

            is PersonalOpenEffect.OpenSearch -> {
                onOpenSearch(effect.keyword)
            }

            is PersonalOpenEffect.DeleteCollect -> {
                refreshJob?.cancel()
                stateMachine.markDeleting(effect.item.stableKey)
                syncState()
                viewModelScope.launch {
                    val res = TvWave2Repository.deleteCollectRecord(
                        collectDbId = effect.item.collectDbId,
                        sourceKey = effect.item.sourceKey,
                        vodId = effect.item.vodId,
                    )
                    res.onSuccess {
                        val nextKey = stateMachine.commitCollectDeleted(effect.item.stableKey, fallbackFocusKey)
                        syncState()
                        nextKey?.let(onDeletedFocusNext)
                    }.onFailure { err ->
                        stateMachine.onDeleteFailed("取消收藏失败：${err.message ?: "数据库写入异常"}")
                        syncState()
                    }
                }
            }

            else -> Unit
        }
    }

    fun setPushFeedback(message: String?) {
        stateMachine.onPushFeedback(message)
        syncState()
    }

    override fun onCleared() {
        refreshJob?.cancel()
        super.onCleared()
    }

    class Factory(private val initialTab: PersonalTab) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PersonalViewModel(initialTab) as T
        }
    }
}
