package xyz.doikki.videoplayer.player;

import android.content.Context;
import com.github.tvbox.osc.ui.compose.player.VodPlaybackCallbacks;
import java.util.ArrayDeque;
import org.mockito.InOrder;
import android.media.MediaPlayer;
import androidx.media3.common.C;
import androidx.media3.common.Player;
import androidx.media3.common.Tracks;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;
import org.junit.Test;
import android.widget.FrameLayout;
import java.lang.reflect.Field;
import xyz.doikki.videoplayer.exo.ExoMediaPlayer;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;
import static xyz.doikki.videoplayer.player.AbstractPlayer.MEDIA_INFO_RENDERING_START;

public class RenderingWiringTest {
    private final Context context = mock(Context.class);
    private final MediaPlayer platform = mock(MediaPlayer.class);
    private final AbstractPlayer.PlayerEventListener listener = mock(AbstractPlayer.PlayerEventListener.class, CALLS_REAL_METHODS);

    private AndroidMediaPlayer prepare(int trackType) {
        MediaPlayer.TrackInfo track = mock(MediaPlayer.TrackInfo.class);
        when(track.getTrackType()).thenReturn(trackType);
        when(platform.getTrackInfo()).thenReturn(new MediaPlayer.TrackInfo[]{track});
        AndroidMediaPlayer player = new AndroidMediaPlayer(context);
        player.mMediaPlayer = platform;
        player.setPlayerEventListener(listener);
        player.prepareAsync();
        return player;
    }

    @Test public void videoReportsOnceAfterPreparedForEachPrepare() {
        AndroidMediaPlayer player = prepare(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO);
        for (int attempt = 1; attempt <= 2; attempt++) {
            player.onPrepared(platform);
            verify(listener, times(attempt - 1)).onInfo(MEDIA_INFO_RENDERING_START, 0);
            player.onInfo(platform, MEDIA_INFO_RENDERING_START, 0);
            player.onInfo(platform, MEDIA_INFO_RENDERING_START, 0);
            verify(listener, times(attempt)).onInfo(MEDIA_INFO_RENDERING_START, 0);
            player.reset();
            player.prepareAsync();
        }
    }

    @Test public void queuedPreparedSeeksBeforeStartAndReplacementDropsBoth() throws Exception {
        ArrayDeque<Runnable> main = new ArrayDeque<>();
        VodPlaybackCallbacks callbacks = new VodPlaybackCallbacks(main::add, () -> true);
        AndroidMediaPlayer player = prepare(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_VIDEO);
        VideoView<AndroidMediaPlayer> view = mock(VideoView.class, CALLS_REAL_METHODS);
        Field guard = VideoView.class.getDeclaredField("mPrepareGuard");
        guard.setAccessible(true);
        guard.set(view, new PrepareLifecycleGuard());
        view.mMediaPlayer = player;
        view.mCurrentPosition = 4200;
        player.setPlayerEventListener(callbacks.engineListener(callbacks.begin(1), view));
        player.onPrepared(platform);
        verify(platform, never()).start();
        main.remove().run();
        InOrder order = inOrder(platform);
        order.verify(platform).seekTo(4200);
        order.verify(platform).start();

        player.prepareAsync();
        player.onPrepared(platform);
        callbacks.begin(1);
        main.remove().run();
        verify(platform, times(1)).seekTo(4200);
        verify(platform, times(1)).start();
    }

    @Test public void replayAfterAnErrorPreparesAgainButRejectsANewSourceError() throws Exception {
        VideoView<AndroidMediaPlayer> view = mock(VideoView.class, CALLS_REAL_METHODS);
        view.mMediaPlayer = mock(AndroidMediaPlayer.class);
        view.mPlayerContainer = mock(FrameLayout.class);
        Field guard = VideoView.class.getDeclaredField("mPrepareGuard");
        guard.setAccessible(true);
        guard.set(view, new PrepareLifecycleGuard());
        doNothing().when(view).addDisplay();
        doReturn(true).when(view).prepareDataSource();
        view.onError();
        view.replay(true);
        verify(view.mMediaPlayer).prepareAsync();
        assertEquals(VideoView.STATE_PREPARING, view.getCurrentPlayState());
        doAnswer(call -> { view.onError(); return true; }).when(view).prepareDataSource();
        view.replay(true);
        verify(view.mMediaPlayer, times(1)).prepareAsync();
        assertEquals(VideoView.STATE_ERROR, view.getCurrentPlayState());
    }

    @Test public void backgroundPreparedDoesNotPausePlatformAndAudioStartsOnResume() throws Exception {
        AndroidMediaPlayer player = prepare(MediaPlayer.TrackInfo.MEDIA_TRACK_TYPE_AUDIO);
        VideoView<AndroidMediaPlayer> view = mock(VideoView.class, CALLS_REAL_METHODS);
        view.mPlayerContainer = mock(FrameLayout.class);
        Field guard = VideoView.class.getDeclaredField("mPrepareGuard");
        guard.setAccessible(true);
        guard.set(view, new PrepareLifecycleGuard());
        view.mMediaPlayer = player;
        view.setPlayState(VideoView.STATE_PREPARING);
        player.setPlayerEventListener(view);
        view.pause();
        player.onPrepared(platform);
        verify(platform, never()).pause();
        verify(platform, never()).start();
        assertEquals(VideoView.STATE_PAUSED, view.getCurrentPlayState());
        assertFalse(view.hasRenderedFirstFrame());
        view.resume();
        verify(platform).start();
        assertTrue(view.hasRenderedFirstFrame());
    }

    @Test public void exoReadyAndBufferingEndWaitForVideoFrameOrPlayingAudioOnly() {
        ExoPlayer engine = mock(ExoPlayer.class);
        class Adapter extends ExoMediaPlayer {
            Adapter(Context context) { super(context); }
            void attach(ExoPlayer engine) {
                mInternalPlayer = engine;
                mMediaSource = mock(MediaSource.class);
            }
        }
        Adapter player = mock(Adapter.class, CALLS_REAL_METHODS);
        player.attach(engine);
        Tracks tracks = mock(Tracks.class);
        when(engine.getCurrentTracks()).thenReturn(tracks);
        when(tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)).thenReturn(true);
        when(tracks.containsType(C.TRACK_TYPE_VIDEO)).thenReturn(true);
        when(engine.getPlayWhenReady()).thenReturn(true);
        when(engine.isPlaying()).thenReturn(true);
        player.setPlayerEventListener(listener);
        player.prepareAsync();
        player.onPlaybackStateChanged(Player.STATE_READY);
        player.onPlaybackStateChanged(Player.STATE_BUFFERING);
        player.onPlaybackStateChanged(Player.STATE_READY);
        player.onEvents(engine, null);
        verify(listener).onPrepared();
        verify(listener, never()).onInfo(MEDIA_INFO_RENDERING_START, 0);
        player.onRenderedFirstFrame();
        player.onEvents(engine, null);
        player.onRenderedFirstFrame();
        player.onEvents(engine, null);
        verify(listener).onInfo(MEDIA_INFO_RENDERING_START, 0);

        player.prepareAsync();
        when(tracks.containsType(C.TRACK_TYPE_VIDEO)).thenReturn(false);
        when(engine.isPlaying()).thenReturn(false);
        player.onPlaybackStateChanged(Player.STATE_READY);
        player.onEvents(engine, null);
        verify(listener).onInfo(MEDIA_INFO_RENDERING_START, 0);
        when(engine.isPlaying()).thenReturn(true);
        player.onEvents(engine, null);
        verify(listener, times(2)).onInfo(MEDIA_INFO_RENDERING_START, 0);
    }
}
