package com.github.tvbox.osc.ui.compose.player;

import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import xyz.doikki.videoplayer.player.AbstractPlayer.PlayerEventListener;

/** A parser change invalidates outstanding work even when it belongs to the same episode. */
public final class VodPlaybackCallbacks {
    public static final class Token {
        public final long session;
        private Token(long session) { this.session = session; }
    }

    private final Executor main;
    private final BooleanSupplier alive;
    private Token current;

    public VodPlaybackCallbacks(Executor main, BooleanSupplier alive) {
        this.main = main;
        this.alive = alive;
    }

    public Token begin(long session) {
        return current = new Token(session);
    }

    public boolean accepts(Token token) {
        return token != null && token == current && alive.getAsBoolean();
    }

    public void dispatch(Token token, Runnable action) {
        main.execute(() -> { if (accepts(token)) action.run(); });
    }

    public PlayerEventListener engineListener(Token token, PlayerEventListener target) {
        return new PlayerEventListener() {
            public void onError() { dispatch(token, target::onError); }
            public void onCompletion() { dispatch(token, target::onCompletion); }
            public void onPrepared() { dispatch(token, target::onPrepared); }
            public void onInfo(int what, int extra) { dispatch(token, () -> target.onInfo(what, extra)); }
            public void onPrepared(Runnable afterPrepared) {
                dispatch(token, () -> {
                    target.onPrepared();
                    if (accepts(token)) afterPrepared.run();
                });
            }
            public void onVideoSizeChanged(int w, int h) { dispatch(token, () -> target.onVideoSizeChanged(w, h)); }
        };
    }
}
