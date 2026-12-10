package xyz.doikki.videoplayer.player;

import android.content.Context;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import org.junit.Test;
import static org.mockito.Mockito.*;

public class SystemPlaybackSpeedTest {
    @Test public void backgroundPreparationAndPausedChangesWaitForExplicitStart() {
        AndroidMediaPlayer engine = new AndroidMediaPlayer(mock(Context.class));
        MediaPlayer platform = mock(MediaPlayer.class);
        PlaybackParams params = mock(PlaybackParams.class, RETURNS_SELF);
        when(platform.getPlaybackParams()).thenReturn(params);
        engine.mMediaPlayer = platform;
        engine.setPlayerEventListener(mock(AbstractPlayer.PlayerEventListener.class, CALLS_REAL_METHODS));
        engine.prepareAsync();
        engine.setSpeed(1.25f);
        engine.pause();
        engine.onPrepared(platform);
        engine.setSpeed(1.5f);
        verify(platform, never()).start();
        verify(platform, never()).setPlaybackParams(any());
        engine.start();
        verify(params).setSpeed(1.5f);
        verify(platform).setPlaybackParams(params);
        engine.pause();
        engine.setSpeed(2f);
        verify(platform).start();
        verify(platform).setPlaybackParams(params);
        engine.start();
        verify(params).setSpeed(2f);
        verify(platform, times(2)).setPlaybackParams(params);
    }
}
