package xyz.doikki.videoplayer.player;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PrepareLifecycleGuardTest {

    @Test
    public void pausingDuringPreparePreventsAutoStartOnPreparedUntilResumed() {
        PrepareLifecycleGuard guard = new PrepareLifecycleGuard();
        guard.onStartPrepare();
        assertTrue(guard.shouldStartOnPrepared());

        // Activity enters background while stream is still preparing
        guard.onPauseDuringPrepare();
        assertTrue(guard.isPausedDuringPrepare());
        assertFalse(guard.shouldStartOnPrepared());

        // Delayed onPrepared arrives while in background -> must remain paused, no audio start
        assertTrue(guard.consumePausedOnPrepared());
        assertFalse(guard.isPausedDuringPrepare());
        assertFalse(guard.shouldStartOnPrepared());

        // User returns to foreground and resumes
        guard.onResume();
        assertTrue(guard.shouldStartOnPrepared());
    }

    @Test
    public void resumingBeforePreparedRestoresPlayWhenReady() {
        PrepareLifecycleGuard guard = new PrepareLifecycleGuard();
        guard.onStartPrepare();
        guard.onPauseDuringPrepare();
        assertTrue(guard.isPausedDuringPrepare());

        guard.onResume();
        assertFalse(guard.isPausedDuringPrepare());
        assertTrue(guard.shouldStartOnPrepared());
        assertFalse(guard.consumePausedOnPrepared());
    }

    @Test
    public void dataSourceFailureBlocksSubsequentPrepareAsync() {
        PrepareLifecycleGuard guard = new PrepareLifecycleGuard();
        guard.onBeginDataSource();
        assertTrue(guard.canPrepareAsync());

        guard.onDataSourceFailed();
        assertFalse(guard.canPrepareAsync());

        // Resetting for next attempt clears the failure flag
        guard.onBeginDataSource();
        assertTrue(guard.canPrepareAsync());
    }
}
