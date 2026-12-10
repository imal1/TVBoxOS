package com.github.tvbox.osc.ui.compose.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigReadyCoordinatorTest {

    @Test
    fun cancellingFirstWaiterKeepsSharedStateLoadingUntilActualRequestFinishes() = runBlocking {
        val coordinator = ConfigReadyCoordinator()
        val success = ApiConfigLoadOutcome.Success("site", "站点")
        val finishUnderlyingRequest = CompletableDeferred<Unit>()
        var launchCount = 0

        val firstWaiter = launch {
            coordinator.load(
                refresh = false, loaded = { null },
                start = { onTerminal ->
                    launchCount++
                    this@runBlocking.launch {
                        finishUnderlyingRequest.await()
                        onTerminal(success)
                    }
                },
            )
        }
        yield()
        assertEquals(1, launchCount)

        // Search screen closes and cancels its coroutine while real config request is still in flight
        firstWaiter.cancel()
        firstWaiter.join()

        // A second consumer MUST wait for the real in-flight load instead of skipping and seeing 0 sources
        var secondCompleted = false
        val secondWaiter = launch {
            coordinator.load(
                refresh = false, loaded = { null },
                start = { error("Must not start a duplicate load while already Loading") },
            )
            secondCompleted = true
        }
        yield()
        assertFalse("Second waiter must not skip wait before actual config completes", secondCompleted)

        // Actual underlying config request reaches terminal state -> marks Ready and resumes waiter
        finishUnderlyingRequest.complete(Unit)
        secondWaiter.join()
        assertTrue(secondCompleted)
        assertEquals(success, coordinator.load(false, { null }) { error("unexpected reload") })
    }

    @Test fun sharedFailureAllowsRetryAndEmptyConfigIsTerminal() = runBlocking {
        val coordinator = ConfigReadyCoordinator()
        val error = ApiConfigLoadOutcome.Error("配置不可用")
        var oldCallback: ((ApiConfigLoadOutcome) -> Unit)? = null
        val waiter = async { coordinator.load(false, { null }) { oldCallback = it } }
        yield()
        val refreshed = kotlinx.coroutines.withTimeout(2000) {
            coordinator.load(true, { null }) { finish ->
                oldCallback!!(ApiConfigLoadOutcome.EmptyConfig)
                finish(error)
            }
        }
        assertEquals(error, refreshed)
        assertEquals(error, waiter.await())
        assertEquals(ApiConfigLoadOutcome.EmptyConfig, coordinator.load(false, { null }) {
            it(ApiConfigLoadOutcome.EmptyConfig)
        })
        assertEquals(ApiConfigLoadOutcome.EmptyConfig, coordinator.load(false, { null }) { error("unexpected retry") })
    }
}
