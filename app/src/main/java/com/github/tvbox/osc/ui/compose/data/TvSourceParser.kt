package com.github.tvbox.osc.ui.compose.data

import com.github.tvbox.osc.bean.AbsJson
import com.github.tvbox.osc.bean.AbsSortJson
import com.github.tvbox.osc.bean.AbsSortXml
import com.github.tvbox.osc.bean.AbsXml
import com.github.tvbox.osc.bean.Movie
import com.github.tvbox.osc.bean.MovieSort
import com.github.tvbox.osc.bean.VodInfo
import com.github.tvbox.osc.ui.compose.detail.DetailEpisodeItem
import com.github.tvbox.osc.ui.compose.detail.DetailLineItem
import com.github.tvbox.osc.ui.compose.detail.DetailPayload
import com.github.tvbox.osc.ui.compose.detail.DetailPlayLaunch
import com.github.tvbox.osc.ui.compose.detail.QuickSearchHit
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.home.HomeCardItem
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import com.thoughtworks.xstream.XStream
import com.thoughtworks.xstream.io.xml.DomDriver
import com.thoughtworks.xstream.security.ArrayTypePermission
import com.thoughtworks.xstream.security.NoTypePermission
import com.thoughtworks.xstream.security.NullPermission
import com.thoughtworks.xstream.security.PrimitiveTypePermission
import javax.xml.parsers.DocumentBuilderFactory

data class ParsedSortResult(
    val tabs: List<CategoryTabModel>,
    val homeVodIds: List<String>,
    val inlineHomeCards: List<HomeCardItem>,
)

data class ParsedVideoListResult(
    val page: Int,
    val pageCount: Int,
    val videos: List<Movie.Video>,
    val cards: List<HomeCardItem>,
)

/**
 * Pure JVM parser for XML and JSON responses returned by TVBox sites and Douban Hot.
 * Preserves sourceKey identity on every parsed item and guards against null/empty fields.
 */
object TvSourceParser {
    private val gson = Gson()

    fun parseSort(
        sourceType: Int,
        raw: String,
        sourceKey: String,
        sourceName: String,
    ): ParsedSortResult? {
        return when (sourceType) {
            0 -> parseSortXml(raw, sourceKey, sourceName)
            1, 3, 4 -> parseSortJson(raw, sourceKey, sourceName)
            else -> null
        }
    }

    fun parseVideoList(
        sourceType: Int,
        raw: String,
        sourceKey: String,
        sourceName: String,
    ): ParsedVideoListResult? {
        val absXml = when (sourceType) {
            0 -> parseVideoXml(raw, sourceKey)
            1, 3, 4 -> parseVideoJson(raw, sourceKey)
            else -> null
        } ?: return null

        val movie = absXml.movie
        val videos = movie?.videoList.orEmpty()
        val cards = videos.map { toHomeCard(it, sourceName) }
        return ParsedVideoListResult(
            page = movie?.page?.coerceAtLeast(1) ?: 1,
            pageCount = movie?.pagecount?.coerceAtLeast(1) ?: 1,
            videos = videos,
            cards = cards,
        )
    }

    fun toHomeCard(video: Movie.Video, sourceName: String): HomeCardItem {
        val sk = video.sourceKey.orEmpty()
        val id = video.id.orEmpty()
        return HomeCardItem(
            stableKey = FocusItemKey.forVod(sk, id),
            sourceKey = sk,
            vodId = id,
            title = video.name?.trim().orEmpty().ifEmpty { "未命名影片" },
            posterUrl = video.pic?.trim()?.takeIf { it.isNotEmpty() },
            year = video.year.takeIf { it > 0 }?.toString(),
            remarks = video.note?.trim()?.takeIf { it.isNotEmpty() },
            vodClass = video.type?.trim()?.takeIf { it.isNotEmpty() },
            synopsis = stripHtmlSimple(video.des),
            sourceName = sourceName.ifBlank { sk },
            isDoubanItem = false,
            director = video.director,
            actor = video.actor,
        )
    }

    fun toQuickSearchHit(video: Movie.Video, sourceName: String): QuickSearchHit {
        val sk = video.sourceKey.orEmpty()
        val id = video.id.orEmpty()
        return QuickSearchHit(
            sourceKey = sk,
            sourceName = sourceName.ifBlank { sk },
            vodId = id,
            title = video.name?.trim().orEmpty().ifEmpty { "未命名影片" },
            posterUrl = video.pic?.trim()?.takeIf { it.isNotEmpty() },
            remarks = video.note?.trim()?.takeIf { it.isNotEmpty() },
        )
    }

