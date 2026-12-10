package xyz.doikki.videoplayer.exo;

import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;
import java.util.ArrayList;
import java.util.List;
import org.junit.Before;
import org.junit.Test;
import org.mockito.InOrder;
import xyz.doikki.videoplayer.player.AbstractPlayer.PlayerEventListener;

import static androidx.media3.common.PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW;
import static androidx.media3.common.PlaybackException.ERROR_CODE_TIMEOUT;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

public class LiveWindowRecoveryTest {
    private final ExoPlayer engine = mock(ExoPlayer.class);
    private final ExoMediaPlayer player = mock(ExoMediaPlayer.class, CALLS_REAL_METHODS);
    private final PlayerEventListener events = mock(PlayerEventListener.class);
    private final List<Player.Listener> listeners = new ArrayList<>();

    @Before public void open() {
        player.mInternalPlayer = engine;
        player.mMediaSourceHelper = mock(ExoMediaSourceHelper.class);
        when(player.mMediaSourceHelper.getMediaSource(anyString(), isNull(), eq(false), any()))
                .thenReturn(mock(MediaSource.class));
        player.setPlayerEventListener(events);
        listeners.add(player); // The listener registered by initPlayer().
        doAnswer(call -> listeners.add(call.getArgument(0))).when(engine).addListener(any());
        doAnswer(call -> listeners.remove((Player.Listener) call.getArgument(0))).when(engine).removeListener(any());
        when(engine.isCurrentMediaItemLive()).thenReturn(true);
        player.setDataSource("first", null);
        player.prepareAsync();
        clearInvocations(engine);
    }

    private void deliver(List<Player.Listener> recipients, int code) {
        try (org.mockito.MockedStatic<android.os.SystemClock> clock = mockStatic(android.os.SystemClock.class)) {
            clock.when(android.os.SystemClock::elapsedRealtime).thenReturn(100L);
            PlaybackException error = new PlaybackException("test", null, code);
            for (Player.Listener listener : new ArrayList<>(recipients)) listener.onPlayerError(error);
        }
    }

    @Test public void liveWindowRecoversOnceThenReportsError() {
        deliver(listeners, ERROR_CODE_BEHIND_LIVE_WINDOW);
        InOrder actions = inOrder(engine);
        actions.verify(engine).seekToDefaultPosition();
        actions.verify(engine).prepare();
        verifyNoInteractions(events);
        deliver(listeners, ERROR_CODE_BEHIND_LIVE_WINDOW);
        verify(events).onError();
        verify(engine).seekToDefaultPosition();
        verify(engine).prepare();
    }

    @Test public void vodAndTimeoutUseExistingErrorCallback() {
        when(engine.isCurrentMediaItemLive()).thenReturn(false);
        deliver(listeners, ERROR_CODE_BEHIND_LIVE_WINDOW);
        when(engine.isCurrentMediaItemLive()).thenReturn(true);
        deliver(listeners, ERROR_CODE_TIMEOUT);
        verify(events, times(2)).onError();
        verify(engine, never()).seekToDefaultPosition();
        verify(engine, never()).prepare();
    }

    @Test public void newSourceRenewsAttemptAndIgnoresOldCallbacks() {
        List<Player.Listener> old = new ArrayList<>(listeners);
        deliver(old, ERROR_CODE_BEHIND_LIVE_WINDOW);
        player.setDataSource("second", null);
        deliver(old, ERROR_CODE_BEHIND_LIVE_WINDOW);
        player.prepareAsync();
        clearInvocations(engine);
        deliver(old, ERROR_CODE_BEHIND_LIVE_WINDOW);
        verify(engine, never()).prepare();
        deliver(listeners, ERROR_CODE_BEHIND_LIVE_WINDOW);
        verify(engine).seekToDefaultPosition();
        verify(engine).prepare();
        verifyNoInteractions(events);
    }

    private void verifyExit(Runnable exit) {
        List<Player.Listener> old = new ArrayList<>(listeners);
        exit.run();
        deliver(old, ERROR_CODE_BEHIND_LIVE_WINDOW);
        verify(engine, never()).seekToDefaultPosition();
        verify(engine, never()).prepare();
        verifyNoInteractions(events);
    }

    @Test public void stopIgnoresLateError() { verifyExit(player::stop); }
    @Test public void resetIgnoresLateError() { verifyExit(player::reset); }
    @Test public void releaseIgnoresLateError() { verifyExit(player::release); }
}
