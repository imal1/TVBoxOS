package com.github.tvbox.osc.ui.compose.personal

import com.github.tvbox.osc.ui.compose.detail.DetailMetadata
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.nav.TvInternalCommandBus

enum class PersonalTab(val id: String, val label: String) {
    History("history", "观看历史"),
    Collect("collect", "我的收藏"),
    Push("push", "局域网推送");

    companion object {
        fun fromId(id: String?): PersonalTab =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: History
    }
}

data class HistoryRecordItem(
    val sourceKey: String,
    val sourceName: String,
    val vodId: String,
    val title: String,
    val posterUrl: String?,
    val playNote: String?,
    val year: String?,
) {
    val stableKey: String
        get() = FocusItemKey.forVod(sourceKey, vodId)
}

data class CollectRecordItem(
    val collectDbId: Int,
    val sourceKey: String,
    val sourceName: String?,
    val vodId: String,
    val title: String,
    val posterUrl: String?,
    val sourceAvailable: Boolean,
) {
    val stableKey: String
        get() = FocusItemKey.forVod(sourceKey, vodId)
}

sealed interface PersonalOpenEffect {
    data class OpenDetail(val card: DetailMetadata) : PersonalOpenEffect
    data class DeleteHistory(val item: HistoryRecordItem, val nextFocusKey: String) : PersonalOpenEffect
    data class DeleteCollect(val item: CollectRecordItem, val nextFocusKey: String) : PersonalOpenEffect
}

sealed interface PushClipboardAction {
    data class OpenPushDetail(val url: String) : PushClipboardAction
    data class RouteConfigDraft(val url: String) : PushClipboardAction
    data class Invalid(val reason: String) : PushClipboardAction
}

data class PersonalUiState(
    val activeTab: PersonalTab = PersonalTab.History,
    val deleteMode: Boolean = false,
    val committedGeneration: Long? = 0L,
    val isLoading: Boolean = false,
    val historyItems: List<HistoryRecordItem> = emptyList(),
    val collectItems: List<CollectRecordItem> = emptyList(),
    val historyError: String? = null,
    val collectError: String? = null,
    val deletingKey: String? = null,
    val actionFeedback: String? = null,
    val serverAddress: String = "",
    val serverAvailable: Boolean = false,
    val pushFeedback: String? = null,
)

/**
 * Pure state machine for Module 5 (History / Collect / LAN Push hub).
 * Enforces generation-isolated refresh, distinct error vs empty states, commit-after-DB-success
 * item-by-item deletion (never optimistic loss on failure), exact neighbor/empty focus fallback,
 * missing-source collect details, and strict push URL validation.
 */
class PersonalStateMachine(initialTab: PersonalTab = PersonalTab.History) {

    var state: PersonalUiState = PersonalUiState(activeTab = initialTab)
        private set

    private var refreshGeneration: Long = 0L

    var focusInteractionEpoch: Long = 0L
        private set

    private var deleteStartEpoch: Long = 0L

    private var deleteFocusValid = true

    fun onDirectionKeyDown() {
        focusInteractionEpoch++
        deleteFocusValid = false
    }

    fun selectTab(tab: PersonalTab) {
        if (state.activeTab == tab) return
        focusInteractionEpoch++
        deleteFocusValid = false
        state = state.copy(
            activeTab = tab,
            deleteMode = false,
            actionFeedback = null,
            pushFeedback = null,
        )
    }

    fun toggleDeleteMode() {
        val canDelete = when (state.activeTab) {
            PersonalTab.History -> state.historyItems.isNotEmpty()
            PersonalTab.Collect -> state.collectItems.isNotEmpty()
            PersonalTab.Push -> false
        }
        if (!canDelete && !state.deleteMode) return
        state = state.copy(deleteMode = !state.deleteMode, actionFeedback = null)
    }

    fun exitDeleteMode() {
        if (state.deleteMode) {
            state = state.copy(deleteMode = false, actionFeedback = null)
        }
    }

    fun beginRefresh(showLoading: Boolean): Long {
        refreshGeneration++
        state = state.copy(committedGeneration = null)
        if (showLoading) {
            state = state.copy(isLoading = true, historyError = null, collectError = null)
        }
        return refreshGeneration
    }

    fun onLoading(): Long = beginRefresh(showLoading = true)

