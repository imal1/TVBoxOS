package com.github.tvbox.osc.ui.compose.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.compose.data.FetchedDetailBundle
import com.github.tvbox.osc.ui.compose.data.TvRepository
import com.github.tvbox.osc.ui.compose.player.VodEpisodeSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONObject

internal enum class DetailStorageError(val message: String) {
    Play("播放前保存历史失败"),
    Collection("更新收藏失败"),
    History("保存观看历史失败"),
    RefreshLocal("读取收藏与观看历史失败"),
}

data class ActivePlaySession(
    val sourceKey: String,
    val vodId: String,
    val playFlag: String,
)

/**
 * NavBackStackEntry-scoped ViewModel for DetailScreen.
 * Ensures generation-atomic publication of rawVideo + metadata, cancels word-split & quick-search
 * jobs (and underlying OkHttp calls) on target switch or modal close, binds PlayActivity EventBus
 * sync strictly to the active playback session, and serializes play/collect triggers.
 */
class DetailViewModel internal constructor(
    initialSourceKey: String,
    initialVodId: String,
    private val scopeOverride: CoroutineScope? = null,
    private val fetchDetail: suspend (String, String) -> Result<FetchedDetailBundle?> = TvRepository::fetchDetail,
    private val writeCollection: suspend (String, String, Movie.Video?) -> Boolean = TvRepository::toggleCollect,
    private val writeHistory: suspend (Movie.Video, List<DetailLineItem>, DetailPlayLaunch) -> VodInfo = TvRepository::persistHistoryAndBuildVodInfo,
    private val readLocalState: suspend (String, String) -> Pair<DetailHistorySnapshot?, Boolean> = TvRepository::readDetailLocalState,
) : ViewModel() {
    private val detailScope get() = scopeOverride ?: viewModelScope
    internal var storageError by mutableStateOf<DetailStorageError?>(null)
        private set

    internal fun retryStorageAction(onReady: (VodInfo, String) -> Unit) {
        when (storageError) {
            DetailStorageError.Play -> launchSelectedPlay(onReady)
            DetailStorageError.Collection -> toggleCollect()
            DetailStorageError.History -> persistCurrentHistoryAsync()
            DetailStorageError.RefreshLocal -> refreshLocalStateOnResume()
            null -> Unit
        }
    }

    val stateMachine = DetailStateMachine(initialSourceKey, initialVodId)
    var uiState by mutableStateOf(stateMachine.state)
        private set

    private var rawVideo: Movie.Video? = null
    private var currentDetailGeneration: Long = 0L
    private var activePlaySession: ActivePlaySession? = null
    private var hasInitialized: Boolean = false
    var initialFocusApplied: Boolean = false

    var isQuickSearchModalOpen: Boolean by mutableStateOf(false)
        private set

    private var localRefreshJob: Job? = null
    private var historyRevision = 0L
    private var collectionRevision = 0L
    private var detailLoadJob: Job? = null
    private var quickSearchWordsJob: Job? = null
    private var quickSearchJob: Job? = null
    private var isLaunchingPlay: Boolean = false
    private var isTogglingCollect: Boolean = false

    private fun syncState() {
        uiState = stateMachine.state
    }

    fun ensureLoaded(sourceKey: String, vodId: String, card: DetailMetadata? = null) {
        if (hasInitialized) return
        hasInitialized = true
        loadTarget(sourceKey, vodId, card)
    }

    fun loadTarget(targetSourceKey: String, targetVodId: String, card: DetailMetadata? = null) {
        localRefreshJob?.cancel()
        detailLoadJob?.cancel()
        quickSearchWordsJob?.cancel()
        quickSearchJob?.cancel()
        activePlaySession = null
        storageError = null
        initialFocusApplied = false
        isLaunchingPlay = false
        isTogglingCollect = false

        val gen = stateMachine.startLoad(targetSourceKey, targetVodId)
        currentDetailGeneration = gen
        rawVideo = null
        syncState()

        if (targetSourceKey.isBlank()) {
            if (card != null) stateMachine.showCardMetadata(gen, card)
            else stateMachine.onDetailLoaded(gen, null, null, false)
            syncState()
            return
        }

        detailLoadJob = detailScope.launch {
            val result = fetchDetail(targetSourceKey, targetVodId)
            result.onSuccess { bundle ->
                if (gen != currentDetailGeneration) return@launch
                if (bundle != null) {
                    val accepted = stateMachine.onDetailLoaded(
                        generation = gen,
                        payload = bundle.payload,
                        history = bundle.history,
                        isCollected = bundle.isCollected,
                    )
                    if (accepted) {
                        rawVideo = bundle.rawVideo
                        if (bundle.localStateFailed) {
                            storageError = DetailStorageError.RefreshLocal
                        }
                    }
                } else if (card != null) {
                    stateMachine.showCardMetadata(gen, card)
                } else {
                    stateMachine.onDetailLoaded(gen, null, null, false)
                }
            }.onFailure { err ->
                if (gen != currentDetailGeneration) return@launch
                if (card != null) stateMachine.showCardMetadata(gen, card)
                else stateMachine.onDetailFailed(gen, err.message ?: "获取影片详情失败")
            }
            syncState()
            if (rawVideo == null && card != null) refreshLocalStateOnResume()
        }
    }

    fun selectLine(flag: String) {
        historyRevision++
        stateMachine.selectLine(flag)
        syncState()
    }

    fun selectEpisodeByOriginalIndex(originalIndex: Int) {
        historyRevision++
        stateMachine.selectEpisodeByOriginalIndex(originalIndex)
        syncState()
    }

    fun toggleReverseOrder() {
        historyRevision++
        stateMachine.toggleReverseOrder()
        syncState()
        persistCurrentHistoryAsync()
    }

    fun toggleCollect() {
        if (isTogglingCollect || !uiState.canCollect) return
        val video = rawVideo
        val targetSourceKey = stateMachine.state.sourceKey
        val targetVodId = stateMachine.state.vodId
        val targetGen = currentDetailGeneration
        collectionRevision++
        isTogglingCollect = true

        detailScope.launch {
            try {
                val nowCollected = writeForTarget(targetGen, DetailStorageError.Collection) {
                    writeCollection(targetSourceKey, targetVodId, video)
                } ?: return@launch
                collectionRevision++
                stateMachine.setCollected(nowCollected)
                syncState()
            } finally {
                if (targetGen == currentDetailGeneration) isTogglingCollect = false
            }
        }
    }

    fun launchSelectedPlay(onReady: (vodInfo: VodInfo, sourceKey: String) -> Unit) {
        if (isLaunchingPlay) return
        val video = rawVideo ?: return
        val launch = stateMachine.preparePlayPayload() ?: return
        val lines = stateMachine.state.lines
        val targetGen = currentDetailGeneration
        historyRevision++
        isLaunchingPlay = true

        detailScope.launch {
            try {
                val vodInfo = writeForTarget(targetGen, DetailStorageError.Play) {
                    writeHistory(video, lines, launch)
                } ?: return@launch
                activePlaySession = ActivePlaySession(
                    sourceKey = launch.sourceKey,
                    vodId = launch.vodId,
                    playFlag = launch.playFlag,
                )
                onReady(vodInfo, launch.sourceKey)
            } finally {
                if (targetGen == currentDetailGeneration) isLaunchingPlay = false
            }
        }
    }

    fun onRefreshEventFromPlayer(event: RefreshEvent) {
        if (event.type != RefreshEvent.TYPE_REFRESH || event.obj == null) return
        val session = activePlaySession ?: return
        val current = stateMachine.state
        if (current.sourceKey != session.sourceKey ||
            current.vodId != session.vodId ||
            current.selectedLineFlag != session.playFlag
        ) {
            return
        }
        when (val payload = event.obj) {
            is VodEpisodeSelection -> {
                if (payload.source != session.sourceKey || payload.vodId != session.vodId) return
                val line = current.lines.firstOrNull { it.flag == payload.line } ?: return
                if (payload.index !in line.episodes.indices) return
                historyRevision++
                stateMachine.selectLine(line.flag)
                stateMachine.onPlaybackIndexSyncedFromPlayer(payload.index)
                activePlaySession = session.copy(playFlag = line.flag)
                syncState()
                persistCurrentHistoryAsync()
            }

            is Int -> {
                historyRevision++
                stateMachine.onPlaybackIndexSyncedFromPlayer(payload)
                syncState()
                persistCurrentHistoryAsync()
            }

            is JSONObject -> {
                historyRevision++
                stateMachine.onPlayerCfgUpdated(payload.toString())
                syncState()
                persistCurrentHistoryAsync()
            }
        }
    }

    fun refreshLocalStateOnResume() {
        if (uiState.loadState != DetailLoadState.Content || uiState.sourceKey.isBlank()) return
        val targetSourceKey = stateMachine.state.sourceKey
        val targetVodId = stateMachine.state.vodId
        val targetGen = currentDetailGeneration
        val historyAtStart = historyRevision
        val collectionAtStart = collectionRevision
        localRefreshJob?.cancel()
        localRefreshJob = detailScope.launch {
            val local = writeForTarget(targetGen, DetailStorageError.RefreshLocal) {
                readLocalState(targetSourceKey, targetVodId).also { currentCoroutineContext().ensureActive() }
            } ?: return@launch
            val (history, collected) = local
            if (collectionAtStart == collectionRevision && !isTogglingCollect) {
                stateMachine.setCollected(collected)
            }
            if (rawVideo != null && history != null && historyAtStart == historyRevision) {
                stateMachine.restoreHistory(history)
            }
            syncState()
        }
    }

    fun openQuickSearch(): Boolean {
        val title = stateMachine.state.metadata?.title.orEmpty().trim()
        if (title.isEmpty()) return false
        val targetGen = currentDetailGeneration
        isQuickSearchModalOpen = true

        quickSearchWordsJob?.cancel()
        quickSearchWordsJob = viewModelScope.launch {
            val words = TvRepository.fetchQuickSearchWords(title)
            if (targetGen == currentDetailGeneration && isQuickSearchModalOpen) {
                stateMachine.onQuickSearchWordsLoaded(words)
                syncState()
            }
        }
        triggerQuickSearch(title)
        return true
    }

    fun triggerQuickSearch(word: String) {
        quickSearchJob?.cancel()
        val targetGen = currentDetailGeneration
        val sources = TvRepository.getQuickSearchableSources()
        val sourceKeys = sources.map { it.key }
        val qGen = stateMachine.startQuickSearch(word = word, sourceKeys = sourceKeys)
        syncState()
        if (sourceKeys.isEmpty()) return

        quickSearchJob = viewModelScope.launch {
            for (sk in sourceKeys) {
                launch {
                    val res = TvRepository.fetchQuickSearchFromSource(sk, word)
                    if (targetGen != currentDetailGeneration || !isQuickSearchModalOpen) return@launch
                    res.onSuccess { hits ->
                        stateMachine.onQuickSearchSourceResult(qGen, sk, hits)
                    }.onFailure {
                        stateMachine.onQuickSearchSourceFailed(qGen, sk)
                    }
                    syncState()
                }
            }
        }
    }

    fun dismissQuickSearch() {
        isQuickSearchModalOpen = false
        quickSearchWordsJob?.cancel()
        quickSearchJob?.cancel()
    }

    private fun persistCurrentHistoryAsync() {
        val video = rawVideo ?: return
        val launch = stateMachine.preparePlayPayload() ?: return
        val lines = stateMachine.state.lines
        val targetGen = currentDetailGeneration
        detailScope.launch {
            writeForTarget(targetGen, DetailStorageError.History) { writeHistory(video, lines, launch) }
        }
    }

    private suspend fun <T : Any> writeForTarget(
        generation: Long,
        operation: DetailStorageError,
        write: suspend () -> T,
    ): T? {
        val result = try {
            write()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            if (generation == currentDetailGeneration) storageError = operation
            return null
        }
        if (generation != currentDetailGeneration) return null
        if (storageError == operation) storageError = null
        return result
    }

    class Factory(
        private val initialSourceKey: String,
        private val initialVodId: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DetailViewModel(initialSourceKey, initialVodId) as T
        }
    }
}
