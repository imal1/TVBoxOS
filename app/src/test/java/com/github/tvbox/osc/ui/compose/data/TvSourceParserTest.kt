package com.github.tvbox.osc.ui.compose.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvSourceParserTest {

    @Test
    fun parsesType1JsonSortWithFiltersAndHomeVideos() {
        val json = """
            {
              "class": [
                {"type_id": "1", "type_name": "电影"},
                {"type_id": "2", "type_name": "剧集"}
              ],
              "filters": {
                "1": [
                  {
                    "key": "area",
                    "name": "地区",
                    "value": [
                      {"n": "全部", "v": ""},
                      {"n": "内地", "v": "cn"}
                    ]
                  }
                ]
              },
              "list": [
                {"vod_id": "10", "vod_name": "星际回响", "vod_pic": "", "vod_remarks": "HD", "vod_year": "2026"}
              ]
            }
        """.trimIndent()

        val parsed = TvSourceParser.parseSort(sourceType = 1, raw = json, sourceKey = "fixture_a", sourceName = "源甲")
        assertNotNull(parsed)
        assertEquals(2, parsed!!.tabs.size)
        assertEquals("1", parsed.tabs[0].id)
        assertEquals("电影", parsed.tabs[0].name)
        assertEquals(1, parsed.tabs[0].filters.size)
        assertEquals("area", parsed.tabs[0].filters[0].key)
        assertEquals("cn", parsed.tabs[0].filters[0].options[1].machineValue)
        assertTrue(parsed.tabs[1].filters.isEmpty())
        assertEquals(listOf("10"), parsed.homeVodIds)
    }

    @Test
    fun parsesType1JsonDetailAndOrdersM3u8LinesFirst() {
        val json = """
            {
              "page": 1,
              "pagecount": 2,
              "limit": "20",
              "total": 25,
              "list": [
                {
                  "vod_id": "1",
                  "vod_name": "测试影片甲01",
                  "vod_pic": "",
                  "vod_remarks": "第1集",
                  "vod_year": "2026",
                  "vod_area": "本地",
                  "vod_content": "<p>受控测试内容</p>",
                  "vod_play_from": "backup${"$$$"}fast_m3u8",
                  "vod_play_url": "正片${"$"}http://10.0.2.2/a.mp4${"$$$"}第一集${"$"}http://10.0.2.2/1.m3u8#第二集${"$"}http://10.0.2.2/2.m3u8"
                }
              ]
            }
        """.trimIndent()

        val listResult = TvSourceParser.parseVideoList(sourceType = 1, raw = json, sourceKey = "fixture_a", sourceName = "本地测试源甲")
        assertNotNull(listResult)
        assertEquals(2, listResult!!.pageCount)
        assertEquals(1, listResult.videos.size)
        assertEquals("fixture_a", listResult.videos[0].sourceKey)

        val detail = TvSourceParser.toDetailPayload(listResult.videos[0], sourceName = "本地测试源甲")
        assertEquals("fixture_a", detail.sourceKey)
        assertEquals("1", detail.vodId)
        assertEquals(listOf("fast_m3u8", "backup"), detail.lines.map { it.flag })
        assertEquals(listOf("第一集", "第二集"), detail.lines[0].episodes.map { it.name })
    }

    @Test
    fun parsesType0XmlListAndHandlesEmptyYearAndStateGracefully() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <rss version="5.1">
              <list page="1" pagecount="3" pagesize="20" recordcount="50">
                <video>
                  <id>77</id>
                  <name>XML测试片</name>
                  <year></year>
                  <state></state>
                  <note>全集</note>
                  <dl>
                    <dd flag="xmlm3u8">第1集${"$"}http://host/1.m3u8#第2集${"$"}http://host/2.m3u8</dd>
                  </dl>
                </video>
              </list>
            </rss>
        """.trimIndent()

        val parsed = TvSourceParser.parseVideoList(sourceType = 0, raw = xml, sourceKey = "xml_site", sourceName = "XML源")
        assertNotNull(parsed)
        assertEquals(3, parsed!!.pageCount)
        assertEquals(1, parsed.videos.size)
        assertEquals("77", parsed.videos[0].id)
        assertEquals("xml_site", parsed.videos[0].sourceKey)
        assertEquals(0, parsed.videos[0].year)

        val detail = TvSourceParser.toDetailPayload(parsed.videos[0], sourceName = "XML源")
        assertEquals(1, detail.lines.size)
        assertEquals(2, detail.lines[0].episodes.size)
    }

    @Test
    fun parsesDoubanHotJsonIntoDoubanHomeCardsWithoutFakeSiteIdentity() {
        val doubanJson = """
            {"data": [{"id":"123", "title":"流浪地球", "cover":"https://img/1.jpg", "directors":["导演甲"], "casts":["演员乙","演员丙"]},
                      {"id":"456", "title":"流浪地球"}]}
        """.trimIndent()
        val cards = TvSourceParser.parseDoubanHot(doubanJson)
        assertEquals(listOf("douban:123", "douban:456"), cards.map { it.stableKey })
        assertEquals("导演甲", cards[0].director)
        assertEquals("演员乙、演员丙", cards[0].actor)
        assertEquals("https://img/1.jpg", cards[0].posterUrl)
        assertEquals("流浪地球", cards[0].title)
        assertTrue(cards[0].isDoubanItem)
        assertEquals(null, cards[0].sourceKey)
        assertEquals(null, cards[0].vodId)
    }
}