    fun onDataLoaded(
        history: List<HistoryRecordItem>,
        collect: List<CollectRecordItem>,
        serverAddress: String,
        serverAvailable: Boolean,
        generation: Long = refreshGeneration,
        historyError: String? = null,
        collectError: String? = null,
    ): Boolean {
        if (generation != refreshGeneration) return false
        val uniqueHistory = if (historyError == null) {
            history.filter { it.sourceKey.isNotBlank() && it.vodId.isNotBlank() }.distinctBy { it.stableKey }
        } else {
            emptyList()
        }
        val uniqueCollect = if (collectError == null) {
            collect.filter { it.sourceKey.isNotBlank() && it.vodId.isNotBlank() }.distinctBy { it.stableKey }
        } else {
            emptyList()
        }
        val currentEmpty = when (state.activeTab) {
            PersonalTab.History -> uniqueHistory.isEmpty()
            PersonalTab.Collect -> uniqueCollect.isEmpty()
            PersonalTab.Push -> true
        }
        state = state.copy(
            committedGeneration = generation,
            isLoading = false,
            historyItems = uniqueHistory,
            collectItems = uniqueCollect,
            historyError = historyError,
            collectError = collectError,
            serverAddress = serverAddress.trim(),
            serverAvailable = serverAvailable && serverAddress.isNotBlank(),
            deleteMode = if (currentEmpty) false else state.deleteMode,
        )
        return true
    }

    fun onServerStatusUpdated(serverAddress: String, serverAvailable: Boolean) {
        state = state.copy(
            serverAddress = serverAddress.trim(),
            serverAvailable = serverAvailable && serverAddress.isNotBlank(),
        )
    }

    fun onPushFeedback(message: String?) {
        state = state.copy(pushFeedback = message)
    }

    fun onActionFeedback(message: String?) {
        state = state.copy(actionFeedback = message)
    }

    fun markDeleting(stableKey: String?) {
        deleteStartEpoch = focusInteractionEpoch
        deleteFocusValid = true
        // The caller cancels the in-flight refresh before starting the delete.
        refreshGeneration++
        state = state.copy(deletingKey = stableKey, committedGeneration = refreshGeneration, isLoading = false)
    }

    /**
     * Resolves click in non-delete mode, or returns the DeleteHistory plan WITHOUT mutating list
     * until Room deletion succeeds (call [commitHistoryDeleted] on success or [onDeleteFailed] on error).
     */
    fun planHistoryClick(index: Int, fallbackFocusKey: String): PersonalOpenEffect? {
        val item = state.historyItems.getOrNull(index) ?: return null
        if (!state.deleteMode) {
            return PersonalOpenEffect.OpenDetail(
                DetailMetadata(item.sourceKey, item.sourceName, item.vodId, item.title, item.posterUrl, year = item.year),
            )
        }
        if (state.deletingKey != null) return null
        val remaining = state.historyItems.toMutableList().apply { removeAt(index) }
        val nextFocusKey = computePostDeleteFocusKey(
            deletedIndex = index,
            remainingKeys = remaining.map { it.stableKey },
            fallbackFocusKey = fallbackFocusKey,
        )
        return PersonalOpenEffect.DeleteHistory(item = item, nextFocusKey = nextFocusKey)
    }

    fun commitHistoryDeleted(stableKey: String, fallbackFocusKey: String): String? {
        val restoreFocus = state.activeTab == PersonalTab.History &&
            deleteFocusValid &&
            deleteStartEpoch == focusInteractionEpoch
        refreshGeneration++
        val index = state.historyItems.indexOfFirst { it.stableKey == stableKey }
        val remaining = if (index >= 0) {
            state.historyItems.toMutableList().apply { removeAt(index) }
        } else {
            state.historyItems
        }
        val nextFocusKey = computePostDeleteFocusKey(
            deletedIndex = index.coerceAtLeast(0),
            remainingKeys = remaining.map { it.stableKey },
            fallbackFocusKey = fallbackFocusKey,
        )
        state = state.copy(
            committedGeneration = refreshGeneration,
            isLoading = false,
            historyItems = remaining,
            deletingKey = null,
            actionFeedback = null,
            deleteMode = if (state.activeTab == PersonalTab.History && remaining.isEmpty()) false else state.deleteMode,
        )
        return nextFocusKey.takeIf { restoreFocus }
    }

    fun planCollectClick(index: Int, fallbackFocusKey: String): PersonalOpenEffect? {
        val item = state.collectItems.getOrNull(index) ?: return null
        if (!state.deleteMode) {
            return PersonalOpenEffect.OpenDetail(
                DetailMetadata(item.sourceKey, item.sourceName ?: item.sourceKey, item.vodId, item.title, item.posterUrl),
            )
        }
        if (state.deletingKey != null) return null
        val remaining = state.collectItems.toMutableList().apply { removeAt(index) }
        val nextFocusKey = computePostDeleteFocusKey(
            deletedIndex = index,
            remainingKeys = remaining.map { it.stableKey },
            fallbackFocusKey = fallbackFocusKey,
        )
        return PersonalOpenEffect.DeleteCollect(item = item, nextFocusKey = nextFocusKey)
    }

