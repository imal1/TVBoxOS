package com.github.tvbox.osc.ui.compose.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchStateMachineTest {

    @Test fun configFailureCanRetrySameQueryAndIgnoresLateFailure() {
        val sm = SearchStateMachine()
        val first = sm.markWaitingForConfig("影片")
        sm.onConfigFailed(first, "配置不可用")
        assertEquals(SearchResultState.Error("配置不可用"), sm.state.resultState)
        val retry = sm.markWaitingForConfig(sm.state.activeQuery)
        sm.onConfigFailed(first, "旧错误")
        assertEquals(SearchResultState.Loading, sm.state.resultState)
        sm.startSearch("影片", emptyList(), retry)
        assertEquals(SearchResultState.Empty, sm.state.resultState)
    }

    private fun hit(sourceKey: String, vodId: String, title: String) = SearchHitItem(
        sourceKey = sourceKey,
        sourceName = "源-$sourceKey",
        vodId = vodId,
        title = title,
        posterUrl = null,
        year = "2026",
        remarks = "HD",
        typeName = "电影",
    )

    @Test
    fun keyboardInputAndSuggestGenerationDropStaleResponses() {
        val sm = SearchStateMachine()
        sm.onHotWordsLoaded(listOf("热词甲", "热词乙"))
        assertEquals(listOf("热词甲", "热词乙"), sm.state.displayedWords)

        val g1 = sm.appendChar("S")
        val g2 = sm.appendChar("T")
        assertEquals("ST", sm.state.inputText)

        // Stale g1 suggestion must be ignored
        assertFalse(sm.onSuggestionsLoaded(g1, "S", listOf("旧联想")))
        assertTrue(sm.onSuggestionsLoaded(g2, "ST", listOf("三体", "沙丘")))
        assertEquals(listOf("三体", "沙丘"), sm.state.displayedWords)
        assertTrue(sm.state.isShowingSuggestions)

        sm.backspace()
        assertEquals("S", sm.state.inputText)
        sm.clearInput()
        assertEquals("", sm.state.inputText)
        assertEquals(listOf("热词甲", "热词乙"), sm.state.displayedWords)
        assertFalse(sm.state.isShowingSuggestions)
    }

    @Test
    fun clearedOrSupersededConfigWaitCannotStartSearch() {
        val sm = SearchStateMachine()
        val old = sm.markWaitingForConfig("旧词")
        sm.clearInput()
        assertNull(sm.startSearch("旧词", listOf("a"), old))
        assertEquals(SearchResultState.Idle, sm.state.resultState)
        val first = sm.markWaitingForConfig("重复")
        val second = sm.markWaitingForConfig("重复")
        assertNull(sm.startSearch("重复", listOf("a"), first))
        assertEquals(second, sm.startSearch("重复", listOf("a"), second))
    }

    @Test
    fun waitingForConfigRejectsPreviousSearchResultsAndFailures() {
        val sm = SearchStateMachine()
        val previous = sm.startSearch("旧词", listOf("a", "b"))!!
        sm.markWaitingForConfig("新词")
        val waiting = sm.state

        assertFalse("新词等待配置时不能发布旧结果", sm.onSourceResult(previous, "a", listOf(hit("a", "1", "旧片"))))
        assertFalse(sm.onSourceFailed(previous, "b"))
        assertEquals(waiting, sm.state)
    }

    @Test
    fun rapidConsecutiveSearchesDiscardOutOfOrderLateResults() {
        val sm = SearchStateMachine()
        val g1 = sm.startSearch("甲", listOf("src_a", "src_b"))!!
        val g2 = sm.startSearch("乙", listOf("src_a", "src_b"))!!

        // Late result from g1 is discarded
        assertFalse(sm.onSourceResult(g1, "src_a", listOf(hit("src_a", "1", "旧结果"))))
        assertTrue(sm.state.results.isEmpty())
        assertEquals(SearchResultState.Loading, sm.state.resultState)

        // Current g2 results arrive out of order (src_b before src_a)
        assertTrue(sm.onSourceResult(g2, "src_b", listOf(hit("src_b", "1", "乙-B"))))
        assertTrue(sm.onSourceResult(g2, "src_a", listOf(hit("src_a", "1", "乙-A"))))

        // Same vodId across different sources are BOTH preserved
        assertEquals(2, sm.state.results.size)
        assertEquals(SearchResultState.Content, sm.state.resultState)
        assertEquals(0, sm.state.pendingSourceCount)
    }

    @Test
    fun deduplicatesWithinSingleBatchAndDropsInvalidIdentities() {
        val sm = SearchStateMachine()
        val g = sm.startSearch("测试", listOf("src_a"))!!
        val h1 = hit("src_a", "1", "片1")
        val invalid = hit("", "1", "无效")
        sm.onSourceResult(g, "src_a", listOf(h1, h1, invalid))

        assertEquals(1, sm.state.results.size)
        assertEquals("片1", sm.state.results[0].title)
    }

    @Test
    fun partialFailureKeepsSuccessfulResultsWhileAllFailureOrAllEmptyConvergeProperly() {
        // Case 1: src_a succeeds, src_b fails -> Content with failedSourceCount=1
        val sm1 = SearchStateMachine()
        val g1 = sm1.startSearch("测试", listOf("src_a", "src_b"))!!
        sm1.onSourceFailed(g1, "src_b")
        assertEquals(SearchResultState.Loading, sm1.state.resultState)
        sm1.onSourceResult(g1, "src_a", listOf(hit("src_a", "2", "命中")))
        assertEquals(SearchResultState.Content, sm1.state.resultState)
        assertEquals(1, sm1.state.failedSourceCount)

        // Case 2: all sources return empty -> Empty
        val sm2 = SearchStateMachine()
        val g2 = sm2.startSearch("无命中", listOf("src_a", "src_b"))!!
        sm2.onSourceResult(g2, "src_a", emptyList())
        assertEquals(SearchResultState.Loading, sm2.state.resultState)
        sm2.onSourceResult(g2, "src_b", emptyList())
        assertEquals(SearchResultState.Empty, sm2.state.resultState)

        // Case 3: all sources fail -> Error
        val sm3 = SearchStateMachine()
        val g3 = sm3.startSearch("全失败", listOf("src_a", "src_b"))!!
        sm3.onSourceFailed(g3, "src_a")
        sm3.onSourceFailed(g3, "src_b")
        assertTrue(sm3.state.resultState is SearchResultState.Error)

        // Blank query is rejected
        assertNull(sm3.startSearch("   ", listOf("src_a")))
    }

    @Test
    fun viewModeTogglesAndMapsHawkValues() {
        assertEquals(SearchViewMode.List, SearchViewMode.fromHawk(0))
        assertEquals(SearchViewMode.Grid, SearchViewMode.fromHawk(1))
        assertEquals(SearchViewMode.List, SearchViewMode.fromHawk(99))

        val sm = SearchStateMachine(SearchViewMode.List)
        assertEquals(SearchViewMode.Grid, sm.toggleViewMode())
        assertEquals(SearchViewMode.Grid, sm.state.viewMode)
        assertEquals(SearchViewMode.List, sm.toggleViewMode())
        assertNotNull(SearchStateMachine.KEYBOARD_KEYS.find { it == "A" })
        assertEquals(36, SearchStateMachine.KEYBOARD_KEYS.size)
    }
}
