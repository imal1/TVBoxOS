package com.github.tvbox.osc.ui.compose.search

import com.github.tvbox.osc.ui.compose.focus.FocusItemKey

enum class SearchViewMode(val hawkValue: Int, val label: String) {
    List(0, "文字列表"),
    Grid(1, "缩略图");

    fun toggle(): SearchViewMode = if (this == List) Grid else List

    companion object {
        fun fromHawk(value: Int): SearchViewMode = if (value == 1) Grid else List
    }
}

data class SearchHitItem(
    val sourceKey: String,
    val sourceName: String,
    val vodId: String,
    val title: String,
    val posterUrl: String?,
    val year: String?,
    val remarks: String?,
    val typeName: String?,
) {
    val stableKey: String
        get() = FocusItemKey.forVod(sourceKey, vodId)
}

sealed interface SearchResultState {
    data object Idle : SearchResultState
    data object Loading : SearchResultState
    data object Content : SearchResultState
    data object Empty : SearchResultState
    data class Error(val message: String) : SearchResultState
}

data class SearchUiState(
    val inputText: String = "",
    val activeQuery: String = "",
    val hotWords: List<String> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val suggestionsQuery: String = "",
    val suggestionsLoading: Boolean = false,
    val results: List<SearchHitItem> = emptyList(),
    val resultState: SearchResultState = SearchResultState.Idle,
    val viewMode: SearchViewMode = SearchViewMode.List,
    val pendingSourceCount: Int = 0,
    val failedSourceCount: Int = 0,
    val totalSourceCount: Int = 0,
) {
    val isShowingSuggestions: Boolean
        get() = inputText.isNotBlank()

    val displayedWords: List<String>
        get() = if (inputText.isNotBlank()) {
            if (suggestionsQuery == inputText) suggestions else emptyList()
        } else {
            hotWords
        }
}

/**
 * Pure state machine for Module 4 (Three-Column Search).
 * Guarantees generation isolation on rapid consecutive queries & clear, keyword-bound suggestions
 * without stale bleed-through or hot-word fallback, per-batch & cross-source deduplication by
 * (sourceKey, vodId), and partial-failure convergence.
 */
class SearchStateMachine(initialViewMode: SearchViewMode = SearchViewMode.List) {

    var state: SearchUiState = SearchUiState(viewMode = initialViewMode)
        private set

    private var searchGeneration: Long = 0L
    private var suggestGeneration: Long = 0L
    private val pendingSources = LinkedHashSet<String>()

    fun appendChar(ch: String): Long {
        if (ch.isEmpty()) return suggestGeneration
        val next = state.inputText + ch
        state = state.copy(
            inputText = next,
            suggestions = emptyList(),
            suggestionsQuery = next,
            suggestionsLoading = next.isNotBlank(),
        )
        return ++suggestGeneration
    }

    fun backspace(): Long {
        if (state.inputText.isEmpty()) return suggestGeneration
        val next = state.inputText.dropLast(1)
        state = state.copy(
            inputText = next,
            suggestions = emptyList(),
            suggestionsQuery = next,
            suggestionsLoading = next.isNotBlank(),
        )
        return ++suggestGeneration
    }

    /**
     * One-step clear: invalidates both search & suggestion generations, drops pending sources,
     * clears activeQuery/results/counts, and returns to Idle so neither completed results nor
     * late callbacks can reappear.
     */
    fun clearInput(): Long {
        searchGeneration++
        suggestGeneration++
        pendingSources.clear()
        state = state.copy(
            inputText = "",
            activeQuery = "",
            suggestions = emptyList(),
            suggestionsQuery = "",
            suggestionsLoading = false,
            results = emptyList(),
            resultState = SearchResultState.Idle,
            pendingSourceCount = 0,
            failedSourceCount = 0,
            totalSourceCount = 0,
        )
        return suggestGeneration
    }

    fun setInputText(text: String): Long {
        val next = text.trim()
        state = state.copy(
            inputText = next,
            suggestions = emptyList(),
            suggestionsQuery = next,
            suggestionsLoading = next.isNotBlank(),
        )
        return ++suggestGeneration
    }

    fun onHotWordsLoaded(words: List<String>) {
        val cleaned = words.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        state = state.copy(hotWords = cleaned)
    }

    fun onSuggestionsLoaded(generation: Long, forQuery: String, words: List<String>): Boolean {
        if (generation != suggestGeneration) return false
        if (forQuery != state.inputText) return false
        if (state.inputText.isBlank()) {
            state = state.copy(suggestions = emptyList(), suggestionsQuery = "", suggestionsLoading = false)
            return true
        }
        val cleaned = words.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        state = state.copy(
            suggestions = cleaned,
            suggestionsQuery = forQuery,
            suggestionsLoading = false,
        )
        return true
    }

