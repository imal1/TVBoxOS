package xyz.doikki.videoplayer.exo;

import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DataSpec;
import androidx.media3.datasource.TransferListener;

import java.util.function.LongSupplier;

/** 当前媒体源的网络字节数。多个分片加载器可以同时回调。 */
final class MediaTransferRate implements TransferListener {
    private final LongSupplier clockMillis;
    private long sampleStart = -1;
    private long receivedBytes;
    private long lastRate = -1;

    MediaTransferRate(LongSupplier clockMillis) {
        this.clockMillis = clockMillis;
    }

    @Override public void onTransferInitializing(DataSource source, DataSpec spec, boolean network) {}

    @Override public synchronized void onTransferStart(DataSource source, DataSpec spec, boolean network) {
        if (network && sampleStart < 0) sampleStart = clockMillis.getAsLong();
    }

    @Override public synchronized void onBytesTransferred(DataSource source, DataSpec spec, boolean network, int bytes) {
        if (network) receivedBytes += bytes;
    }

    @Override public void onTransferEnd(DataSource source, DataSpec spec, boolean network) {}

    synchronized long bytesPerSecond() {
        if (sampleStart < 0) return -1;
        long now = clockMillis.getAsLong();
        long elapsed = now - sampleStart;
        if (elapsed > 0) {
            lastRate = receivedBytes * 1000 / elapsed;
            receivedBytes = 0;
            sampleStart = now;
        }
        return lastRate;
    }
}
