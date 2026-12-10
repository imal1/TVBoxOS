package com.github.tvbox.osc.ui.compose.data

import android.app.Activity
import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.cache.RoomDataManger
import com.github.tvbox.osc.data.AppDataManager
import com.github.tvbox.osc.data.RoomAccess
import com.github.tvbox.osc.event.RefreshEvent
import com.github.tvbox.osc.ui.compose.category.CategoryRequestSpec
import com.github.tvbox.osc.ui.compose.detail.DetailHistorySnapshot
import com.github.tvbox.osc.ui.compose.detail.DetailLineItem
import com.github.tvbox.osc.ui.compose.detail.DetailPayload
import com.github.tvbox.osc.ui.compose.detail.DetailPlayLaunch
import com.github.tvbox.osc.ui.compose.detail.QuickSearchHit
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.home.HomeCardItem
import com.github.tvbox.osc.ui.compose.home.HomeRecommendMode
import com.github.tvbox.osc.util.HawkConfig
import com.github.tvbox.osc.util.PlayerType
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.lzy.okgo.OkGo
import com.orhanobut.hawk.Hawk
import java.io.IOException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import org.greenrobot.eventbus.EventBus
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

sealed interface ApiConfigLoadOutcome {
    data object EmptyConfig : ApiConfigLoadOutcome
    data class Error(val message: String) : ApiConfigLoadOutcome
    data class Success(val homeSourceKey: String, val homeSourceName: String) : ApiConfigLoadOutcome
}

data class FetchedDetailBundle(
    val rawVideo: Movie.Video,
    val payload: DetailPayload,
    val history: DetailHistorySnapshot?,
    val isCollected: Boolean,
    val localStateFailed: Boolean = false,
)

internal class ConfigReadyCoordinator {
    private var cached: ApiConfigLoadOutcome? = null
    private var pending: CompletableDeferred<ApiConfigLoadOutcome>? = null
    private var generation = 0L

    suspend fun load(
        refresh: Boolean,
        loaded: () -> ApiConfigLoadOutcome?,
        start: ((ApiConfigLoadOutcome) -> Unit) -> Unit,
    ): ApiConfigLoadOutcome {
        val request = synchronized(this) {
            val current = pending
            if (current != null && !refresh) {
                current to null
            } else {
                if (!refresh) (loaded() ?: cached)?.let { return it }
                generation++
                cached = null
                val next = current ?: CompletableDeferred<ApiConfigLoadOutcome>()
                pending = next
                next to generation
            }
        }
        val (completion, requestGeneration) = request
        if (requestGeneration != null) {
            fun finish(outcome: ApiConfigLoadOutcome) {
                synchronized(this) {
                    if (pending !== completion || requestGeneration != generation) return
                    cached = outcome.takeUnless { it is ApiConfigLoadOutcome.Error }
                    pending = null
                }
                completion.complete(outcome)
            }
            try {
                start(::finish)
            } catch (e: Exception) {
                finish(ApiConfigLoadOutcome.Error(e.message ?: "拉取配置失败"))
            }
        }
        return completion.await()
    }
}

/**
 * Shared real data repository for Compose TV screens.
 * Runs all HTTP (OkHttp via OkGo client with DoH) and Room calls on Dispatchers.IO,
 * and preserves full sourceKey + generation isolation.
 */
object TvRepository {

    private data class CachedTabsEntry(
        val configVersion: Long,
        val sourceKey: String,
        val tabs: List<CategoryTabModel>,
    )

    @Volatile
    private var cachedTabsEntry: CachedTabsEntry = CachedTabsEntry(-1L, "", emptyList())

    private val roomMutexes = ConcurrentHashMap<String, Mutex>()

    private val configCoordinator = ConfigReadyCoordinator()

    internal fun roomMutexFor(sourceKey: String, vodId: String): Mutex =
        roomMutexes.computeIfAbsent("$sourceKey#$vodId") { Mutex() }

