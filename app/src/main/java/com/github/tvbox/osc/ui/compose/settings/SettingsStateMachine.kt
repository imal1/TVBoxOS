package com.github.tvbox.osc.ui.compose.settings

import com.github.tvbox.osc.ui.compose.home.HomeRecommendMode
import com.github.tvbox.osc.ui.compose.nav.TvInternalCommandBus
import com.github.tvbox.osc.ui.compose.search.SearchViewMode
import com.github.tvbox.osc.ui.compose.theme.TvMaterialMode
import com.github.tvbox.osc.util.PlayerType

enum class SettingEntryId(
    val title: String,
    val description: String,
) {
    HomeSource("首页数据源", "选择默认展示在首页和分类页的主数据源站点。"),
    ConfigUrl("配置地址", "输入或通过局域网扫码推送 http / https / clan 配置地址，并可切换历史配置。"),
    MaterialMode("界面材质", "在自动液态玻璃（受支持设备）与固定半透明纯色降级之间即时切换；播放控制浮层始终使用渐变遮罩。"),
    HomeRecommend("首页推荐", "决定首页底部推荐托盘展示豆瓣热播、当前站点推荐，或最近 10 条观看历史。"),
    SearchView("搜索展示", "选择搜索结果的默认排版样式，与搜索页视图快切实时共用偏好。"),
    PlayerEngine("播放器", "选择默认视频播放内核；旧版本已移除内核将自动归化为 Media3。"),
    RenderType("渲染方式", "切换视频渲染视图类型，TextureView 兼容性好，SurfaceView 性能开销更低。"),
    ScaleType("画面缩放", "设置播放画面的默认比例模式。"),
    DnsOverHttps("安全 DNS", "启用加密 DoH 解析，提高部分网络环境下接口与资源的连通性。"),
    BackupRestore("数据备份还原", "将本机 SQLite 历史/收藏与 Hawk 偏好备份至应用私有目录，或从历史备份恢复。"),
    About("关于", "查看应用版本、局域网服务状态与设备信息。"),
    DebugMode("调试模式", "控制底层网络日志与 WebView 嗅探调试开关（在关于弹窗连按版本号 3 次解锁）。"),
}

data class SettingChoice<T>(
    val value: T,
    val label: String,
    val subtitle: String? = null,
)

data class SettingSnapshot(
    val homeSourceKey: String,
    val homeSourceName: String,
    val availableSources: List<SettingChoice<String>>,
    val apiUrl: String,
    val apiHistory: List<String>,
    val materialMode: TvMaterialMode,
    val materialEffectiveLabel: String,
    val homeRecMode: HomeRecommendMode,
    val searchViewMode: SearchViewMode,
    val playerType: Int,
    val mxInstalled: Boolean,
    val reexInstalled: Boolean,
    val renderType: Int,
    val scaleType: Int,
    val dohIndex: Int,
    val debugOpen: Boolean,
    val backupFolders: List<String>,
    val appVersionName: String,
    val appVersionCode: Int,
    val serverAddress: String,
)

enum class ConfigModalSubView {
    Input,
    History,
}

data class SettingsUiState(
    val snapshot: SettingSnapshot,
    val focusedEntry: SettingEntryId = SettingEntryId.HomeSource,
    val activeModal: SettingEntryId? = null,
    val configModalSubView: ConfigModalSubView = ConfigModalSubView.Input,
    val debugUnlocked: Boolean = false,
    val aboutVersionTapCount: Int = 0,
    val needsHomeReload: Boolean = false,
    val feedbackMessage: String? = null,
) {
    val visibleEntries: List<SettingEntryId>
        get() = buildList {
            add(SettingEntryId.HomeSource)
            add(SettingEntryId.ConfigUrl)
            add(SettingEntryId.MaterialMode)
            add(SettingEntryId.HomeRecommend)
            add(SettingEntryId.SearchView)
            add(SettingEntryId.PlayerEngine)
            add(SettingEntryId.RenderType)
            add(SettingEntryId.ScaleType)
            add(SettingEntryId.DnsOverHttps)
            add(SettingEntryId.BackupRestore)
            add(SettingEntryId.About)
            if (debugUnlocked || snapshot.debugOpen) {
                add(SettingEntryId.DebugMode)
            }
        }
}

