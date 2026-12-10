package com.github.tvbox.osc.ui.compose.player

import com.github.tvbox.osc.util.PlayerType
import java.util.Locale

enum class VodOverlayMode {
    Hidden,
    Controls,
    Tools,
}

sealed interface VodPlaybackStatus {
    data class Loading(val message: String) : VodPlaybackStatus
    data object Playing : VodPlaybackStatus
    data object Paused : VodPlaybackStatus
    data object Buffering : VodPlaybackStatus
    data class Error(val message: String) : VodPlaybackStatus
}

data class VodLineChoice(val key: String, val episodes: List<String>)
data class VodEpisodeSelection(val source: String, val vodId: String, val line: String, val index: Int)

data class VodParseChoice(
    val name: String,
    val selected: Boolean,
)

data class VodSeekPreview(
    val targetMs: Long,
    val durationMs: Long,
    val deltaMs: Long,
    val expiresAtMs: Long,
)

data class VodPlayerConfigSnapshot(
    val playerType: Int = PlayerType.MEDIA3,
    val renderType: Int = 0,
    val scaleType: Int = 0,
    val speed: Float = 1.0f,
    val skipStartSec: Int = 0,
    val skipEndSec: Int = 0,
    val skipStepSec: Int = 5,
    val mxInstalled: Boolean = false,
    val reexInstalled: Boolean = false,
)

data class VodPlayerUiState(
    val title: String = "",
    val synopsis: String = "",
    val lines: List<VodLineChoice> = emptyList(),
    val currentLine: String = "",
    val currentEpisode: Int = 0,
    val episodeLabel: String = "",
    val hasPrevEpisode: Boolean = false,
    val hasNextEpisode: Boolean = false,
    val overlayMode: VodOverlayMode = VodOverlayMode.Hidden,
    val status: VodPlaybackStatus = VodPlaybackStatus.Loading("正在获取播放信息"),
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val bufferedPercent: Int = 0,
    val seekPreview: VodSeekPreview? = null,
    val config: VodPlayerConfigSnapshot = VodPlayerConfigSnapshot(),
    val showParseRow: Boolean = false,
    val parseChoices: List<VodParseChoice> = emptyList(),
    val statusToast: String? = null,
    val statusToastExpiresAtMs: Long = 0L,
    val overlayAutoHideAtMs: Long = 0L,
) {
    val isUnknownDuration: Boolean
        get() = durationMs <= 0L

    val isPlaying: Boolean
        get() = status == VodPlaybackStatus.Playing

    val formattedPosition: String
        get() = VodPlayerStateMachine.formatDurationMs(positionMs)

    val formattedDuration: String
        get() = if (durationMs > 0L) VodPlayerStateMachine.formatDurationMs(durationMs) else "--:--"
}

sealed interface VodPlayerCommand {
    data object TogglePlayPause : VodPlayerCommand
    data class SeekTo(val positionMs: Long) : VodPlayerCommand
    data object PlayPrev : VodPlayerCommand
    data class PlayNext(val removeProgress: Boolean) : VodPlayerCommand
    data object Retry : VodPlayerCommand
    data class ApplyScale(val scaleType: Int) : VodPlayerCommand
    data class ApplySpeed(val speed: Float) : VodPlayerCommand
    data class SwitchPlayer(val playerType: Int) : VodPlayerCommand
    data class SelectParse(val parseName: String) : VodPlayerCommand
    data object PersistConfig : VodPlayerCommand
    data class PersistStepSec(val stepSec: Int) : VodPlayerCommand
    data object ExitActivity : VodPlayerCommand
}

/**
 * Pure JVM state machine for Module 7 (Standalone VOD Player Compose overlay).
 * Driven by virtual clock timestamps so auto-hide, 15s boundary-clamped seeking,
 * Back-key layered dismissal, end-skip dedup, and stale session callbacks are 100% unit-testable.
 */
class VodPlayerStateMachine {

    var state: VodPlayerUiState = VodPlayerUiState()
        private set

    var sessionId: Long = 0L
        private set

    private var skipEndConsumedForSession: Boolean = false
    private var accumulatedSeekTargetMs: Long? = null