    internal suspend fun <T> withRoomRead(block: () -> T): T = withContext(Dispatchers.IO) {
        RoomAccess.withAccess(block)
    }

    internal suspend fun <T> withRoomKeyedWrite(sourceKey: String, vodId: String, block: () -> T): T =
        withContext(Dispatchers.IO) {
            roomMutexFor(sourceKey, vodId).withLock {
                RoomAccess.withAccess(block)
            }
        }

    internal suspend fun <T> withExclusiveDatabaseMaintenance(block: () -> T): T =
        RoomAccess.withMaintenance(block)

    /**
     * Ensures shared ApiConfig has completed initial load before cold-start consumers (e.g. remote search)
     * read searchable sources. Waits for an in-flight load or triggers one if Idle.
     * Cancelling a waiter NEVER marks the shared state Ready before the real request finishes.
     */
    suspend fun ensureConfigReady(activity: Activity?, useCache: Boolean = false): ApiConfigLoadOutcome =
        loadConfig(activity, useCache, refresh = false)

    fun getCachedCategoryTab(sourceKey: String, typeId: String): CategoryTabModel? {
        val entry = cachedTabsEntry
        if (entry.sourceKey != sourceKey || entry.configVersion != ApiConfig.get().activeConfigVersion) return null
        return entry.tabs.firstOrNull { it.id == typeId }
    }

    fun getCachedTabs(sourceKey: String): List<CategoryTabModel> {
        val entry = cachedTabsEntry
        return if (entry.sourceKey == sourceKey && entry.configVersion == ApiConfig.get().activeConfigVersion) {
            entry.tabs
        } else {
            emptyList()
        }
    }

    fun readHomeRecommendMode(): HomeRecommendMode {
        val stored = runCatching { Hawk.get(HawkConfig.HOME_REC, 0) }.getOrDefault(0)
        return HomeRecommendMode.fromHawk(stored)
    }

    fun saveHomeRecommendMode(mode: HomeRecommendMode) {
        RoomAccess.savePreference(HawkConfig.HOME_REC, mode.hawkValue)
    }

    fun getHomeSource(): SourceBean? {
        val home = ApiConfig.get().homeSourceBean
        return if (home != null && !home.key.isNullOrBlank()) home else null
    }

    fun getQuickSearchableSources(): List<SourceBean> {
        val all = ArrayList(ApiConfig.get().sourceBeanList)
        val home = ApiConfig.get().homeSourceBean
        if (home != null && !home.key.isNullOrBlank()) {
            all.remove(home)
            all.add(0, home)
        }
        return all.filter { (it.type == 0 || it.type == 1) && it.isSearchable && it.isQuickSearch }
    }

    suspend fun loadApiConfig(activity: Activity, useCache: Boolean): ApiConfigLoadOutcome =
        loadConfig(activity, useCache, refresh = true)

    private fun currentConfig(): ApiConfigLoadOutcome {
        val home = ApiConfig.get().homeSourceBean
        if (ApiConfig.get().sourceBeanList.isNullOrEmpty() || home == null || home.key.isNullOrBlank()) {
            return ApiConfigLoadOutcome.EmptyConfig
        }
        return ApiConfigLoadOutcome.Success(home.key, home.name.orEmpty().ifBlank { home.key })
    }

    private suspend fun loadConfig(activity: Activity?, useCache: Boolean, refresh: Boolean) =
        configCoordinator.load(refresh, loaded = { currentConfig() as? ApiConfigLoadOutcome.Success }) { finish ->
            if (activity == null) {
                finish(ApiConfigLoadOutcome.Error("无法加载数据源配置"))
            } else {
                ApiConfig.get().loadConfig(useCache, object : ApiConfig.LoadConfigCallback {
                    override fun success() = finish(currentConfig())
                    override fun retry() = finish(ApiConfigLoadOutcome.Error("拉取配置失败"))
                    override fun error(msg: String?) = finish(
                        if (msg == "-1") ApiConfigLoadOutcome.EmptyConfig
                        else ApiConfigLoadOutcome.Error(msg.orEmpty().ifBlank { "拉取配置失败" }),
                    )
                }, activity)
            }
        }

