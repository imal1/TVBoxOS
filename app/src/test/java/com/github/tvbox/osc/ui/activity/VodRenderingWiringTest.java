package com.github.tvbox.osc.ui.activity;

import android.os.SystemClock;
import com.github.tvbox.osc.ui.compose.player.*;
import org.junit.Test;
import org.mockito.MockedStatic;
import static org.mockito.Mockito.*;
import xyz.doikki.videoplayer.player.AbstractPlayer;
import xyz.doikki.videoplayer.player.VideoView;
import java.lang.reflect.Field;
import static org.junit.Assert.*;

public class VodRenderingWiringTest {
    private void set(PlayActivity activity, String name, Object value) throws Exception {
        Field field = PlayActivity.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(activity, value);
    }

    @Test public void sameSessionBufferedAndResumeWaitForRender() throws Exception {
        PlayActivity activity = mock(PlayActivity.class, CALLS_REAL_METHODS);
        VideoView view = mock(VideoView.class);
        VodEngineBridgeController bridge = mock(VodEngineBridgeController.class, CALLS_REAL_METHODS);
        VodPlayerStateMachine machine = new VodPlayerStateMachine();
        long session = machine.beginEpisode("片名", "第一集", false, false, 0);
        VodPlaybackCallbacks callbacks = new VodPlaybackCallbacks(Runnable::run, () -> true);
        set(activity, "callbacks", callbacks);
        set(activity, "mVideoView", view);
        set(activity, "mBridgeController", bridge);
        set(activity, "mStateMachine", machine);
        activity.bindEngineCallbacks(callbacks.begin(session));
        VodEngineBridgeController.Callbacks events = bridge.getCallbacks();
        try (MockedStatic<SystemClock> clock = mockStatic(SystemClock.class)) {
            events.onPlayStateChanged(VideoView.STATE_PREPARING);
            for (boolean playing : new boolean[]{true, false}) {
                when(view.isPlaying()).thenReturn(playing);
                events.onPlayStateChanged(VideoView.STATE_BUFFERED);
                assertEquals(VodPlaybackStatus.Buffering.INSTANCE, machine.getState().getStatus());
            }
            events.onPlayStateChanged(VideoView.STATE_PLAYING);
            assertEquals(VodPlaybackStatus.Buffering.INSTANCE, machine.getState().getStatus());
            when(view.hasRenderedFirstFrame()).thenReturn(true);
            events.onPlayStateChanged(VideoView.STATE_PLAYING);
            assertEquals(VodPlaybackStatus.Playing.INSTANCE, machine.getState().getStatus());
            events.onPlayStateChanged(VideoView.STATE_BUFFERED);
            assertEquals(VodPlaybackStatus.Paused.INSTANCE, machine.getState().getStatus());
        }
    }

    @Test public void backgroundEventsAndPausedSpeedCommandWaitForForegroundPlayback() throws Exception {
        PlayActivity activity = mock(PlayActivity.class, CALLS_REAL_METHODS);
        VideoView view = mock(VideoView.class);
        VodEngineBridgeController bridge = mock(VodEngineBridgeController.class, CALLS_REAL_METHODS);
        VodPlayerStateMachine machine = new VodPlayerStateMachine();
        long session = machine.beginEpisode("片名", "第一集", false, false, 0);
        VodPlaybackCallbacks callbacks = new VodPlaybackCallbacks(Runnable::run, () -> true);
        set(activity, "callbacks", callbacks);
        set(activity, "mVideoView", view);
        set(activity, "mBridgeController", bridge);
        set(activity, "mStateMachine", machine);
        activity.bindEngineCallbacks(callbacks.begin(session));
        VodEngineBridgeController.Callbacks events = bridge.getCallbacks();
        try (MockedStatic<SystemClock> clock = mockStatic(SystemClock.class)) {
            events.onPlayStateChanged(VideoView.STATE_PREPARED);
            when(view.isPlaying()).thenReturn(true);
            events.onPlayStateChanged(VideoView.STATE_BUFFERED);
            verify(view, never()).setSpeed(anyFloat());
            when(view.isPlaying()).thenReturn(false);
            set(activity, "resumed", true);
            events.onPlayStateChanged(VideoView.STATE_PAUSED);
            activity.executeCommand(machine.cycleSpeed(1L).get(0));
            verify(view, never()).setSpeed(anyFloat());
            when(view.isPlaying()).thenReturn(true);
            events.onPlayStateChanged(VideoView.STATE_PLAYING);
            events.onPlayStateChanged(VideoView.STATE_BUFFERED);
            verify(view).setSpeed(1.25f);
        }
    }

    @Test public void switchPlayerCarriesReplayUntilRendering() throws Exception {
        PlayActivity activity = mock(PlayActivity.class, CALLS_REAL_METHODS);
        doNothing().when(activity).play(anyBoolean());
        set(activity, "replayFromStart", true);
        VodPlayerCommand.SwitchPlayer command = new VodPlayerCommand.SwitchPlayer(0);
        activity.executeCommand(command);
        verify(activity).play(true);
        activity.onRenderingInfo(mock(VideoView.class), AbstractPlayer.MEDIA_INFO_RENDERING_START);
        activity.executeCommand(command);
        verify(activity).play(false);
    }

    @Test public void bufferingPreservesReplayAndBudgetUntilFirstRenderingEvent() throws Exception {
        PlayActivity activity = mock(PlayActivity.class, CALLS_REAL_METHODS);
        VideoView view = mock(VideoView.class);
        Field replay = PlayActivity.class.getDeclaredField("replayFromStart");
        Field retries = PlayActivity.class.getDeclaredField("autoRetryCount");
        replay.setAccessible(true);
        retries.setAccessible(true);
        replay.setBoolean(activity, true);
        retries.setInt(activity, 2);
        activity.onRenderingInfo(view, AbstractPlayer.MEDIA_INFO_BUFFERING_END);
        assertTrue(replay.getBoolean(activity));
        assertEquals(2, retries.getInt(activity));
        activity.onRenderingInfo(view, AbstractPlayer.MEDIA_INFO_RENDERING_START);
        assertFalse(replay.getBoolean(activity));
        assertEquals(0, retries.getInt(activity));
    }
}
