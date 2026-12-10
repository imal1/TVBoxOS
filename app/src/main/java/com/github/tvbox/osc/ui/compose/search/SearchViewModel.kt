package com.github.tvbox.osc.ui.compose.search

import android.app.Activity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.ui.compose.data.ApiConfigLoadOutcome
import com.github.tvbox.osc.ui.compose.data.TvRepository
import com.github.tvbox.osc.ui.compose.data.TvWave2Repository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * NavBackStackEntry-scoped ViewModel for SearchScreen.
 * Survives navigation to Detail and back; cancels in-flight suggest & cross-source OkHttp calls
 * on query change or clear; waits for shared ApiConfig readiness on cold-start remote search.
 */
class SearchViewModel : ViewModel() {

    val stateMachine = SearchStateMachine(initialViewMode = TvWave2Repository.readSearchViewMode())
    var uiState by mutableStateOf(stateMachine.state)
        private set

    var lanAddress by mutableStateOf("")
        private set
    var lanAvailable by mutableStateOf(false)
        private set

    var initialFocusApplied: Boolean = false
    var pendingFocusFirstResult: Boolean by mutableStateOf(false)

    private var hasBootstrapped: Boolean = false
    private var lastAppliedInitialQuery: String? = null
    private var suggestJob: Job? = null
    private var searchJob: Job? = null

    private fun syncState() {
        uiState = stateMachine.state
    }

    fun ensureBootstrapped(activity: Activity?, initialQuery: String?) {
        if (!hasBootstrapped) {
            hasBootstrapped = true
            refreshLanAddress()
            loadHotWords()
        }
        val cleanInitial = initialQuery?.trim().orEmpty()
        if (cleanInitial.isNotEmpty() && cleanInitial != lastAppliedInitialQuery) {
            lastAppliedInitialQuery = cleanInitial
            submitSearch(activity = activity, rawKeyword = cleanInitial, focusFirstResult = true)
        }
    }

    fun syncPreferencesOnResume() {
        val storedMode = TvWave2Repository.readSearchViewMode()
        if (storedMode != stateMachine.state.viewMode) {
            stateMachine.setViewMode(storedMode)
            syncState()
        }
        refreshLanAddress()
    }

    fun refreshLanAddress() {
        val (addr, ok) = TvWave2Repository.getLanServerStatus()
        lanAddress = addr
        lanAvailable = ok
    }

    private fun loadHotWords() {
        viewModelScope.launch {
            val words = TvWave2Repository.fetchSearchHotWords()
            stateMachine.onHotWordsLoaded(words)
            syncState()
        }
    }

    fun appendChar(ch: String) {
        pendingFocusFirstResult = false
        val gen = stateMachine.appendChar(ch)
        syncState()
        fetchSuggestions(gen, stateMachine.state.inputText)
    }

    fun backspace() {
        pendingFocusFirstResult = false
        val gen = stateMachine.backspace()
        syncState()
        val text = stateMachine.state.inputText
        if (text.isBlank()) {
            suggestJob?.cancel()
        } else {
            fetchSuggestions(gen, text)
        }
    }

    fun clearInput() {
        pendingFocusFirstResult = false
        searchJob?.cancel()
        searchJob = null
        suggestJob?.cancel()
        suggestJob = null
        stateMachine.clearInput()
        syncState()
    }

    fun toggleViewMode() {
        val next = stateMachine.toggleViewMode()
        TvWave2Repository.saveSearchViewMode(next)
        syncState()
    }

    fun submitSearch(
        activity: Activity?,
        rawKeyword: String = stateMachine.state.inputText,
        focusFirstResult: Boolean = false,
    ) {
        val keyword = rawKeyword.trim()
        if (keyword.isEmpty()) return

        searchJob?.cancel()
        suggestJob?.cancel()
        pendingFocusFirstResult = focusFirstResult

        val generation = stateMachine.markWaitingForConfig(keyword)
        syncState()
        searchJob = viewModelScope.launch {
            // Wait for shared ApiConfig load if app cold-started directly into remote search
            if (TvWave2Repository.getSearchableSources().isEmpty()) {
                val config = try {
                    TvRepository.ensureConfigReady(activity)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (e: Exception) {
                    ApiConfigLoadOutcome.Error(e.message.orEmpty().ifBlank { "拉取配置失败" })
                }
                ensureActive()
                if (config is ApiConfigLoadOutcome.Error) {
                    stateMachine.onConfigFailed(generation, config.message)
                    syncState()
                    return@launch
                }
                if (config == ApiConfigLoadOutcome.EmptyConfig) {
                    stateMachine.startSearch(keyword, emptyList(), generation)
                    syncState()
                    return@launch
                }
            }

            val sources = TvWave2Repository.getSearchableSources()
            val sourceKeys = sources.map { it.key }
            val gen = stateMachine.startSearch(keyword, sourceKeys, generation) ?: return@launch
            syncState()
            if (sourceKeys.isEmpty()) return@launch

            for (sk in sourceKeys) {
                launch {
                    val res = TvWave2Repository.fetchSearchFromSource(sk, keyword)
                    ensureActive()
                    res.onSuccess { hits ->
                        stateMachine.onSourceResult(gen, sk, hits)
                    }.onFailure {
                        stateMachine.onSourceFailed(gen, sk)
                    }
                    syncState()
                }
            }
        }
    }

    fun handleRemoteSearchKeyword(activity: Activity?, keyword: String) {
        val clean = keyword.trim()
        if (clean.isEmpty()) return
        if (clean == stateMachine.state.activeQuery &&
            (stateMachine.state.pendingSourceCount > 0 || stateMachine.state.resultState == SearchResultState.Loading)
        ) {
            return
        }
        submitSearch(activity = activity, rawKeyword = clean, focusFirstResult = true)
    }

    private fun fetchSuggestions(gen: Long, query: String) {
        suggestJob?.cancel()
        val clean = query.trim()
        if (clean.isEmpty()) return
        suggestJob = viewModelScope.launch {
            runCatching { TvWave2Repository.fetchSearchSuggestions(clean) }
                .onSuccess { words ->
                    stateMachine.onSuggestionsLoaded(gen, query, words)
                }
                .onFailure {
                    stateMachine.onSuggestionsFailed(gen, query)
                }
            syncState()
        }
    }

    override fun onCleared() {
        suggestJob?.cancel()
        searchJob?.cancel()
        super.onCleared()
    }
}