    suspend fun fetchSortAndSiteRec(
        sourceKey: String,
        includeSiteRecommend: Boolean,
    ): Result<Pair<List<CategoryTabModel>, List<HomeCardItem>>> = withContext(Dispatchers.IO) {
        runCatching {
            val source = ApiConfig.get().getSource(sourceKey)
                ?: throw IOException("未找到数据源：$sourceKey")
            if (source.type != 0 && source.type != 1) {
                throw IOException("当前仅支持标准 XML/JSON 数据源")
            }
            val configVersion = ApiConfig.get().activeConfigVersion
            val body = httpGet(source.api, emptyMap())
            val parsed = TvSourceParser.parseSort(
                sourceType = source.type,
                raw = body,
                sourceKey = source.key,
                sourceName = source.name.orEmpty(),
            ) ?: throw IOException("解析分类与首页数据失败")

            if (ApiConfig.get().activeConfigVersion == configVersion) {
                cachedTabsEntry = CachedTabsEntry(configVersion, source.key, parsed.tabs)
            }

            val recCards = if (!includeSiteRecommend) {
                emptyList()
            } else if (parsed.homeVodIds.isNotEmpty()) {
                val detailParams = LinkedHashMap<String, String>().apply {
                    put("ac", if (source.type == 0) "videolist" else "detail")
                    put("ids", parsed.homeVodIds.joinToString(","))
                }
                val detailCards = runCatching {
                    val detailRaw = httpGet(source.api, detailParams)
                    TvSourceParser.parseVideoList(
                        sourceType = source.type,
                        raw = detailRaw,
                        sourceKey = source.key,
                        sourceName = source.name.orEmpty(),
                    )?.cards.orEmpty()
                }.getOrDefault(emptyList())
                detailCards.ifEmpty { parsed.inlineHomeCards }
            } else {
                parsed.inlineHomeCards
            }

            parsed.tabs to recCards
        }
    }

    suspend fun fetchDoubanHot(): Result<List<HomeCardItem>> = withContext(Dispatchers.IO) {
        runCatching {
            val cal = Calendar.getInstance()
            val year = cal.get(Calendar.YEAR)
            val month = cal.get(Calendar.MONTH) + 1
            val day = cal.get(Calendar.DATE)
            val today = "$year$month$day"
            val cachedDay = runCatching { Hawk.get("home_hot_day", "") }.getOrDefault("")
            if (cachedDay == today) {
                val cachedJson = runCatching { Hawk.get("home_hot", "") }.getOrDefault("")
                if (cachedJson.isNotEmpty()) {
                    val cached = TvSourceParser.parseDoubanHot(cachedJson)
                    if (cached.isNotEmpty()) return@runCatching cached
                }
            }
            val url = "https://movie.douban.com/j/new_search_subjects?sort=U&range=0,10&tags=&playable=1&start=0&year_range=$year,$year"
            val json = httpGet(url, emptyMap())
            val parsed = TvSourceParser.parseDoubanHot(json)
            if (parsed.isNotEmpty()) {
                RoomAccess.savePreference("home_hot_day", today)
                RoomAccess.savePreference("home_hot", json)
            }
            parsed
        }
    }

    suspend fun fetchRecentHistory(limit: Int = 10): Result<List<HomeCardItem>> = withRoomRead {
        runCatching {
            val records = RoomDataManger.getAllVodRecord(limit).orEmpty()
            records.map { info ->
                val sk = info.sourceKey.orEmpty()
                val sourceName = ApiConfig.get().getSource(sk)?.name?.ifBlank { sk } ?: sk
                val remark = if (!info.playNote.isNullOrBlank()) "上次看到 ${info.playNote}" else info.note?.takeIf { it.isNotBlank() }
                HomeCardItem(
                    stableKey = FocusItemKey.forVod(sk, info.id.orEmpty()),
                    sourceKey = sk,
                    vodId = info.id.orEmpty(),
                    title = info.name.orEmpty().ifBlank { "未命名影片" },
                    posterUrl = info.pic?.trim()?.takeIf { it.isNotEmpty() },
                    year = info.year.takeIf { it > 0 }?.toString(),
                    remarks = remark,
                    vodClass = info.type?.trim()?.takeIf { it.isNotEmpty() },
                    synopsis = info.des?.trim()?.takeIf { it.isNotEmpty() },
                    sourceName = sourceName,
                    isDoubanItem = false,
                )
            }
        }
    }

