package com.github.tvbox.osc.ui.compose.data

import com.github.tvbox.osc.data.RoomAccess
import com.github.tvbox.osc.data.StartupRecovery
import com.github.tvbox.osc.data.StartupState
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class StartupRecoveryTest {
    @Test fun slowRecoveryReturnsToCallerAndStartsServicesOnlyAfterSuccessfulRetry() = runBlocking {
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        var attempts = 0
        var initialized = 0
        val startup = StartupRecovery(CoroutineScope(Dispatchers.IO), {
            if (++attempts == 1) {
                entered.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                error("恢复失败")
            }
        }, { initialized++ })
        startup.start()
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        startup.start()
        assertEquals(StartupState.Checking, startup.state.value)
        assertEquals(0, initialized)
        release.countDown()
        withTimeout(3000) { startup.state.first { it is StartupState.Failed } }
        assertEquals(0, initialized)
        startup.start()
        withTimeout(3000) { startup.state.first { it == StartupState.Ready } }
        assertEquals(2, attempts)
        assertEquals(1, initialized)
    }

    @Test fun settingWriteWaitsOffCallerAndChecksTheRollbackMarkerBeforeWriting() = runBlocking {
        val marker = java.io.File.createTempFile("rollback", ".test")
        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val maintenance = async(Dispatchers.IO) {
            RoomAccess.withMaintenance {
                RoomAccess.duringRestore(marker) {
                    entered.countDown()
                    check(release.await(5, TimeUnit.SECONDS))
                }
            }
        }
        try {
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            var writes = 0
            val result = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
                runCatching { RoomAccess.withSettingsAccess { writes++ } }
            }
            assertFalse(result.isCompleted)
            assertEquals(0, writes)
            release.countDown()
            maintenance.await()
            assertTrue(result.await().isFailure)
            assertEquals(0, writes)
            marker.delete()
            RoomAccess.duringRestore(marker) { }
            RoomAccess.withSettingsAccess { writes++ }
            assertEquals(1, writes)
        } finally {
            release.countDown()
            maintenance.await()
            marker.delete()
            RoomAccess.duringRestore(marker) { }
        }
    }
}