/**
 * Pure state machine for Module 6 (tvOS Split-Pane Settings).
 * Enforces single-layer modal transitions (including same-layer History switch in ConfigUrl modal),
 * ADR-0001 player normalization & installed-only external engines, 3-tap About version unlock for DebugMode,
 * and accurate current-value labels.
 */
class SettingsStateMachine(initialSnapshot: SettingSnapshot) {

    var state: SettingsUiState = SettingsUiState(
        snapshot = normalizeSnapshot(initialSnapshot),
        debugUnlocked = initialSnapshot.debugOpen,
    )
        private set

    internal var modalGeneration = 0L
        private set

    internal fun finishRestore(origin: Long, folder: String, result: Result<Unit>) {
        if (origin != modalGeneration || state.activeModal != SettingEntryId.BackupRestore) return
        result.onSuccess {
            setFeedback("已从 $folder 恢复数据")
            closeModal()
        }.onFailure { setFeedback(it.message ?: "恢复备份失败") }
    }

    fun updateSnapshot(newSnapshot: SettingSnapshot) {
        val normalized = normalizeSnapshot(newSnapshot)
        state = state.copy(
            snapshot = normalized,
            debugUnlocked = state.debugUnlocked || normalized.debugOpen,
        )
    }

    fun onEntryFocused(entry: SettingEntryId) {
        state = state.copy(focusedEntry = entry)
    }

    fun openModal(entry: SettingEntryId) {
        modalGeneration++
        state = state.copy(
            activeModal = entry,
            configModalSubView = ConfigModalSubView.Input,
            aboutVersionTapCount = 0,
            feedbackMessage = null,
        )
    }

    fun closeModal() {
        state = state.copy(
            activeModal = null,
            configModalSubView = ConfigModalSubView.Input,
            aboutVersionTapCount = 0,
        )
    }

    fun switchConfigModalSubView(subView: ConfigModalSubView) {
        if (state.activeModal != SettingEntryId.ConfigUrl) return
        state = state.copy(configModalSubView = subView)
    }

    fun onAboutVersionConfirmed(): Boolean {
        if (state.activeModal != SettingEntryId.About) return false
        val nextCount = state.aboutVersionTapCount + 1
        if (nextCount >= 3) {
            state = state.copy(
                aboutVersionTapCount = 0,
                debugUnlocked = true,
                feedbackMessage = "已解锁调试模式入口",
            )
            return true
        }
        state = state.copy(
            aboutVersionTapCount = nextCount,
            feedbackMessage = "再按 ${3 - nextCount} 次解锁调试模式",
        )
        return false
    }

    fun markHomeReloadNeeded() {
        state = state.copy(needsHomeReload = true)
    }

    fun setFeedback(message: String?) {
        state = state.copy(feedbackMessage = message)
    }

    fun currentValueLabel(entry: SettingEntryId): String {
        val snap = state.snapshot
        return when (entry) {
            SettingEntryId.HomeSource -> snap.homeSourceName.ifBlank { "未配置" }
            SettingEntryId.ConfigUrl -> snap.apiUrl.ifBlank { "未配置" }
            SettingEntryId.MaterialMode -> "${snap.materialMode.label}（当前：${snap.materialEffectiveLabel}）"
            SettingEntryId.HomeRecommend -> snap.homeRecMode.label
            SettingEntryId.SearchView -> snap.searchViewMode.label
            SettingEntryId.PlayerEngine -> playerDisplayName(snap.playerType)
            SettingEntryId.RenderType -> renderDisplayName(snap.renderType)
            SettingEntryId.ScaleType -> scaleDisplayName(snap.scaleType)
            SettingEntryId.DnsOverHttps -> dohDisplayName(snap.dohIndex)
            SettingEntryId.BackupRestore -> if (snap.backupFolders.isEmpty()) "暂无备份" else "共 ${snap.backupFolders.size} 份备份"
            SettingEntryId.About -> "v${snap.appVersionName.ifBlank { "1.0" }}"
            SettingEntryId.DebugMode -> if (snap.debugOpen) "已开启" else "已关闭"
        }
    }

