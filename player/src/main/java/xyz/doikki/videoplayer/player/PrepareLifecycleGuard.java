package xyz.doikki.videoplayer.player;

/**
 * Tracks prepare-phase pause intent and data-source failure gating so that:
 * 1) Backgrounding while PREPARING prevents auto-start when onPrepared fires later.
 * 2) A failed setDataSource stops subsequent prepareAsync() calls.
 */
public final class PrepareLifecycleGuard {
    private boolean pausedDuringPrepare;
    private boolean playWhenReady = true;
    private boolean dataSourceFailed;

    public void reset() {
        pausedDuringPrepare = false;
        playWhenReady = true;
        dataSourceFailed = false;
    }

    public void onBeginDataSource() {
        dataSourceFailed = false;
    }

    public void onDataSourceFailed() {
        dataSourceFailed = true;
    }

    public boolean canPrepareAsync() {
        return !dataSourceFailed;
    }

    public void onStartPrepare() {
        pausedDuringPrepare = false;
        playWhenReady = true;
    }

    public void onPauseDuringPrepare() {
        pausedDuringPrepare = true;
        playWhenReady = false;
    }

    public void onResume() {
        pausedDuringPrepare = false;
        playWhenReady = true;
    }

    public boolean isPausedDuringPrepare() {
        return pausedDuringPrepare;
    }

    public boolean shouldStartOnPrepared() {
        return playWhenReady && !pausedDuringPrepare;
    }

    public boolean consumePausedOnPrepared() {
        if (!pausedDuringPrepare) {
            return false;
        }
        pausedDuringPrepare = false;
        playWhenReady = false;
        return true;
    }
}
