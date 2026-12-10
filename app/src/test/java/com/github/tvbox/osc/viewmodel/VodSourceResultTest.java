package com.github.tvbox.osc.viewmodel;

import androidx.lifecycle.MutableLiveData;

import com.github.tvbox.osc.ui.compose.player.VodPlaybackCallbacks;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class VodSourceResultTest {
    @Test public void failedLookupsOfSameUrlCarryTheirOwnRequestThroughPlayResult() {
        SourceViewModel source = new SourceViewModel();
        List<SourceViewModel.PlayResult> results = new ArrayList<>();
        source.playResult = new MutableLiveData<SourceViewModel.PlayResult>() {
            @Override public void postValue(SourceViewModel.PlayResult value) { results.add(value); }
        };
        VodPlaybackCallbacks callbacks = new VodPlaybackCallbacks(Runnable::run, () -> true);
        VodPlaybackCallbacks.Token old = callbacks.begin(1);
        source.getPlay("missing-source", "line", "episode", "same-url", old);
        VodPlaybackCallbacks.Token retry = callbacks.begin(2);
        source.getPlay("missing-source", "line", "episode", "same-url", retry);
        assertEquals(2, results.size());
        assertSame(old, results.get(0).token);
        assertSame(retry, results.get(1).token);
        assertNull(results.get(0).info);
        assertNull(results.get(1).info);
    }
}