    fun beginEpisode(
        title: String,
        episodeLabel: String,
        hasPrev: Boolean,
        hasNext: Boolean,
        nowMs: Long,
    ): Long {
        sessionId++
        skipEndConsumedForSession = false
        accumulatedSeekTargetMs = null
        state = state.copy(
            title = title,
            episodeLabel = episodeLabel,
            hasPrevEpisode = hasPrev,
            hasNextEpisode = hasNext,
            status = VodPlaybackStatus.Loading("正在获取播放信息"),
            positionMs = 0L,
            durationMs = 0L,
            bufferedPercent = 0,
            seekPreview = null,
            statusToast = null,
            overlayMode = VodOverlayMode.Controls,
            overlayAutoHideAtMs = nowMs + OVERLAY_TIMEOUT_MS,
        )
        return sessionId
    }

    fun setEpisodeChoices(synopsis: String, lines: List<VodLineChoice>, line: String, index: Int) {
        state = state.copy(synopsis = synopsis.trim(), lines = lines, currentLine = line, currentEpisode = index)
    }

    fun updateConfig(config: VodPlayerConfigSnapshot) {
        state = state.copy(config = config)
    }

    fun updateParseOptions(showParseRow: Boolean, parseChoices: List<VodParseChoice>) {
        state = state.copy(
            showParseRow = showParseRow && parseChoices.isNotEmpty(),
            parseChoices = parseChoices,
        )
    }

    fun onLoadingTip(message: String, session: Long = sessionId) {
        if (session != sessionId) return
        state = state.copy(status = VodPlaybackStatus.Loading(message))
    }

    fun onError(message: String, session: Long = sessionId) {
        if (session != sessionId) return
        accumulatedSeekTargetMs = null
        state = state.copy(
            status = VodPlaybackStatus.Error(message),
            seekPreview = null,
            overlayMode = VodOverlayMode.Tools,
            overlayAutoHideAtMs = 0L,
        )
    }

    fun onEnginePlayStateChanged(
        isPlaying: Boolean,
        isPaused: Boolean,
        isBuffering: Boolean,
        isCompleted: Boolean,
        isError: Boolean,
        nowMs: Long,
        session: Long = sessionId,
    ): VodPlayerCommand? {
        if (session != sessionId) return null
        if (isCompleted) {
            return VodPlayerCommand.PlayNext(removeProgress = true)
        }
        if (isError) {
            onError("视频播放出错", session)
            return null
        }
        val nextStatus = when {
            isBuffering -> VodPlaybackStatus.Buffering
            isPlaying -> VodPlaybackStatus.Playing
            isPaused -> VodPlaybackStatus.Paused
            else -> state.status
        }
        state = state.copy(status = nextStatus)
        return null
    }

    fun onProgressUpdate(
        positionMs: Long,
        durationMs: Long,
        bufferedPercent: Int,
        session: Long = sessionId,
    ): VodPlayerCommand? {
        if (session != sessionId) return null
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        state = state.copy(
            positionMs = safePos,
            durationMs = safeDur,
            bufferedPercent = bufferedPercent.coerceIn(0, 100),
        )
        val etSec = state.config.skipEndSec
        if (!skipEndConsumedForSession && etSec > 0 && safePos > 0L && safeDur > 0L &&
            safePos + etSec * 1000L >= safeDur
        ) {
            skipEndConsumedForSession = true
            return VodPlayerCommand.PlayNext(removeProgress = true)
        }
        return null
    }

    fun onTimelineConfirm(seeking: Boolean, nowMs: Long): Boolean {
        if (state.durationMs > 0L) return !seeking
        showUnknownDurationHint(nowMs)
        return false
    }

    private fun showUnknownDurationHint(nowMs: Long) {
        state = state.copy(
            statusToast = "当前流时长未知，暂不支持快进快退",
            statusToastExpiresAtMs = nowMs + SEEK_PREVIEW_TIMEOUT_MS,
        )
    }

