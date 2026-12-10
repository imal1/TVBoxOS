package com.github.tvbox.osc.ui.compose.player

import com.github.tvbox.osc.util.PlayerType
import java.util.Locale

enum class LiveDrawerMode {
    None,
    ChannelDrawer,
    SettingDrawer,
}

enum class LiveSettingCategory(val index: Int, val label: String) {
    SourceLine(0, "线路选择"),
    Scale(1, "画面比例"),
    PlayerEngine(2, "播放器"),
    Timeout(3, "超时换源"),
    Preferences(4, "偏好设置"),
}

data class LiveChannelModel(
    val groupIndex: Int,
    val channelIndex: Int,
    val channelNum: Int,
    val channelName: String,
    val sourceNames: List<String>,
    val sourceUrls: List<String>,
) {
    val sourceCount: Int get() = sourceUrls.count { it.isNotBlank() }
    val hasPlayableSource: Boolean get() = sourceUrls.any { it.isNotBlank() }
    fun sourceLabel(index: Int): String = sourceNames.getOrNull(index).orEmpty().ifBlank { "线路${index + 1}" }
    fun playableSourceIndices(): List<Int> = sourceUrls.indices.filter { sourceUrls[it].isNotBlank() }
}

data class LiveGroupModel(
    val groupIndex: Int,
    val groupName: String,
    val password: String,
    val channels: List<LiveChannelModel>,
) {
    val hasPassword: Boolean get() = password.isNotEmpty()
}

data class LivePreferencesSnapshot(
    val scaleType: Int = 0,
    val playerType: Int = PlayerType.MEDIA3,
    val timeoutIndex: Int = 1, // 0=5s, 1=10s, ..., 5=30s
    val showTime: Boolean = false,
    val showNetSpeed: Boolean = false,
    val channelReverse: Boolean = false,
    val crossGroup: Boolean = false,
) {
    val timeoutMs: Long get() = (timeoutIndex.coerceIn(0, 5) + 1) * 5_000L
}

data class LivePasswordPrompt(
    val groupIndex: Int,
    val groupName: String,
    val pendingChannelIndex: Int,
    val errorMessage: String? = null,
)

sealed interface LiveLoadStatus {
    data class Loading(val message: String) : LiveLoadStatus
    data object Ready : LiveLoadStatus
    data class Empty(val message: String) : LiveLoadStatus
    data class Error(val message: String) : LiveLoadStatus
}

data class LivePlayerUiState(
    val loadStatus: LiveLoadStatus = LiveLoadStatus.Loading("正在加载直播频道..."),
    val groups: List<LiveGroupModel> = emptyList(),
    val unlockedGroupIndices: Set<Int> = emptySet(),
    val playingGroupIndex: Int = -1,
    val playingChannelIndex: Int = -1,
    val playingSourceIndex: Int = 0,
    val browsingGroupIndex: Int = 0,
    val drawerMode: LiveDrawerMode = LiveDrawerMode.None,
    val selectedSettingCategory: LiveSettingCategory = LiveSettingCategory.SourceLine,
    val passwordPrompt: LivePasswordPrompt? = null,
    val channelBannerText: String? = null,
    val channelBannerExpiresAtMs: Long = 0L,
    val drawerAutoHideAtMs: Long = 0L,
    val connectTimeoutAtMs: Long = 0L,
    val isBuffering: Boolean = false,
    val streamErrorBanner: String? = null,
    val preferences: LivePreferencesSnapshot = LivePreferencesSnapshot(),
    val clockText: String = "",
    val netSpeedText: String = "",
) {
    val handlesPlaybackKeys: Boolean
        get() = loadStatus == LiveLoadStatus.Ready && passwordPrompt == null && streamErrorBanner == null && drawerMode == LiveDrawerMode.None

    val canOpenSettingsMenu: Boolean
        get() = loadStatus == LiveLoadStatus.Ready && passwordPrompt == null && currentChannel?.hasPlayableSource == true

    val currentChannel: LiveChannelModel?
        get() = groups.getOrNull(playingGroupIndex)?.channels?.getOrNull(playingChannelIndex)

    fun isGroupLocked(groupIndex: Int): Boolean {
        val group = groups.getOrNull(groupIndex) ?: return true
        return group.hasPassword && groupIndex !in unlockedGroupIndices
    }

    val browsingChannels: List<LiveChannelModel>
        get() {
            if (isGroupLocked(browsingGroupIndex)) return emptyList()
            return groups.getOrNull(browsingGroupIndex)?.channels.orEmpty()
        }
}

