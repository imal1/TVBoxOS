package com.github.tvbox.osc.ui.compose.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LivePlayerStateMachineTest {

    @Test
    fun sparseLinesKeepUrlIndicesForSelectionAndUsePlayableCountForBanner() {
        val sm = LivePlayerStateMachine()
        val channel = LiveChannelModel(0, 0, 1, "频道", listOf("空", "高清"), listOf(" ", "a", "", "b"))
        val group = LiveGroupModel(0, "组", "", listOf(channel))
        val first = sm.onChannelsLoaded(listOf(group), "", 0) as LivePlayerCommand.PlayStream
        assertEquals(listOf(1, 3), channel.playableSourceIndices())
        assertEquals(2, channel.sourceCount)
        assertEquals(1, first.sourceIndex)
        assertEquals("1 频道 · 高清 (1/2)", sm.state.channelBannerText)
        assertNull(sm.selectSourceIndexFromSettings(2, 1))
        val second = sm.selectSourceIndexFromSettings(3, 2) as LivePlayerCommand.PlayStream
        assertEquals("b", second.url)
        assertEquals(3, sm.state.playingSourceIndex)
        assertEquals("1 频道 · 线路4 (2/2)", sm.state.channelBannerText)
        val retry = sm.onEnginePlayStateChanged(second.sessionId, false, false, true, 3) as LivePlayerCommand.PlayStream
        assertEquals(1, retry.sourceIndex)
        assertEquals("a", retry.url)
    }

    private fun sampleGroups(): List<LiveGroupModel> = listOf(
        LiveGroupModel(
            groupIndex = 0,
            groupName = "央视频道",
            password = "",
            channels = listOf(
                LiveChannelModel(0, 0, 1, "CCTV-1", listOf("线路1", "线路2"), listOf("http://a/1", "http://a/2")),
                LiveChannelModel(0, 1, 2, "CCTV-2", listOf("线路1"), listOf("http://a/3")),
            ),
        ),
        LiveGroupModel(
            groupIndex = 1,
            groupName = "私密分组",
            password = "123",
            channels = listOf(
                LiveChannelModel(1, 0, 3, "加密台1", listOf("线路1"), listOf("http://secret/1")),
            ),
        ),
        LiveGroupModel(
            groupIndex = 2,
            groupName = "地方台",
            password = "",
            channels = listOf(
                LiveChannelModel(2, 0, 4, "地方1", listOf("线路1"), listOf("http://local/1")),
            ),
        ),
    )

    @Test
    fun passwordGroup_unlockCancelErrorAndLockAwareCrossGroupZapping() {
        val sm = LivePlayerStateMachine()
        sm.updatePreferences(LivePreferencesSnapshot(crossGroup = true))
        val firstCmd = sm.onChannelsLoaded(sampleGroups(), lastChannelName = "", nowMs = 0L) as LivePlayerCommand.PlayStream
        assertEquals("CCTV-1", firstCmd.channelName)

        // Cross-group zap from CCTV-2 must SKIP locked group 1 and land on group 2 ("地方1")
        sm.zapChannel(1, nowMs = 100L) // CCTV-2
        val across = sm.zapChannel(1, nowMs = 200L) as LivePlayerCommand.PlayStream
        assertEquals(2, across.groupIndex)
        assertEquals("地方1", across.channelName)

        // Selecting locked group opens password prompt; wrong password keeps it locked
        sm.openChannelDrawer(nowMs = 300L)
        sm.selectBrowsingGroup(1, nowMs = 350L)
        assertNotNull(sm.state.passwordPrompt)
        assertTrue(sm.state.browsingChannels.isEmpty())

        assertNull(sm.submitGroupPassword("wrong", nowMs = 400L))
        assertTrue(sm.state.isGroupLocked(1))
        assertNotNull(sm.state.passwordPrompt?.errorMessage)

        // Back closes password prompt FIRST, keeping ChannelDrawer open
        assertNull(sm.onBackPressed(nowMs = 500L))
        assertNull(sm.state.passwordPrompt)
        assertEquals(LiveDrawerMode.ChannelDrawer, sm.state.drawerMode)
        assertTrue(sm.state.isGroupLocked(1))

        // Unlock with correct password allows channel list & cross-group entry
        sm.selectBrowsingGroup(1, nowMs = 600L)
        sm.submitGroupPassword("123", nowMs = 700L)
        assertFalse(sm.state.isGroupLocked(1))
        assertEquals(1, sm.state.browsingChannels.size)

        // Now Back closes drawer, second Back exits activity
        assertNull(sm.onBackPressed(nowMs = 800L))
        assertEquals(LiveDrawerMode.None, sm.state.drawerMode)
        assertEquals(LivePlayerCommand.ExitActivity, sm.onBackPressed(nowMs = 900L))
    }

    @Test
    fun timers_3sBanner_5sDrawerReset_andPasswordPausesAutoHide() {
        val sm = LivePlayerStateMachine()
        sm.onChannelsLoaded(sampleGroups(), lastChannelName = "", nowMs = 1_000L)
        assertNotNull(sm.state.channelBannerText)

        // 3s banner hides at 4_000ms
        sm.onTick(3_999L)
        assertNotNull(sm.state.channelBannerText)
        sm.onTick(4_000L)
        assertNull(sm.state.channelBannerText)

        // Open drawer at 5_000ms; interaction at 8_000ms extends auto-hide to 13_000ms
        sm.openChannelDrawer(5_000L)
        sm.touchDrawerInteraction(8_000L)
        sm.onTick(12_500L)
        assertEquals(LiveDrawerMode.ChannelDrawer, sm.state.drawerMode)

        // Opening password prompt pauses auto-hide indefinitely
        sm.selectBrowsingGroup(1, 12_600L)
        sm.onTick(99_000L)
        assertEquals(LiveDrawerMode.ChannelDrawer, sm.state.drawerMode)
        assertNotNull(sm.state.passwordPrompt)

        // Cancelling password prompt restarts 5s drawer timer
        sm.cancelPasswordPrompt(100_000L)
        sm.onTick(104_999L)
        assertEquals(LiveDrawerMode.ChannelDrawer, sm.state.drawerMode)
        sm.onTick(105_000L)
        assertEquals(LiveDrawerMode.None, sm.state.drawerMode)
    }

    @Test
    fun timeoutFailover_switchesSourceThenChannelAndDropsStaleCallbacks() {
        val sm = LivePlayerStateMachine()
        sm.updatePreferences(LivePreferencesSnapshot(timeoutIndex = 0)) // 5s timeout
        val cmd1 = sm.onChannelsLoaded(sampleGroups(), lastChannelName = "", nowMs = 0L) as LivePlayerCommand.PlayStream
        assertEquals("http://a/1", cmd1.url)
        val oldSession = cmd1.sessionId

        // Connect timeout at 5_000ms switches to source 2 of CCTV-1
        val cmd2 = sm.onTick(5_000L) as LivePlayerCommand.PlayStream
        assertEquals("http://a/2", cmd2.url)
        assertTrue(cmd2.isSourceSwitchOnly)

        // Stale error callback from session 1 must be ignored
        assertNull(
            sm.onEnginePlayStateChanged(
                session = oldSession,
                isPlaying = false,
                isBuffering = false,
                isErrorOrCompleted = true,
                nowMs = 5_100L,
            ),
        )

        // Failure on source 2 exhausts CCTV-1 and advances to CCTV-2
        val cmd3 = sm.onEnginePlayStateChanged(
            session = cmd2.sessionId,
            isPlaying = false,
            isBuffering = false,
            isErrorOrCompleted = true,
            nowMs = 6_000L,
        ) as LivePlayerCommand.PlayStream
        assertEquals("CCTV-2", cmd3.channelName)
    }

    @Test
    fun timeoutRevokesEngineAndChangingPlayerStartsANewDeadline() {
        val sm = LivePlayerStateMachine()
        val group = sampleGroups().first()
        val channel = group.channels.first().copy(sourceUrls = listOf("a", " ", "c"))
        sm.onChannelsLoaded(listOf(group.copy(channels = listOf(channel))), "", 0)
        assertEquals(2, (sm.switchSource(1, 1) as LivePlayerCommand.PlayStream).sourceIndex)
        assertEquals(0, (sm.switchSource(1, 2) as LivePlayerCommand.PlayStream).sourceIndex)
        sm.onTick(sm.state.connectTimeoutAtMs)
        val expired = sm.sessionId
        assertEquals(LivePlayerCommand.StopPlayback, sm.onTick(sm.state.connectTimeoutAtMs))
        assertTrue(sm.sessionId > expired)
        val stopped = sm.sessionId
        val retry = sm.selectPlayerTypeFromSettings(0, 50_000) as LivePlayerCommand.PlayStream
        assertEquals(0, retry.requestedPlayerType)
        assertEquals("c", retry.url)
        assertTrue(retry.sessionId > stopped)
        sm.onEnginePlayStateChanged(expired, true, false, false, 50_001)
        assertTrue(sm.state.connectTimeoutAtMs > 50_000)
        sm.onEnginePlayStateChanged(sm.sessionId, true, false, false, 50_001)
        assertNull(sm.state.streamErrorBanner)
        assertEquals(0L, sm.state.connectTimeoutAtMs)
    }

    @Test
    fun lockedChannelsRequireAPlayableAddressAndKeepUnlockVisibleAfterCancel() {
        val group = sampleGroups().first().copy(password = "123")
        val sm = LivePlayerStateMachine()
        sm.onChannelsLoaded(listOf(group.copy(channels = group.channels.map { it.copy(sourceUrls = emptyList()) })), "", 0)
        assertTrue(sm.state.loadStatus is LiveLoadStatus.Empty)
        assertNull(sm.state.passwordPrompt)
        sm.onChannelsLoaded(listOf(group), "", 1)
        sm.cancelPasswordPrompt(2)
        sm.touchDrawerInteraction(3)
        sm.onTick(60_000)
        assertEquals(LiveDrawerMode.ChannelDrawer, sm.state.drawerMode)
    }

    private fun withBrokenChannel() = sampleGroups().let { groups ->
        val channels = groups.first().channels
        val broken = channels.last().copy(channelName = "坏台", sourceUrls = emptyList())
        listOf(groups.first().copy(channels = listOf(channels.first(), broken, channels.last().copy(channelIndex = 2)))) + groups.drop(1)
    }

    @Test
    fun zappingAndFailoverSkipChannelsWithoutStreams() {
        val sm = LivePlayerStateMachine()
        val first = sm.onChannelsLoaded(withBrokenChannel(), "", 0) as LivePlayerCommand.PlayStream
        val second = sm.onEnginePlayStateChanged(first.sessionId, false, false, true, 1) as LivePlayerCommand.PlayStream
        val next = sm.onEnginePlayStateChanged(second.sessionId, false, false, true, 2) as LivePlayerCommand.PlayStream
        assertEquals("CCTV-2", next.channelName)
        assertEquals("CCTV-1", (sm.zapChannel(-1, 3) as LivePlayerCommand.PlayStream).channelName)
    }

    @Test
    fun explicitlySelectedBadChannelRetainsItsOwnRetryTarget() {
        val sm = LivePlayerStateMachine()
        val playing = sm.onChannelsLoaded(withBrokenChannel(), "", 0) as LivePlayerCommand.PlayStream
        val oldSession = playing.sessionId
        val stopCmd = sm.selectChannelFromDrawer(0, 1, 1)
        assertEquals(LivePlayerCommand.StopPlayback, stopCmd)
        assertTrue("Switching to empty-line channel must invalidate previous session", sm.sessionId > oldSession)
        // Stale callbacks from old stream must be ignored
        assertNull(sm.onEnginePlayStateChanged(oldSession, isPlaying = true, isBuffering = false, isErrorOrCompleted = false, nowMs = 2))
        assertTrue(sm.state.streamErrorBanner.orEmpty().contains("坏台"))
        // Retry remains bound to empty-line channel and also emits StopPlayback
        assertEquals(LivePlayerCommand.StopPlayback, sm.retryFailedChannel(3))
        assertTrue(sm.state.streamErrorBanner.orEmpty().contains("坏台"))
        assertNull(sm.onTick(20_000))
    }

    @Test
    fun streamErrorWithPlayableSourcesAllowsMenuSettingsAndRetriesSameSource() {
        val sm = LivePlayerStateMachine()
        val singleChannelGroups = listOf(
            LiveGroupModel(
                groupIndex = 0,
                groupName = "单频道组",
                password = "",
                channels = listOf(
                    LiveChannelModel(0, 0, 1, "错误线路", listOf("线路1"), listOf("http://bad/1")),
                ),
            ),
        )
        val first = sm.onChannelsLoaded(singleChannelGroups, "", 0L) as LivePlayerCommand.PlayStream
        assertNull(sm.onEnginePlayStateChanged(first.sessionId, false, false, true, 100L))
        assertTrue(sm.state.streamErrorBanner.orEmpty().contains("按菜单换线重试"))
        assertTrue(sm.state.canOpenSettingsMenu)

        // Pressing MENU on stream error card opens SettingDrawer
        sm.toggleSettingDrawer(200L)
        assertEquals(LiveDrawerMode.SettingDrawer, sm.state.drawerMode)

        // Selecting even the same source index in error state triggers retry PlayStream
        val retry = sm.selectSourceIndexFromSettings(0, 300L) as LivePlayerCommand.PlayStream
        assertEquals("http://bad/1", retry.url)
        assertNull(sm.state.streamErrorBanner)

        // Empty-line error must NOT claim MENU line switch and must not open empty settings menu
        val smEmpty = LivePlayerStateMachine()
        smEmpty.onChannelsLoaded(withBrokenChannel(), "", 0L)
        smEmpty.selectChannelFromDrawer(0, 1, 10L)
        assertFalse(smEmpty.state.canOpenSettingsMenu)
        assertFalse(smEmpty.state.streamErrorBanner.orEmpty().contains("按菜单换线"))
    }

    @Test
    fun initialLoadSkipsUnplayableChannelsGuidesEmptyPlusLockedGroupAndRejectsAllUnplayable() {
        // 1. Memory channel and first channel have empty URLs -> skip to first actually playable unlocked channel
        val mixedGroups = listOf(
            LiveGroupModel(
                groupIndex = 0,
                groupName = "混合组",
                password = "",
                channels = listOf(
                    LiveChannelModel(0, 0, 1, "空记忆台", emptyList(), emptyList()),
                    LiveChannelModel(0, 1, 2, "空白URL台", listOf("线路1"), listOf("   ")),
                    LiveChannelModel(0, 2, 3, "可用台", listOf("线路1"), listOf("http://ok/1")),
                ),
            ),
        )
        val sm1 = LivePlayerStateMachine()
        val cmd1 = sm1.onChannelsLoaded(mixedGroups, lastChannelName = "空记忆台", nowMs = 0L) as LivePlayerCommand.PlayStream
        assertEquals("可用台", cmd1.channelName)

        // 2. First group is empty, second group is password-locked with playable channel -> prompt unlock instead of black Ready
        val emptyPlusLocked = listOf(
            LiveGroupModel(groupIndex = 0, groupName = "空分组", password = "", channels = emptyList()),
            LiveGroupModel(
                groupIndex = 1,
                groupName = "加密分组",
                password = "123",
                channels = listOf(
                    LiveChannelModel(1, 0, 1, "密台", listOf("线路1"), listOf("http://secret/1")),
                ),
            ),
        )
        val sm2 = LivePlayerStateMachine()
        assertNull(sm2.onChannelsLoaded(emptyPlusLocked, lastChannelName = "", nowMs = 0L))
        assertEquals(LiveLoadStatus.Ready, sm2.state.loadStatus)
        assertEquals(LiveDrawerMode.ChannelDrawer, sm2.state.drawerMode)
        assertNotNull(sm2.state.passwordPrompt)
        assertEquals(1, sm2.state.passwordPrompt?.groupIndex)

        // 3. All channels across all unlocked groups have no playable URLs -> explicit Empty status, NOT black Ready
        val allBroken = listOf(
            LiveGroupModel(
                groupIndex = 0,
                groupName = "坏分组",
                password = "",
                channels = listOf(
                    LiveChannelModel(0, 0, 1, "坏1", emptyList(), emptyList()),
                    LiveChannelModel(0, 1, 2, "坏2", listOf("空"), listOf("")),
                ),
            ),
        )
        val sm3 = LivePlayerStateMachine()
        assertNull(sm3.onChannelsLoaded(allBroken, lastChannelName = "", nowMs = 0L))
        assertTrue(sm3.state.loadStatus is LiveLoadStatus.Empty)
    }

    @Test
    fun preparedWithoutPlayingDoesNotResetConsecutiveFailures() {
        val sm = LivePlayerStateMachine()
        val twoLineSingleChannel = listOf(
            LiveGroupModel(
                groupIndex = 0,
                groupName = "双线组",
                password = "",
                channels = listOf(
                    LiveChannelModel(0, 0, 1, "闪退台", listOf("线1", "线2"), listOf("http://flaky/1", "http://flaky/2")),
                ),
            ),
        )
        val s1 = sm.onChannelsLoaded(twoLineSingleChannel, "", 0L) as LivePlayerCommand.PlayStream
        // Exercise LivePlayActivity's real Java state mapping for STATE_PREPARED
        val preparedIsPlaying = com.github.tvbox.osc.ui.activity.LivePlayActivity.isLivePlayingState(
            xyz.doikki.videoplayer.player.VideoView.STATE_PREPARED,
            true,
        )
        val preparedIsBuffering = com.github.tvbox.osc.ui.activity.LivePlayActivity.isLiveBufferingState(
            xyz.doikki.videoplayer.player.VideoView.STATE_PREPARED,
        )
        assertFalse(preparedIsPlaying)
        assertTrue(preparedIsBuffering)
        // Buffering/Prepared (not yet rendering/playing) followed immediately by error
        assertNull(sm.onEnginePlayStateChanged(s1.sessionId, isPlaying = preparedIsPlaying, isBuffering = preparedIsBuffering, isErrorOrCompleted = false, nowMs = 50L))
        val s2 = sm.onEnginePlayStateChanged(s1.sessionId, isPlaying = false, isBuffering = false, isErrorOrCompleted = true, nowMs = 100L) as LivePlayerCommand.PlayStream
        assertEquals(1, s2.sourceIndex)

        assertNull(sm.onEnginePlayStateChanged(s2.sessionId, isPlaying = false, isBuffering = true, isErrorOrCompleted = false, nowMs = 150L))
        // Second line also fails after prepared without ever playing -> must exhaust channel and show error card
        assertNull(sm.onEnginePlayStateChanged(s2.sessionId, isPlaying = false, isBuffering = false, isErrorOrCompleted = true, nowMs = 200L))
        assertNotNull(sm.state.streamErrorBanner)
    }

    @Test
    fun playbackKeysBelongToVisibleStatusCardAndPasswordDialog() {
        val sm = LivePlayerStateMachine()
        assertFalse(sm.state.handlesPlaybackKeys)
        sm.onChannelsLoaded(emptyList(), "", 0)
        assertFalse(sm.state.handlesPlaybackKeys)
        sm.setLoadError("失败")
        assertFalse(sm.state.handlesPlaybackKeys)
        sm.onChannelsLoaded(withBrokenChannel(), "", 1)
        assertTrue(sm.state.handlesPlaybackKeys)
        sm.openPasswordPrompt(1, -1)
        assertFalse(sm.state.handlesPlaybackKeys)
        sm.cancelPasswordPrompt(2)
        sm.selectChannelFromDrawer(0, 1, 3)
        assertFalse(sm.state.handlesPlaybackKeys)
    }

    @Test
    fun netSpeedFormatting_reportsUnavailableWhenUnsupported() {
        assertEquals("网速不可用", LivePlayerStateMachine.formatNetSpeed(-1L))
        assertEquals("512.0 KB/s", LivePlayerStateMachine.formatNetSpeed(512L * 1024L))
        assertEquals("2.50 MB/s", LivePlayerStateMachine.formatNetSpeed((2.5 * 1024 * 1024).toLong()))
    }
}
