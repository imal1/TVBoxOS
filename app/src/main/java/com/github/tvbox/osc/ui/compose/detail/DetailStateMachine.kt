package com.github.tvbox.osc.ui.compose.detail

import com.github.tvbox.osc.ui.compose.focus.FocusItemKey

data class DetailEpisodeItem(
    val stableKey: String,
    val originalIndex: Int,
    val name: String,
    val url: String,
)

data class DetailLineItem(
    val flag: String,
    val episodes: List<DetailEpisodeItem>,
)

data class DetailPayload(
    val sourceKey: String,
    val sourceName: String,
    val vodId: String,
    val title: String,
    val posterUrl: String?,
    val year: Int,
    val area: String?,
    val lang: String?,
    val type: String?,
    val director: String?,
    val actor: String?,
    val synopsis: String?,
    val remarks: String?,
    val lines: List<DetailLineItem>,
)

data class DetailMetadata(
    val sourceKey: String,
    val sourceName: String,
    val vodId: String,
    val title: String,
    val posterUrl: String? = null,
    val year: String? = null,
    val area: String? = null,
    val lang: String? = null,
    val type: String? = null,
    val director: String? = null,
    val actor: String? = null,
    val synopsis: String? = null,
    val remarks: String? = null,
) : java.io.Serializable

data class DetailHistorySnapshot(
    val playFlag: String?,
    val playIndex: Int,
    val reverseSort: Boolean,
    val playerCfg: String,
)

data class QuickSearchHit(
    val sourceKey: String,
    val sourceName: String,
    val vodId: String,
    val title: String,
    val posterUrl: String?,
    val remarks: String?,
) {
    val stableKey: String
        get() = FocusItemKey.forVod(sourceKey, vodId)
}

data class DetailPlayLaunch(
    val sourceKey: String,
    val vodId: String,
    val playFlag: String,
    val displayPlayIndex: Int,
    val originalPlayIndex: Int,
    val playNote: String,
    val reverseSort: Boolean,
    val playerCfg: String,
)

sealed interface DetailLoadState {
    data object Loading : DetailLoadState
    data object Content : DetailLoadState
    data object Empty : DetailLoadState
    data class Error(val message: String) : DetailLoadState
}

sealed interface DetailQuickSearchState {
    data object Idle : DetailQuickSearchState
    data object Loading : DetailQuickSearchState
    data object Content : DetailQuickSearchState
    data object Empty : DetailQuickSearchState
    data class Error(val message: String) : DetailQuickSearchState
}

data class DetailUiState(
    val sourceKey: String,
    val vodId: String,
    val loadState: DetailLoadState = DetailLoadState.Loading,
    val metadata: DetailMetadata? = null,
    val hasSiteDetail: Boolean = false,
    val lines: List<DetailLineItem> = emptyList(),
    val selectedLineFlag: String? = null,
    val selectedEpisodeOriginalIndex: Int = 0,
    val reverseOrder: Boolean = false,
    val playerCfg: String = "",
    val isCollected: Boolean = false,
    val quickSearchWords: List<String> = emptyList(),
    val activeQuickSearchWord: String = "",
    val quickSearchResults: List<QuickSearchHit> = emptyList(),
    val quickSearchState: DetailQuickSearchState = DetailQuickSearchState.Idle,
) {
    val canCollect: Boolean get() = hasSiteDetail || isCollected

    val selectedLine: DetailLineItem?
        get() = lines.firstOrNull { it.flag == selectedLineFlag } ?: lines.firstOrNull()

    val hasPlayableData: Boolean
        get() = selectedLine?.episodes?.isNotEmpty() == true

    val displayEpisodes: List<DetailEpisodeItem>
        get() {
            val eps = selectedLine?.episodes.orEmpty()
            return if (reverseOrder) eps.asReversed() else eps
        }

    val selectedDisplayIndex: Int
        get() {
            val idx = displayEpisodes.indexOfFirst { it.originalIndex == selectedEpisodeOriginalIndex }
            return if (idx >= 0) idx else 0
        }

    val selectedEpisode: DetailEpisodeItem?
        get() = selectedLine?.episodes?.firstOrNull { it.originalIndex == selectedEpisodeOriginalIndex }
            ?: selectedLine?.episodes?.firstOrNull()
}