sealed interface LivePlayerCommand {
    data class PlayStream(
        val sessionId: Long,
        val groupIndex: Int,
        val channelIndex: Int,
        val sourceIndex: Int,
        val channelName: String,
        val url: String,
        val isSourceSwitchOnly: Boolean,
        val requestedPlayerType: Int? = null,
    ) : LivePlayerCommand

    data class ApplyScale(val scaleType: Int, val channelName: String) : LivePlayerCommand
    data class SaveTimeoutIndex(val index: Int) : LivePlayerCommand
    data class SavePreferenceToggle(val prefIndex: Int, val enabled: Boolean) : LivePlayerCommand
    data object StopPlayback : LivePlayerCommand
    data object ExitActivity : LivePlayerCommand
}

/**
 * Pure JVM state machine for Module 8 (Standalone Live TV Player with Dual Pure-Scrim Drawers).
 * Manages password-locked groups, lock-aware cross-group channel zapping, 3s channel info banner,
 * 5s drawer auto-hide (paused while password dialog is open), per-session connect-timeout & source
 * failover, stale callback isolation, real net-speed formatting, and strict Back hierarchy:
 * PasswordDialog -> Drawer -> ExitActivity.
 */
class LivePlayerStateMachine {

    var state: LivePlayerUiState = LivePlayerUiState()
        private set

    var sessionId: Long = 0L
        private set

    private var consecutiveSourceFailures: Int = 0
    private var consecutiveChannelFailures: Int = 0

    private var failedChannel: LiveChannelModel? = null

    fun retryFailedChannel(nowMs: Long): LivePlayerCommand? {
        val channel = failedChannel ?: return null
        return selectChannelFromDrawer(channel.groupIndex, channel.channelIndex, nowMs)
    }

    fun setLoading(message: String = "正在加载直播频道...") {
        state = state.copy(loadStatus = LiveLoadStatus.Loading(message))
    }

    fun setLoadError(message: String) {
        state = state.copy(
            loadStatus = LiveLoadStatus.Error(message),
            drawerMode = LiveDrawerMode.None,
            passwordPrompt = null,
        )
    }

    fun updatePreferences(prefs: LivePreferencesSnapshot) {
        state = state.copy(preferences = prefs)
    }

    fun updateClock(clockText: String) {
        state = state.copy(clockText = clockText)
    }

    fun updateNetSpeed(bytesPerSecond: Long) {
        state = state.copy(netSpeedText = formatNetSpeed(bytesPerSecond))
    }

