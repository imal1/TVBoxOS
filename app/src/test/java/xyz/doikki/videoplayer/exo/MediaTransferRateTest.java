package xyz.doikki.videoplayer.exo;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.junit.Assert.assertEquals;

public class MediaTransferRateTest {
    @Test public void sumsNetworkTransfersAndUsesActualElapsedTime() {
        AtomicLong now = new AtomicLong(50);
        MediaTransferRate rate = new MediaTransferRate(now::get);
        assertEquals(-1, rate.bytesPerSecond());
        rate.onTransferStart(null, null, true);
        rate.onBytesTransferred(null, null, true, 1024);
        rate.onTransferStart(null, null, true);
        rate.onBytesTransferred(null, null, true, 2048);
        rate.onBytesTransferred(null, null, false, 8192);
        now.addAndGet(1500);
        assertEquals(2048, rate.bytesPerSecond());
        now.addAndGet(1000);
        assertEquals(0, rate.bytesPerSecond());
    }

    @Test public void unsupportedAndLocalSourcesRemainUnavailable() {
        AtomicLong now = new AtomicLong();
        MediaTransferRate rate = new MediaTransferRate(now::get);
        rate.onTransferStart(null, null, false);
        rate.onBytesTransferred(null, null, false, 32768);
        now.addAndGet(1000);
        assertEquals(-1, rate.bytesPerSecond());
    }
}
