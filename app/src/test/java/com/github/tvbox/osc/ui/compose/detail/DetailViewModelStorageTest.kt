package com.github.tvbox.osc.ui.compose.detail

import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.ui.compose.data.FetchedDetailBundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class DetailViewModelStorageTest {
    private val escaped = mutableListOf<Throwable>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined +
        CoroutineExceptionHandler { _, error -> escaped.add(error) })
    private var beforeWrite: suspend () -> Unit = { throw IOException("disk full") }
    private val history = mutableListOf<DetailPlayLaunch>()
    private var collectWrites = 0
    private val launched = mutableListOf<String>()
    private val onReady: (VodInfo, String) -> Unit = { _, source -> launched.add(source) }

    private fun loadedDetail(): DetailViewModel {
        val model = DetailViewModel("site", "1", scopeOverride = scope,
            fetchDetail = { site, id ->
                val line = DetailLineItem("main", listOf(DetailEpisodeItem("episode", 0, "正片", "url")))
                val payload = DetailPayload(site, site, id, "影片", null, 0, null, null, null,
                    null, null, null, null, listOf(line))
                Result.success(FetchedDetailBundle(Movie.Video(), payload, null, false))
            },
            writeCollection = { _, _, _ -> beforeWrite(); collectWrites++; true },
            writeHistory = { _, _, launch -> beforeWrite(); history.add(launch); VodInfo() },
        )
        model.ensureLoaded("site", "1")
        assertEquals(DetailLoadState.Content, model.uiState.loadState)
        return model
    }

    @After fun close() {
        scope.cancel()
        assertTrue("Exceptions escaped the ViewModel: $escaped", escaped.isEmpty())
    }

    @Test fun failedPlayKeepsDetailOpenAndRetryLaunchesOnce() {
        val model = loadedDetail()
        model.launchSelectedPlay(onReady)
        assertTrue(launched.isEmpty())
        assertEquals(DetailLoadState.Content, model.uiState.loadState)
        assertEquals(DetailStorageError.Play, model.storageError)
        beforeWrite = {}
        model.retryStorageAction(onReady)
        assertEquals(listOf("site"), launched)
        assertNull(model.storageError)
    }

    @Test fun failedCollectionKeepsPreviousSelectionAndCanBeRetried() {
        val model = loadedDetail()
        model.toggleCollect()
        assertFalse(model.uiState.isCollected)
        assertEquals(DetailStorageError.Collection, model.storageError)
        beforeWrite = {}
        model.retryStorageAction(onReady)
        assertEquals(1, collectWrites)
        assertTrue(model.uiState.isCollected)
        assertNull(model.storageError)
    }

    @Test fun retryHistorySavesCurrentOrderWithoutTogglingOrStartingPlay() {
        val model = loadedDetail()
        model.toggleReverseOrder()
        assertEquals(DetailStorageError.History, model.storageError)
        beforeWrite = {}
        model.retryStorageAction(onReady)
        assertTrue(history.single().reverseSort)
        assertTrue(model.uiState.reverseOrder)
        assertTrue(launched.isEmpty())
        assertNull(model.storageError)
    }

    @Test fun cancelledWritesCancelTheirJobsWithoutShowingAnError() {
        val model = loadedDetail()
        val jobs = mutableListOf<Job>()
        beforeWrite = {
            jobs.add(currentCoroutineContext().job)
            throw CancellationException("leaving")
        }
        model.launchSelectedPlay(onReady)
        model.toggleCollect()
        model.toggleReverseOrder()
        assertEquals(3, jobs.size)
        assertTrue(jobs.all { it.isCancelled })
        assertNull(model.storageError)
        assertFalse(model.uiState.isCollected)
        assertTrue(launched.isEmpty())
    }

    @Test fun previousTargetsLateFailureDoesNotUnlockNewPlayOrOfferStaleRetry() {
        val model = loadedDetail()
        val oldWrite = CompletableDeferred<Unit>()
        val newWrite = CompletableDeferred<Unit>()
        beforeWrite = { oldWrite.await() }
        model.launchSelectedPlay(onReady)
        model.loadTarget("other", "2")
        beforeWrite = { newWrite.await() }
        model.launchSelectedPlay(onReady)
        oldWrite.completeExceptionally(IOException("old write failed"))
        assertNull(model.storageError)
        model.launchSelectedPlay(onReady)
        newWrite.complete(Unit)
        assertEquals(listOf("other"), launched)
    }

    @Test fun failedLocalStateRefreshKeepsExistingSnapshotAndCanBeRetried() {
        var localReadResult: suspend () -> Pair<DetailHistorySnapshot?, Boolean> = {
            throw IOException("room read failed")
        }
        val model = DetailViewModel(
            initialSourceKey = "site",
            initialVodId = "1",
            scopeOverride = scope,
            fetchDetail = { site, id ->
                val line = DetailLineItem("main", listOf(DetailEpisodeItem("episode", 0, "正片", "url")))
                val alternate = DetailLineItem("alt", (0..2).map {
                    DetailEpisodeItem("alt-$it", it, "第${it}集", "url-$it")
                })
                val payload = DetailPayload(
                    site, site, id, "影片", null, 0, null, null, null,
                    null, null, null, null, listOf(line, alternate),
                )
                Result.success(
                    FetchedDetailBundle(
                        rawVideo = Movie.Video(),
                        payload = payload,
                        history = DetailHistorySnapshot("main", 0, false, "{}"),
                        isCollected = true,
                    ),
                )
            },
            writeCollection = { _, _, _ -> true },
            writeHistory = { _, _, _ -> VodInfo() },
            readLocalState = { _, _ -> localReadResult() },
        )
        model.ensureLoaded("site", "1")
        assertTrue(model.uiState.isCollected)

        // Room read fails on resume -> MUST keep known collected=true snapshot and expose retryable error
        model.refreshLocalStateOnResume()
        assertTrue("Known collected state must not be overwritten with false on Room error", model.uiState.isCollected)
        assertEquals(DetailStorageError.RefreshLocal, model.storageError)

        // Retry succeeds and clears error
        localReadResult = { DetailHistorySnapshot("alt", 0, true, "") to false }
        model.retryStorageAction(onReady)
        assertFalse(model.uiState.isCollected)
        assertEquals("alt", model.uiState.selectedLineFlag)
        assertTrue(model.uiState.reverseOrder)
        assertEquals(2, model.uiState.selectedEpisodeOriginalIndex)
        assertEquals("", model.uiState.playerCfg)
        assertNull(model.storageError)

        val delayed = CompletableDeferred<Pair<DetailHistorySnapshot?, Boolean>>()
        localReadResult = { delayed.await() }
        model.refreshLocalStateOnResume()
        model.selectEpisodeByOriginalIndex(1)
        model.toggleCollect()
        delayed.complete(DetailHistorySnapshot("main", 0, false, "old") to false)
        assertEquals("alt", model.uiState.selectedLineFlag)
        assertEquals(1, model.uiState.selectedEpisodeOriginalIndex)
        assertTrue(model.uiState.reverseOrder)
        assertTrue(model.uiState.isCollected)
    }
}