    fun onSeekStep(direction: Int, nowMs: Long): VodPlayerCommand? {
        if (direction == 0) return null
        val duration = state.durationMs
        if (duration <= 0L) {
            showUnknownDurationHint(nowMs)
            return null
        }
        val base = accumulatedSeekTargetMs ?: state.positionMs
        val delta = SEEK_STEP_MS * if (direction > 0) 1L else -1L
        val target = (base + delta).coerceIn(0L, duration)
        accumulatedSeekTargetMs = target
        val actualDelta = target - state.positionMs
        state = state.copy(
            positionMs = target,
            seekPreview = VodSeekPreview(
                targetMs = target,
                durationMs = duration,
                deltaMs = actualDelta,
                expiresAtMs = nowMs + SEEK_PREVIEW_TIMEOUT_MS,
            ),
            statusToast = null,
            overlayAutoHideAtMs = if (state.overlayMode != VodOverlayMode.Hidden && state.status !is VodPlaybackStatus.Error) {
                nowMs + OVERLAY_TIMEOUT_MS
            } else {
                state.overlayAutoHideAtMs
            },
        )
        return VodPlayerCommand.SeekTo(target)
    }

    fun onCenterPressedWhenHidden(nowMs: Long): VodPlayerCommand {
        if (state.status is VodPlaybackStatus.Error) {
            return VodPlayerCommand.Retry
        }
        state = state.copy(
            overlayMode = VodOverlayMode.Controls,
            overlayAutoHideAtMs = nowMs + OVERLAY_TIMEOUT_MS,
        )
        return VodPlayerCommand.TogglePlayPause
    }

    fun showControls(nowMs: Long) {
        state = state.copy(
            overlayMode = VodOverlayMode.Controls,
            overlayAutoHideAtMs = nowMs + OVERLAY_TIMEOUT_MS,
        )
    }

    fun showTools(nowMs: Long) {
        state = state.copy(
            overlayMode = VodOverlayMode.Tools,
            overlayAutoHideAtMs = nowMs + OVERLAY_TIMEOUT_MS,
        )
    }

    fun toggleMenu(nowMs: Long) {
        if (state.overlayMode == VodOverlayMode.Tools) showControls(nowMs) else showTools(nowMs)
    }

    fun hideOverlay() {
        state = state.copy(
            overlayMode = VodOverlayMode.Hidden,
            overlayAutoHideAtMs = 0L,
        )
    }

    fun touchInteraction(nowMs: Long) {
        if (state.overlayMode != VodOverlayMode.Hidden && state.status !is VodPlaybackStatus.Error) {
            state = state.copy(overlayAutoHideAtMs = nowMs + OVERLAY_TIMEOUT_MS)
        }
    }

    /**
     * Layered Back handling:
     * - Tools -> Controls (consumes back)
     * - Controls -> Hidden (consumes back)
     * - Hidden -> returns ExitActivity so PlayActivity closes and restores focus to DetailScreen
     */
    fun onBackPressed(nowMs: Long = 0L): VodPlayerCommand? {
        return when (state.overlayMode) {
            VodOverlayMode.Tools -> {
                showControls(nowMs)
                null
            }
            VodOverlayMode.Controls,
            -> {
                hideOverlay()
                null
            }

            VodOverlayMode.Hidden -> VodPlayerCommand.ExitActivity
        }
    }

    fun onTick(nowMs: Long) {
        var nextState = state
        val preview = nextState.seekPreview
        if (preview != null && nowMs >= preview.expiresAtMs) {
            accumulatedSeekTargetMs = null
            nextState = nextState.copy(seekPreview = null)
        }
        if (nextState.statusToast != null &&
            nextState.statusToastExpiresAtMs > 0L &&
            nowMs >= nextState.statusToastExpiresAtMs
        ) {
            nextState = nextState.copy(statusToast = null, statusToastExpiresAtMs = 0L)
        }
        if (nextState.overlayMode != VodOverlayMode.Hidden &&
            nextState.overlayAutoHideAtMs > 0L &&
            nowMs >= nextState.overlayAutoHideAtMs &&
            nextState.status !is VodPlaybackStatus.Error
        ) {
            nextState = nextState.copy(
                overlayMode = VodOverlayMode.Hidden,
                overlayAutoHideAtMs = 0L,
            )
        }
        state = nextState
    }

    fun cycleScale(nowMs: Long): List<VodPlayerCommand> {
        val nextScale = (state.config.scaleType + 1) % 6
        state = state.copy(config = state.config.copy(scaleType = nextScale))
        touchInteraction(nowMs)
        return listOf(VodPlayerCommand.ApplyScale(nextScale), VodPlayerCommand.PersistConfig)
    }