    fun toDetailPayload(video: Movie.Video, sourceName: String): DetailPayload {
        val rawInfos = video.urlBean?.infoList.orEmpty()
        val nonEmptyLines = rawInfos.mapNotNull { info ->
            val flag = info.flag?.trim().orEmpty()
            val episodes = info.beanList.orEmpty().mapIndexedNotNull { idx, bean ->
                val epName = bean.name?.trim().orEmpty()
                val epUrl = bean.url?.trim().orEmpty()
                if (epUrl.isEmpty()) {
                    null
                } else {
                    val displayName = epName.ifEmpty { "第${idx + 1}集" }
                    DetailEpisodeItem(
                        stableKey = FocusItemKey.forEpisode(flag, displayName, epUrl),
                        originalIndex = idx,
                        name = displayName,
                        url = epUrl,
                    )
                }
            }
            if (episodes.isEmpty()) null else DetailLineItem(flag = flag.ifEmpty { "默认线路" }, episodes = episodes)
        }

        // Preserve VodInfo's m3u8-first sorting convention
        val sortedLines = nonEmptyLines.sortedWith { a, b ->
            val aM3u8 = a.flag.contains("m3u8")
            val bM3u8 = b.flag.contains("m3u8")
            when {
                aM3u8 && bM3u8 -> a.flag.compareTo(b.flag)
                aM3u8 -> -1
                bM3u8 -> 1
                else -> 0
            }
        }

        return DetailPayload(
            sourceKey = video.sourceKey.orEmpty(),
            sourceName = sourceName,
            vodId = video.id.orEmpty(),
            title = video.name?.trim().orEmpty(),
            posterUrl = video.pic?.trim()?.takeIf { it.isNotEmpty() },
            year = video.year,
            area = video.area,
            lang = video.lang,
            type = video.type,
            director = video.director,
            actor = video.actor,
            synopsis = video.des,
            remarks = video.note,
            lines = sortedLines,
        )
    }

    /**
     * Constructs a PlayActivity- and RoomDataManger-compatible VodInfo from raw Video + DetailPlayLaunch.
     */
    fun buildVodInfoForPlay(
        video: Movie.Video,
        lines: List<DetailLineItem>,
        launch: DetailPlayLaunch,
        resolvedPlayerCfg: String,
    ): VodInfo {
        val info = VodInfo()
        info.last = video.last
        info.id = video.id
        info.tid = video.tid
        info.name = video.name
        info.type = video.type
        info.pic = video.pic
        info.lang = video.lang
        info.area = video.area
        info.year = video.year
        info.state = video.state
        info.note = video.note
        info.actor = video.actor
        info.director = video.director
        info.des = video.des
        info.sourceKey = launch.sourceKey

        val flags = ArrayList<VodInfo.VodSeriesFlag>(lines.size)
        val map = LinkedHashMap<String, MutableList<VodInfo.VodSeries>>(lines.size)
        for (line in lines) {
            val flagObj = VodInfo.VodSeriesFlag(line.flag)
            flagObj.selected = line.flag == launch.playFlag
            flags.add(flagObj)
            val orderedEpisodes = if (launch.reverseSort) line.episodes.asReversed() else line.episodes
            val list = ArrayList<VodInfo.VodSeries>(orderedEpisodes.size)
            orderedEpisodes.forEachIndexed { idx, ep ->
                val series = VodInfo.VodSeries(ep.name, ep.url)
                series.selected = (line.flag == launch.playFlag && idx == launch.displayPlayIndex)
                list.add(series)
            }
            map[line.flag] = list
        }
        info.seriesFlags = flags
        info.seriesMap = LinkedHashMap(map)
        info.playFlag = launch.playFlag
        info.playIndex = launch.displayPlayIndex
        info.playNote = launch.playNote
        info.reverseSort = launch.reverseSort
        info.playerCfg = resolvedPlayerCfg
        return info
    }

