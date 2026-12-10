package com.github.tvbox.osc.api

import com.github.tvbox.osc.bean.SourceBean
import com.github.tvbox.osc.ui.compose.category.CategoryRequestSpec
import com.google.gson.Gson
import com.lzy.okgo.OkGo
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.Base64
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object SiteRuntime {
    const val MISSING_API = "此站点未配置 API，无法加载内容"

    fun supports(source: SourceBean) = source.type in setOf(0, 1, 3, 4)

    suspend fun home(source: SourceBean): String = when (source.type) {
        3 -> plugin(source, "home", filter = source.filterable != 0)
        4 -> request(source, mapOf("filter" to "true"))
        else -> request(source, emptyMap())
    }

    suspend fun recommend(source: SourceBean): String = if (source.type == 3) {
        plugin(source, "recommend")
    } else {
        request(source, mapOf("ac" to "detail"))
    }

    suspend fun category(source: SourceBean, typeId: String, page: Int, filters: Map<String, String>): String {
        if (source.type == 3) return plugin(source, "category", typeId, page.toString(), true, filters = filters)
        val params = CategoryRequestSpec.buildQueryParams(source.type, typeId, page,
            if (source.type == 4) emptyMap() else filters)
        if (source.type == 4) {
            params["filter"] = "true"
            params["ext"] = Base64.getEncoder().encodeToString(Gson().toJson(filters).toByteArray(Charsets.UTF_8))
        }
        return request(source, params)
    }

    suspend fun detail(source: SourceBean, id: String): String = if (source.type == 3) {
        plugin(source, "detail", id)
    } else {
        request(source, mapOf("ac" to if (source.type == 0) "videolist" else "detail", "ids" to id))
    }

    suspend fun search(source: SourceBean, keyword: String, quick: Boolean): String {
        if (source.type == 3) return plugin(source, "search", keyword, filter = quick)
        val params = linkedMapOf("wd" to keyword)
        if (source.type != 0) params["ac"] = "detail"
        if (source.type == 4) params["quick"] = quick.toString()
        return request(source, params)
    }

    /** Called on the player's background executor. */
    @JvmStatic
    @Throws(Exception::class)
    fun play(source: SourceBean, flag: String, id: String): String = runBlocking {
        when (source.type) {
            3 -> plugin(source, "play", id, flag = flag)
            4 -> request(source, mapOf("play" to id, "flag" to flag))
            else -> throw IOException("此站点无需运行播放接口")
        }
    }

    private suspend fun plugin(
        source: SourceBean, op: String, id: String = "", page: String = "1", filter: Boolean = false,
        flag: String = "", filters: Map<String, String> = emptyMap(),
    ): String = runInterruptible {
        val api = source.api.orEmpty()
        val path = api.substringBefore('?').substringBefore('#')
        try {
            when {
                api.isBlank() -> throw IOException(MISSING_API)
                api.startsWith("csp_") -> JarSiteRuntime.call(source, op, id, page, filter, flag, HashMap(filters))
                path.endsWith(".js", true) || path.endsWith(".py", true) ->
                    ScriptSiteRuntime.call(source, op, id, page, filter, flag, HashMap(filters))
                else -> throw IOException("无法识别站点运行方式：$api")
            }
        } catch (e: LinkageError) {
            throw IOException("站点运行依赖缺失：${e.message}", e)
        }
    }

    private suspend fun request(source: SourceBean, params: Map<String, String>): String {
        if (source.api.isNullOrBlank()) throw IOException(MISSING_API)
        if (!supports(source)) throw IOException("不支持的站点类型：${source.type}")
        val query = if (source.type == 4 && !source.ext.isNullOrEmpty()) params + ("extend" to source.ext) else params
        return httpGet(source.api, query)
    }

    internal suspend fun httpGet(baseUrl: String, params: Map<String, String>): String {
        val url = baseUrl.toHttpUrlOrNull()?.newBuilder() ?: throw IOException("无效接口地址：$baseUrl")
        params.forEach { (key, value) -> url.setQueryParameter(key, value) }
        val call = OkGo.getInstance().okHttpClient.newCall(Request.Builder().url(url.build()).get().build())
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching {
                        response.use {
                            if (!it.isSuccessful) throw IOException("HTTP ${it.code}")
                            it.body?.string() ?: throw IOException("空响应内容")
                        }
                    }
                    if (cont.isActive) cont.resumeWith(result)
                }
            })
        }
    }
}