    fun cycleSpeed(nowMs: Long): List<VodPlayerCommand> {
        val nextSpeed = if (state.config.speed + 0.25f > 3.001f) 0.5f else state.config.speed + 0.25f
        state = state.copy(config = state.config.copy(speed = nextSpeed))
        touchInteraction(nowMs)
        return listOf(VodPlayerCommand.ApplySpeed(nextSpeed), VodPlayerCommand.PersistConfig)
    }

    fun cyclePlayerType(nowMs: Long): List<VodPlayerCommand> {
        val nextPlayer = PlayerType.next(
            state.config.playerType,
            state.config.mxInstalled,
            state.config.reexInstalled,
        )
        state = state.copy(config = state.config.copy(playerType = nextPlayer))
        touchInteraction(nowMs)
        return listOf(VodPlayerCommand.PersistConfig, VodPlayerCommand.SwitchPlayer(nextPlayer))
    }

    fun cycleSkipStart(nowMs: Long): List<VodPlayerCommand> {
        val next = state.config.skipStartSec + state.config.skipStepSec
        val wrapped = if (next > 600) 0 else next
        state = state.copy(config = state.config.copy(skipStartSec = wrapped))
        touchInteraction(nowMs)
        return listOf(VodPlayerCommand.PersistConfig)
    }

    fun cycleSkipEnd(nowMs: Long): List<VodPlayerCommand> {
        val next = state.config.skipEndSec + state.config.skipStepSec
        val wrapped = if (next > 600) 0 else next
        state = state.copy(config = state.config.copy(skipEndSec = wrapped))
        touchInteraction(nowMs)
        return listOf(VodPlayerCommand.PersistConfig)
    }

    fun decreaseSkipStart(nowMs: Long): List<VodPlayerCommand> {
        state = state.copy(config = state.config.copy(skipStartSec = (state.config.skipStartSec - state.config.skipStepSec).coerceAtLeast(0)))
        touchInteraction(nowMs)
        return listOf(VodPlayerCommand.PersistConfig)
    }

    fun decreaseSkipEnd(nowMs: Long): List<VodPlayerCommand> {
        state = state.copy(config = state.config.copy(skipEndSec = (state.config.skipEndSec - state.config.skipStepSec).coerceAtLeast(0)))
        touchInteraction(nowMs)
        return listOf(VodPlayerCommand.PersistConfig)
    }

    fun cycleSkipStep(nowMs: Long): List<VodPlayerCommand> {
        val next = state.config.skipStepSec + 5
        val wrapped = if (next > 30) 5 else next
        state = state.copy(config = state.config.copy(skipStepSec = wrapped))
        touchInteraction(nowMs)
        return listOf(VodPlayerCommand.PersistStepSec(wrapped))
    }

    fun selectParse(parseName: String, nowMs: Long): VodPlayerCommand {
        val updated = state.parseChoices.map { it.copy(selected = it.name == parseName) }
        state = state.copy(parseChoices = updated)
        hideOverlay()
        return VodPlayerCommand.SelectParse(parseName)
    }

    fun setToast(message: String?) {
        state = state.copy(statusToast = message)
    }

    companion object {
        const val SEEK_STEP_MS: Long = 15_000L
        const val OVERLAY_TIMEOUT_MS: Long = 5_000L
        const val SEEK_PREVIEW_TIMEOUT_MS: Long = 1_200L

        fun formatDurationMs(ms: Long): String {
            val totalSeconds = (ms.coerceAtLeast(0L)) / 1000L
            val seconds = totalSeconds % 60
            val minutes = (totalSeconds / 60) % 60
            val hours = totalSeconds / 3600
            return if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }

        fun scaleLabel(scaleType: Int): String = when (scaleType) {
            1 -> "16:9"
            2 -> "4:3"
            3 -> "填充"
            4 -> "原始"
            5 -> "裁剪"
            else -> "默认"
        }

        fun playerLabel(playerType: Int): String = when (PlayerType.normalize(playerType)) {
            PlayerType.SYSTEM -> "系统"
            PlayerType.MX -> "MXPlayer"
            PlayerType.REEX -> "Reex"
            else -> "Media3"
        }
    }
}
