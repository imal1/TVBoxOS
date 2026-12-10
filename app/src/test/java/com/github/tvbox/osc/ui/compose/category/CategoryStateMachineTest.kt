package com.github.tvbox.osc.ui.compose.category

import com.github.tvbox.osc.ui.compose.data.CategoryFilterDimension
import com.github.tvbox.osc.ui.compose.data.CategoryFilterOption
import com.github.tvbox.osc.ui.compose.focus.FocusItemKey
import com.github.tvbox.osc.ui.compose.home.HomeCardItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryStateMachineTest {

    private fun item(id: String, title: String = "影片$id") = HomeCardItem(
        stableKey = FocusItemKey.forVod("site_a", id),
        sourceKey = "site_a",
        vodId = id,
        title = title,
        posterUrl = null,
        year = "2026",
        remarks = "HD",
        vodClass = "电影",
        synopsis = null,
        sourceName = "源甲",
        isDoubanItem = false,
    )

    private val sampleFilters = listOf(
        CategoryFilterDimension(
            key = "area",
            name = "地区",
            options = listOf(
                CategoryFilterOption("全部", ""),
                CategoryFilterOption("中国内地", "cn_mainland"),
                CategoryFilterOption("日本", "jp"),
            ),
        ),
        CategoryFilterDimension(
            key = "year",
            name = "年份",
            options = listOf(
                CategoryFilterOption("全部", ""),
                CategoryFilterOption("2026", "2026"),
            ),
        ),
    )

    @Test
    fun hasFiltersIsFalseWhenCategoryHasNoDimensions() {
        val noFilterSm = CategoryStateMachine(
            sourceKey = "site_a",
            sourceName = "源甲",
            typeId = "1",
            typeName = "电影",
            filters = emptyList(),
        )
        assertFalse(noFilterSm.state.hasFilters)

        val withFilterSm = CategoryStateMachine(
            sourceKey = "site_a",
            sourceName = "源甲",
            typeId = "1",
            typeName = "电影",
            filters = sampleFilters,
        )
        assertTrue(withFilterSm.state.hasFilters)
    }

    @Test
    fun buildQueryParamsSendsMachineValuesAndSkipsBlankFilters() {
        val xmlParams = CategoryRequestSpec.buildQueryParams(
            sourceType = 0,
            typeId = "1",
            page = 2,
            filterSelect = mapOf("area" to "cn_mainland", "year" to "", "by" to "time"),
        )
        assertEquals("videolist", xmlParams["ac"])
        assertEquals("1", xmlParams["t"])
        assertEquals("2", xmlParams["pg"])
        assertEquals("cn_mainland", xmlParams["area"])
        assertEquals("time", xmlParams["by"])
        assertFalse(xmlParams.containsKey("year"))

        val jsonParams = CategoryRequestSpec.buildQueryParams(
            sourceType = 1,
            typeId = "2",
            page = 1,
            filterSelect = mapOf("area" to "jp"),
        )
        assertEquals("detail", jsonParams["ac"])
        assertEquals("2", jsonParams["t"])
        assertEquals("1", jsonParams["pg"])
        assertEquals("jp", jsonParams["area"])
    }

    @Test
    fun applyingAndResettingFiltersRestartsFromPageOneAndDropsStaleResponses() {
        val sm = CategoryStateMachine("site_a", "源甲", "1", "电影", sampleFilters)
        val firstReq = sm.loadInitialPage()
        assertEquals(1, firstReq.page)
        assertTrue(firstReq.filterSelect.isEmpty())

        // User picks area=中国内地 (machine value "cn_mainland") before first request returns
        val filteredReq = sm.applyFilters(mapOf("area" to "cn_mainland"))
        assertEquals(1, filteredReq.page)
        assertEquals(mapOf("area" to "cn_mainland"), filteredReq.filterSelect)

        // Late response for old unfiltered request must be ignored
        val appliedOld = sm.onPageLoaded(
            request = firstReq,
            items = listOf(item("old-1")),
            pageCount = 3,
        )
        assertFalse(appliedOld)
        assertEquals(CategoryLoadState.Loading, sm.state.loadState)

        // Current filtered response lands
        val appliedFiltered = sm.onPageLoaded(
            request = filteredReq,
            items = listOf(item("cn-1"), item("cn-2")),
            pageCount = 2,
        )
        assertTrue(appliedFiltered)
        assertEquals(listOf("cn-1", "cn-2"), sm.state.items.map { it.vodId })
        assertEquals(1, sm.state.page)
        assertEquals(2, sm.state.pageCount)

        // Resetting clears selected filters and starts again at page 1
        val resetReq = sm.resetFilters()
        assertEquals(1, resetReq.page)
        assertTrue(resetReq.filterSelect.isEmpty())
        assertTrue(sm.state.selectedFilters.isEmpty())
    }

    @Test
    fun paginationRequestsNextPageOnceStopsAtEndAndRecoversFromAppendFailure() {
        val sm = CategoryStateMachine("site_a", "源甲", "1", "电影", sampleFilters)
        val req1 = sm.loadInitialPage()
        sm.onPageLoaded(req1, listOf(item("1"), item("2")), pageCount = 2)
        assertEquals(CategoryAppendState.Idle, sm.state.appendState)

        // First trigger requests page 2; duplicate trigger while loading returns null
        val req2 = sm.requestNextPage()
        assertEquals(2, req2?.page)
        assertEquals(CategoryAppendState.Loading, sm.state.appendState)
        assertNull(sm.requestNextPage())

        // Page 2 fails -> preserves existing page 1 items and exposes retry
        assertTrue(sm.onPageFailed(req2!!, "网络超时"))
        assertEquals(listOf("1", "2"), sm.state.items.map { it.vodId })
        assertEquals(CategoryLoadState.Content, sm.state.loadState)
        assertTrue(sm.state.appendState is CategoryAppendState.Error)

        // Retry requests page 2 again
        val retryReq2 = sm.retryAppendPage()
        assertEquals(2, retryReq2?.page)
        assertTrue(sm.onPageLoaded(retryReq2!!, listOf(item("3")), pageCount = 2))
        assertEquals(listOf("1", "2", "3"), sm.state.items.map { it.vodId })
        assertEquals(CategoryAppendState.End, sm.state.appendState)

        // Reached end -> no further page requests
        assertNull(sm.requestNextPage())
    }
}
