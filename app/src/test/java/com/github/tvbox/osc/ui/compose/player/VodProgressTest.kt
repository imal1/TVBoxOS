package com.github.tvbox.osc.ui.compose.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import xyz.doikki.videoplayer.controller.BaseVideoController
import org.junit.Test

class VodProgressTest {
    @Test fun replayOverridesReleaseAndIntroOnceAndSavesOnlyToTheBoundEpisode() {
        val writes = mutableListOf<Long>()
        val progress = VodEpisodeProgress(73_000L, 5_000L, true) { writes.add(it) }
        assertEquals(0L, progress.getSavedProgress("one"))
        assertEquals(5_000L, progress.getSavedProgress("one"))
        progress.saveProgress("changed-url", 81_000L)
        assertEquals(81_000L, progress.getSavedProgress("one"))
        assertEquals(listOf(0L, 81_000L), writes)
    }

    @Test fun longEngineTimesReachEndSkipWithoutNarrowing() {
        val sm = VodPlayerStateMachine()
        sm.beginEpisode("电影", "1", false, true, 0L)
        sm.updateConfig(VodPlayerConfigSnapshot(skipEndSec = 10))
        val callbacks = object : VodEngineBridgeController.Callbacks {
            override fun onPlayStateChanged(playState: Int) {}
            override fun onSingleTap() {}
            override fun onProgressChanged(durationMs: Long, positionMs: Long, bufferedPercent: Int) {
                assertEquals(null, sm.onProgressUpdate(positionMs, durationMs, bufferedPercent))
            }
        }
        callbacks.engineProgress(-9223372036854775807L, 100L, 25)
        assertEquals("--:--", sm.state.formattedDuration)
        callbacks.engineProgress(4_000_000_000L, 3_000_000_000L, 90)
        assertEquals(4_000_000_000L, sm.state.durationMs)
        assertEquals(3_000_000_000L, sm.state.positionMs)
    }

    @Test fun javaBaseVideoControllerPathPreservesLongDurationAndNormalizesTimeUnset() {
        val sm = VodPlayerStateMachine()
        sm.beginEpisode("长视频", "第1集", false, true, 0L)
        val received = mutableListOf<Pair<Long, Long>>()
        val callbacks = object : VodEngineBridgeController.Callbacks {
            override fun onPlayStateChanged(playState: Int) {}
            override fun onSingleTap() {}
            override fun onProgressChanged(durationMs: Long, positionMs: Long, bufferedPercent: Int) {
                received.add(durationMs to positionMs)
                sm.onProgressUpdate(positionMs, durationMs, bufferedPercent)
            }
        }
        val listener = BaseVideoController.ProgressListener { duration, position ->
            callbacks.engineProgress(duration, position, 80)
        }
        assertEquals(0L, BaseVideoController.dispatchProgress(Long.MIN_VALUE + 1, -50L, emptyList(), listener))
        assertEquals(0L to 0L, received.last())
        assertEquals("--:--", sm.state.formattedDuration)

        val longDuration = 4_000_000_000L
        val longPosition = 3_000_000_000L
        assertEquals(longPosition, BaseVideoController.dispatchProgress(longDuration, longPosition, emptyList(), listener))
        assertEquals(longDuration to longPosition, received.last())
        assertEquals(longDuration, sm.state.durationMs)
        assertEquals(longPosition, sm.state.positionMs)
    }

    @Test fun timelineConfirmShowsTimedHintUntilDurationIsKnown() {
        val sm = VodPlayerStateMachine()
        sm.onProgressUpdate(321L, 0L, 25)
        assertFalse(sm.onTimelineConfirm(false, 100L))
        assertEquals("当前流时长未知，暂不支持快进快退", sm.state.statusToast)
        assertEquals(321L, sm.state.positionMs)
        assertEquals(null, sm.state.seekPreview)
        sm.onTick(100L + VodPlayerStateMachine.SEEK_PREVIEW_TIMEOUT_MS)
        assertEquals(null, sm.state.statusToast)
        sm.onProgressUpdate(321L, 1000L, 25)
        assertTrue(sm.onTimelineConfirm(false, 2000L))
        assertFalse(sm.onTimelineConfirm(true, 2001L))
    }

}
