package com.github.tvbox.osc.ui.compose.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.github.tvbox.osc.ui.compose.theme.TvDeviceMaterialCapabilities
import com.github.tvbox.osc.ui.compose.theme.TvMaterialBinding
import com.github.tvbox.osc.ui.compose.theme.TvMaterialMode
import com.github.tvbox.osc.ui.compose.theme.TvMaterialState
import com.github.tvbox.osc.ui.compose.theme.TvResolvedMaterial
import com.github.tvbox.osc.ui.compose.theme.TvTheme

/**
 * Bridges PlayActivity (Java) and the pure-gradient Compose VodPlayerOverlay.
 * Always binds Fallback (no blur) material state inside the video player so Haze is never active.
 */
class VodPlayerOverlayHost(
    private val actions: Actions,
) {
    interface Actions {
        fun onTogglePlayPause()
        fun onSeekStep(direction: Int)
        fun onPlayPrev()
        fun onPlayNext()
        fun onSelectEpisode(line: String, index: Int)
        fun onDecreaseSkipStart()
        fun onDecreaseSkipEnd()
        fun onTimelineConfirm(seeking: Boolean): Boolean
        fun onRetry()
        fun onReplay()
        fun onCycleScale()
        fun onCycleSpeed()
        fun onCyclePlayer()
        fun onCycleSkipStart()
        fun onCycleSkipEnd()
        fun onCycleSkipStep()
        fun onSelectParse(parseName: String)
        fun onToggleTools()
        fun onInteraction()
    }

    private var uiState by mutableStateOf(VodPlayerUiState())

    fun render(state: VodPlayerUiState) {
        uiState = state
    }

    fun attachTo(composeView: ComposeView) {
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        val noBlurBinding = TvMaterialBinding(
            state = TvMaterialState(
                preference = TvMaterialMode.Fallback,
                capabilities = TvDeviceMaterialCapabilities(hardwareAccelerated = false, isLowRamDevice = false),
                effectiveRegularMaterial = TvResolvedMaterial.VideoScrim,
            ),
            onSelectMode = {},
        )
        composeView.setContent {
            TvTheme(materialBinding = noBlurBinding) {
                VodPlayerOverlay(
                    state = uiState,
                    onTogglePlayPause = { actions.onTogglePlayPause() },
                    onSeekStep = { dir -> actions.onSeekStep(dir) },
                    onPlayPrev = { actions.onPlayPrev() },
                    onPlayNext = { actions.onPlayNext() },
                    onTimelineConfirm = actions::onTimelineConfirm,
                    onRetry = actions::onRetry,
                    onReplay = { actions.onReplay() },
                    onSelectEpisode = actions::onSelectEpisode,
                    onDecreaseSkipStart = actions::onDecreaseSkipStart,
                    onDecreaseSkipEnd = actions::onDecreaseSkipEnd,
                    onCycleScale = { actions.onCycleScale() },
                    onCycleSpeed = { actions.onCycleSpeed() },
                    onCyclePlayer = { actions.onCyclePlayer() },
                    onCycleSkipStart = { actions.onCycleSkipStart() },
                    onCycleSkipEnd = { actions.onCycleSkipEnd() },
                    onCycleSkipStep = { actions.onCycleSkipStep() },
                    onSelectParse = { name -> actions.onSelectParse(name) },
                    onToggleTools = { actions.onToggleTools() },
                    onInteraction = { actions.onInteraction() },
                )
            }
        }
    }
}
