package com.github.tvbox.osc.data

import android.util.Log
import com.orhanobut.hawk.Hawk
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantReadWriteLock
import java.util.function.Consumer
import java.util.function.Supplier
import kotlin.concurrent.withLock
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

internal object RoomAccess {
    private val maintenanceLock = ReentrantReadWriteLock()
    // A backup must observe preceding progress writes; a restore must finish before later ones.
    private val progressExecutor = Executors.newSingleThreadExecutor { Thread(it, "tvbox-progress") }
    private val progressDispatcher = progressExecutor.asCoroutineDispatcher()

    private val pending = kotlinx.coroutines.flow.MutableStateFlow(false)
    val recoveryPending: kotlinx.coroutines.flow.StateFlow<Boolean> = pending
    @JvmStatic fun isRecoveryPending() = pending.value
    private val rollbackPending get() = pending.value

    fun <T> duringRestore(marker: File, operation: () -> T): T = maintenanceLock.writeLock().withLock {
        try {
            operation()
        } finally {
            pending.value = marker.exists()
        }
    }

    @JvmStatic
    fun requireDatabaseAvailable() = check(!rollbackPending) { "数据库等待回滚恢复" }

    @JvmStatic
    fun <T> putPreference(key: String, value: T): Boolean = maintenanceLock.readLock().withLock {
        !rollbackPending && Hawk.put(key, value)
    }

    @JvmStatic
    fun deletePreference(key: String): Boolean = maintenanceLock.readLock().withLock {
        !rollbackPending && Hawk.delete(key)
    }

    @JvmStatic
    fun <T> withAccess(operation: Supplier<T>): T =
        maintenanceLock.readLock().withLock { operation.get() }

    private fun insideAccess() = maintenanceLock.isWriteLockedByCurrentThread || maintenanceLock.readHoldCount > 0

    @JvmStatic
    fun writeProgress(operation: Runnable) = enqueueWrite(operation)

    @JvmStatic
    fun <T> savePreference(key: String, value: T) = enqueueWrite { check(putPreference(key, value)) }

    @JvmStatic
    fun removePreference(key: String) = enqueueWrite { deletePreference(key) }

    private fun enqueueWrite(operation: Runnable) {
        if (rollbackPending) return
        if (insideAccess()) {
            operation.run()
            return
        }
        progressExecutor.execute {
            try {
                maintenanceLock.readLock().withLock { if (!rollbackPending) operation.run() }
            } catch (e: RuntimeException) {
                Log.e("RoomAccess", "Failed to persist application data", e)
            }
        }
    }

    @JvmStatic
    fun <T> readProgress(operation: Supplier<T>): T {
        if (insideAccess()) return operation.get()
        // The player's resume callback requires the stored position before it can return.
        return runBlocking(progressDispatcher) { withAccess(operation) }
    }

    @JvmStatic
    fun <T> readProgressAsync(operation: Supplier<T>, onResult: Consumer<T>, onFailure: Consumer<RuntimeException>) {
        progressExecutor.execute {
            val value = try {
                maintenanceLock.readLock().withLock { operation.get() }
            } catch (e: RuntimeException) {
                onFailure.accept(e)
                return@execute
            }
            onResult.accept(value)
        }
    }

    suspend fun <T> withSettingsAccess(operation: () -> T): T = withContext(progressDispatcher) {
        maintenanceLock.readLock().withLock {
            requireDatabaseAvailable()
            operation()
        }
    }

    suspend fun <T> withMaintenance(operation: () -> T): T = withContext(progressDispatcher) {
        maintenanceLock.writeLock().withLock {
            synchronized(AppDataManager.getDbLock()) { operation() }
        }
    }
}
