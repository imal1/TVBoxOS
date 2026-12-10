package com.github.tvbox.osc.ui.compose

import com.github.tvbox.osc.api.ApiConfig
import com.github.tvbox.osc.ui.compose.category.CategoryStateMachine
import com.github.tvbox.osc.ui.compose.data.TvSourceParser
import com.github.tvbox.osc.ui.compose.detail.DetailStateMachine
import com.github.tvbox.osc.ui.compose.detail.QuickSearchHit
import com.github.tvbox.osc.ui.compose.focus.FocusAnchor
import com.github.tvbox.osc.ui.compose.focus.FocusAnchorCoordinator
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.focus.FocusRestoreResult
import com.github.tvbox.osc.ui.compose.home.HomeCardItem
import com.github.tvbox.osc.util.DefaultConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * JVM regression suite verifying all Wave 1 blockers (#46, #50, #51, #52, #54, #60, #66).
 */
class Wave1RegressionTest {

    @Test
    fun isVideoFormatRecognizesFixtureAndShortDirectMediaButRejectsParsersAndHtml() {
        // P0 #60 / #66: exact t5_fixture.py URL (25 chars between http and .mp4)
        assertTrue(DefaultConfig.isVideoFormat("http://10.0.2.2:28765/fixture.mp4"))
        assertTrue(DefaultConfig.isVideoFormat("http://192.168.1.2/a.m3u8"))
        assertTrue(DefaultConfig.isVideoFormat("https://cdn.example.com/v.mp4?token=abc#frag"))

        // Reject parser-prefixed URLs, ordinary HTML pages, and cdn-tos assets
        assertFalse(DefaultConfig.isVideoFormat("https://jx.example.com/?url=https://a.com/v.mp4"))
        assertFalse(DefaultConfig.isVideoFormat("https://jx.example.com/?url=http%3A%2F%2Fa.com%2Fv.mp4"))
        assertFalse(DefaultConfig.isVideoFormat("https://www.example.com/watch/12345.html"))
        assertFalse(DefaultConfig.isVideoFormat("http://cdn-tos.example.com/app.js"))
        assertFalse(DefaultConfig.isVideoFormat(null))
        assertFalse(DefaultConfig.isVideoFormat("   "))
    }

    @Test
    fun sourceParserRejectsDisallowedXStreamTypesAndXxeDoctype() {
        val maliciousXStreamXml = """
            <java.lang.ProcessBuilder>
              <command><string>id</string></command>
            </java.lang.ProcessBuilder>
        """.trimIndent()
        assertNull(TvSourceParser.parseVideoList(0, maliciousXStreamXml, "src_xml", "XML源"))
        assertNull(TvSourceParser.parseSort(0, maliciousXStreamXml, "src_xml", "XML源"))

        val xxeXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE rss [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <rss version="5.1"><list page="1" pagecount="1"><video><id>1</id><name>&xxe;</name></video></list></rss>
        """.trimIndent()
        assertNull(TvSourceParser.parseVideoList(0, xxeXml, "src_xml", "XML源"))

        val validXml = """
            <rss version="5.1">
              <list page="1" pagecount="2">
                <video>
                  <id>42</id>
                  <name>合法影片</name>
                  <type>电影</type>
                  <pic>https://img.example.com/42.jpg</pic>
                  <dl><dd flag="m3u8">正片${'$'}https://cdn.example.com/42.m3u8</dd></dl>
                </video>
              </list>
            </rss>
        """.trimIndent()
        val parsed = TvSourceParser.parseVideoList(0, validXml, "src_xml", "XML源")
        assertNotNull(parsed)
        assertEquals(1, parsed!!.videos.size)
        assertEquals("42", parsed.videos[0].id)
        assertEquals("合法影片", parsed.videos[0].name)
    }

    @Test
    fun sourceParserDistinguishesValidEmptyListFromErrorJsonAndSelectsExactDetailId() {
        // Error JSON lacking "list" must return null (error/retryable), NOT empty list
        val errorJson = """{"code": 500, "msg": "upstream unavailable"}"""
        assertNull(TvSourceParser.parseVideoList(1, errorJson, "src_a", "源甲"))

        // Valid empty list ("list": []) must parse as empty list
        val validEmptyJson = """{"page": 1, "pagecount": 1, "list": []}"""
        val emptyParsed = TvSourceParser.parseVideoList(1, validEmptyJson, "src_a", "源甲")
        assertNotNull(emptyParsed)
        assertTrue(emptyParsed!!.videos.isEmpty())

        // Multi-video detail response must select exact requested vodId, never mismatch first entry
        val multiJson = """
            {
              "list": [
                {"vod_id": "10", "vod_name": "其他影片", "vod_play_from": "f", "vod_play_url": "正片${'$'}http://a/10.mp4"},
                {"vod_id": "20", "vod_name": "目标影片", "vod_play_from": "f", "vod_play_url": "正片${'$'}http://a/20.mp4"}
              ]
            }
        """.trimIndent()
        val multiParsed = TvSourceParser.parseVideoList(1, multiJson, "src_a", "源甲")!!
        val exact = TvSourceParser.selectDetailVideo(multiParsed.videos, "20")
        assertNotNull(exact)
        assertEquals("目标影片", exact!!.name)
        assertNull(TvSourceParser.selectDetailVideo(multiParsed.videos, "999"))
    }

    @Test
    fun categoryAndDetailStateMachinesDeduplicateWithinSingleBatchAndDropBlankIdentity() {
        val catSm = CategoryStateMachine("src_a", "源甲", "1", "电影", emptyList())
        val req1 = catSm.loadInitialPage()
        val dupCard1 = HomeCardItem(
            stableKey = FocusItemKey.forVod("src_a", "1"),
            sourceKey = "src_a",
            vodId = "1",
            title = "影片1",
            posterUrl = null,
            year = null,
            remarks = null,
            vodClass = null,
            synopsis = null,
            sourceName = "源甲",
            isDoubanItem = false,
        )
        val blankIdCard = dupCard1.copy(vodId = "", stableKey = FocusItemKey.forVod("src_a", ""))
        catSm.onPageLoaded(req1, listOf(dupCard1, dupCard1, blankIdCard), pageCount = 2)
        assertEquals(1, catSm.state.items.size)

        val req2 = catSm.requestNextPage()!!
        val dupPage2 = dupCard1.copy(vodId = "2", stableKey = FocusItemKey.forVod("src_a", "2"), title = "影片2")
        catSm.onPageLoaded(req2, listOf(dupPage2, dupPage2, dupCard1), pageCount = 2)
        assertEquals(2, catSm.state.items.size)

        val detailSm = DetailStateMachine("src_a", "1")
        val qGen = detailSm.startQuickSearch("测试", listOf("src_b"))
        val hitB1 = QuickSearchHit(
            sourceKey = "src_b",
            sourceName = "源乙",
            vodId = "1",
            title = "同号异站",
            posterUrl = null,
            remarks = null,
        )
        val blankHit = hitB1.copy(sourceKey = "")
        detailSm.onQuickSearchSourceResult(qGen, "src_b", listOf(hitB1, hitB1, blankHit))
        assertEquals(1, detailSm.state.quickSearchResults.size)
        assertEquals("src_b", detailSm.state.quickSearchResults[0].sourceKey)
    }

    @Test
    fun focusCoordinatorResolvesNeighborsWithinSameZoneAndDefersConsume() {
        val coordinator = FocusAnchorCoordinator()
        val route = "cat_entry_1"
        val card1 = FocusItemKey.forVod("src_a", "1")
        val card2 = FocusItemKey.forVod("src_a", "2")
        val card3 = FocusItemKey.forVod("src_a", "3")
        val searchKey = FocusItemKey.forAction("search")

        coordinator.saveAnchor(
            FocusAnchor(routeKey = route, zone = "grid", stableKey = card2, slotIndex = 1),
        )
        coordinator.beginRestore(route)

        // card2 disappeared; zoneItems has topbar + remaining grid [card1, card3].
        // Must pick same-zone neighbor card3 (slot 1), NEVER topbar searchKey.
        val zones = mapOf(
            "topbar" to listOf(searchKey),
            "grid" to listOf(card1, card3),
        )
        val res = coordinator.resolveRestoreTargetByZone(
            routeKey = route,
            zoneItems = zones,
            isLoading = false,
            fallbackTargetKey = searchKey,
            consumeImmediately = false,
        )
        assertTrue(res is FocusRestoreResult.Target)
        assertEquals(card3, (res as FocusRestoreResult.Target).stableKey)
        // Pending restore remains until caller confirms mount/focus succeeded
        assertTrue(coordinator.hasPendingRestore(route))

        coordinator.confirmRestoreConsumed(route)
        assertFalse(coordinator.hasPendingRestore(route))

        // Permanently popped route anchor is removed from saved state
        coordinator.clearRoute(route)
        assertTrue(coordinator.exportSavedState().isEmpty())
    }

    @Test
    fun apiConfigParsesMinimalT5FixtureWithoutParsesAdsLivesOrFlags() {
        val fixtureJson = """
            {
              "sites": [
                {"key": "fixture_a", "name": "本地测试源甲", "type": 1, "api": "http://10.0.2.2:28765/api/a", "searchable": 1, "quickSearch": 1},
                {"key": "fixture_b", "name": "本地测试源乙", "type": 1, "api": "http://10.0.2.2:28765/api/b", "searchable": 1, "quickSearch": 1}
              ]
            }
        """.trimIndent()
        val apiConfig = ApiConfig.get()
        apiConfig.parseJson("http://10.0.2.2:28765/config.json", fixtureJson)
        assertEquals(2, apiConfig.sourceBeanList.size)
        assertEquals("fixture_a", apiConfig.homeSourceBean.key)
        assertTrue(apiConfig.parseBeanList.isEmpty())
        assertTrue(apiConfig.channelGroupList.isEmpty())

        // Empty sites config (t5-empty-config) must clear previous sites cleanly
        apiConfig.parseJson("http://10.0.2.2:28765/config.json", """{"sites": []}""")
        assertTrue(apiConfig.sourceBeanList.isEmpty())
    }
}