    fun onChannelsLoaded(
        groups: List<LiveGroupModel>,
        lastChannelName: String,
        nowMs: Long,
    ): LivePlayerCommand? {
        if (groups.isEmpty() || groups.all { it.channels.isEmpty() }) {
            sessionId++
            failedChannel = null
            state = state.copy(
                loadStatus = LiveLoadStatus.Empty("当前配置暂无可用直播频道"),
                groups = emptyList(),
                playingGroupIndex = -1,
                playingChannelIndex = -1,
                drawerMode = LiveDrawerMode.None,
                passwordPrompt = null,
                streamErrorBanner = null,
            )
            return null
        }

        var targetGroup = -1
        var targetChannel = -1
        if (lastChannelName.isNotBlank()) {
            outer@ for (g in groups) {
                for (c in g.channels) {
                    if (c.channelName == lastChannelName && c.hasPlayableSource) {
                        targetGroup = g.groupIndex
                        targetChannel = c.channelIndex
                        break@outer
                    }
                }
            }
        }
        if (targetGroup < 0) {
            val firstPlayableUnlocked = groups.asSequence()
                .filter { !it.hasPassword }
                .flatMap { g ->
                    g.channels.asSequence()
                        .filter { it.hasPlayableSource }
                        .map { g.groupIndex to it.channelIndex }
                }
                .firstOrNull()
            if (firstPlayableUnlocked != null) {
                targetGroup = firstPlayableUnlocked.first
                targetChannel = firstPlayableUnlocked.second
            } else {
                val firstLockedGroup = groups.firstOrNull { g ->
                    g.hasPassword && g.channels.any { it.hasPlayableSource }
                }
                if (firstLockedGroup != null) {
                    val lockedTargetChannel = firstLockedGroup.channels.firstOrNull { it.hasPlayableSource }?.channelIndex ?: 0
                    state = state.copy(
                        loadStatus = LiveLoadStatus.Ready,
                        groups = groups,
                        playingGroupIndex = -1,
                        playingChannelIndex = -1,
                        browsingGroupIndex = firstLockedGroup.groupIndex,
                        drawerMode = LiveDrawerMode.ChannelDrawer,
                        passwordPrompt = null,
                        streamErrorBanner = null,
                    )
                    openPasswordPrompt(firstLockedGroup.groupIndex, pendingChannelIndex = lockedTargetChannel)
                    return null
                } else {
                    sessionId++
                    failedChannel = null
                    state = state.copy(
                        loadStatus = LiveLoadStatus.Empty("当前配置暂无可用直播线路"),
                        groups = groups,
                        playingGroupIndex = -1,
                        playingChannelIndex = -1,
                        drawerMode = LiveDrawerMode.None,
                        passwordPrompt = null,
                        streamErrorBanner = null,
                    )
                    return null
                }
            }
        }

        state = state.copy(
            loadStatus = LiveLoadStatus.Ready,
            groups = groups,
            browsingGroupIndex = targetGroup,
            drawerMode = LiveDrawerMode.None,
            passwordPrompt = null,
            streamErrorBanner = null,
        )

        return if (state.isGroupLocked(targetGroup)) {
            state = state.copy(drawerMode = LiveDrawerMode.ChannelDrawer)
            openPasswordPrompt(targetGroup, pendingChannelIndex = targetChannel)
            null
        } else {
            startPlaying(targetGroup, targetChannel, sourceIndex = 0, isSourceSwitchOnly = false, nowMs = nowMs)
        }
    }

    private fun startPlaying(
        groupIndex: Int,
        channelIndex: Int,
        sourceIndex: Int,
        isSourceSwitchOnly: Boolean,
        nowMs: Long,
    ): LivePlayerCommand? {
        if (state.isGroupLocked(groupIndex)) return null
        val group = state.groups.getOrNull(groupIndex) ?: return null
        val channel = group.channels.getOrNull(channelIndex) ?: return null
        val playableIndices = channel.playableSourceIndices()
        // Unconditionally invalidate previous session before checking target sources (#157)
        sessionId++
        if (playableIndices.isEmpty()) {
            failedChannel = channel
            consecutiveSourceFailures = 0
            state = state.copy(
                playingGroupIndex = groupIndex,
                playingChannelIndex = channelIndex,
                playingSourceIndex = 0,
                browsingGroupIndex = groupIndex,
                channelBannerText = null,
                channelBannerExpiresAtMs = 0L,
                drawerMode = LiveDrawerMode.None,
                drawerAutoHideAtMs = 0L,
                connectTimeoutAtMs = 0L,
                isBuffering = false,
                streamErrorBanner = "频道「${channel.channelName}」暂无可用线路，请切换频道或重试",
            )
            return LivePlayerCommand.StopPlayback
        }
        failedChannel = null
        val clampedSource = if (sourceIndex in channel.sourceUrls.indices && channel.sourceUrls[sourceIndex].isNotBlank()) {
            sourceIndex
        } else {
            playableIndices.first()
        }
        if (!isSourceSwitchOnly) {
            consecutiveSourceFailures = 0
        }
        val sourceLabel = channel.sourceLabel(clampedSource)
        val banner = String.format(
            Locale.US,
            "%d %s · %s (%d/%d)",
            channel.channelNum,
            channel.channelName,
            sourceLabel,
            playableIndices.indexOf(clampedSource) + 1,
            playableIndices.size,
        )

        state = state.copy(
            playingGroupIndex = groupIndex,
            playingChannelIndex = channelIndex,
            playingSourceIndex = clampedSource,
            browsingGroupIndex = groupIndex,
            channelBannerText = banner,
            channelBannerExpiresAtMs = nowMs + CHANNEL_BANNER_TIMEOUT_MS,
            connectTimeoutAtMs = nowMs + state.preferences.timeoutMs,
            isBuffering = true,
            streamErrorBanner = null,
        )
        return LivePlayerCommand.PlayStream(
            sessionId = sessionId,
            groupIndex = groupIndex,
            channelIndex = channelIndex,
            sourceIndex = clampedSource,
            channelName = channel.channelName,
            url = channel.sourceUrls[clampedSource],
            isSourceSwitchOnly = isSourceSwitchOnly,
        )
    }

