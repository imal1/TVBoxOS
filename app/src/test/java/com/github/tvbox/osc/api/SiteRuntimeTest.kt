package com.github.tvbox.osc.api

import com.github.tvbox.osc.ui.compose.data.TvSourceParser
import com.google.gson.JsonParser
import com.lzy.okgo.OkGo
import java.net.InetSocketAddress
import java.util.Base64
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import org.mockito.Mockito

class SiteRuntimeTest {
    @Test
    fun importsOrderedSitesAggregatesAndExternalLivesWithoutLoadingCode() {
        val config = ApiConfig.get()
        try {
            config.parseJson("https://example.org/config/xgg.json", """{
              // The upstream configuration contains comments.
              "spider":"../lib/base.jar", "sites":[
                {"key":"jar","type":3,"api":"csp_Sample","ext":{"分类":"影片","分类url":"/list/{id}"}},
                {"key":"js","type":3,"api":"lib/drpy2.min.js","ext":"./lib/example.js"},
                {"key":"py","type":3,"api":"../script/demo.py"},
                {"key":"empty","type":1,"api":""}
              ],"parses":[{"type":3,"name":"聚合","url":"Demo"},{"name":"普通","url":"shturl.cc/abc"},{"name":"空地址","url":""}],
              "lives":[{"type":0,"name":"直播","url":"../channels.m3u"}]
            }""")
            assertEquals(listOf("jar", "js", "py", "empty"), config.sourceBeanList.map { it.key })
            assertEquals("csp_Sample", config.getSource("jar").api)
            assertEquals("https://example.org/lib/base.jar", config.getSource("jar").jar)
            assertEquals("/list/{id}", JsonParser.parseString(config.getSource("jar").ext).asJsonObject["分类url"].asString)
            assertEquals("https://example.org/config/lib/drpy2.min.js", config.getSource("js").api)
            assertEquals("https://example.org/config/lib/example.js", config.getSource("js").ext)
            assertEquals("https://example.org/script/demo.py", config.getSource("py").api)
            assertEquals(listOf("Demo", "https://shturl.cc/abc", ""), config.parseBeanList.map { it.url })
            assertEquals(listOf("https://example.org/channels.m3u"), config.externalLiveUrls)
            val failure = runCatching { runBlocking { SiteRuntime.home(config.getSource("empty")) } }.exceptionOrNull()
            assertEquals(SiteRuntime.MISSING_API, failure?.message)
            assertEquals(ApiConfig.DEFAULT_API_URL, ApiConfig.getEffectiveApiUrl())
        } finally {
            config.parseJson("https://example.org/config.json", "{}")
        }
        assertTrue(config.externalLiveUrls.isEmpty())
    }

    @Test
    fun type4RequestsReachHomeCategorySearchDetailAndPlayer() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val requests = mutableListOf<Map<String, String?>>()
        val origin = "http://127.0.0.1:${server.address.port}"
        server.createContext("/api") { exchange ->
            val uri = (origin + exchange.requestURI).toHttpUrl()
            val query = uri.queryParameterNames.associateWith { uri.queryParameter(it) }
            synchronized(requests) { requests.add(query) }
            val content = when {
                "play" in query -> """{"parse":0,"url":"$origin/media.mp4"}"""
                "ac" in query -> """{"list":[{"vod_id":"a","vod_name":"影片","vod_play_from":"line","vod_play_url":"正片\u0024a"}]}"""
                else -> """{"class":[{"type_id":"drama","type_name":"剧集"}],"list":[]}"""
            }.toByteArray()
            exchange.sendResponseHeaders(200, content.size.toLong())
            exchange.responseBody.use { it.write(content) }
        }
        val config = ApiConfig.get()
        val okGo = Mockito.mock(OkGo::class.java)
        Mockito.`when`(okGo.okHttpClient).thenReturn(OkHttpClient())
        server.start()
        try {
            Mockito.mockStatic(OkGo::class.java).use { static ->
                static.`when`<OkGo> { OkGo.getInstance() }.thenReturn(okGo)
                config.parseJson("$origin/config.json", """{"sites":[{"type":4,"key":"s","api":"/api","ext":{"token":"s"}}]}""")
                val source = config.getSource("s")
                runBlocking {
                    assertEquals("drama", TvSourceParser.parseSort(4, SiteRuntime.home(source), "s", "站")!!.tabs.single().id)
                    for (raw in listOf(SiteRuntime.recommend(source), SiteRuntime.category(source, "drama", 2, mapOf("year" to "2026")),
                        SiteRuntime.search(source, "中文 & test", false), SiteRuntime.detail(source, "a"))) {
                        assertEquals("a", TvSourceParser.parseVideoList(4, raw, "s", "站")!!.cards.single().vodId)
                    }
                }
                assertEquals("$origin/media.mp4", JsonParser.parseString(SiteRuntime.play(source, "line", "a")).asJsonObject["url"].asString)
                assertEquals("true", requests[0]["filter"])
                assertEquals("2", requests[2]["pg"])
                assertEquals("drama", requests[2]["t"])
                assertEquals("{\"year\":\"2026\"}", Base64.getDecoder().decode(requests[2]["ext"]).toString(Charsets.UTF_8))
                assertEquals("中文 & test", requests[3]["wd"])
                assertEquals("false", requests[3]["quick"])
                assertEquals("a", requests[4]["ids"])
                assertEquals("line", requests[5]["flag"])
                assertEquals("a", requests[5]["play"])
                assertTrue(requests.all { it["extend"] == "{\"token\":\"s\"}" })
            }
        } finally {
            server.stop(0)
            config.parseJson("$origin/config.json", "{}")
        }
    }
}
