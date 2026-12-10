package com.github.tvbox.osc.ui.compose.home

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.ui.compose.data.ApiConfigLoadOutcome
import com.github.tvbox.osc.ui.compose.data.TvRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * NavBackStackEntry-scoped ViewModel for HomeScreen.
 * Survives navigation to Category/Detail/Settings and back so Home never gets stuck in Loading,
 * and enforces strict request-generation ownership for config, category tabs, and shelf loads.
 */
class HomeViewModel : ViewModel() {

    val stateMachine = HomeStateMachine(initialMode = TvRepository.readHomeRecommendMode())
    var uiState by mutableStateOf(stateMachine.state)
        private set

    var hasBootstrapped: Boolean = false
        private set
    var initialCardFocusApplied: Boolean = false

    private var lastConfigReloadSignal: Int = 0
    private var configRequestGen: Long = 0L
    private var cachedSiteRecCards: List<HomeCardItem> = emptyList()
    private var bootstrapJob: Job? = null
    private var shelfJob: Job? = null

    private fun syncState() {
        uiState = stateMachine.state
    }

    fun ensureLoaded(activity: Activity, useCache: Boolean, configReloadSignal: Int) {
        if (!hasBootstrapped || configReloadSignal != lastConfigReloadSignal) {
            hasBootstrapped = true
            lastConfigReloadSignal = configReloadSignal
            bootstrap(activity = activity, useCache = useCache)
        }
    }

    fun reload(activity: Activity, useCache: Boolean) {
        hasBootstrapped = true
        bootstrap(activity = activity, useCache = useCache)
    }

    fun bootstrap(activity: Activity, useCache: Boolean) {
        bootstrapJob?.cancel()
        shelfJob?.cancel()
        val reqGen = ++configRequestGen
        cachedSiteRecCards = emptyList()
        stateMachine.onRetryConfig()
        syncState()

        bootstrapJob = viewModelScope.launch {
            val outcome = TvRepository.loadApiConfig(activity, useCache = useCache)
            if (reqGen != configRequestGen) return@launch
            when (outcome) {
                ApiConfigLoadOutcome.EmptyConfig -> {
                    stateMachine.onConfigEmpty()
                    syncState()
                }

                is ApiConfigLoadOutcome.Error -> {
                    stateMachine.onConfigFailed(outcome.message)
                    syncState()
                }

                is ApiConfigLoadOutcome.Success -> {
                    val mode = TvRepository.readHomeRecommendMode()
                    val includeSiteRec = mode == HomeRecommendMode.SiteRecommend
                    val sortResult = TvRepository.fetchSortAndSiteRec(
                        sourceKey = outcome.homeSourceKey,
                        includeSiteRecommend = includeSiteRec,
                    )
                    if (reqGen != configRequestGen) return@launch

                    val tabs = sortResult.getOrNull()?.first.orEmpty()
                    val recCards = sortResult.getOrNull()?.second.orEmpty()
                    cachedSiteRecCards = recCards

                    val shelfGen = stateMachine.onConfigReady(
                        sourceKey = outcome.homeSourceKey,
                        sourceName = outcome.homeSourceName,
                        tabs = tabs,
                    )
                    if (stateMachine.state.recommendMode != mode) {
                        val modeGen = stateMachine.selectRecommendMode(mode)
                        syncState()
                        if (mode == HomeRecommendMode.SiteRecommend) {
                            if (sortResult.isSuccess) {
                                stateMachine.onShelfLoaded(modeGen, recCards)
                            } else {
                                stateMachine.onShelfFailed(modeGen, sortResult.exceptionOrNull()?.message ?: "站点请求失败")
                            }
                            syncState()
                        } else {
                            loadShelfInternal(reqGen, modeGen, outcome.homeSourceKey)
                        }
                    } else {
                        syncState()
                        if (mode == HomeRecommendMode.SiteRecommend) {
                            if (sortResult.isSuccess) {
                                stateMachine.onShelfLoaded(shelfGen, recCards)
                            } else {
                                stateMachine.onShelfFailed(shelfGen, sortResult.exceptionOrNull()?.message ?: "站点请求失败")
                            }
                            syncState()
                        } else {
                            loadShelfInternal(reqGen, shelfGen, outcome.homeSourceKey)
                        }
                    }
                }
            }
        }
    }