    suspend fun fetchCategoryPage(
        sourceKey: String,
        typeId: String,
        page: Int,
        filterSelect: Map<String, String>,
    ): Result<ParsedVideoListResult> = withContext(Dispatchers.IO) {
        runCatching {
            val source = ApiConfig.get().getSource(sourceKey)
                ?: throw IOException("未找到数据源：$sourceKey")
            if (source.type != 0 && source.type != 1) {
                throw IOException("当前仅支持标准 XML/JSON 数据源")
            }
            val params = CategoryRequestSpec.buildQueryParams(
                sourceType = source.type,
                typeId = typeId,
                page = page,
                filterSelect = filterSelect,
            )
            val body = httpGet(source.api, params)
            TvSourceParser.parseVideoList(
                sourceType = source.type,
                raw = body,
                sourceKey = source.key,
                sourceName = source.name.orEmpty(),
            ) ?: throw IOException("解析分类列表失败")
        }
    }

    suspend fun fetchDetail(
        sourceKey: String,
        vodId: String,
    ): Result<FetchedDetailBundle?> = withContext(Dispatchers.IO) {
        runCatching {
            val source = ApiConfig.get().getSource(sourceKey)
                ?: throw IOException("未找到数据源：$sourceKey")
            if (source.type != 0 && source.type != 1) {
                throw IOException("当前仅支持标准 XML/JSON 数据源")
            }
            val params = LinkedHashMap<String, String>().apply {
                put("ac", if (source.type == 0) "videolist" else "detail")
                put("ids", vodId)
            }
            val body = httpGet(source.api, params)
            val parsed = TvSourceParser.parseVideoList(
                sourceType = source.type,
                raw = body,
                sourceKey = source.key,
                sourceName = source.name.orEmpty(),
            ) ?: throw IOException("解析影片详情失败")
            val video = TvSourceParser.selectDetailVideo(parsed.videos, vodId) ?: return@runCatching null
            val payload = TvSourceParser.toDetailPayload(video, source.name.orEmpty().ifBlank { source.key })

            val localResult = runCatching { readDetailLocalState(sourceKey, vodId) }
            if (localResult.exceptionOrNull() is kotlinx.coroutines.CancellationException) {
                throw localResult.exceptionOrNull()!!
            }
            val (history, collected) = localResult.getOrDefault(null to false)
            FetchedDetailBundle(
                rawVideo = video,
                payload = payload,
                history = history,
                isCollected = collected,
                localStateFailed = localResult.isFailure,
            )
        }
    }

    suspend fun readDetailLocalState(
        sourceKey: String,
        vodId: String,
    ): Pair<DetailHistorySnapshot?, Boolean> = withRoomKeyedWrite(sourceKey, vodId) {
        val savedRecord = RoomDataManger.getVodInfo(sourceKey, vodId)
        val history = savedRecord?.let { rec ->
            DetailHistorySnapshot(
                playFlag = rec.playFlag,
                playIndex = rec.playIndex.coerceAtLeast(0),
                reverseSort = rec.reverseSort,
                playerCfg = rec.playerCfg.orEmpty(),
            )
        }
        val collected = AppDataManager.get().vodCollectDao.getVodCollect(sourceKey, vodId) != null
        history to collected
    }

