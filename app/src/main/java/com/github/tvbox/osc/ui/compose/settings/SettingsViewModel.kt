package com.github.tvbox.osc.ui.compose.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.github.tvbox.osc.data.RoomAccess
import com.github.tvbox.osc.ui.compose.data.TvWave2Repository
import com.github.tvbox.osc.ui.compose.theme.HawkTvMaterialPreferenceStore
import kotlinx.coroutines.Job
import com.github.tvbox.osc.ui.compose.home.HomeRecommendMode
import com.github.tvbox.osc.ui.compose.search.SearchViewMode
import com.github.tvbox.osc.ui.compose.theme.TvMaterialMode
import com.github.tvbox.osc.ui.compose.theme.TvMaterialState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Main-thread owner of a restore that may outlive the settings back-stack entry. */
internal class SettingsRestores(private val scope: CoroutineScope) {
    private val completed = MutableStateFlow(0)
    val generation = completed.asStateFlow()
    private var current: Deferred<Result<Unit>>? = null

    fun start(restore: suspend () -> Result<Unit>): Deferred<Result<Unit>>? {
        if (current?.isActive == true) return null
        return scope.async {
            try {
                restore().getOrThrow()
                completed.value++
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
        }.also { current = it }
    }

    companion object {
        val shared by lazy { SettingsRestores(CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) }
    }
}

/**
 * NavBackStackEntry-scoped ViewModel for SettingsScreen (tvOS Split-Pane Settings).
 */
class SettingsViewModel(initialSnapshot: SettingSnapshot) : ViewModel() {

    val stateMachine = SettingsStateMachine(initialSnapshot)
    var uiState by mutableStateOf(stateMachine.state)
        private set

    var initialFocusApplied: Boolean = false
    var isBusyBackup: Boolean by mutableStateOf(false)
        private set

    private fun syncState() {
        uiState = stateMachine.state
    }

    private var lastMutation: Job? = null
    private var pendingExit: Job? = null

    fun leave(onNavigate: (Boolean) -> Unit) {
        if (pendingExit?.isActive == true) return
        pendingExit = viewModelScope.launch {
            lastMutation?.join()
            onNavigate(stateMachine.state.needsHomeReload)
        }
    }

    fun refreshSnapshot(context: Context, materialState: TvMaterialState) {
        viewModelScope.launch {
            try {
                stateMachine.updateSnapshot(RoomAccess.withSettingsAccess {
                    TvWave2Repository.readSettingSnapshot(context, materialState)
                })
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                stateMachine.setFeedback(failure.message ?: "读取设置失败")
            }
            syncState()
        }
    }

