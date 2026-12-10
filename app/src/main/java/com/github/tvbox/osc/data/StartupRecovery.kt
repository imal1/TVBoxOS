package com.github.tvbox.osc.data

import com.github.tvbox.osc.ui.compose.data.TvWave2Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal sealed interface StartupState {
    data object Checking : StartupState
    data object Ready : StartupState
    data class Failed(val message: String) : StartupState
}

/** Process-owned recovery. Activity recreation can observe or retry the same operation. */
internal class StartupRecovery(
    private val scope: CoroutineScope,
    private val recover: suspend () -> Unit,
    private val initialize: () -> Unit,
) {
    private val status = MutableStateFlow<StartupState>(StartupState.Checking)
    val state = status.asStateFlow()
    private var running = false

    @Synchronized fun start() {
        if (running) return
        running = true
        status.value = StartupState.Checking
        scope.launch {
            val result = try {
                recover()
                initialize()
                StartupState.Ready
            } catch (failure: Exception) {
                StartupState.Failed(failure.message ?: "恢复失败，请重试")
            }
            synchronized(this@StartupRecovery) {
                running = false
                status.value = result
            }
        }
    }

    companion object {
        @JvmStatic fun forApplication(initialize: Runnable) = StartupRecovery(
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
            { RoomAccess.withMaintenance { TvWave2Repository.recoverInterruptedRestore() } },
            initialize::run,
        )
    }
}