    suspend fun toggleCollect(
        sourceKey: String,
        vodId: String,
        rawVideo: Movie.Video,
    ): Boolean = withRoomKeyedWrite(sourceKey, vodId) {
        val dao = AppDataManager.get().vodCollectDao
        val existing = dao.getVodCollect(sourceKey, vodId)
        if (existing != null) {
            dao.delete(existing)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
            false
        } else {
            val info = VodInfo().apply {
                id = vodId
                name = rawVideo.name
                pic = rawVideo.pic
                this.sourceKey = sourceKey
            }
            RoomDataManger.insertVodCollect(sourceKey, info)
            EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
            true
        }
    }

    suspend fun persistHistoryAndBuildVodInfo(
        rawVideo: Movie.Video,
        lines: List<DetailLineItem>,
        launch: DetailPlayLaunch,
    ): VodInfo = withRoomKeyedWrite(launch.sourceKey, launch.vodId) {
        val cfg = if (launch.playerCfg.isBlank()) {
            PlayerType.initialVodConfig(Hawk.get(HawkConfig.PLAY_TYPE, PlayerType.MEDIA3))
        } else {
            launch.playerCfg
        }
        val vodInfo = TvSourceParser.buildVodInfoForPlay(
            video = rawVideo,
            lines = lines,
            launch = launch,
            resolvedPlayerCfg = cfg,
        )
        RoomDataManger.insertVodRecord(launch.sourceKey, vodInfo)
        EventBus.getDefault().post(RefreshEvent(RefreshEvent.TYPE_HISTORY_REFRESH))
        vodInfo
    }

    suspend fun fetchQuickSearchWords(title: String): List<String> = withContext(Dispatchers.IO) {
        val cleaned = title.trim()
        if (cleaned.isEmpty()) return@withContext emptyList()
        runCatching {
            val encoded = URLEncoder.encode(cleaned, StandardCharsets.UTF_8.name())
            val url = "http://api.pullword.com/get.php?source=$encoded&param1=0&param2=0&json=1"
            val json = httpGet(url, emptyMap())
            val arr = Gson().fromJson(json, JsonArray::class.java)
            val words = arr.mapNotNull { el ->
                runCatching { el.asJsonObject.get("t")?.asString?.trim() }.getOrNull()?.takeIf { it.isNotEmpty() }
            }.distinct()
            if (cleaned in words) words else words + cleaned
        }.getOrDefault(listOf(cleaned))
    }

    suspend fun fetchQuickSearchFromSource(
        sourceKey: String,
        keyword: String,
    ): Result<List<QuickSearchHit>> = withContext(Dispatchers.IO) {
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
            val body = httpGet(source.api, params)
            val parsed = TvSourceParser.parseVideoList(
                sourceType = source.type,
                raw = body,
                sourceKey = source.key,
                sourceName = source.name.orEmpty(),
            ) ?: throw IOException("解析快搜结果失败")
            parsed.videos.map { video ->
                TvSourceParser.toQuickSearchHit(video, source.name.orEmpty().ifBlank { source.key })
            }
        }
    }

    internal suspend fun httpGet(baseUrl: String, params: Map<String, String>): String {
        val parsedUrl = baseUrl.toHttpUrlOrNull()
            ?: throw IOException("无效接口地址：$baseUrl")
        val urlBuilder = parsedUrl.newBuilder()
        for ((k, v) in params) {
            urlBuilder.addQueryParameter(k, v)
        }
        val request = Request.Builder()
            .url(urlBuilder.build())
            .get()
            .build()
        val call = OkGo.getInstance().okHttpClient.newCall(request)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                runCatching { call.cancel() }
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) {
                        cont.resumeWithException(e)
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            if (cont.isActive) {
                                cont.resumeWithException(IOException("HTTP ${resp.code}"))
                            }
                            return
                        }
                        val bodyStr = runCatching { resp.body?.string() }.getOrNull()
                        if (bodyStr == null) {
                            if (cont.isActive) {
                                cont.resumeWithException(IOException("空响应内容"))
                            }
                        } else if (cont.isActive) {
                            cont.resume(bodyStr)
                        }
                    }
                }
            })
        }
    }
}