    fun openChannelDrawer(nowMs: Long) {
        if (state.loadStatus != LiveLoadStatus.Ready) return
        val browseGroup = if (state.playingGroupIndex >= 0) state.playingGroupIndex else 0
        state = state.copy(
            drawerMode = LiveDrawerMode.ChannelDrawer,
            browsingGroupIndex = browseGroup,
            drawerAutoHideAtMs = nowMs + DRAWER_TIMEOUT_MS,
        )
    }

    fun openSettingDrawer(nowMs: Long) {
        if (!state.canOpenSettingsMenu) return
        state = state.copy(
            drawerMode = LiveDrawerMode.SettingDrawer,
            selectedSettingCategory = LiveSettingCategory.SourceLine,
            drawerAutoHideAtMs = nowMs + DRAWER_TIMEOUT_MS,
        )
    }

    fun toggleChannelDrawer(nowMs: Long) {
        if (state.drawerMode == LiveDrawerMode.ChannelDrawer) {
            closeDrawers()
        } else {
            openChannelDrawer(nowMs)
        }
    }

    fun toggleSettingDrawer(nowMs: Long) {
        if (state.drawerMode == LiveDrawerMode.SettingDrawer) {
            closeDrawers()
        } else {
            openSettingDrawer(nowMs)
        }
    }

    fun closeDrawers() {
        state = state.copy(
            drawerMode = LiveDrawerMode.None,
            drawerAutoHideAtMs = 0L,
        )
    }

    fun touchDrawerInteraction(nowMs: Long) {
        if (state.drawerMode != LiveDrawerMode.None && state.passwordPrompt == null) {
            state = state.copy(drawerAutoHideAtMs = nowMs + DRAWER_TIMEOUT_MS)
        }
    }

    fun selectBrowsingGroup(groupIndex: Int, nowMs: Long) {
        val group = state.groups.getOrNull(groupIndex) ?: return
        state = state.copy(browsingGroupIndex = groupIndex)
        if (state.isGroupLocked(groupIndex)) {
            openPasswordPrompt(groupIndex, pendingChannelIndex = -1)
        } else {
            touchDrawerInteraction(nowMs)
        }
    }

    fun openPasswordPrompt(groupIndex: Int, pendingChannelIndex: Int) {
        val group = state.groups.getOrNull(groupIndex) ?: return
        // Pause drawer auto-hide while user is typing password
        state = state.copy(
            passwordPrompt = LivePasswordPrompt(
                groupIndex = groupIndex,
                groupName = group.groupName,
                pendingChannelIndex = pendingChannelIndex,
                errorMessage = null,
            ),
            drawerAutoHideAtMs = 0L,
        )
    }

    fun submitGroupPassword(input: String, nowMs: Long): LivePlayerCommand? {
        val prompt = state.passwordPrompt ?: return null
        val group = state.groups.getOrNull(prompt.groupIndex) ?: return null
        if (input != group.password) {
            state = state.copy(
                passwordPrompt = prompt.copy(errorMessage = "密码错误，请重试"),
            )
            return null
        }

        val updatedUnlocked = state.unlockedGroupIndices + prompt.groupIndex
        state = state.copy(
            unlockedGroupIndices = updatedUnlocked,
            browsingGroupIndex = prompt.groupIndex,
            passwordPrompt = null,
            drawerAutoHideAtMs = if (state.drawerMode != LiveDrawerMode.None) nowMs + DRAWER_TIMEOUT_MS else 0L,
        )
        return if (prompt.pendingChannelIndex >= 0 && group.channels.isNotEmpty()) {
            val chIdx = prompt.pendingChannelIndex.coerceIn(0, group.channels.lastIndex)
            startPlaying(prompt.groupIndex, chIdx, sourceIndex = 0, isSourceSwitchOnly = false, nowMs = nowMs)
        } else {
            null
        }
    }

