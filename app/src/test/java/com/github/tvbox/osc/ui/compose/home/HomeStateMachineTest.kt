package com.github.tvbox.osc.ui.compose.home

import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeStateMachineTest {

    private fun sampleSiteItem(sourceKey: String, vodId: String, title: String, pic: String? = null) =
        HomeCardItem(
            stableKey = FocusItemKey.forVod(sourceKey, vodId),
            sourceKey = sourceKey,
            vodId = vodId,
            title = title,
            posterUrl = pic,
            year = "2026",
            remarks = "更新至10集",
            vodClass = "科幻",
            synopsis = "真实简介",
            sourceName = "测试源",
            isDoubanItem = false,
        )

    private fun sampleDoubanItem(title: String) = HomeCardItem(
        stableKey = "douban:$title",
        sourceKey = null,
        vodId = null,
        title = title,
        posterUrl = "https://img.example.com/$title.jpg",
        year = null,
        remarks = null,
        vodClass = null,
        synopsis = null,
        sourceName = "豆瓣热播",
        isDoubanItem = true,
    )

    @Test
    fun emptyConfigAndConfigFailureExposeRecoverableStates() {
        val sm = HomeStateMachine(initialMode = HomeRecommendMode.SiteRecommend)
        assertEquals(HomeConfigStatus.Loading, sm.state.configStatus)

        sm.onConfigEmpty()
        assertEquals(HomeConfigStatus.EmptyConfig, sm.state.configStatus)

        sm.onConfigFailed("拉取配置失败")
        assertEquals(HomeConfigStatus.Error("拉取配置失败"), sm.state.configStatus)

        sm.onRetryConfig()
        assertEquals(HomeConfigStatus.Loading, sm.state.configStatus)
    }

    @Test
    fun threeRecommendModesOpenSelectedDetailsWithTheirOwnIdentity() {
        val sm = HomeStateMachine(initialMode = HomeRecommendMode.DoubanHot)
        val gen1 = sm.onConfigReady(sourceKey = "fixture_a", sourceName = "本地测试源甲", tabs = emptyList())
        val douban = sampleDoubanItem("星际回响")
        sm.onShelfLoaded(gen1, listOf(douban))

        val doubanEffect = sm.onCardConfirmed(douban)
        assertEquals("", doubanEffect.sourceKey)
        assertEquals(douban.stableKey, doubanEffect.vodId)
        assertEquals(douban.title, doubanEffect.title)
        assertEquals(douban.posterUrl, doubanEffect.posterUrl)

        val gen2 = sm.selectRecommendMode(HomeRecommendMode.SiteRecommend)
        val siteVod = sampleSiteItem("fixture_a", "1", "测试影片甲01")
        sm.onShelfLoaded(gen2, listOf(siteVod))
        assertEquals("fixture_a" to "1", sm.onCardConfirmed(siteVod).let { it.sourceKey to it.vodId })

        val gen3 = sm.selectRecommendMode(HomeRecommendMode.WatchHistory)
        val historyVod = HomeCardItem(
            stableKey = FocusItemKey.forVod("fixture_b", "1"),
            sourceKey = "fixture_b",
            vodId = "1",
            title = "测试影片乙01",
            posterUrl = "",
            year = null,
            remarks = "上次看到第一集",
            vodClass = null,
            synopsis = null,
            sourceName = "本地测试源乙",
            isDoubanItem = false,
        )
        sm.onShelfLoaded(gen3, listOf(historyVod))
        assertEquals("fixture_b" to "1", sm.onCardConfirmed(historyVod).let { it.sourceKey to it.vodId })
        assertEquals("上次看到第一集", (sm.state.shelfState as HomeShelfState.Content).items.first().remarks)
    }

    @Test
    fun focusingSecondRowCollapsesHeroAndFirstRowRestoresIt() {
        val sm = HomeStateMachine(initialMode = HomeRecommendMode.SiteRecommend)
        val gen = sm.onConfigReady("fixture_a", "源甲", emptyList())
        val items = (1..14).map { sampleSiteItem("fixture_a", "$it", "影片$it", "https://img/$it.jpg") }
        sm.onShelfLoaded(gen, items)

        assertEquals(0, sm.state.focusedIndex)
        assertFalse(sm.state.heroCollapsed)

        sm.onCardFocused(4)
        assertFalse(sm.state.heroCollapsed)

        sm.onCardFocused(5)
        assertTrue(sm.state.heroCollapsed)
        assertEquals("影片6", sm.state.focusedItem?.title)

        sm.onCardFocused(2)
        assertFalse(sm.state.heroCollapsed)
        assertEquals("影片3", sm.state.focusedItem?.title)
    }

    @Test
    fun staleShelfCallbackFromEarlierModeOrGenerationIsIgnored() {
        val sm = HomeStateMachine(initialMode = HomeRecommendMode.DoubanHot)
        val oldGen = sm.onConfigReady("fixture_a", "源甲", emptyList())
        val newGen = sm.selectRecommendMode(HomeRecommendMode.SiteRecommend)

        sm.onShelfLoaded(oldGen, listOf(sampleDoubanItem("过期豆瓣片")))
        assertEquals(HomeShelfState.Loading, sm.state.shelfState)

        val currentItem = sampleSiteItem("fixture_a", "9", "最新站点片")
        sm.onShelfLoaded(newGen, listOf(currentItem))
        assertEquals(HomeShelfState.Content(listOf(currentItem)), sm.state.shelfState)
    }

    @Test
    fun cycleRecommendModeRotatesThroughAllThreeModesInOrder() {
        val sm = HomeStateMachine(initialMode = HomeRecommendMode.DoubanHot)
        assertEquals(HomeRecommendMode.DoubanHot, HomeRecommendMode.fromHawk(0))
        assertEquals(HomeRecommendMode.SiteRecommend, HomeRecommendMode.fromHawk(1))
        assertEquals(HomeRecommendMode.WatchHistory, HomeRecommendMode.fromHawk(2))
        assertEquals(HomeRecommendMode.DoubanHot, HomeRecommendMode.fromHawk(99))

        sm.cycleRecommendMode()
        assertEquals(HomeRecommendMode.SiteRecommend, sm.state.recommendMode)
        sm.cycleRecommendMode()
        assertEquals(HomeRecommendMode.WatchHistory, sm.state.recommendMode)
        sm.cycleRecommendMode()
        assertEquals(HomeRecommendMode.DoubanHot, sm.state.recommendMode)
    }
}