    private fun saveSetting(
        context: Context,
        material: TvMaterialState,
        close: Boolean = true,
        reloadHome: Boolean = false,
        message: String? = null,
        afterSave: (SettingSnapshot) -> Unit = {},
        write: () -> Unit,
    ) {
        val origin = stateMachine.modalGeneration
        val entry = stateMachine.state.activeModal
        lastMutation = viewModelScope.launch {
            try {
                val snapshot = RoomAccess.withSettingsAccess {
                    write()
                    TvWave2Repository.readSettingSnapshot(context, material)
                }
                stateMachine.updateSnapshot(snapshot)
                if (reloadHome) stateMachine.markHomeReloadNeeded()
                if (origin == stateMachine.modalGeneration && stateMachine.state.activeModal == entry) {
                    message?.let(stateMachine::setFeedback)
                    if (close) stateMachine.closeModal()
                }
                afterSave(snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                stateMachine.setFeedback(failure.message ?: "保存设置失败")
            }
            syncState()
        }
    }

    fun onEntryFocused(entry: SettingEntryId) {
        stateMachine.onEntryFocused(entry)
        syncState()
    }

    fun openModal(entry: SettingEntryId) {
        stateMachine.openModal(entry)
        syncState()
    }

    fun closeModal() {
        stateMachine.closeModal()
        syncState()
    }

    fun switchConfigSubView(subView: ConfigModalSubView) {
        stateMachine.switchConfigModalSubView(subView)
        syncState()
    }

    fun selectHomeSource(context: Context, material: TvMaterialState, sourceKey: String) =
        saveSetting(context, material, reloadHome = true, message = "已切换首页数据源") {
            check(TvWave2Repository.selectHomeSource(sourceKey)) { "首页数据源已失效" }
        }

    fun saveConfigUrl(context: Context, material: TvMaterialState, rawUrl: String) {
        val url = SettingsStateMachine.validateConfigUrl(rawUrl)
        if (url == null) {
            stateMachine.setFeedback("请输入带主机的 HTTP(S) 地址，或含主机和文件路径的 clan:// 地址")
            syncState()
            return
        }
        saveSetting(context, material, reloadHome = true, message = "已保存配置地址，返回首页生效") {
            checkNotNull(TvWave2Repository.saveConfigUrl(url))
        }
    }

    fun deleteConfigHistory(context: Context, material: TvMaterialState, url: String, onDeleted: (Int) -> Unit) =
        saveSetting(context, material, close = false, afterSave = { snapshot ->
            if (url !in snapshot.apiHistory) onDeleted(snapshot.apiHistory.size)
        }) { TvWave2Repository.deleteConfigHistoryItem(url) }

    fun selectMaterialMode(context: Context, material: TvMaterialState, mode: TvMaterialMode, afterSave: () -> Unit) =
        saveSetting(context, material, close = false, message = "界面材质已切换为：${mode.label}", afterSave = { afterSave() }) {
            HawkTvMaterialPreferenceStore.writeRaw(mode.storageValue)
        }

    fun selectHomeRecommend(context: Context, material: TvMaterialState, mode: HomeRecommendMode) =
        saveSetting(context, material) { TvWave2Repository.saveHomeRecommendMode(mode) }

    fun selectSearchView(context: Context, material: TvMaterialState, mode: SearchViewMode) =
        saveSetting(context, material) { TvWave2Repository.saveSearchViewMode(mode) }

    fun selectPlayerType(context: Context, material: TvMaterialState, type: Int) =
        saveSetting(context, material) { TvWave2Repository.savePlayerType(type) }

    fun selectRenderType(context: Context, material: TvMaterialState, type: Int) =
        saveSetting(context, material) { TvWave2Repository.saveRenderType(type) }

    fun selectScaleType(context: Context, material: TvMaterialState, type: Int) =
        saveSetting(context, material) { TvWave2Repository.saveScaleType(type) }

    fun selectDoh(context: Context, material: TvMaterialState, index: Int) =
        saveSetting(context, material, reloadHome = true) { TvWave2Repository.saveDohIndex(index) }

    fun toggleDebugOpen(context: Context, material: TvMaterialState) {
        saveSetting(context, material, close = false, afterSave = { snapshot ->
            if (stateMachine.state.activeModal == SettingEntryId.DebugMode) {
                stateMachine.setFeedback(if (snapshot.debugOpen) "已开启调试模式" else "已关闭调试模式")
            }
        }) { TvWave2Repository.toggleDebugOpen() }
    }

    fun onAboutVersionTapped() {
        stateMachine.onAboutVersionConfirmed()
        syncState()
    }

    fun createBackupNow(context: Context, materialState: TvMaterialState) {
        if (isBusyBackup) return
        isBusyBackup = true
        viewModelScope.launch {
            try {
                val res = TvWave2Repository.createBackup(context)
                res.onSuccess { folder ->
                    refreshSnapshot(context, materialState)
                    stateMachine.setFeedback("备份成功：$folder")
                }.onFailure { err ->
                    stateMachine.setFeedback(err.message ?: "备份失败")
                }
                syncState()
            } finally {
                isBusyBackup = false
            }
        }
    }

    fun restoreBackupFolder(
        context: Context,
        folderName: String,
    ) {
        if (isBusyBackup) return
        val origin = stateMachine.modalGeneration
        val app = context.applicationContext
        val restore = SettingsRestores.shared.start { TvWave2Repository.restoreBackup(app, folderName) } ?: return
        isBusyBackup = true
        viewModelScope.launch {
            try {
                stateMachine.finishRestore(origin, folderName, restore.await())
                syncState()
            } finally {
                isBusyBackup = false
            }
        }
    }

    class Factory(private val initialSnapshot: SettingSnapshot) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SettingsViewModel(initialSnapshot) as T
        }
    }
}