    fun cancelPasswordPrompt(nowMs: Long) {
        if (state.passwordPrompt == null) return
        state = state.copy(
            passwordPrompt = null,
            drawerAutoHideAtMs = if (state.drawerMode != LiveDrawerMode.None) nowMs + DRAWER_TIMEOUT_MS else 0L,
        )
    }

    fun selectChannelFromDrawer(groupIndex: Int, channelIndex: Int, nowMs: Long): LivePlayerCommand? {
        if (state.isGroupLocked(groupIndex)) {
            openPasswordPrompt(groupIndex, pendingChannelIndex = channelIndex)
            return null
        }
        consecutiveChannelFailures = 0
        touchDrawerInteraction(nowMs)
        return startPlaying(groupIndex, channelIndex, sourceIndex = 0, isSourceSwitchOnly = false, nowMs = nowMs)
    }

    fun zapChannel(rawDirection: Int, nowMs: Long, respectReversePreference: Boolean = true): LivePlayerCommand? {
        if (rawDirection == 0 || state.groups.isEmpty()) return null
        val dir = if (respectReversePreference && state.preferences.channelReverse) -rawDirection else rawDirection
        val (nextGroup, nextChannel) = resolveNextChannel(dir) ?: return null
        consecutiveChannelFailures = 0
        return startPlaying(nextGroup, nextChannel, sourceIndex = 0, isSourceSwitchOnly = false, nowMs = nowMs)
    }

    fun switchSource(direction: Int, nowMs: Long): LivePlayerCommand? {
        val channel = state.currentChannel ?: return null
        val playable = channel.playableSourceIndices()
        if (playable.isEmpty()) return null
        if (playable.size == 1) {
            // Re-show channel info banner even when only 1 line exists
            val sourceLabel = channel.sourceLabel(playable.first())
            state = state.copy(
                channelBannerText = "${channel.channelNum} ${channel.channelName} · $sourceLabel (1/1)",
                channelBannerExpiresAtMs = nowMs + CHANNEL_BANNER_TIMEOUT_MS,
            )
            return null
        }
        val nextSource = playable[Math.floorMod(playable.indexOf(state.playingSourceIndex) + direction, playable.size)]
        consecutiveChannelFailures = 0
        consecutiveSourceFailures = 0
        return startPlaying(
            groupIndex = state.playingGroupIndex,
            channelIndex = state.playingChannelIndex,
            sourceIndex = nextSource,
            isSourceSwitchOnly = true,
            nowMs = nowMs,
        )
    }

    fun selectSettingCategory(category: LiveSettingCategory, nowMs: Long) {
        state = state.copy(selectedSettingCategory = category)
        touchDrawerInteraction(nowMs)
    }

    fun selectSourceIndexFromSettings(sourceIndex: Int, nowMs: Long): LivePlayerCommand? {
        val channel = state.currentChannel ?: return null
        val isRetryingFromError = state.streamErrorBanner != null
        if ((!isRetryingFromError && sourceIndex == state.playingSourceIndex) ||
            sourceIndex !in channel.sourceUrls.indices ||
            channel.sourceUrls[sourceIndex].isBlank()
        ) {
            touchDrawerInteraction(nowMs)
            return null
        }
        consecutiveSourceFailures = 0
        consecutiveChannelFailures = 0
        touchDrawerInteraction(nowMs)
        return startPlaying(
            groupIndex = state.playingGroupIndex,
            channelIndex = state.playingChannelIndex,
            sourceIndex = sourceIndex,
            isSourceSwitchOnly = true,
            nowMs = nowMs,
        )
    }

