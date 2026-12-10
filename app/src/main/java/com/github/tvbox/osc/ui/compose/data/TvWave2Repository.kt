package com.github.tvbox.osc.ui.compose.data

import android.content.Context
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.base.App
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.player.thirdparty.MXPlayer
import com.github.tvbox.osc.player.thirdparty.ReexPlayer
import com.github.tvbox.osc.server.ControlManager
import com.github.tvbox.osc.ui.compose.home.HomeRecommendMode
import com.github.tvbox.osc.ui.compose.personal.CollectRecordItem
import com.github.tvbox.osc.ui.compose.personal.HistoryRecordItem
import com.github.tvbox.osc.ui.compose.search.SearchHitItem
import com.github.tvbox.osc.ui.compose.search.SearchViewMode
import com.github.tvbox.osc.ui.compose.settings.SettingChoice
import com.github.tvbox.osc.ui.compose.settings.SettingSnapshot
import com.github.tvbox.osc.ui.compose.settings.SettingsStateMachine
import com.github.tvbox.osc.ui.compose.theme.TvMaterialState
import com.github.tvbox.osc.util.DefaultConfig
import com.github.tvbox.osc.util.FileUtils
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.OkGoHelper
import com.github.tvbox.osc.util.PlayerType
import com.google.gson.JsonParser
import com.github.tvbox.osc.data.RoomAccess
import com.orhanobut.hawk.Hawk
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.greenrobot.eventbus.EventBus
import org.json.JSONObject

/**
 * Real data repository for Wave 2 modules: Search, Personal Hub (History/Collect/LAN Push),
 * and tvOS Split-Pane Settings + private-dir SQLite/Hawk Backup & Restore.
 */
object TvWave2Repository {

    // -------- Search (Module 4) --------

    fun readSearchViewMode(): SearchViewMode {
        val stored = runCatching { Hawk.get(HawkConfig.SEARCH_VIEW, 0) }.getOrDefault(0)
        return SearchViewMode.fromHawk(stored)
    }

    fun saveSearchViewMode(mode: SearchViewMode) {
        RoomAccess.savePreference(HawkConfig.SEARCH_VIEW, mode.hawkValue)
    }

    fun getSearchableSources(): List<SourceBean> {
        val all = ArrayList(ApiConfig.get().sourceBeanList)
        val home = ApiConfig.get().homeSourceBean
        if (home != null && !home.key.isNullOrBlank()) {
            all.remove(home)
            all.add(0, home)
        }
        return all.filter { (it.type == 0 || it.type == 1) && it.isSearchable }
    }