    fun cycleRecommendMode() {
        selectRecommendMode(stateMachine.state.recommendMode.next())
    }

    fun selectRecommendMode(mode: HomeRecommendMode) {
        TvRepository.saveHomeRecommendMode(mode)
        val shelfGen = stateMachine.selectRecommendMode(mode)
        syncState()
        if (stateMachine.state.configStatus == HomeConfigStatus.Ready) {
            loadShelfInternal(
                reqGen = configRequestGen,
                shelfGen = shelfGen,
                sourceKey = stateMachine.state.sourceKey,
            )
        }
    }

    fun syncOnResume() {
        if (stateMachine.state.configStatus != HomeConfigStatus.Ready) return
        val latestMode = TvRepository.readHomeRecommendMode()
        if (latestMode != stateMachine.state.recommendMode) {
            val shelfGen = stateMachine.selectRecommendMode(latestMode)
            syncState()
            loadShelfInternal(
                reqGen = configRequestGen,
                shelfGen = shelfGen,
                sourceKey = stateMachine.state.sourceKey,
            )
        } else if (latestMode == HomeRecommendMode.WatchHistory) {
            val shelfGen = stateMachine.startShelfReload()
            syncState()
            loadShelfInternal(
                reqGen = configRequestGen,
                shelfGen = shelfGen,
                sourceKey = stateMachine.state.sourceKey,
            )
        }
    }

    fun retryShelf() {
        val shelfGen = stateMachine.startShelfReload()
        syncState()
        loadShelfInternal(
            reqGen = configRequestGen,
            shelfGen = shelfGen,
            sourceKey = stateMachine.state.sourceKey,
        )
    }

    fun onCardFocused(index: Int) {
        stateMachine.onCardFocused(index)
        syncState()
    }

    private fun loadShelfInternal(reqGen: Long, shelfGen: Long, sourceKey: String) {
        shelfJob?.cancel()
        val activeMode = stateMachine.state.recommendMode
        shelfJob = viewModelScope.launch {
            if (reqGen != configRequestGen) return@launch
            when (activeMode) {
                HomeRecommendMode.DoubanHot -> {
                    val res = TvRepository.fetchDoubanHot()
                    if (reqGen != configRequestGen) return@launch
                    res.onSuccess { cards ->
                        stateMachine.onShelfLoaded(shelfGen, cards)
                    }.onFailure { err ->
                        stateMachine.onShelfFailed(shelfGen, err.message ?: "豆瓣热播加载失败")
                    }
                    syncState()
                }

                HomeRecommendMode.SiteRecommend -> {
                    if (cachedSiteRecCards.isNotEmpty() && sourceKey == stateMachine.state.sourceKey) {
                        stateMachine.onShelfLoaded(shelfGen, cachedSiteRecCards)
                        syncState()
                    } else if (sourceKey.isNotBlank()) {
                        val res = TvRepository.fetchSortAndSiteRec(sourceKey, includeSiteRecommend = true)
                        if (reqGen != configRequestGen) return@launch
                        res.onSuccess { (_, cards) ->
                            cachedSiteRecCards = cards
                            stateMachine.onShelfLoaded(shelfGen, cards)
                        }.onFailure { err ->
                            stateMachine.onShelfFailed(shelfGen, err.message ?: "站点推荐加载失败")
                        }
                        syncState()
                    } else {
                        stateMachine.onShelfLoaded(shelfGen, emptyList())
                        syncState()
                    }
                }

                HomeRecommendMode.WatchHistory -> {
                    val res = TvRepository.fetchRecentHistory(limit = 10)
                    if (reqGen != configRequestGen) return@launch
                    res.onSuccess { cards ->
                        stateMachine.onShelfLoaded(shelfGen, cards)
                    }.onFailure { err ->
                        stateMachine.onShelfFailed(shelfGen, err.message ?: "观看历史读取失败")
                    }
                    syncState()
                }
            }
        }
    }
}