class DetailStateMachine(
    initialSourceKey: String,
    initialVodId: String,
) {
    private var loadGeneration: Long = 0L
    private var quickSearchGeneration: Long = 0L
    private val quickSearchPendingSources = LinkedHashSet<String>()
    private var quickSearchFailureCount: Int = 0

    var state: DetailUiState = DetailUiState(
        sourceKey = initialSourceKey,
        vodId = initialVodId,
    )
        private set

    fun startLoad(
        sourceKey: String = state.sourceKey,
        vodId: String = state.vodId,
    ): Long {
        loadGeneration++
        quickSearchGeneration++
        quickSearchPendingSources.clear()
        quickSearchFailureCount = 0
        state = DetailUiState(
            sourceKey = sourceKey,
            vodId = vodId,
            loadState = DetailLoadState.Loading,
        )
        return loadGeneration
    }

    fun onDetailLoaded(
        generation: Long,
        payload: DetailPayload?,
        history: DetailHistorySnapshot?,
        isCollected: Boolean,
    ): Boolean {
        if (generation != loadGeneration) return false
        if (payload == null) {
            state = state.copy(loadState = DetailLoadState.Empty)
            return true
        }

        val metadata = DetailMetadata(
            sourceKey = payload.sourceKey,
            sourceName = payload.sourceName.ifBlank { payload.sourceKey },
            vodId = payload.vodId,
            title = payload.title.ifBlank { "未命名影片" },
            posterUrl = cleanText(payload.posterUrl),
            year = if (payload.year > 0) payload.year.toString() else null,
            area = cleanText(payload.area),
            lang = cleanText(payload.lang),
            type = cleanText(payload.type),
            director = cleanText(payload.director),
            actor = cleanText(payload.actor),
            synopsis = stripHtml(payload.synopsis),
            remarks = cleanText(payload.remarks),
        )

        val validLines = payload.lines.filter { it.episodes.isNotEmpty() }
        state = state.copy(
            sourceKey = payload.sourceKey,
            vodId = payload.vodId,
            loadState = DetailLoadState.Content,
            metadata = metadata,
            hasSiteDetail = true,
            lines = validLines,
            isCollected = isCollected,
            quickSearchWords = listOfNotNull(cleanText(payload.title)),
            activeQuickSearchWord = payload.title.trim(),
        )
        restoreHistory(history)
        return true
    }

    fun showCardMetadata(generation: Long, card: DetailMetadata) {
        if (generation != loadGeneration) return
        state = state.copy(
            loadState = DetailLoadState.Content,
            metadata = card,
            quickSearchWords = listOf(card.title),
            activeQuickSearchWord = card.title,
        )
    }

    internal fun restoreHistory(history: DetailHistorySnapshot?) {
        val line = state.lines.firstOrNull { it.flag == history?.playFlag } ?: state.lines.firstOrNull()
        val reverse = history?.reverseSort == true
        val episodes = line?.episodes.orEmpty()
        val display = if (reverse) episodes.asReversed() else episodes
        val episode = if (display.isEmpty()) null else display[(history?.playIndex ?: 0).coerceIn(display.indices)]
        state = state.copy(
            selectedLineFlag = line?.flag,
            selectedEpisodeOriginalIndex = episode?.originalIndex ?: 0,
            reverseOrder = reverse,
            playerCfg = history?.playerCfg.orEmpty(),
        )
    }

    fun onDetailFailed(generation: Long, message: String): Boolean {
        if (generation != loadGeneration) return false
        state = state.copy(
            loadState = DetailLoadState.Error(message.ifBlank { "获取影片详情失败" }),
        )
        return true
    }

    fun selectLine(flag: String) {
        val line = state.lines.firstOrNull { it.flag == flag } ?: return
        val clampedOrig = state.selectedEpisodeOriginalIndex.coerceIn(0, (line.episodes.size - 1).coerceAtLeast(0))
        state = state.copy(
            selectedLineFlag = line.flag,
            selectedEpisodeOriginalIndex = clampedOrig,
        )
    }

    fun selectEpisodeByOriginalIndex(originalIndex: Int) {
        val episodes = state.selectedLine?.episodes.orEmpty()
        if (episodes.isEmpty()) return
        val clamped = originalIndex.coerceIn(0, episodes.lastIndex)
        state = state.copy(selectedEpisodeOriginalIndex = clamped)
    }

    fun toggleReverseOrder() {
        if (!state.hasPlayableData) return
        state = state.copy(reverseOrder = !state.reverseOrder)
    }

    fun setCollected(collected: Boolean) {
        state = state.copy(isCollected = collected)
    }

    fun onPlaybackIndexSyncedFromPlayer(displayIndex: Int) {
        val display = state.displayEpisodes
        if (display.isEmpty()) return
        val clamped = displayIndex.coerceIn(0, display.lastIndex)
        state = state.copy(selectedEpisodeOriginalIndex = display[clamped].originalIndex)
    }

    fun onPlayerCfgUpdated(playerCfg: String) {
        state = state.copy(playerCfg = playerCfg)
    }

    fun preparePlayPayload(): DetailPlayLaunch? {
        val line = state.selectedLine ?: return null
        if (line.episodes.isEmpty()) return null
        val displayIdx = state.selectedDisplayIndex
        val episode = state.selectedEpisode ?: return null
        return DetailPlayLaunch(
            sourceKey = state.sourceKey,
            vodId = state.vodId,
            playFlag = line.flag,
            displayPlayIndex = displayIdx,
            originalPlayIndex = episode.originalIndex,
            playNote = episode.name,
            reverseSort = state.reverseOrder,
            playerCfg = state.playerCfg,
        )
    }

    fun onQuickSearchWordsLoaded(words: List<String>) {
        val cleaned = words.mapNotNull { cleanText(it) }.distinct()
        val title = cleanText(state.metadata?.title)
        val merged = if (title != null && title !in cleaned) cleaned + title else cleaned
        if (merged.isNotEmpty()) {
            state = state.copy(quickSearchWords = merged)
        }
    }

    fun startQuickSearch(word: String, sourceKeys: List<String>): Long {
        quickSearchGeneration++
        quickSearchPendingSources.clear()
        quickSearchPendingSources.addAll(sourceKeys)
        quickSearchFailureCount = 0
        val nextState = if (sourceKeys.isEmpty()) {
            DetailQuickSearchState.Empty
        } else {
            DetailQuickSearchState.Loading
        }
        state = state.copy(
            activeQuickSearchWord = word,
            quickSearchResults = emptyList(),
            quickSearchState = nextState,
        )
        return quickSearchGeneration
    }

    fun onQuickSearchSourceResult(
        generation: Long,
        sourceKey: String,
        hits: List<QuickSearchHit>,
    ): Boolean {
        if (generation != quickSearchGeneration) return false
        quickSearchPendingSources.remove(sourceKey)

        val existing = state.quickSearchResults.mapTo(HashSet()) { it.stableKey }
        val filtered = hits
            .filter { it.sourceKey.isNotBlank() && it.vodId.isNotBlank() }
            .filterNot { it.sourceKey == state.sourceKey && it.vodId == state.vodId }
            .distinctBy { it.stableKey }
            .filter { it.stableKey !in existing }
        val merged = state.quickSearchResults + filtered
        state = state.copy(
            quickSearchResults = merged,
            quickSearchState = computeQuickSearchState(merged),
        )
        return true
    }

    fun onQuickSearchSourceFailed(generation: Long, sourceKey: String): Boolean {
        if (generation != quickSearchGeneration) return false
        quickSearchPendingSources.remove(sourceKey)
        quickSearchFailureCount++
        state = state.copy(
            quickSearchState = computeQuickSearchState(state.quickSearchResults),
        )
        return true
    }

    private fun computeQuickSearchState(results: List<QuickSearchHit>): DetailQuickSearchState {
        if (results.isNotEmpty()) return DetailQuickSearchState.Content
        if (quickSearchPendingSources.isNotEmpty()) return DetailQuickSearchState.Loading
        return if (quickSearchFailureCount > 0) {
            DetailQuickSearchState.Error("跨源快搜请求失败")
        } else {
            DetailQuickSearchState.Empty
        }
    }

    companion object {
        private val HTML_TAG_REGEX = Regex("<[^>]*>")
        private val MULTI_SPACE_REGEX = Regex("\\s+")

        private fun cleanText(raw: String?): String? {
            val trimmed = raw?.trim() ?: return null
            return trimmed.ifEmpty { null }
        }

        private fun stripHtml(raw: String?): String? {
            val text = raw ?: return null
            val stripped = text.replace(HTML_TAG_REGEX, "")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()
            return stripped.ifEmpty { null }
        }
    }
}