    fun availablePlayerChoices(): List<SettingChoice<Int>> = buildList {
        add(SettingChoice(PlayerType.MEDIA3, "Media3", "推荐内置播放内核"))
        add(SettingChoice(PlayerType.SYSTEM, "系统播放器", "Android 原生 MediaPlayer"))
        if (state.snapshot.mxInstalled) {
            add(SettingChoice(PlayerType.MX, "MXPlayer", "外部播放器"))
        }
        if (state.snapshot.reexInstalled) {
            add(SettingChoice(PlayerType.REEX, "Reex", "外部播放器"))
        }
    }

    companion object {
        val RENDER_CHOICES: List<SettingChoice<Int>> = listOf(
            SettingChoice(0, "TextureView", "兼容性更好，支持平滑变换"),
            SettingChoice(1, "SurfaceView", "硬件直出，低开销"),
        )

        val SCALE_CHOICES: List<SettingChoice<Int>> = listOf(
            SettingChoice(0, "默认"),
            SettingChoice(1, "16:9"),
            SettingChoice(2, "4:3"),
            SettingChoice(3, "填充"),
            SettingChoice(4, "原始"),
            SettingChoice(5, "裁剪"),
        )

        val DOH_CHOICES: List<SettingChoice<Int>> = listOf(
            SettingChoice(0, "关闭", "使用系统默认 DNS"),
            SettingChoice(1, "腾讯", "https://doh.pub/dns-query"),
            SettingChoice(2, "阿里", "https://dns.alidns.com/dns-query"),
            SettingChoice(3, "360", "https://doh.360.cn/dns-query"),
        )

        fun normalizeSnapshot(raw: SettingSnapshot): SettingSnapshot {
            val normalizedPlayer = PlayerType.normalize(raw.playerType).let { code ->
                when {
                    code == PlayerType.MX && !raw.mxInstalled -> PlayerType.MEDIA3
                    code == PlayerType.REEX && !raw.reexInstalled -> PlayerType.MEDIA3
                    else -> code
                }
            }
            val normalizedRender = if (raw.renderType == 1) 1 else 0
            val normalizedScale = if (raw.scaleType in 0..5) raw.scaleType else 0
            val normalizedDoh = if (raw.dohIndex in 0..3) raw.dohIndex else 0
            return raw.copy(
                playerType = normalizedPlayer,
                renderType = normalizedRender,
                scaleType = normalizedScale,
                dohIndex = normalizedDoh,
            )
        }

        fun validateConfigUrl(raw: String): String? = TvInternalCommandBus.validateConfigDraftUrl(raw)

        fun mergeApiHistory(current: List<String>, newUrl: String, maxSize: Int = 10): List<String> {
            val trimmed = newUrl.trim()
            if (trimmed.isEmpty()) return current
            val list = ArrayList<String>()
            list.add(trimmed)
            for (item in current) {
                val clean = item.trim()
                if (clean.isNotEmpty() && clean != trimmed) {
                    list.add(clean)
                }
            }
            return list.take(maxSize)
        }

        fun playerDisplayName(code: Int): String = when (PlayerType.normalize(code)) {
            PlayerType.SYSTEM -> "系统播放器"
            PlayerType.MX -> "MXPlayer"
            PlayerType.REEX -> "Reex"
            else -> "Media3"
        }

        fun renderDisplayName(code: Int): String = if (code == 1) "SurfaceView" else "TextureView"

        fun scaleDisplayName(code: Int): String =
            SCALE_CHOICES.firstOrNull { it.value == code }?.label ?: "默认"

        fun dohDisplayName(code: Int): String =
            DOH_CHOICES.firstOrNull { it.value == code }?.label ?: "关闭"
    }
}

// Slot zero addresses the return-to-input control when the committed list is empty.
internal fun historySlotAfterDelete(index: Int, before: Int, after: Int): Int? =
    if (index in 0 until before && after == before - 1) index.coerceAtMost((after - 1).coerceAtLeast(0)) else null