    fun selectScaleFromSettings(scaleType: Int, nowMs: Long): LivePlayerCommand? {
        val channel = state.currentChannel ?: return null
        val normalized = scaleType.coerceIn(0, 5)
        state = state.copy(preferences = state.preferences.copy(scaleType = normalized))
        touchDrawerInteraction(nowMs)
        return LivePlayerCommand.ApplyScale(normalized, channel.channelName)
    }

    fun selectPlayerTypeFromSettings(playerType: Int, nowMs: Long): LivePlayerCommand? {
        val channel = state.currentChannel ?: return null
        val normalized = if (playerType == PlayerType.SYSTEM) PlayerType.SYSTEM else PlayerType.MEDIA3
        consecutiveChannelFailures = 0
        val stream = startPlaying(channel.groupIndex, channel.channelIndex, state.playingSourceIndex, false, nowMs)
        if (stream !is LivePlayerCommand.PlayStream) return stream
        state = state.copy(preferences = state.preferences.copy(playerType = normalized))
        touchDrawerInteraction(nowMs)
        return stream.copy(requestedPlayerType = normalized)
    }

    fun selectTimeoutFromSettings(timeoutIndex: Int, nowMs: Long): LivePlayerCommand {
        val normalized = timeoutIndex.coerceIn(0, 5)
        state = state.copy(preferences = state.preferences.copy(timeoutIndex = normalized))
        touchDrawerInteraction(nowMs)
        return LivePlayerCommand.SaveTimeoutIndex(normalized)
    }

    fun togglePreferenceFromSettings(prefIndex: Int, nowMs: Long): LivePlayerCommand? {
        val p = state.preferences
        val (updated, enabled) = when (prefIndex) {
            0 -> p.copy(showTime = !p.showTime) to !p.showTime
            1 -> p.copy(showNetSpeed = !p.showNetSpeed) to !p.showNetSpeed
            2 -> p.copy(channelReverse = !p.channelReverse) to !p.channelReverse
            3 -> p.copy(crossGroup = !p.crossGroup) to !p.crossGroup
            else -> return null
        }
        state = state.copy(preferences = updated)
        touchDrawerInteraction(nowMs)
        return LivePlayerCommand.SavePreferenceToggle(prefIndex, enabled)
    }

    /**
     * Strict Back order: PasswordPrompt -> Drawer -> ExitActivity.
     */
    fun onBackPressed(nowMs: Long): LivePlayerCommand? {
        if (state.passwordPrompt != null) {
            cancelPasswordPrompt(nowMs)
            return null
        }
        if (state.drawerMode != LiveDrawerMode.None) {
            closeDrawers()
            return null
        }
        return LivePlayerCommand.ExitActivity
    }

    fun onEnginePlayStateChanged(
        session: Long,
        isPlaying: Boolean,
        isBuffering: Boolean,
        isErrorOrCompleted: Boolean,
        nowMs: Long,
    ): LivePlayerCommand? {
        if (session != sessionId || failedChannel != null) return null
        if (isPlaying) {
            consecutiveSourceFailures = 0
            consecutiveChannelFailures = 0
            state = state.copy(
                isBuffering = false,
                connectTimeoutAtMs = 0L,
                streamErrorBanner = null,
            )
            return null
        }
        if (isBuffering) {
            state = state.copy(
                isBuffering = true,
                connectTimeoutAtMs = nowMs + state.preferences.timeoutMs,
            )
            return null
        }
        if (isErrorOrCompleted) {
            return handleSourceFailureOrTimeout(nowMs)
        }
        return null
    }

    fun resumeConnectionDeadline(nowMs: Long) {
        if (state.connectTimeoutAtMs > 0L) state = state.copy(connectTimeoutAtMs = nowMs + state.preferences.timeoutMs)
    }

    fun onTick(nowMs: Long): LivePlayerCommand? {
        var next = state
        if (next.channelBannerText != null && next.channelBannerExpiresAtMs > 0L && nowMs >= next.channelBannerExpiresAtMs) {
            next = next.copy(channelBannerText = null, channelBannerExpiresAtMs = 0L)
        }
        // Never auto-hide drawer while password dialog is open
        if (next.drawerMode != LiveDrawerMode.None &&
            next.passwordPrompt == null && next.playingChannelIndex >= 0 &&
            next.drawerAutoHideAtMs > 0L &&
            nowMs >= next.drawerAutoHideAtMs
        ) {
            next = next.copy(drawerMode = LiveDrawerMode.None, drawerAutoHideAtMs = 0L)
        }
        state = next

        if (state.connectTimeoutAtMs > 0L && nowMs >= state.connectTimeoutAtMs && state.currentChannel != null) {
            state = state.copy(connectTimeoutAtMs = 0L)
            return handleSourceFailureOrTimeout(nowMs, timedOut = true)
        }
        return null
    }