    fun commitCollectDeleted(stableKey: String, fallbackFocusKey: String): String? {
        val restoreFocus = state.activeTab == PersonalTab.Collect &&
            deleteFocusValid &&
            deleteStartEpoch == focusInteractionEpoch
        refreshGeneration++
        val index = state.collectItems.indexOfFirst { it.stableKey == stableKey }
        val remaining = if (index >= 0) {
            state.collectItems.toMutableList().apply { removeAt(index) }
        } else {
            state.collectItems
        }
        val nextFocusKey = computePostDeleteFocusKey(
            deletedIndex = index.coerceAtLeast(0),
            remainingKeys = remaining.map { it.stableKey },
            fallbackFocusKey = fallbackFocusKey,
        )
        state = state.copy(
            committedGeneration = refreshGeneration,
            isLoading = false,
            collectItems = remaining,
            deletingKey = null,
            actionFeedback = null,
            deleteMode = if (state.activeTab == PersonalTab.Collect && remaining.isEmpty()) false else state.deleteMode,
        )
        return nextFocusKey.takeIf { restoreFocus }
    }

    fun onDeleteFailed(message: String) {
        state = state.copy(
            deletingKey = null,
            actionFeedback = message,
        )
    }

    /** Convenience synchronous helper kept for direct state-machine tests. */
    fun onHistoryItemClicked(index: Int, fallbackFocusKey: String): PersonalOpenEffect? {
        val effect = planHistoryClick(index, fallbackFocusKey) ?: return null
        if (effect is PersonalOpenEffect.DeleteHistory) {
            val nextKey = commitHistoryDeleted(effect.item.stableKey, fallbackFocusKey)
            return effect.copy(nextFocusKey = nextKey ?: effect.nextFocusKey)
        }
        return effect
    }

    /** Convenience synchronous helper kept for direct state-machine tests. */
    fun onCollectItemClicked(index: Int, fallbackFocusKey: String): PersonalOpenEffect? {
        val effect = planCollectClick(index, fallbackFocusKey) ?: return null
        if (effect is PersonalOpenEffect.DeleteCollect) {
            val nextKey = commitCollectDeleted(effect.item.stableKey, fallbackFocusKey)
            return effect.copy(nextFocusKey = nextKey ?: effect.nextFocusKey)
        }
        return effect
    }

    companion object {
        fun computePostDeleteFocusKey(
            deletedIndex: Int,
            remainingKeys: List<String>,
            fallbackFocusKey: String,
        ): String {
            if (remainingKeys.isEmpty()) return fallbackFocusKey
            val targetIndex = deletedIndex.coerceIn(0, remainingKeys.lastIndex)
            return remainingKeys[targetIndex]
        }

        /**
         * Validates clipboard text for LAN Push local submit:
         * - Rejects empty text, overly long input, or disallowed schemes (file://, content://, javascript:).
         * - Routes clan:// to Settings ConfigUrl confirmation draft (never silent overwrite).
         * - Routes valid media/web URLs to push_agent detail (never silently falls back to overwriting API_URL).
         */
        fun classifyClipboardPayload(rawText: String?): PushClipboardAction {
            val trimmed = rawText?.trim().orEmpty()
            if (trimmed.isEmpty()) {
                return PushClipboardAction.Invalid("剪贴板为空，请先复制播放链接或配置地址")
            }
            if (trimmed.length > TvInternalCommandBus.MAX_URL_LENGTH) {
                return PushClipboardAction.Invalid("剪贴板内容过长，请检查后重试")
            }
            if (trimmed.startsWith("clan://", ignoreCase = true)) {
                val validConfig = TvInternalCommandBus.validateConfigDraftUrl(trimmed)
                    ?: return PushClipboardAction.Invalid("配置地址格式无效")
                return PushClipboardAction.RouteConfigDraft(validConfig)
            }
            val validPush = TvInternalCommandBus.validatePushUrl(trimmed)
                ?: return PushClipboardAction.Invalid("仅支持 http/https/rtmp/rtsp/mms 协议链接或 clan:// 配置地址")
            return PushClipboardAction.OpenPushDetail(validPush)
        }
    }
}
