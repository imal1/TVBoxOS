package com.github.tvbox.osc.ui.compose.player

import com.github.tvbox.osc.util.PlayerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VodPlayerStateMachineTest {

    @Test
    fun seekStep_clampsAtBoundariesAndHandlesUnknownDuration() {
        val sm = VodPlayerStateMachine()
        val s1 = sm.beginEpisode("测试影片", "第1集", hasPrev = false, hasNext = true, nowMs = 1_000L)

        // Unknown duration (0ms) displays --:-- and rejects seek cleanly
        assertTrue(sm.state.isUnknownDuration)
        assertEquals("--:--", sm.state.formattedDuration)
        assertNull(sm.onSeekStep(direction = 1, nowMs = 1_500L))

        // Valid 60s duration: +15s clamps at 60s, -15s clamps at 0s
        sm.onProgressUpdate(positionMs = 50_000L, durationMs = 60_000L, bufferedPercent = 80, session = s1)
        assertEquals("00:50", sm.state.formattedPosition)
        assertEquals("01:00", sm.state.formattedDuration)

        val seekFwd = sm.onSeekStep(direction = 1, nowMs = 2_000L)
        assertEquals(VodPlayerCommand.SeekTo(60_000L), seekFwd)
        assertEquals(60_000L, sm.state.seekPreview?.targetMs)

        // Repeated backward seeks accumulate and clamp at 0
        assertEquals(VodPlayerCommand.SeekTo(45_000L), sm.onSeekStep(-1, 2_100L))
        assertEquals(VodPlayerCommand.SeekTo(30_000L), sm.onSeekStep(-1, 2_200L))
        assertEquals(VodPlayerCommand.SeekTo(15_000L), sm.onSeekStep(-1, 2_300L))
        assertEquals(VodPlayerCommand.SeekTo(0L), sm.onSeekStep(-1, 2_400L))
        assertEquals(VodPlayerCommand.SeekTo(0L), sm.onSeekStep(-1, 2_500L))

        // Preview expires after SEEK_PREVIEW_TIMEOUT_MS
        sm.onTick(2_500L + VodPlayerStateMachine.SEEK_PREVIEW_TIMEOUT_MS)
        assertNull(sm.state.seekPreview)
    }

    @Test
    fun overlayAutoHide_resetsOnInteractionAndExpiresWhilePaused() {
        val sm = VodPlayerStateMachine()
        val s1 = sm.beginEpisode("测试影片", "第1集", hasPrev = false, hasNext = true, nowMs = 0L)
        sm.onEnginePlayStateChanged(
            isPlaying = true,
            isPaused = false,
            isBuffering = false,
            isCompleted = false,
            isError = false,
            nowMs = 1_000L,
            session = s1,
        )
        assertEquals(VodOverlayMode.Controls, sm.state.overlayMode)

        // Touch at 4_000ms extends auto-hide to 9_000ms
        sm.touchInteraction(4_000L)
        sm.onTick(8_500L)
        assertEquals(VodOverlayMode.Controls, sm.state.overlayMode)
        sm.onTick(9_000L)
        assertEquals(VodOverlayMode.Hidden, sm.state.overlayMode)

        // Pausing does not pin the tools panel
        sm.showTools(10_000L)
        sm.onEnginePlayStateChanged(
            isPlaying = false,
            isPaused = true,
            isBuffering = false,
            isCompleted = false,
            isError = false,
            nowMs = 10_100L,
            session = s1,
        )
        sm.onTick(15_100L)
        assertEquals(VodOverlayMode.Hidden, sm.state.overlayMode)
        sm.showControls(20_000L)
        sm.onEnginePlayStateChanged(false, false, true, false, false, 24_900L, s1)
        sm.onTick(25_000L)
        assertEquals(VodOverlayMode.Hidden, sm.state.overlayMode)
        sm.onError("播放失败", s1)
        sm.onTick(99_000L)
        assertEquals(VodOverlayMode.Tools, sm.state.overlayMode)
    }

    @Test
    fun backPressed_dismissesOverlayBeforeExitingActivity() {
        val sm = VodPlayerStateMachine()
        sm.beginEpisode("测试影片", "第1集", hasPrev = false, hasNext = true, nowMs = 0L)
        sm.showTools(1_000L)

        assertNull(sm.onBackPressed())
        assertEquals(VodOverlayMode.Controls, sm.state.overlayMode)
        assertNull(sm.onBackPressed())
        assertEquals(VodOverlayMode.Hidden, sm.state.overlayMode)

        // Second Back exits activity back to DetailScreen
        assertEquals(VodPlayerCommand.ExitActivity, sm.onBackPressed())
    }

    @Test
    fun skipEndAndStaleSessionCallbacks_triggerNextExactlyOnceForActiveSession() {
        val sm = VodPlayerStateMachine()
        sm.updateConfig(VodPlayerConfigSnapshot(skipEndSec = 10))
        val s1 = sm.beginEpisode("测试影片", "第1集", hasPrev = false, hasNext = true, nowMs = 0L)

        // First crossing of skipEnd triggers PlayNext(removeProgress = true)
        val cmd1 = sm.onProgressUpdate(positionMs = 51_000L, durationMs = 60_000L, bufferedPercent = 100, session = s1)
        assertEquals(VodPlayerCommand.PlayNext(removeProgress = true), cmd1)
        // Second tick in same session does NOT re-trigger
        assertNull(sm.onProgressUpdate(positionMs = 52_000L, durationMs = 60_000L, bufferedPercent = 100, session = s1))

        // Starting episode 2 invalidates callbacks from episode 1
        val s2 = sm.beginEpisode("测试影片", "第2集", hasPrev = true, hasNext = false, nowMs = 5_000L)
        assertTrue(s2 > s1)
        assertNull(
            sm.onEnginePlayStateChanged(
                isPlaying = false,
                isPaused = false,
                isBuffering = false,
                isCompleted = true,
                isError = false,
                nowMs = 5_100L,
                session = s1,
            ),
        )
    }

    @Test
    fun playerOptionCycles_followAdr0001AndWrapCleanly() {
        val sm = VodPlayerStateMachine()
        sm.updateConfig(
            VodPlayerConfigSnapshot(
                playerType = PlayerType.MEDIA3,
                scaleType = 5,
                speed = 3.0f,
                skipStartSec = 595,
                skipStepSec = 10,
                mxInstalled = false,
                reexInstalled = false,
            ),
        )

        assertTrue(sm.cycleScale(100L).contains(VodPlayerCommand.ApplyScale(0)))
        assertTrue(sm.cycleSpeed(200L).contains(VodPlayerCommand.ApplySpeed(0.5f)))
        // With neither MX nor Reex installed, Media3 toggles only to System (never IJK)
        assertTrue(sm.cyclePlayerType(300L).contains(VodPlayerCommand.SwitchPlayer(PlayerType.SYSTEM)))
        assertEquals(PlayerType.SYSTEM, sm.state.config.playerType)
        // SkipStart wraps past 600s back to 0
        sm.cycleSkipStart(400L)
        assertEquals(0, sm.state.config.skipStartSec)

        // Parse row shown only when enabled and non-empty
        sm.updateParseOptions(showParseRow = true, parseChoices = emptyList())
        assertFalse(sm.state.showParseRow)
        sm.updateParseOptions(showParseRow = true, parseChoices = listOf(VodParseChoice("线路1", true)))
        assertTrue(sm.state.showParseRow)
    }

    @Test
    fun pausedSeekRebufferPreservesPausedStateUntilUserResumes() {
        val sm = VodPlayerStateMachine()
        val s1 = sm.beginEpisode("测试片", "第1集", false, true, 0L)
        sm.onProgressUpdate(positionMs = 2_000L, durationMs = 20_000L, bufferedPercent = 40, session = s1)
        // Playing -> Paused -> Hide overlay -> Right seek
        sm.onEnginePlayStateChanged(isPlaying = true, isPaused = false, isBuffering = false, isCompleted = false, isError = false, nowMs = 100L, session = s1)
        assertEquals(VodPlaybackStatus.Playing, sm.state.status)
        sm.onEnginePlayStateChanged(isPlaying = false, isPaused = true, isBuffering = false, isCompleted = false, isError = false, nowMs = 200L, session = s1)
        assertEquals(VodPlaybackStatus.Paused, sm.state.status)
        sm.hideOverlay()
        assertNotNull(sm.onSeekStep(1, 300L))

        // Engine enters buffering then STATE_BUFFERED while still paused (enginePlaying = false)
        sm.onEnginePlayStateChanged(isPlaying = false, isPaused = false, isBuffering = true, isCompleted = false, isError = false, nowMs = 350L, session = s1)
        assertEquals(VodPlaybackStatus.Buffering, sm.state.status)

        val bufferedPlaying = com.github.tvbox.osc.ui.activity.PlayActivity.isVodPlayingState(
            xyz.doikki.videoplayer.player.VideoView.STATE_BUFFERED,
            false,
        )
        val bufferedPaused = com.github.tvbox.osc.ui.activity.PlayActivity.isVodPausedState(
            xyz.doikki.videoplayer.player.VideoView.STATE_BUFFERED,
            false,
        )
        assertFalse(bufferedPlaying)
        assertTrue(bufferedPaused)
        sm.onEnginePlayStateChanged(
            isPlaying = bufferedPlaying,
            isPaused = bufferedPaused,
            isBuffering = false,
            isCompleted = false,
            isError = false,
            nowMs = 400L,
            session = s1,
        )
        // Button must still indicate paused ("播放"), NOT "暂停"
        assertEquals(VodPlaybackStatus.Paused, sm.state.status)

        // When user presses center to resume, enginePlaying becomes true and STATE_PLAYING transitions to Playing
        assertTrue(
            com.github.tvbox.osc.ui.activity.PlayActivity.isVodPlayingState(
                xyz.doikki.videoplayer.player.VideoView.STATE_BUFFERED,
                true,
            ),
        )
        sm.onEnginePlayStateChanged(isPlaying = true, isPaused = false, isBuffering = false, isCompleted = false, isError = false, nowMs = 500L, session = s1)
        assertEquals(VodPlaybackStatus.Playing, sm.state.status)
    }

    @Test
    fun hiddenOverlayUnknownDurationSeekShowsAndExpiresToast() {
        val sm = VodPlayerStateMachine()
        val s1 = sm.beginEpisode("直播感点播", "第1集", false, false, 0L)
        sm.onProgressUpdate(positionMs = 1_000L, durationMs = 0L, bufferedPercent = 0, session = s1)
        sm.hideOverlay()

        assertEquals(null, sm.onSeekStep(1, 1_000L))
        assertTrue(sm.state.statusToast.orEmpty().contains("时长未知"))
        assertTrue(sm.state.statusToastExpiresAtMs > 1_000L)

        // Toast stays visible before deadline, then expires automatically on tick
        sm.onTick(sm.state.statusToastExpiresAtMs - 1L)
        assertNotNull(sm.state.statusToast)
        sm.onTick(sm.state.statusToastExpiresAtMs)
        assertEquals(null, sm.state.statusToast)
    }
}