    fun onSuggestionsFailed(generation: Long, forQuery: String): Boolean {
        if (generation != suggestGeneration || forQuery != state.inputText) return false
        state = state.copy(suggestions = emptyList(), suggestionsLoading = false)
        return true
    }

    fun setViewMode(mode: SearchViewMode) {
        state = state.copy(viewMode = mode)
    }

    fun toggleViewMode(): SearchViewMode {
        val next = state.viewMode.toggle()
        state = state.copy(viewMode = next)
        return next
    }

    fun markWaitingForConfig(rawKeyword: String): Long {
        val keyword = rawKeyword.trim()
        if (keyword.isEmpty()) return searchGeneration
        searchGeneration++
        pendingSources.clear()
        state = state.copy(
            inputText = keyword,
            activeQuery = keyword,
            results = emptyList(),
            resultState = SearchResultState.Loading,
            pendingSourceCount = 0,
            failedSourceCount = 0,
            totalSourceCount = 0,
        )
        return searchGeneration
    }

    fun onConfigFailed(generation: Long, message: String) {
        if (generation == searchGeneration) {
            state = state.copy(resultState = SearchResultState.Error(message), suggestionsLoading = false)
        }
    }

    /**
     * Starts a new cross-source search generation.
     * Returns null if keyword is blank, otherwise returns the new generation token.
     */
    fun startSearch(rawKeyword: String, searchableSourceKeys: List<String>, waitingGeneration: Long? = null): Long? {
        val keyword = rawKeyword.trim()
        if (keyword.isEmpty() || (waitingGeneration != null && waitingGeneration != searchGeneration)) return null

        val uniqueSources = searchableSourceKeys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (waitingGeneration == null) searchGeneration++
        pendingSources.clear()
        pendingSources.addAll(uniqueSources)

        val initialResultState = if (uniqueSources.isEmpty()) {
            SearchResultState.Empty
        } else {
            SearchResultState.Loading
        }

        state = state.copy(
            inputText = keyword,
            activeQuery = keyword,
            suggestionsLoading = false,
            results = emptyList(),
            resultState = initialResultState,
            pendingSourceCount = uniqueSources.size,
            failedSourceCount = 0,
            totalSourceCount = uniqueSources.size,
        )
        return searchGeneration
    }

    fun onSourceResult(
        generation: Long,
        sourceKey: String,
        hits: List<SearchHitItem>,
    ): Boolean {
        if (generation != searchGeneration) return false
        if (!pendingSources.remove(sourceKey)) return false

        val existingKeys = state.results.mapTo(HashSet()) { it.stableKey }
        val validUnique = hits
            .filter { it.sourceKey.isNotBlank() && it.vodId.isNotBlank() }
            .distinctBy { it.stableKey }
            .filter { it.stableKey !in existingKeys }
        val merged = state.results + validUnique

        state = state.copy(
            results = merged,
            pendingSourceCount = pendingSources.size,
            resultState = resolveResultState(merged, pendingSources.size, state.failedSourceCount),
        )
        return true
    }

    fun onSourceFailed(generation: Long, sourceKey: String): Boolean {
        if (generation != searchGeneration) return false
        if (!pendingSources.remove(sourceKey)) return false

        val nextFailed = state.failedSourceCount + 1
        state = state.copy(
            pendingSourceCount = pendingSources.size,
            failedSourceCount = nextFailed,
            resultState = resolveResultState(state.results, pendingSources.size, nextFailed),
        )
        return true
    }

    private fun resolveResultState(
        merged: List<SearchHitItem>,
        pendingCount: Int,
        failedCount: Int,
    ): SearchResultState {
        if (merged.isNotEmpty()) return SearchResultState.Content
        if (pendingCount > 0) return SearchResultState.Loading
        if (state.totalSourceCount > 0 && failedCount >= state.totalSourceCount) {
            return SearchResultState.Error("所有搜索源均请求失败，请检查网络或切换配置后重试")
        }
        return SearchResultState.Empty
    }

    companion object {
        val KEYBOARD_KEYS: List<String> = listOf(
            "A", "B", "C", "D", "E", "F",
            "G", "H", "I", "J", "K", "L",
            "M", "N", "O", "P", "Q", "R",
            "S", "T", "U", "V", "W", "X",
            "Y", "Z", "1", "2", "3", "4",
            "5", "6", "7", "8", "9", "0",
        )
    }
}
