package com.github.tvbox.osc.ui.compose.player;

import org.junit.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import xyz.doikki.videoplayer.player.AbstractPlayer.PlayerEventListener;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class VodPlaybackCallbacksTest {
    private final ArrayDeque<Runnable> main = new ArrayDeque<>();
    private boolean alive = true;
    private final VodPlaybackCallbacks callbacks = new VodPlaybackCallbacks(main::add, () -> alive);
    private final List<String> events = new ArrayList<>();

    // Both engines ultimately target the same VideoView, just as they do in PlayActivity.
    private final PlayerEventListener view = new PlayerEventListener() {
        public void onError() { events.add("retry"); }
        public void onCompletion() { events.add("next"); }
        public void onPrepared() { events.add("prepared"); }
        public void onInfo(int what, int extra) { events.add("info:" + what + ":" + extra); }
        public void onVideoSizeChanged(int w, int h) { events.add("size:" + w + ":" + h); }
    };

    @Test public void releasedEngineCannotRouteQueuedOrLateEventsToReplacement() {
        PlayerEventListener old = callbacks.engineListener(callbacks.begin(1), view);
        old.onCompletion();
        PlayerEventListener current = callbacks.engineListener(callbacks.begin(2), view);
        old.onError();
        old.onInfo(701, 2);
        old.onPrepared();
        old.onVideoSizeChanged(320, 240);
        current.onPrepared();
        current.onInfo(3, 7);
        current.onVideoSizeChanged(1920, 1080);
        current.onCompletion();
        current.onError();
        drainMain();
        assertEquals(Arrays.asList("prepared", "info:3:7", "size:1920:1080", "next", "retry"), events);
    }

    @Test public void changingParserForSameEpisodeDiscardsQueuedUrlAndLateFailure() {
        VodPlaybackCallbacks.Token first = callbacks.begin(1);
        callbacks.dispatch(first, () -> events.add("play old URL"));
        VodPlaybackCallbacks.Token replacement = callbacks.begin(1);
        callbacks.dispatch(first, () -> events.add("retry old parser"));
        callbacks.dispatch(replacement, () -> events.add("play new URL"));
        drainMain();
        assertEquals(Arrays.asList("play new URL"), events);
    }

    @Test public void destroyedOrRecreatedActivityRejectsPendingResultsEvenWithSameEpisodeNumber() {
        VodPlaybackCallbacks.Token first = callbacks.begin(1);
        callbacks.dispatch(first, () -> events.add("start external player"));
        callbacks.engineListener(first, view).onError();
        alive = false;
        drainMain();
        VodPlaybackCallbacks recreated = new VodPlaybackCallbacks(main::add, () -> true);
        recreated.begin(1);
        recreated.dispatch(first, () -> events.add("retained source result"));
        drainMain();
        assertTrue(events.isEmpty());
    }

    private void drainMain() {
        while (!main.isEmpty()) main.remove().run();
    }
}
