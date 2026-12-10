package com.github.tvbox.osc.ui.compose.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailStateMachineTest {

    private fun sampleLines() = listOf(
        DetailLineItem(
            flag = "m3u8主线",
            episodes = listOf(
                DetailEpisodeItem("ep0", 0, "第01集", "http://host/1.m3u8"),
                DetailEpisodeItem("ep1", 1, "第02集", "http://host/2.m3u8"),
                DetailEpisodeItem("ep2", 2, "第03集", "http://host/3.m3u8"),
            ),
        ),
        DetailLineItem(
            flag = "备用线路",
            episodes = listOf(
                DetailEpisodeItem("b0", 0, "正片", "http://host/backup.mp4"),
            ),
        ),
    )

    private fun sampleDetail(
        sourceKey: String = "fixture_a",
        vodId: String = "1",
        lines: List<DetailLineItem> = sampleLines(),
        year: Int = 2026,
        area: String? = "本地",
        director: String? = "",
        actor: String? = "演员甲, 演员乙",
        des: String? = "<p>真实<b>简介</b></p>",
    ) = DetailPayload(
        sourceKey = sourceKey,
        sourceName = if (sourceKey == "fixture_a") "本地测试源甲" else "本地测试源乙",
        vodId = vodId,
        title = "测试影片$vodId",
        posterUrl = "",
        year = year,
        area = area,
        lang = null,
        type = "电影",
        director = director,
        actor = actor,
        synopsis = des,
        remarks = "共3集",
        lines = lines,
    )

    @Test
    fun blankMetadataFieldsFoldToNullAndHtmlIsStripped() {
        val sm = DetailStateMachine("fixture_a", "1")
        val gen = sm.startLoad()
        sm.onDetailLoaded(
            generation = gen,
            payload = sampleDetail(year = 0, area = "  ", director = "", actor = "张国立, 蒋欣", des = "<p>第一段<br/>内容</p>"),
            history = null,
            isCollected = false,
        )

        val meta = sm.state.metadata!!
        assertNull(meta.year)
        assertNull(meta.area)
        assertNull(meta.lang)
        assertNull(meta.director)
        assertEquals("张国立, 蒋欣", meta.actor)
        assertEquals("第一段内容", meta.synopsis)
    }

    @Test
    fun reverseOrderPreservesSelectedEpisodeIdentityAndMapsPlayIndexForPlayActivity() {
        val sm = DetailStateMachine("fixture_a", "1")
        val gen = sm.startLoad()
        // History saved in reversed mode with playIndex = 0 -> means original index 2 ("第03集")
        sm.onDetailLoaded(
            generation = gen,
            payload = sampleDetail(),
            history = DetailHistorySnapshot(
                playFlag = "m3u8主线",
                playIndex = 0,
                reverseSort = true,
                playerCfg = "{\"pl\":2}",
            ),
            isCollected = true,
        )

        assertTrue(sm.state.reverseOrder)
        assertTrue(sm.state.isCollected)
        assertEquals(2, sm.state.selectedEpisodeOriginalIndex)
        assertEquals(listOf("第03集", "第02集", "第01集"), sm.state.displayEpisodes.map { it.name })
        assertEquals("第03集", sm.state.selectedEpisode?.name)

        // Toggle back to normal order -> still highlights "第03集" (originalIndex 2, displayIndex 2)
        sm.toggleReverseOrder()
        assertFalse(sm.state.reverseOrder)
        assertEquals(listOf("第01集", "第02集", "第03集"), sm.state.displayEpisodes.map { it.name })
        assertEquals(2, sm.state.selectedEpisodeOriginalIndex)
        assertEquals(2, sm.state.selectedDisplayIndex)

        // Toggle to reversed order again -> still highlights "第03集" (displayIndex 0)
        sm.toggleReverseOrder()
        assertTrue(sm.state.reverseOrder)
        assertEquals(2, sm.state.selectedEpisodeOriginalIndex)
        assertEquals(0, sm.state.selectedDisplayIndex)

        // PlayActivity advances playback to displayIndex 1 ("第02集")
        sm.onPlaybackIndexSyncedFromPlayer(displayIndex = 1)
        assertEquals(1, sm.state.selectedEpisodeOriginalIndex)
        assertEquals("第02集", sm.state.selectedEpisode?.name)
    }

    @Test
    fun emptyLinesDisablesPlaybackWhileKeepingQuickSearchAndCollectAvailable() {
        val sm = DetailStateMachine("fixture_a", "99")
        val gen = sm.startLoad()
        sm.onDetailLoaded(gen, sampleDetail(vodId = "99", lines = emptyList()), history = null, isCollected = false)

        assertEquals(DetailLoadState.Content, sm.state.loadState)
        assertFalse(sm.state.hasPlayableData)
        assertNull(sm.preparePlayPayload())

        // Collect still works
        sm.setCollected(true)
        assertTrue(sm.state.isCollected)
    }

    @Test
    fun quickSearchExcludesCurrentSourceVodKeepsSameVodIdFromOtherSourcesAndDropsStaleWordResults() {
        val sm = DetailStateMachine("fixture_a", "1")
        val gen = sm.startLoad()
        sm.onDetailLoaded(gen, sampleDetail(sourceKey = "fixture_a", vodId = "1"), history = null, isCollected = false)

        val q1 = sm.startQuickSearch(word = "测试影片1", sourceKeys = listOf("fixture_a", "fixture_b"))
        // Switch word immediately before q1 returns
        val q2 = sm.startQuickSearch(word = "测试", sourceKeys = listOf("fixture_a", "fixture_b"))

        // Stale q1 result must be ignored
        assertFalse(
            sm.onQuickSearchSourceResult(
                generation = q1,
                sourceKey = "fixture_b",
                hits = listOf(QuickSearchHit("fixture_b", "本地测试源乙", "1", "过期结果", null, "HD")),
            ),
        )
        assertTrue(sm.state.quickSearchResults.isEmpty())

        // q2 result from fixture_a contains current vod (1) -> excluded, plus another vod (2) -> kept
        assertTrue(
            sm.onQuickSearchSourceResult(
                generation = q2,
                sourceKey = "fixture_a",
                hits = listOf(
                    QuickSearchHit("fixture_a", "本地测试源甲", "1", "测试影片1", null, "共3集"),
                    QuickSearchHit("fixture_a", "本地测试源甲", "2", "测试影片2", null, "共5集"),
                ),
            ),
        )
        // q2 result from fixture_b has SAME vodId "1" -> MUST BE KEPT because sourceKey differs!
        assertTrue(
            sm.onQuickSearchSourceResult(
                generation = q2,
                sourceKey = "fixture_b",
                hits = listOf(
                    QuickSearchHit("fixture_b", "本地测试源乙", "1", "测试影片乙01", null, "第1集"),
                ),
            ),
        )

        assertEquals(DetailQuickSearchState.Content, sm.state.quickSearchState)
        assertEquals(
            listOf("fixture_a:2", "fixture_b:1"),
            sm.state.quickSearchResults.map { "${it.sourceKey}:${it.vodId}" },
        )
    }

    @Test
    fun preparePlayPayloadBuildsPlayActivityCompatibleSelection() {
        val sm = DetailStateMachine("fixture_b", "1")
        val gen = sm.startLoad()
        sm.onDetailLoaded(gen, sampleDetail(sourceKey = "fixture_b", vodId = "1"), history = null, isCollected = false)
        sm.selectEpisodeByOriginalIndex(1)

        val launch = sm.preparePlayPayload()
        assertNotNull(launch)
        assertEquals("fixture_b", launch!!.sourceKey)
        assertEquals("m3u8主线", launch.playFlag)
        assertEquals(1, launch.displayPlayIndex)
        assertEquals("第02集", launch.playNote)
        assertFalse(launch.reverseSort)
    }
}
