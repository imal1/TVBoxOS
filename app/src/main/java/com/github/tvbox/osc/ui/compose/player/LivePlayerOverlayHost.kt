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
 * Bridges LivePlayActivity (Java) and the pure-scrim Compose LivePlayerOverlay.
 * Always binds VideoScrim (no blur) material state inside the live player.
 */
class LivePlayerOverlayHost(
    private val actions: Actions,
) {
    interface Actions {
        fun onSelectBrowsingGroup(groupIndex: Int)
        fun onSelectChannel(groupIndex: Int, channelIndex: Int)
        fun onOpenPasswordForGroup(groupIndex: Int)
        fun onSubmitPassword(password: String)
        fun onCancelPassword()
        fun onSelectSettingCategory(category: LiveSettingCategory)
        fun onSelectSourceIndex(sourceIndex: Int)
        fun onSelectScale(scaleType: Int)
        fun onSelectPlayerType(playerType: Int)
        fun onSelectTimeout(timeoutIndex: Int)
        fun onTogglePreference(prefIndex: Int)
        fun onRetryLoad()
        fun onRetryCurrentStream()
        fun onOpenChannelDrawer()
        fun onExit()
        fun onDrawerInteraction()
    }

    private var uiState by mutableStateOf(LivePlayerUiState())

    fun render(state: LivePlayerUiState) {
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
                LivePlayerOverlay(
                    state = uiState,
                    onSelectBrowsingGroup = { actions.onSelectBrowsingGroup(it) },
                    onSelectChannel = { g, c -> actions.onSelectChannel(g, c) },
                    onOpenPasswordForGroup = { actions.onOpenPasswordForGroup(it) },
                    onSubmitPassword = { actions.onSubmitPassword(it) },
                    onCancelPassword = { actions.onCancelPassword() },
                    onSelectSettingCategory = { actions.onSelectSettingCategory(it) },
                    onSelectSourceIndex = { actions.onSelectSourceIndex(it) },
                    onSelectScale = { actions.onSelectScale(it) },
                    onSelectPlayerType = { actions.onSelectPlayerType(it) },
                    onSelectTimeout = { actions.onSelectTimeout(it) },
                    onTogglePreference = { actions.onTogglePreference(it) },
                    onRetryLoad = { actions.onRetryLoad() },
                    onRetryCurrentStream = { actions.onRetryCurrentStream() },
                    onOpenChannelDrawer = { actions.onOpenChannelDrawer() },
                    onExit = { actions.onExit() },
                    onDrawerInteraction = { actions.onDrawerInteraction() },
                )
            }
        }
    }
}