    fun parseDoubanHot(json: String): List<HomeCardItem> {
        return runCatching {
            val root = JsonParser.parseString(json).asJsonObject
            val arr = root.getAsJsonArray("data") ?: return emptyList()
            arr.mapIndexedNotNull { index, el ->
                if (!el.isJsonObject) return@mapIndexedNotNull null
                val obj = el.asJsonObject
                fun text(key: String) = obj.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim()?.ifBlank { null }
                fun credits(key: String) = obj.get(key)?.takeIf { it.isJsonArray }?.asJsonArray
                    ?.mapNotNull { it.takeIf { name -> name.isJsonPrimitive }?.asString?.trim()?.ifBlank { null } }
                    ?.joinToString("、")?.ifBlank { null }
                val title = text("title") ?: return@mapIndexedNotNull null
                val identity = text("id") ?: text("url") ?: "$title:$index"
                HomeCardItem(
                    stableKey = "douban:$identity",
                    sourceKey = null,
                    vodId = null,
                    title = title,
                    posterUrl = text("cover"),
                    year = null,
                    remarks = null,
                    vodClass = null,
                    synopsis = null,
                    sourceName = "豆瓣热播",
                    isDoubanItem = true,
                    director = credits("directors"),
                    actor = credits("casts"),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun parseSortJson(raw: String, sourceKey: String, sourceName: String): ParsedSortResult? {
        return runCatching {
            val root = JsonParser.parseString(raw).asJsonObject
            val sortJson: AbsSortJson = gson.fromJson(root, object : TypeToken<AbsSortJson>() {}.type)
            val filterMap = parseFiltersMap(root)
            val tabs = sortJson.classes.orEmpty().mapNotNull { cls ->
                val id = cls.type_id?.trim().orEmpty()
                val name = cls.type_name?.trim().orEmpty()
                if (id.isEmpty() || name.isEmpty()) null
                else CategoryTabModel(
                    id = id,
                    name = name,
                    filters = filterMap[id].orEmpty(),
                )
            }
            val rawVideos = sortJson.list.orEmpty().map { vod ->
                vod.toXmlVideo().also { v ->
                    v.sourceKey = sourceKey
                    populateUrlBeans(v)
                }
            }
            val ids = rawVideos.mapNotNull { it.id?.trim()?.takeIf { s -> s.isNotEmpty() } }
            val cards = rawVideos.map { toHomeCard(it, sourceName) }
            ParsedSortResult(tabs = tabs, homeVodIds = ids, inlineHomeCards = cards)
        }.getOrNull()
    }

    private fun parseFiltersMap(root: JsonObject): Map<String, List<CategoryFilterDimension>> {
        val result = LinkedHashMap<String, List<CategoryFilterDimension>>()
        if (!root.has("filters") || !root.get("filters").isJsonObject) return result
        val filtersObj = root.getAsJsonObject("filters")
        for (typeId in filtersObj.keySet()) {
            val entry = filtersObj.get(typeId) ?: continue
            val dims = ArrayList<CategoryFilterDimension>()
            if (entry.isJsonObject) {
                parseSingleFilter(entry.asJsonObject)?.let { dims.add(it) }
            } else if (entry.isJsonArray) {
                for (el in entry.asJsonArray) {
                    if (el.isJsonObject) {
                        parseSingleFilter(el.asJsonObject)?.let { dims.add(it) }
                    }
                }
            }
            if (dims.isNotEmpty()) {
                result[typeId] = dims
            }
        }
        return result
    }

    private fun parseSingleFilter(obj: JsonObject): CategoryFilterDimension? {
        val key = obj.get("key")?.asString?.trim().orEmpty()
        val name = obj.get("name")?.asString?.trim().orEmpty()
        val valuesArr = obj.get("value")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        if (key.isEmpty() || name.isEmpty()) return null
        val options = ArrayList<CategoryFilterOption>()
        for (el: JsonElement in valuesArr) {
            if (!el.isJsonObject) continue
            val item = el.asJsonObject
            val n = item.get("n")?.asString?.trim().orEmpty()
            val v = item.get("v")?.asString?.trim().orEmpty()
            if (n.isNotEmpty()) {
                options.add(CategoryFilterOption(displayName = n, machineValue = v))
            }
        }
        if (options.isEmpty()) return null
        return CategoryFilterDimension(key = key, name = name, options = options)
    }

    /**
     * Selects the exact requested vodId from a detail response.
     * Prevents mis-pairing requested vodId's Room history with a different video's playback info
     * when a source returns multiple or unrelated entries.
     */
    fun selectDetailVideo(videos: List<Movie.Video>, requestedVodId: String): Movie.Video? {
        val target = requestedVodId.trim()
        if (target.isEmpty()) {
            return videos.firstOrNull()
        }
        return videos.firstOrNull { it.id?.trim() == target }
    }

    private fun createSafeXStream(vararg annotatedTypes: Class<*>): XStream {
        val driver = object : DomDriver("UTF-8") {
            override fun createDocumentBuilderFactory(): DocumentBuilderFactory {
                val factory = super.createDocumentBuilderFactory()
                runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { factory.setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                runCatching { factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false) }
                runCatching { factory.isXIncludeAware = false }
                runCatching { factory.isExpandEntityReferences = false }
                return factory
            }
        }
        val xstream = XStream(driver)
        xstream.addPermission(NoTypePermission.NONE)
        xstream.addPermission(NullPermission.NULL)
        xstream.addPermission(PrimitiveTypePermission.PRIMITIVES)
        xstream.addPermission(ArrayTypePermission.ARRAYS)
        xstream.allowTypeHierarchy(Collection::class.java)
        xstream.allowTypeHierarchy(Map::class.java)
        xstream.allowTypes(
            arrayOf<Class<*>>(
                String::class.java,
                AbsXml::class.java,
                AbsSortXml::class.java,
                Movie::class.java,
                Movie.Video::class.java,
                Movie.Video.UrlBean::class.java,
                Movie.Video.UrlBean.UrlInfo::class.java,
                Movie.Video.UrlBean.UrlInfo.InfoBean::class.java,
                MovieSort::class.java,
                MovieSort.SortData::class.java,
                MovieSort.SortFilter::class.java,
            ),
        )
        xstream.autodetectAnnotations(true)
        xstream.processAnnotations(annotatedTypes)
        xstream.ignoreUnknownElements()
        return xstream
    }

    private fun parseSortXml(raw: String, sourceKey: String, sourceName: String): ParsedSortResult? {
        return runCatching {
            val xstream = createSafeXStream(AbsSortXml::class.java)
            val sanitized = raw
                .replace("<year></year>", "<year>0</year>")
                .replace("<state></state>", "<state>0</state>")
            val data = xstream.fromXML(sanitized) as? AbsSortXml ?: return null
            val tabs = data.classes?.sortList.orEmpty().mapNotNull { sort ->
                val id = sort.id?.trim().orEmpty()
                val name = sort.name?.trim().orEmpty()
                if (id.isEmpty() || name.isEmpty()) null else CategoryTabModel(id = id, name = name)
            }
            val videos = data.list?.videoList.orEmpty().onEach {
                it.sourceKey = sourceKey
                populateUrlBeans(it)
            }
            ParsedSortResult(
                tabs = tabs,
                homeVodIds = videos.mapNotNull { it.id?.trim()?.takeIf { s -> s.isNotEmpty() } },
                inlineHomeCards = videos.map { toHomeCard(it, sourceName) },
            )
        }.getOrNull()
    }

    private fun parseVideoJson(raw: String, sourceKey: String): AbsXml? {
        return runCatching {
            val rootEl = JsonParser.parseString(raw)
            if (rootEl == null || !rootEl.isJsonObject) return null
            val rootObj = rootEl.asJsonObject
            // Distinguish valid empty list ("list": []) from error/invalid JSON payloads lacking "list".
            val listEl = rootObj.get("list")
            if (listEl == null || !listEl.isJsonArray) return null

            val absJson: AbsJson = gson.fromJson(rootObj, object : TypeToken<AbsJson>() {}.type)
            if (absJson.list == null) {
                absJson.list = ArrayList()
            }
            val data = absJson.toAbsXml()
            data.movie?.videoList?.forEach { video ->
                video.sourceKey = sourceKey
                populateUrlBeans(video)
            }
            data
        }.getOrNull()
    }

    private fun parseVideoXml(raw: String, sourceKey: String): AbsXml? {
        return runCatching {
            val xstream = createSafeXStream(AbsXml::class.java)
            val sanitized = raw
                .replace("<year></year>", "<year>0</year>")
                .replace("<state></state>", "<state>0</state>")
            val data = xstream.fromXML(sanitized) as? AbsXml ?: return null
            if (data.movie == null) return null
            data.movie.videoList?.forEach { video ->
                video.sourceKey = sourceKey
                populateUrlBeans(video)
            }
            data
        }.getOrNull()
    }

    private fun populateUrlBeans(video: Movie.Video) {
        val infos = video.urlBean?.infoList ?: return
        for (urlInfo in infos) {
            val urlsRaw = urlInfo.urls ?: continue
            val parts = if (urlsRaw.contains("#")) urlsRaw.split("#") else listOf(urlsRaw)
            val list = ArrayList<Movie.Video.UrlBean.UrlInfo.InfoBean>()
            for (part in parts) {
                val dollarIdx = part.indexOf('$')
                if (dollarIdx >= 0) {
                    val name = part.substring(0, dollarIdx)
                    val url = part.substring(dollarIdx + 1)
                    if (url.isNotBlank()) {
                        list.add(Movie.Video.UrlBean.UrlInfo.InfoBean(name, url))
                    }
                } else if (part.isNotBlank()) {
                    list.add(Movie.Video.UrlBean.UrlInfo.InfoBean("", part))
                }
            }
            urlInfo.beanList = list
        }
    }

    private val HTML_TAG_REGEX = Regex("<[^>]*>")
    private val SPACE_REGEX = Regex("\\s+")

    private fun stripHtmlSimple(raw: String?): String? {
        val text = raw ?: return null
        return text.replace(HTML_TAG_REGEX, "")
            .replace("&nbsp;", " ")
            .replace(SPACE_REGEX, " ")
            .trim()
            .takeIf { it.isNotEmpty() }
    }
}