    suspend fun fetchSearchHotWords(): List<String> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = TvRepository.httpGet(
                baseUrl = "https://node.video.qq.com/x/api/hot_mobilesearch",
                params = mapOf(
                    "channdlId" to "0",
                    "_" to System.currentTimeMillis().toString(),
                ),
            )
            val root = JsonParser.parseString(raw).asJsonObject
            val itemList = root.getAsJsonObject("data")?.getAsJsonArray("itemList") ?: return@runCatching emptyList()
            val out = ArrayList<String>()
            for (ele in itemList) {
                if (!ele.isJsonObject) continue
                val title = ele.asJsonObject.get("title")?.asString?.trim().orEmpty()
                val cleaned = title.replace(Regex("[<>《》-]"), "").split(" ").firstOrNull().orEmpty().trim()
                if (cleaned.isNotEmpty()) out.add(cleaned)
            }
            out.distinct().take(18)
        }.getOrDefault(emptyList())
    }

    suspend fun fetchSearchSuggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext emptyList()
        runCatching {
            val raw = TvRepository.httpGet(
                baseUrl = "https://s.video.qq.com/smartbox",
                params = mapOf(
                    "plat" to "2",
                    "ver" to "0",
                    "num" to "10",
                    "otype" to "json",
                    "query" to q,
                ),
            )
            val start = raw.indexOf('{')
            val end = raw.lastIndexOf('}')
            if (start < 0 || end <= start) return@runCatching emptyList()
            val obj = JsonParser.parseString(raw.substring(start, end + 1)).asJsonObject
            val arr = obj.getAsJsonArray("item") ?: return@runCatching emptyList()
            val out = ArrayList<String>()
            for (ele in arr) {
                if (!ele.isJsonObject) continue
                val word = ele.asJsonObject.get("word")?.asString?.trim().orEmpty()
                if (word.isNotEmpty()) out.add(word)
            }
            out.distinct()
        }.getOrDefault(emptyList())
    }

    suspend fun fetchSearchFromSource(
        sourceKey: String,
        keyword: String,
    ): Result<List<SearchHitItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val source = ApiConfig.get().getSource(sourceKey)
                ?: throw IOException("未找到数据源：$sourceKey")
            if (source.type != 0 && source.type != 1) return@runCatching emptyList()
            val params = LinkedHashMap<String, String>().apply {
                put("wd", keyword)
                if (source.type == 1) {
                    put("ac", "detail")
                }
            }
            val body = TvRepository.httpGet(source.api, params)
            val parsed = TvSourceParser.parseVideoList(
                sourceType = source.type,
                raw = body,
                sourceKey = source.key,
                sourceName = source.name.orEmpty(),
            ) ?: throw IOException("解析搜索结果失败")
            val sourceName = source.name.orEmpty().ifBlank { source.key }
            parsed.videos.mapNotNull { video ->
                val vid = video.id?.trim().orEmpty()
                if (vid.isEmpty()) return@mapNotNull null
                SearchHitItem(
                    sourceKey = source.key,
                    sourceName = sourceName,
                    vodId = vid,
                    title = video.name?.trim().orEmpty().ifBlank { "未命名影片" },
                    posterUrl = video.pic?.trim()?.takeIf { it.isNotEmpty() },
                    year = video.year.takeIf { it > 0 }?.toString(),
                    remarks = video.note?.trim()?.takeIf { it.isNotEmpty() },
                    typeName = video.type?.trim()?.takeIf { it.isNotEmpty() },
                )
            }
        }
    }

    // -------- Personal Hub: History / Collect / LAN Push (Module 5) --------

    suspend fun fetchAllHistoryRecords(limit: Int = 200): Result<List<HistoryRecordItem>> = TvRepository.withRoomRead {
        runCatching {
            RoomDataManger.getAllVodRecord(limit).orEmpty().mapNotNull { info ->
                val sk = info.sourceKey?.trim().orEmpty()
                val vid = info.id?.trim().orEmpty()
                if (sk.isEmpty() || vid.isEmpty()) return@mapNotNull null
                val sourceName = ApiConfig.get().getSource(sk)?.name?.ifBlank { sk } ?: sk
                HistoryRecordItem(
                    sourceKey = sk,
                    sourceName = sourceName,
                    vodId = vid,
                    title = info.name?.trim().orEmpty().ifBlank { "未命名影片" },
                    posterUrl = info.pic?.trim()?.takeIf { it.isNotEmpty() },
                    playNote = info.playNote?.trim()?.takeIf { it.isNotEmpty() },
                    year = info.year.takeIf { it > 0 }?.toString(),
                )
            }
        }
    }

    suspend fun deleteHistoryRecord(sourceKey: String, vodId: String): Result<Unit> =
        TvRepository.withRoomKeyedWrite(sourceKey, vodId) {
            runCatching {
                val info = VodInfo().apply {
                    id = vodId
                    this.sourceKey = sourceKey
                }
                RoomDataManger.deleteVodRecord(sourceKey, info)
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH, SELF_DELETE_ORIGIN))
            }
        }

    suspend fun fetchAllCollectRecords(): Result<List<CollectRecordItem>> = TvRepository.withRoomRead {
        runCatching {
            RoomDataManger.getAllVodCollect().orEmpty().mapNotNull { c ->
                val sk = c.sourceKey?.trim().orEmpty()
                val vid = c.vodId?.trim().orEmpty()
                if (sk.isEmpty() || vid.isEmpty()) return@mapNotNull null
                val source = ApiConfig.get().getSource(sk)
                CollectRecordItem(
                    collectDbId = c.id,
                    sourceKey = sk,
                    sourceName = source?.name?.ifBlank { sk },
                    vodId = vid,
                    title = c.name?.trim().orEmpty().ifBlank { "未命名影片" },
                    posterUrl = c.pic?.trim()?.takeIf { it.isNotEmpty() },
                    sourceAvailable = source != null,
                )
            }
        }
    }

    suspend fun deleteCollectRecord(collectDbId: Int, sourceKey: String, vodId: String): Result<Unit> =
        TvRepository.withRoomKeyedWrite(sourceKey, vodId) {
            runCatching {
                RoomDataManger.deleteVodCollect(collectDbId)
                EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH, SELF_DELETE_ORIGIN))
            }
        }

    const val SELF_DELETE_ORIGIN = "personal_self_delete"

    fun getLanServerStatus(): Pair<String, Boolean> {
        val running = ControlManager.get().isRunning
        val addr = if (running) ControlManager.get().getAddress(false).orEmpty().trim() else ""
        return addr to (running && addr.isNotBlank() && !addr.contains("0.0.0.0"))
    }

    suspend fun ensureLanServerRunning(): Pair<String, Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            ControlManager.get().startServer()
        }
        getLanServerStatus()
    }

    // -------- Settings & Backup/Restore (Module 6) --------

    fun readSettingSnapshot(
        context: Context,
        materialState: TvMaterialState,
    ): SettingSnapshot {
        val homeSource = ApiConfig.get().homeSourceBean
        val sources = ApiConfig.get().sourceBeanList.orEmpty()
            .filter { it.type == 0 || it.type == 1 }
            .map { sb ->
                SettingChoice(
                    value = sb.key.orEmpty(),
                    label = sb.name.orEmpty().ifBlank { sb.key.orEmpty() },
                    subtitle = sb.api,
                )
            }
        val apiUrl = runCatching { Hawk.get(HawkConfig.API_URL, "") }.getOrDefault("")
        val apiHistory: List<String> = runCatching {
            Hawk.get<ArrayList<String>>(HawkConfig.API_HISTORY, ArrayList()).distinct()
        }.getOrDefault(emptyList())
        val homeRec = TvRepository.readHomeRecommendMode()
        val searchView = readSearchViewMode()
        val rawPlayer = runCatching { Hawk.get(HawkConfig.PLAY_TYPE, PlayerType.MEDIA3) }.getOrDefault(PlayerType.MEDIA3)
        val mxInstalled = runCatching {
            val info: Any? = MXPlayer.getPackageInfo()
            info != null
        }.getOrDefault(false)
        val reexInstalled = runCatching {
            val info: Any? = ReexPlayer.getPackageInfo()
            info != null
        }.getOrDefault(false)
        val renderType = runCatching { Hawk.get(HawkConfig.PLAY_RENDER, 0) }.getOrDefault(0)
        val scaleType = runCatching { Hawk.get(HawkConfig.PLAY_SCALE, 0) }.getOrDefault(0)
        val dohIndex = runCatching { Hawk.get(HawkConfig.DOH_URL, 0) }.getOrDefault(0)
        val debugOpen = runCatching { Hawk.get(HawkConfig.DEBUG_OPEN, false) }.getOrDefault(false)
        val backups = listBackupsSync(context)
        val versionName = DefaultConfig.getAppVersionName(context).ifBlank { "1.0" }
        val versionCode = DefaultConfig.getAppVersionCode(context).coerceAtLeast(1)
        val (serverAddr, _) = getLanServerStatus()
        val effectiveLabel = if (materialState.isGlassEnabledOnRegularSurface) "液态玻璃" else "纯色降级"

        return SettingsStateMachine.normalizeSnapshot(
            SettingSnapshot(
                homeSourceKey = homeSource?.key.orEmpty(),
                homeSourceName = homeSource?.name.orEmpty().ifBlank { homeSource?.key.orEmpty() },
                availableSources = sources,
                apiUrl = apiUrl,
                apiHistory = apiHistory,
                materialMode = materialState.preference,
                materialEffectiveLabel = effectiveLabel,
                homeRecMode = homeRec,
                searchViewMode = searchView,
                playerType = rawPlayer,
                mxInstalled = mxInstalled,
                reexInstalled = reexInstalled,
                renderType = renderType,
                scaleType = scaleType,
                dohIndex = dohIndex,
                debugOpen = debugOpen,
                backupFolders = backups,
                appVersionName = versionName,
                appVersionCode = versionCode,
                serverAddress = serverAddr,
            ),
        )
    }

    fun selectHomeSource(sourceKey: String): Boolean {
        val target = ApiConfig.get().getSource(sourceKey) ?: return false
        ApiConfig.get().setSourceBean(target)
        return true
    }

    fun saveConfigUrl(rawUrl: String): String? {
        val validated = SettingsStateMachine.validateConfigUrl(rawUrl) ?: return null
        val currentHistory = runCatching {
            Hawk.get<ArrayList<String>>(HawkConfig.API_HISTORY, ArrayList()).toList()
        }.getOrDefault(emptyList())
        val updatedHistory = ArrayList(SettingsStateMachine.mergeApiHistory(currentHistory, validated, maxSize = 10))
        check(RoomAccess.putPreference(HawkConfig.API_HISTORY, updatedHistory)) { "保存设置失败" }
        check(RoomAccess.putPreference(HawkConfig.API_URL, validated)) { "保存设置失败" }
        return validated
    }

    fun deleteConfigHistoryItem(url: String) {
        val currentHistory = runCatching {
            Hawk.get<ArrayList<String>>(HawkConfig.API_HISTORY, ArrayList())
        }.getOrDefault(ArrayList())
        if (currentHistory.removeAll { it == url }) {
            check(RoomAccess.putPreference(HawkConfig.API_HISTORY, currentHistory)) { "保存设置失败" }
        }
    }

    fun saveHomeRecommendMode(mode: HomeRecommendMode) {
        TvRepository.saveHomeRecommendMode(mode)
    }

    fun savePlayerType(type: Int) {
        check(RoomAccess.putPreference(HawkConfig.PLAY_TYPE, PlayerType.normalize(type))) { "保存设置失败" }
    }

    fun saveRenderType(type: Int) {
        check(RoomAccess.putPreference(HawkConfig.PLAY_RENDER, if (type == 1) 1 else 0)) { "保存设置失败" }
    }

    fun saveScaleType(type: Int) {
        check(RoomAccess.putPreference(HawkConfig.PLAY_SCALE, if (type in 0..5) type else 0)) { "保存设置失败" }
    }

    fun saveDohIndex(index: Int) {
        val normalized = if (index in 0..3) index else 0
        check(RoomAccess.putPreference(HawkConfig.DOH_URL, normalized)) { "保存设置失败" }
        runCatching { OkGoHelper.init() }
    }

    fun toggleDebugOpen() {
        val next = !Hawk.get(HawkConfig.DEBUG_OPEN, false)
        check(RoomAccess.putPreference(HawkConfig.DEBUG_OPEN, next)) { "保存设置失败" }
    }

    private fun backupDirectory(context: Context): File =
        File(context.noBackupFilesDir, "tvbox_backup")

    fun listBackupsSync(context: Context): List<String> {
        val result = ArrayList<String>()
        runCatching {
            val list = backupDirectory(context).listFiles() ?: return@runCatching
            list.sortWith { o1, o2 ->
                when {
                    o1.isDirectory && o2.isFile -> -1
                    o1.isFile && o2.isDirectory -> 1
                    else -> o2.name.compareTo(o1.name)
                }
            }
            for (f in list) {
                if (f.name.startsWith(".")) continue
                if (result.size >= 10) {
                    FileUtils.recursiveDelete(f)
                } else if (f.isDirectory) {
                    result.add(f.name)
                }
            }
        }
        return result
    }

    @JvmStatic
    fun recoverInterruptedRestore() {
        TvBackupRestoreTransaction.recoverInterruptedRestore(androidBackupGateway())
    }

    private fun androidBackupGateway(): BackupStorageGateway = object : BackupStorageGateway {
        override fun getLiveDatabaseFile(): File = AppDataManager.getDatabaseFile()

        override fun closeDatabaseForMaintenance() {
            AppDataManager.closeForMaintenance()
        }

        override fun reopenAndVerifyDatabase() {
            AppDataManager.reopenAndVerify()
        }

        override fun readHawkPrefs(): Map<String, String> {
            val prefs = App.getInstance().getSharedPreferences("Hawk2", Context.MODE_PRIVATE)
            val result = LinkedHashMap<String, String>()
            for ((k, v) in prefs.all) {
                if (v is String) result[k] = v
            }
            return result
        }

        override fun readCryptoPrefs(): Map<String, String> {
            val prefs = App.getInstance().getSharedPreferences("crypto.KEY_256", Context.MODE_PRIVATE)
            val result = LinkedHashMap<String, String>()
            for ((k, v) in prefs.all) {
                if (v is String) result[k] = v
            }
            return result
        }

        override fun replaceHawkPrefs(entries: Map<String, String>): Boolean {
            val editor = App.getInstance().getSharedPreferences("Hawk2", Context.MODE_PRIVATE).edit()
            editor.clear()
            for ((k, v) in entries) {
                editor.putString(k, v)
            }
            return editor.commit()
        }

        override fun replaceCryptoPrefs(entries: Map<String, String>): Boolean {
            val editor = App.getInstance().getSharedPreferences("crypto.KEY_256", Context.MODE_PRIVATE).edit()
            editor.clear()
            for ((k, v) in entries) {
                editor.putString(k, v)
            }
            return editor.commit()
        }

        override fun reinitHawkAfterRestore() {
            Hawk.init(App.getInstance()).build()
        }
    }

    suspend fun createBackup(context: Context): Result<String> =
        TvRepository.withExclusiveDatabaseMaintenance {
            runCatching {
                val rootDir = backupDirectory(context)
                val folderName = SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.US).format(Date())
                TvBackupRestoreTransaction.createBackup(
                    backupRoot = rootDir,
                    folderName = folderName,
                    gateway = androidBackupGateway(),
                )
                folderName
            }
        }

    suspend fun restoreBackup(context: Context, folderName: String): Result<Unit> =
        TvRepository.withExclusiveDatabaseMaintenance {
            runCatching {
                val backupDir = File(backupDirectory(context), folderName)
                TvBackupRestoreTransaction.restoreBackup(
                    backupDir = backupDir,
                    gateway = androidBackupGateway(),
                )
            }.onSuccess {
                runCatching { OkGoHelper.init() }.onFailure {
                    android.util.Log.e("TvWave2Repository", "还原后重新加载网络设置失败", it)
                }
            }
        }
}
