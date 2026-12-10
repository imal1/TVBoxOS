package com.github.tvbox.osc.ui.compose.data

import androidx.room.DatabaseConfiguration
import androidx.room.InvalidationTracker
import com.github.tvbox.osc.cache.Cache
import com.github.tvbox.osc.cache.CacheDao
import com.github.tvbox.osc.cache.CacheManager
import com.github.tvbox.osc.data.AppDataBase
import com.github.tvbox.osc.data.AppDataManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressMaintenanceTest {
    private class RecordingDao : CacheDao {
        val accessed = CountDownLatch(1)
        val records = mutableMapOf<String, Cache>()
        val reads = mutableListOf<String>()

        override fun getCache(key: String): Cache? {
            accessed.countDown()
            reads.add(key)
            return records[key]
        }

        override fun save(cache: Cache): Long {
            accessed.countDown()
            records[cache.key] = cache
            return 1
        }

        override fun delete(cache: Cache): Int {
            accessed.countDown()
            return if (records.remove(cache.key) == null) 0 else 1
        }

        override fun update(cache: Cache): Int = error("unexpected update")
    }

    private fun withDatabase(dao: CacheDao, block: () -> Unit) {
        val db = object : AppDataBase() {
            override val isOpen get() = true
            override fun getCacheDao() = dao
            override fun getVodCollectDao() = error("unexpected collect access")
            override fun getVodRecordDao() = error("unexpected history access")
            override fun clearAllTables() = error("unexpected clear")
            override fun createOpenHelper(config: DatabaseConfiguration) = error("unexpected open")
            override fun createInvalidationTracker() = InvalidationTracker(this, "cache")
        }
        val field = AppDataManager::class.java.getDeclaredField("dbInstance").apply { isAccessible = true }
        val old = field.get(null)
        AppDataManager.init()
        field.set(null, db)
        try {
            block()
        } finally {
            field.set(null, old)
        }
    }

    @Test
    fun episodePreloadReadsInPriorityOrderAndConsumesOnlyTheSelectedUrl() {
        val dao = RecordingDao()
        withDatabase(dao) {
            fun preload(key: String, replay: Boolean = false): Long {
                val result = java.util.concurrent.CompletableFuture<Long>()
                CacheManager.preloadEpisodeProgress(key, "old-$key", "shared", replay,
                    { result.complete(it) }, { result.completeExceptionally(it) })
                return result.get(5, TimeUnit.SECONDS)
            }
            CacheManager.save("one", 0L)
            CacheManager.save("old-one", 99L)
            CacheManager.save("old-two", 42L)
            CacheManager.save("shared", 42L)
            assertEquals(0L, preload("one", replay = true))
            assertTrue(dao.reads.isEmpty())
            assertEquals(0L, preload("one"))
            assertEquals(listOf("one"), dao.reads)
            dao.reads.clear()
            assertEquals(42L, preload("two"))
            assertEquals(listOf("two", "old-two"), dao.reads)
            assertTrue(dao.records.containsKey("old-two"))
            assertEquals(42L, preload("three"))
            assertFalse(dao.records.containsKey("shared"))
            assertEquals(42L, preload("three"))
            assertEquals(0L, preload("four"))
        }
    }

    @Test
    fun queuedProgressWritesReturnDuringMaintenanceAndRemainOrderedWithReads() {
        val dao = RecordingDao()
        val caller = Executors.newSingleThreadExecutor()
        val key = "legacy-url-md5"
        try {
            withDatabase(dao) {
                runBlocking {
                    TvRepository.withExclusiveDatabaseMaintenance {
                        val submitted = caller.submit {
                            CacheManager.save(key, 100L)
                            CacheManager.delete(key, 0)
                            CacheManager.save(key, 200L)
                        }
                        submitted.get(2, TimeUnit.SECONDS)
                        assertEquals(1L, dao.accessed.count)
                    }
                    // A following backup sees the writes submitted before it.
                    TvRepository.withExclusiveDatabaseMaintenance {
                        assertEquals(key, dao.records.keys.single())
                    }
                }
                assertEquals(200L, CacheManager.getCache(key))
                CacheManager.delete(key, 0)
                assertEquals(null, CacheManager.getCache(key))
            }
        } finally {
            caller.shutdownNow()
        }
    }

    @Test
    fun maintenanceExcludesProgressDaoUntilTheReopenedDatabaseIsAvailable() {
        val key = "legacy-url-md5"
        val operations = mapOf<String, () -> Unit>(
            "read" to { CacheManager.getCache(key) },
            "save" to { CacheManager.save(key, 1234L) },
            "delete" to { CacheManager.delete(key, 0) },
        )
        val worker = Executors.newSingleThreadExecutor()
        try {
            for ((name, operation) in operations) {
                val dao = RecordingDao()
                withDatabase(dao) {
                    val started = CountDownLatch(1)
                    val pending = runBlocking {
                        TvRepository.withExclusiveDatabaseMaintenance {
                            val pending = worker.submit {
                                started.countDown()
                                operation()
                            }
                            assertTrue(started.await(5, TimeUnit.SECONDS))
                            assertFalse("$name reached the DAO during maintenance", dao.accessed.await(250, TimeUnit.MILLISECONDS))
                            pending
                        }
                    }
                    pending.get(5, TimeUnit.SECONDS)
                    assertTrue("$name never reached the DAO", dao.accessed.await(5, TimeUnit.SECONDS))
                }
            }
        } finally {
            worker.shutdownNow()
        }
    }

    @Test
    fun damagedRecordsOnlyBlockPlaybackWhenRequiredAndReplayStartsAtZero() {
        val dao = RecordingDao()
        withDatabase(dao) {
            fun start(replay: Boolean): java.util.concurrent.CompletableFuture<Long> {
                val result = java.util.concurrent.CompletableFuture<Long>()
                CacheManager.preloadEpisodeProgress("current", "legacy", "url", replay, { position ->
                    val progress = com.github.tvbox.osc.ui.compose.player.VodEpisodeProgress(position, 5_000L, replay) {
                        CacheManager.save("current", it)
                    }
                    result.complete(progress.getSavedProgress("current"))
                }, { result.completeExceptionally(it) })
                return result
            }
            CacheManager.save("current", 77_000L)
            assertEquals(77_000L, CacheManager.getCache("current"))
            val broken = Cache().apply { key = "legacy"; data = byteArrayOf(1, 2) }
            dao.save(broken)
            assertEquals(77_000L, start(false).get(3, TimeUnit.SECONDS).toLong())
            CacheManager.delete("current", 0L)
            val failure = org.junit.Assert.assertThrows(java.util.concurrent.ExecutionException::class.java) {
                start(false).get(3, TimeUnit.SECONDS)
            }
            assertTrue(failure.cause is IllegalStateException)
            assertFalse(dao.records.containsKey("current"))
            org.junit.Assert.assertSame(broken, dao.records["legacy"])
            assertEquals(0L, start(true).get(3, TimeUnit.SECONDS).toLong())
            assertEquals(0L, CacheManager.getCache("current"))
            org.junit.Assert.assertSame(broken, dao.records["legacy"])
        }
    }

    @Test
    fun asyncProgressPreloadReturnsImmediatelyDuringMaintenanceAndDeliversSnapshotAfterward() {
        val dao = RecordingDao()
        val caller = Executors.newSingleThreadExecutor()
        val key = "ep-preload-key"
        try {
            withDatabase(dao) {
                CacheManager.save(key, 77_000L)
                // Ensure preceding write completes
                assertEquals(77_000L, CacheManager.getCache(key))

                val delivered = CountDownLatch(1)
                var snapshot: Long? = null
                runBlocking {
                    TvRepository.withExclusiveDatabaseMaintenance {
                        val submitted = caller.submit {
                            com.github.tvbox.osc.data.RoomAccess.readProgressAsync(
                                { CacheManager.getCache(key) as? Long },
                                { value ->
                                    snapshot = value
                                    delivered.countDown()
                                },
                                { throw AssertionError(it) },
                            )
                        }
                        // Caller MUST return immediately even while maintenance holds write lock
                        submitted.get(2, TimeUnit.SECONDS)
                        assertFalse("Async preload must wait for maintenance lock before delivering", delivered.await(200, TimeUnit.MILLISECONDS))
                    }
                }
                assertTrue("Async preload must deliver snapshot after maintenance finishes", delivered.await(5, TimeUnit.SECONDS))
                assertEquals(77_000L, snapshot)
            }
        } finally {
            caller.shutdownNow()
        }
    }
}