    private fun handleSourceFailureOrTimeout(nowMs: Long, timedOut: Boolean = false): LivePlayerCommand? {
        val channel = state.currentChannel ?: return null
        val playableIndices = channel.playableSourceIndices()
        consecutiveSourceFailures++
        if (playableIndices.isNotEmpty() && consecutiveSourceFailures < playableIndices.size) {
            val currentPos = playableIndices.indexOf(state.playingSourceIndex).let { if (it < 0) 0 else it }
            val nextSource = playableIndices[(currentPos + 1) % playableIndices.size]
            return startPlaying(
                groupIndex = state.playingGroupIndex,
                channelIndex = state.playingChannelIndex,
                sourceIndex = nextSource,
                isSourceSwitchOnly = true,
                nowMs = nowMs,
            )
        }

        // All lines for current channel exhausted
        consecutiveSourceFailures = 0
        val totalUnlockedChannels = playableChannels().size
        if (totalUnlockedChannels <= 1 || consecutiveChannelFailures >= totalUnlockedChannels - 1) {
            failedChannel = channel
            val errorMsg = if (playableIndices.isNotEmpty()) {
                "频道「${channel.channelName}」全部线路连接失败，请切换频道或按菜单换线重试"
            } else {
                "频道「${channel.channelName}」暂无可用线路，请切换频道或重试"
            }
            state = state.copy(
                isBuffering = false,
                connectTimeoutAtMs = 0L,
                streamErrorBanner = errorMsg,
            )
            sessionId++
            return if (timedOut) LivePlayerCommand.StopPlayback else null
        }

        consecutiveChannelFailures++
        val dir = if (state.preferences.channelReverse) -1 else 1
        val (nextGroup, nextChannel) = resolveNextChannel(dir) ?: return null
        return startPlaying(nextGroup, nextChannel, sourceIndex = 0, isSourceSwitchOnly = false, nowMs = nowMs)
    }

    private fun playableChannels(): List<LiveChannelModel> = state.groups
        .filter { !state.isGroupLocked(it.groupIndex) &&
            (state.preferences.crossGroup || it.groupIndex == state.playingGroupIndex || state.playingGroupIndex < 0) }
        .flatMap { group -> group.channels.filter { it.hasPlayableSource } }

    private fun resolveNextChannel(direction: Int): Pair<Int, Int>? {
        val channels = playableChannels()
        if (channels.isEmpty()) return null
        val current = channels.indexOf(state.currentChannel)
        val step = if (direction > 0) 1 else -1
        val index = if (current < 0) 0 else Math.floorMod(current + step, channels.size)
        return channels[index].let { it.groupIndex to it.channelIndex }
    }

    companion object {
        const val CHANNEL_BANNER_TIMEOUT_MS: Long = 3_000L
        const val DRAWER_TIMEOUT_MS: Long = 5_000L

        val SCALE_LABELS = listOf("默认", "16:9", "4:3", "填充", "原始", "裁剪")
        val PLAYER_LABELS = listOf("系统", "Media3")
        val TIMEOUT_LABELS = listOf("5s", "10s", "15s", "20s", "25s", "30s")
        val PREF_LABELS = listOf("显示时间", "显示网速", "换台反转", "跨选分类")

        fun formatNetSpeed(bytesPerSecond: Long): String {
            if (bytesPerSecond < 0L) return "网速不可用"
            return if (bytesPerSecond < 1024L * 1024L) {
                String.format(Locale.US, "%.1f KB/s", bytesPerSecond / 1024.0)
            } else {
                String.format(Locale.US, "%.2f MB/s", bytesPerSecond / (1024.0 * 1024.0))
            }
        }
    }
}
